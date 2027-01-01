package com.tj.optimized;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/** Choosing the apps: a list for the cache, one for sleep, one for tuning. A tick is saved the moment it is made. */
public final class AppsActivity extends Activity {
    static final int CACHE = 0, SLEEP = 1, TUNE = 2;
    private static final String TAB = "tab";
    private static final int[] TABS = {R.string.tab_cache, R.string.tab_sleep, R.string.tab_tune}, ABOUT = {R.string.pick_cache_text, R.string.pick_sleep_text, R.string.pick_tune_text};

    private int tab;
    private Choice choice;
    private List<Apps.App> all;
    private final Lines lines = new Lines();
    private final TextView[] tabs = new TextView[3];
    private TextView about, empty;
    /** What has been asked for already, beside the names of the apps. */
    private boolean sizes, uses, tuning;
    /** A finger was on the list: from then on no line changes its place by itself. */
    private boolean touched;
    /** The list on the screen, or null. */
    private static AppsActivity shown;
    /** Apps whose machine code Android is throwing away at the moment. Outlives the screen, as the work does. */
    private static final Set<String> undoing = new HashSet<>();
    private static final ExecutorService undoer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "undo");
        t.setDaemon(true);
        return t;
    });
    private ExecutorService worker;
    private final LruCache<String, Drawable> icons = new LruCache<>(120);

    static Intent open(Context c, int tab) {
        return new Intent(c, AppsActivity.class).putExtra(TAB, tab);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        tab = saved != null ? saved.getInt(TAB) : getIntent().getIntExtra(TAB, CACHE);
        choice = new Choice(this);
        LinearLayout tools = new LinearLayout(this);
        tools.addView(word(R.string.all, v -> tickAll(true)));
        tools.addView(word(R.string.none, v -> tickAll(false)));
        LinearLayout page = Page.of(this, getText(R.string.choose), tools);

        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(Look.plate(this, Look.SURFACE, 23, 0));
        int in = Page.dp(this, 4);
        bar.setPadding(in, in, in, in);
        for (int k = 0; k < tabs.length; k++) bar.addView(tabs[k] = tab(k), new LinearLayout.LayoutParams(0, Page.dp(this, 40), 1));
        page.addView(Page.middle(this, bar, 620), Page.wide());

        about = Look.text(this, 14, Look.SOFT);
        about.setPadding(Page.dp(this, 6), Page.dp(this, 14), Page.dp(this, 6), Page.dp(this, 12));
        page.addView(Page.middle(this, about, 620), Page.wide());

        empty = Look.text(this, 16, Look.SOFT);
        empty.setText(R.string.loading);
        empty.setGravity(Gravity.CENTER);
        page.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        ListView list = new ListView(this) {
            @Override
            protected void onMeasure(int w, int h) {
                int side = Math.max(0, (MeasureSpec.getSize(w) - Page.dp(getContext(), 652)) / 2);
                setPadding(side, 0, side, Page.dp(getContext(), 24));
                super.onMeasure(w, h);
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                touched = true;
                return super.dispatchTouchEvent(e);
            }
        };
        list.setDivider(null);
        list.setClipToPadding(false);
        list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        list.setSelector(Look.plate(this, 0, 14, 0));
        list.setEmptyView(empty);
        list.setAdapter(lines);
        list.setOnItemClickListener((p, v, at, id) -> {
            Apps.App a = lines.app(at);
            if (a == null || lines.locked(at)) return;
            tick(a, !ticked(a));
            lines.notifyDataSetChanged();
        });
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);
        showTab();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(TAB, tab);
    }

    @Override
    protected void onStart() {
        super.onStart();
        ExecutorService w = worker = Executors.newFixedThreadPool(2);
        sizes = uses = tuning = touched = false;
        shown = this;
        w.execute(() -> {
            List<Apps.App> found = Apps.all(this);
            runOnUiThread(() -> show(w, found));
        });
    }

    /** What the lines of this list say beside the names, looked up when the list is first shown. */
    private void details() {
        ExecutorService w = worker;
        List<Apps.App> found = all;
        if (found == null || w == null || w.isShutdown()) return;
        if (tab == CACHE && !sizes) {
            sizes = true;
            if (Apps.canMeasure(this)) more(w, found, () -> {
                long[] cache = new long[found.size()];
                for (int k = 0; k < cache.length; k++) {
                    if (w.isShutdown()) return null;
                    cache[k] = Apps.toClear(this, choice, found.get(k).info);
                }
                return () -> {
                    for (int k = 0; k < cache.length; k++) found.get(k).cache = cache[k];
                };
            });
        }
        if (tab != CACHE && !uses) {
            uses = true;
            more(w, found, () -> Apps.findUse(this, found));
        }
        if (tab == TUNE && !tuning) {
            tuning = true;
            more(w, found, () -> {
                Runnable tuning = Apps.findTuning(this, found);
                return () -> {
                    tuning.run();
                    for (Apps.App a : found) if (choice.ours(a.pkg) != 0 && !choice.tunes(a.pkg)) undo(getApplicationContext(), a.info);       // one that was cut short
                };
            });
        }
    }

    /** Looks something up on the worker, and writes it into the apps on the main thread, in one go: nothing changes while the list is sorted or drawn. */
    private void more(ExecutorService w, List<Apps.App> found, Supplier<Runnable> look) {
        w.execute(() -> {
            Runnable write = look.get();
            runOnUiThread(() -> {
                if (write == null || w != worker || w.isShutdown() || all != found) return;
                write.run();
                if (touched && !lines.list.isEmpty()) lines.notifyDataSetChanged();
                else lines.arrange();
            });
        });
    }

    @Override
    protected void onStop() {
        worker.shutdownNow();
        if (shown == this) shown = null;
        super.onStop();
    }

    /** The icons are read again when the list is next drawn: a hidden screen holds on to none of them. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) icons.evictAll();
    }

    private void show(ExecutorService from, List<Apps.App> found) {
        if (from != worker || from.isShutdown()) return;
        all = found;
        sizes = uses = tuning = false;      // whatever was asked for before was for the list that has just gone
        lines.arrange();
        details();
    }

    // ---------------------------------------------------------------------------------------------- the lists

    private TextView tab(int which) {
        TextView t = Look.text(this, 16, Look.SOFT);
        t.setText(TABS[which]);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> {
            if (tab == which) return;
            tab = which;
            touched = false;
            showTab();
            lines.arrange();
            details();
        });
        return t;
    }

    private void showTab() {
        for (int k = 0; k < tabs.length; k++) {
            boolean on = k == tab;
            tabs[k].setTextColor(on ? Look.ON_MINT : Look.SOFT);
            tabs[k].setBackground(Look.plate(this, on ? Look.MINT : 0, 20, 0));
            tabs[k].setSelected(on);
        }
        String s = getString(ABOUT[tab]);
        about.setText(tab == SLEEP && !Apps.canMeasure(this) ? s + "\n" + getString(R.string.pick_sleep_measure) : s);
    }

    private TextView word(int text, View.OnClickListener l) {
        TextView t = Look.text(this, 16, Look.MINT);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Page.dp(this, 56));
        t.setPadding(Page.dp(this, 12), 0, Page.dp(this, 12), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, Page.dp(this, 48)));
        t.setBackground(Look.plate(this, 0, 24, 0));
        t.setOnClickListener(l);
        return t;
    }

    private boolean ticked(Apps.App a) {
        return tab == CACHE ? choice.clears(a.pkg) : tab == SLEEP ? choice.sleeps(a.pkg) : choice.tunes(a.pkg);
    }

    /** Not to be ticked in this list. */
    private boolean shut(Apps.App a) {
        return tab == SLEEP ? a.keep != Keep.FREE : tab == TUNE && a.tune != Tune.CAN;
    }

    private void tick(Apps.App a, boolean on) {
        if (tab == CACHE) choice.setClears(a.pkg, on);
        else if (tab == SLEEP) choice.setSleeps(a.pkg, on);
        else {
            choice.setTunes(a.pkg, on);
            if (!on && choice.ours(a.pkg) != 0) undo(getApplicationContext(), a.info);
        }
    }

    private void tickAll(boolean on) {
        if (all == null) return;
        List<String> names = new ArrayList<>();
        for (Apps.App a : all) if (!shut(a)) names.add(a.pkg);
        choice.setAll(tab, names, on);
        if (tab == TUNE && !on) for (Apps.App a : all) if (!shut(a) && choice.ours(a.pkg) != 0) undo(getApplicationContext(), a.info);
        lines.notifyDataSetChanged();
    }

    private static void undo(Context c, ApplicationInfo i) {
        if (!undoing.add(i.packageName)) return;
        undoer.execute(() -> {
            Tune.undo(c, i.packageName);
            int now = Tune.state(i);
            Run.MAIN.post(() -> {
                undoing.remove(i.packageName);
                if (shown == null || shown.all == null) return;
                for (Apps.App a : shown.all) if (a.pkg.equals(i.packageName)) a.tuned = now;
                shown.lines.notifyDataSetChanged();
            });
        });
    }

    // ---------------------------------------------------------------------------------------------- the lines

    /** The apps with a heading (its text's number) between them where there are kinds, the ones that cannot be ticked last. */
    private final class Lines extends BaseAdapter {
        private final List<Object> list = new ArrayList<>();
        private int free;

        void arrange() {
            if (all == null) return;
            list.clear();
            List<Apps.App> open = new ArrayList<>(), first = new ArrayList<>(), shut = new ArrayList<>();
            for (Apps.App a : all) {
                if (tab == TUNE && a.tune == Tune.ANDROID) continue;
                (shut(a) ? shut : tab == SLEEP && a.unused ? first : open).add(a);
            }
            if (tab == TUNE) open.sort((x, y) -> Long.compare(y.use == null ? 0 : y.use.front, x.use == null ? 0 : x.use.front));      // the most used first
            if (!first.isEmpty()) {
                list.add(R.string.head_unused);
                list.addAll(first);
                if (!open.isEmpty()) list.add(R.string.head_others);
            }
            list.addAll(open);
            free = list.size();
            if (!shut.isEmpty()) {
                list.add(tab == SLEEP ? R.string.head_kept : R.string.head_never);
                list.addAll(shut);
            }
            notifyDataSetChanged();
        }

        Apps.App app(int at) {
            return list.get(at) instanceof Apps.App ? (Apps.App) list.get(at) : null;
        }

        boolean locked(int at) {
            return at >= free;
        }

        @Override
        public int getCount() {
            return list.size();
        }

        @Override
        public Object getItem(int at) {
            return list.get(at);
        }

        @Override
        public long getItemId(int at) {
            return at;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int at) {
            return app(at) == null ? 1 : 0;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int at) {
            return at < free && app(at) != null;
        }

        @Override
        public View getView(int at, View old, ViewGroup parent) {
            Apps.App a = app(at);
            if (a == null) {
                TextView h = (TextView) old;
                if (h == null) {
                    h = Page.head(AppsActivity.this, (Integer) list.get(at));
                    h.setPadding(Page.dp(AppsActivity.this, 22), h.getPaddingTop(), 0, h.getPaddingBottom());
                } else h.setText((Integer) list.get(at));
                return h;
            }
            Line l = old == null ? new Line(AppsActivity.this) : (Line) old;
            l.show(a, locked(at));
            return l;
        }
    }

    private final class Line extends LinearLayout {
        private final ImageView icon = new ImageView(AppsActivity.this), mark = new ImageView(AppsActivity.this);
        private final TextView name = Look.text(AppsActivity.this, 17, Look.INK), words = Look.text(AppsActivity.this, 14, Look.SOFT);
        private Apps.App app;
        private boolean on;

        Line(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Page.dp(c, 20), Page.dp(c, 9), Page.dp(c, 20), Page.dp(c, 9));
            setMinimumHeight(Page.dp(c, 66));
            icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            mark.setScaleType(ImageView.ScaleType.CENTER);
            addView(icon, new LayoutParams(Page.dp(c, 42), Page.dp(c, 42)));
            LinearLayout texts = Page.column(c);
            name.setSingleLine();
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(name);
            LayoutParams w = new LayoutParams(-1, -2);
            w.topMargin = Page.dp(c, 2);
            texts.addView(words, w);
            LayoutParams p = new LayoutParams(0, -2, 1);
            p.leftMargin = Page.dp(c, 16);
            p.rightMargin = Page.dp(c, 12);
            addView(texts, p);
            addView(mark, new LayoutParams(Page.dp(c, 30), Page.dp(c, 30)));
        }

        void show(Apps.App a, boolean locked) {
            app = a;
            on = !locked && ticked(a);
            name.setText(a.label);
            name.setTextColor(locked ? Look.SOFT : Look.INK);
            String w = words(a, locked);
            words.setText(w);
            words.setVisibility(w.isEmpty() ? GONE : VISIBLE);
            words.setTextColor(!locked && tab == SLEEP && a.warning != Apps.NO_WARNING ? Look.AMBER : Look.SOFT);
            mark.setImageDrawable(locked ? Look.icon(getContext(), R.drawable.ic_lock, Look.FAINT) : on ? Look.icon(getContext(), R.drawable.ic_check, Look.ON_MINT) : null);
            mark.setBackground(locked ? null : ring(on));
            Drawable d = icons.get(a.pkg);
            icon.setImageDrawable(d);
            icon.setAlpha(locked ? .6f : 1);
            if (d == null) load(a);
        }

        private String words(Apps.App a, boolean locked) {
            if (tab == TUNE) return tuneWords(a, locked);
            if (locked) {
                int[] why = {0, 0, R.string.keep_home, R.string.keep_keyboard, R.string.keep_access, R.string.keep_admin, R.string.keep_web, R.string.keep_system, R.string.keep_wallpaper, R.string.keep_assistant};
                return getString(why[a.keep]);
            }
            if (tab == CACHE) return a.cache == Apps.UNKNOWN ? "" : a.cache < Apps.EMPTY ? getString(R.string.cache_empty) : Look.size(getContext(), a.cache);
            String now = getString(a.stopped ? R.string.is_asleep : R.string.is_awake);
            if (a.warning != Apps.NO_WARNING) now = getString(a.warning == Apps.WARN_VPN ? R.string.warn_vpn : R.string.warn_alarm, now);
            return a.use == null ? now : now + useWords(a.use);
        }

        /** " · opened 12 days ago", and below it "Background this week: 3 h, 34 MB loaded" */
        private String useWords(Use u) {
            int days = Use.daysAgo(u.opened, System.currentTimeMillis());
            String s = " \u00b7 " + (days < 0 ? getString(R.string.opened_never) : days == 0 ? getString(R.string.opened_today) : days == 1 ? getString(R.string.opened_yesterday)
                    : days <= 60 ? getString(R.string.opened_days, days) : getString(R.string.opened_long));
            long min = u.background / 60_000;
            String time = u.background < Use.SOME_MS ? "" : min < 60 ? getString(R.string.min, min) : getString(R.string.hours, (min + 30) / 60);
            String size = u.bytes < Use.SOME_BYTES ? "" : getString(R.string.loaded, Look.size(getContext(), u.bytes));
            if (time.isEmpty() && size.isEmpty()) return s;
            return s + "\n" + getString(R.string.unseen, time.isEmpty() ? size : size.isEmpty() ? time : getString(R.string.unseen_both, time, size));
        }

        private String tuneWords(Apps.App a, boolean locked) {
            if (locked) return getString(a.tune == Tune.BROWSER ? R.string.never_browser : R.string.never_helpers);
            if (undoing.contains(a.pkg)) return getString(R.string.undoing);
            boolean is = a.tuned == Tune.TUNED;
            if (!on) return getString(is && choice.ours(a.pkg) == 0 ? R.string.is_tuned_android : R.string.is_plain);
            if (is) return getString(R.string.is_tuned);
            return getString(a.use != null && a.use.opened < a.installed ? R.string.open_first : R.string.will_tune);
        }

        private Drawable ring(boolean on) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(on ? Look.MINT : 0);
            if (!on) g.setStroke(Page.dp(getContext(), 2), 0xFF55625F);
            LayerDrawable l = new LayerDrawable(new Drawable[] {g});
            int in = Page.dp(getContext(), 1);
            l.setLayerInset(0, in, in, in, in);
            return l;
        }

        private void load(Apps.App a) {
            if (worker == null || worker.isShutdown()) return;
            worker.execute(() -> {
                if (icons.get(a.pkg) == null) icons.put(a.pkg, a.info.loadIcon(getPackageManager()));
                runOnUiThread(() -> {
                    if (app == a) icon.setImageDrawable(icons.get(a.pkg));
                });
            });
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName("android.widget.CheckBox");
            i.setCheckable(true);
            i.setChecked(on);
        }
    }
}

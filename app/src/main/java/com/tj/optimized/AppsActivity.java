package com.tj.optimized;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Choosing the apps: one list for the cache, one for sleep. A tick is saved the moment it is made. */
public final class AppsActivity extends Activity {
    private static final String SLEEP = "sleep";

    private boolean sleep;
    private Choice choice;
    private List<Apps.App> all;
    private final Lines lines = new Lines();
    private TextView about, tabCache, tabSleep, empty;
    private ExecutorService worker;
    private final LruCache<String, Drawable> icons = new LruCache<>(120);

    static Intent open(Context c, boolean sleep) {
        return new Intent(c, AppsActivity.class).putExtra(SLEEP, sleep);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        sleep = saved != null ? saved.getBoolean(SLEEP) : getIntent().getBooleanExtra(SLEEP, false);
        choice = new Choice(this);
        LinearLayout tools = new LinearLayout(this);
        tools.addView(word(R.string.all, v -> tickAll(true)));
        tools.addView(word(R.string.none, v -> tickAll(false)));
        LinearLayout page = Page.of(this, getText(R.string.choose), tools);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setBackground(Look.plate(this, Look.SURFACE, 23, 0));
        int in = Page.dp(this, 4);
        tabs.setPadding(in, in, in, in);
        tabCache = tab(R.string.tab_cache, false);
        tabSleep = tab(R.string.tab_sleep, true);
        tabs.addView(tabCache, new LinearLayout.LayoutParams(0, Page.dp(this, 40), 1));
        tabs.addView(tabSleep, new LinearLayout.LayoutParams(0, Page.dp(this, 40), 1));
        page.addView(Page.middle(this, tabs, 620), Page.wide());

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
        tabs();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(SLEEP, sleep);
    }

    @Override
    protected void onStart() {
        super.onStart();
        ExecutorService w = worker = Executors.newFixedThreadPool(2);
        w.execute(() -> {
            List<Apps.App> found = Apps.all(this);
            runOnUiThread(() -> show(w, found));
            if (!Apps.canMeasure(this)) return;
            for (Apps.App a : found) {
                if (w.isShutdown()) return;
                a.cache = Apps.toClear(this, choice, a.info);
            }
            runOnUiThread(() -> show(w, found));
        });
    }

    @Override
    protected void onStop() {
        worker.shutdownNow();
        super.onStop();
    }

    private void show(ExecutorService from, List<Apps.App> found) {
        if (from != worker || from.isShutdown()) return;
        all = found;
        lines.arrange();
    }

    // ---------------------------------------------------------------------------------------------- the two lists

    private TextView tab(int text, boolean forSleep) {
        TextView t = Look.text(this, 16, Look.SOFT);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> {
            if (sleep == forSleep) return;
            sleep = forSleep;
            tabs();
            lines.arrange();
        });
        return t;
    }

    private void tabs() {
        for (TextView t : new TextView[] {tabCache, tabSleep}) {
            boolean on = (t == tabSleep) == sleep;
            t.setTextColor(on ? Look.ON_MINT : Look.SOFT);
            t.setBackground(Look.plate(this, on ? Look.MINT : 0, 20, 0));
            t.setSelected(on);
        }
        about.setText(sleep ? R.string.pick_sleep_text : R.string.pick_cache_text);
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
        return sleep ? choice.sleeps(a.pkg) : choice.clears(a.pkg);
    }

    private void tick(Apps.App a, boolean on) {
        if (sleep) choice.setSleeps(a.pkg, on);
        else choice.setClears(a.pkg, on);
    }

    private void tickAll(boolean on) {
        if (all == null) return;
        for (Apps.App a : all) if (!sleep || a.keep == Keep.FREE) tick(a, on);
        lines.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------------------------------------- the lines

    /** The apps; in the sleep list a heading and the apps that always stay awake below them. */
    private final class Lines extends BaseAdapter {
        private final List<Apps.App> list = new ArrayList<>();
        private int free;

        void arrange() {
            if (all == null) return;
            list.clear();
            for (Apps.App a : all) if (!sleep || a.keep == Keep.FREE) list.add(a);
            free = list.size();
            if (sleep) {
                list.add(null);
                for (Apps.App a : all) if (a.keep != Keep.FREE) list.add(a);
                if (list.size() == free + 1) list.remove(free);
            }
            notifyDataSetChanged();
        }

        Apps.App app(int at) {
            return list.get(at);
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
            return list.get(at) == null ? 1 : 0;
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int at) {
            return at < free;
        }

        @Override
        public View getView(int at, View old, ViewGroup parent) {
            Apps.App a = list.get(at);
            if (a == null) {
                if (old != null) return old;
                TextView h = Page.head(AppsActivity.this, R.string.head_kept);
                h.setPadding(Page.dp(AppsActivity.this, 22), h.getPaddingTop(), 0, h.getPaddingBottom());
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
            words.setTextColor(!locked && sleep && a.warning != Apps.NO_WARNING ? Look.AMBER : Look.SOFT);
            mark.setImageDrawable(locked ? Look.icon(getContext(), R.drawable.ic_lock, Look.FAINT) : on ? Look.icon(getContext(), R.drawable.ic_check, Look.ON_MINT) : null);
            mark.setBackground(locked ? null : ring(on));
            Drawable d = icons.get(a.pkg);
            icon.setImageDrawable(d);
            icon.setAlpha(locked ? .6f : 1);
            if (d == null) load(a);
        }

        private String words(Apps.App a, boolean locked) {
            if (locked) {
                int[] why = {0, 0, R.string.keep_home, R.string.keep_keyboard, R.string.keep_access, R.string.keep_admin, R.string.keep_web, R.string.keep_system, R.string.keep_wallpaper, R.string.keep_assistant};
                return getString(why[a.keep]);
            }
            if (!sleep) return a.cache == Apps.UNKNOWN ? "" : a.cache < Apps.EMPTY ? getString(R.string.cache_empty) : Look.size(getContext(), a.cache);
            String now = getString(a.stopped ? R.string.is_asleep : R.string.is_awake);
            return a.warning == Apps.WARN_VPN ? getString(R.string.warn_vpn, now) : a.warning == Apps.WARN_ALARM ? getString(R.string.warn_alarm, now) : now;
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

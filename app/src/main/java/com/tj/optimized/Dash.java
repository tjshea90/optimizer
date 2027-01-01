package com.tj.optimized;

import android.content.Context;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * The whole home screen: the button with its dust, one big line under it, and the four things it does. The same view is the cover over
 * Settings while the pages there are worked, so the owner sees one screen from the press to the result.
 */
final class Dash extends ViewGroup {
    static final int CACHE = 0, SLEEP = 1, CLIP = 2, FILES = 3;

    /** What can be tapped. The cover over Settings has none of it, only Stop. */
    interface Taps {
        void clean();

        void gear();

        void cell(int which);

        void note();
    }

    private final Taps taps;
    private final TextView title, head, sub, note, stop;
    private final ImageView gear;
    private final SweepView sweep;
    private final Cell[] cells = new Cell[4];
    private Run run;
    private float grains = .4f;

    Dash(Context c, Taps taps) {
        super(c);
        this.taps = taps;
        setBackgroundColor(Look.GROUND);
        title = Look.text(c, 19, Look.SOFT);
        title.setText(R.string.app_name);
        title.setGravity(Gravity.CENTER_VERTICAL);
        gear = new ImageView(c);
        gear.setImageDrawable(Look.icon(c, R.drawable.ic_gear, Look.SOFT));
        gear.setScaleType(ImageView.ScaleType.CENTER);
        gear.setContentDescription(c.getString(R.string.settings));
        gear.setBackground(Look.plate(c, 0, 24, 0));
        sweep = new SweepView(c);
        head = Look.text(c, 40, Look.INK);
        head.setTypeface(Look.light(c));
        head.setGravity(Gravity.CENTER);
        head.setMaxLines(1);
        head.setEllipsize(TextUtils.TruncateAt.END);
        head.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sub = Look.text(c, 16, Look.SOFT);
        sub.setGravity(Gravity.CENTER_HORIZONTAL);
        sub.setMaxLines(2);
        note = Look.text(c, 15, Look.AMBER);
        note.setGravity(Gravity.CENTER);
        note.setMaxLines(2);
        note.setPadding(Look.dp(c, 14), 0, Look.dp(c, 14), 0);
        stop = Look.text(c, 17, Look.INK);
        stop.setGravity(Gravity.CENTER);
        stop.setText(R.string.stop);
        stop.setBackground(Look.plate(c, Look.SURFACE, 26, Look.LINE));
        stop.setOnClickListener(v -> {
            if (run != null) run.stop();
        });
        cells[CACHE] = new Cell(c, R.drawable.ic_cache, R.string.cell_cache);
        cells[SLEEP] = new Cell(c, R.drawable.ic_sleep, R.string.cell_sleep);
        cells[CLIP] = new Cell(c, R.drawable.ic_clip, R.string.cell_clip);
        cells[FILES] = new Cell(c, R.drawable.ic_files, R.string.cell_files);
        for (View v : new View[] {title, gear, sweep, head, sub, note, stop}) addView(v);
        for (Cell v : cells) addView(v);
        if (taps != null) {
            sweep.setOnClickListener(v -> taps.clean());
            gear.setOnClickListener(v -> taps.gear());
            note.setOnClickListener(v -> taps.note());
            sub.setOnClickListener(v -> taps.note());
            sub.setClickable(false);
            for (int i = 0; i < 4; i++) {
                int which = i;
                cells[i].setOnClickListener(v -> taps.cell(which));
            }
        } else {
            sweep.setClickable(false);
            sweep.setFocusable(false);
        }
    }

    // ---------------------------------------------------------------------------------------------- where things are

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = getPaddingLeft(), y = getPaddingTop(), w = r - l - x - getPaddingRight(), h = b - t - y - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        int m = dp(20), bar = dp(56), gap = dp(12);
        if (w <= h * 1.15f) {
            // Upright: button, big line, Stop or a note, and the four cells under them.
            int column = Math.min(w - 2 * m, dp(620)), cx = x + w / 2, left = cx - column / 2;
            put(title, left + dp(4), y, column - dp(56), bar);
            put(gear, left + column - dp(48), y + dp(4), dp(48), dp(48));
            int cell = clamp(Math.round(h * .125f), dp(92), dp(128)), grid = 2 * cell + gap;
            int gridTop = y + h - m - grid;
            int words = dp(76) + textHeight(sub, 1) + dp(16), row = dp(52), free = gridTop - (y + bar) - words - row - dp(16);
            int side = clamp(free, dp(120), Math.min(w - 2 * dp(28), dp(460)));
            int top = y + bar + Math.max(0, (free - side) / 2);
            put(sweep, cx - side / 2, top, side, side);
            words(left, top + side + dp(6), column, row, gridTop);
            grid(left, gridTop, column, cell, gap);
        } else {
            // On its side: the button left, everything else right of it.
            int side = clamp(h - 2 * dp(14), dp(120), Math.round(w * .5f)), cx = x + m + side / 2;
            put(sweep, cx - side / 2, y + (h - side) / 2, side, side);
            int left = x + m + side + dp(24), column = w - side - dp(24) - 2 * m;
            put(title, left + dp(4), y, column - dp(56), bar);
            put(gear, left + column - dp(48), y + dp(4), dp(48), dp(48));
            int row = dp(50), words = dp(72) + textHeight(sub, TextUtils.indexOf(sub.getText(), '\n') < 0 ? 1 : 2) + dp(8);
            int cell = clamp((h - bar - words - row - m - gap - dp(10)) / 2, dp(64), dp(116)), grid = 2 * cell + gap;
            int gridTop = y + h - m - grid;
            words(left, y + bar + Math.max(0, (gridTop - y - bar - words - row - dp(10)) / 2), column, row, gridTop);
            grid(left, gridTop, column, cell, gap);
        }
    }

    private void words(int left, int top, int width, int row, int end) {
        put(head, left, top, width, dp(66));
        int s = textHeight(sub, 2);
        put(sub, left, top + dp(72), width, s);
        int y = top + dp(72) + (sub.getLineCount() > 1 ? s : textHeight(sub, 1)) + dp(10);
        y = Math.min(y, end - dp(50));      // two lines and Stop: closer together
        put(note, left, y, width, row);
        int wide = Math.max(dp(148), Math.round(stop.getPaint().measureText(stop.getText().toString())) + dp(56));
        put(stop, left + (width - wide) / 2, y, wide, Math.min(dp(50), end - dp(5) - y));
    }

    private void grid(int left, int top, int width, int cell, int gap) {
        int one = (width - gap) / 2;
        for (int i = 0; i < 4; i++) put(cells[i], left + (i % 2) * (one + gap), top + (i / 2) * (cell + gap), one, cell);
    }

    private static int textHeight(TextView t, int lines) {
        return Math.round(t.getPaint().getFontSpacing() * 1.12f * lines);
    }

    private static void put(View v, int l, int t, int w, int h) {
        v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        v.layout(l, t, l + w, t + h);
    }

    private int dp(float v) {
        return Look.dp(getContext(), v);
    }

    private static int clamp(int v, int low, int high) {
        return Math.max(low, Math.min(high, v));
    }

    // ---------------------------------------------------------------------------------------------- before the press

    void show(Now n, boolean animate) {
        run = null;
        setKeepScreenOn(false);
        grains = n.dust();
        Context c = getContext();
        long bytes = n.bytes();
        boolean sure = n.complete();
        if (!sure) headline(c.getString(R.string.looking), c.getString(R.string.looking_sub), false);
        else if (bytes >= 100_000) headline(Look.size(c, bytes), c.getString(R.string.ready_bytes_sub), true);
        else if (n.awake > 0) headline(c.getString(R.string.ready), c.getResources().getQuantityString(R.plurals.awake_sub, n.awake, n.awake), false);
        else if (n.cacheBytes == Apps.UNKNOWN && n.cacheApps > 0 || n.clip != Clip.GONE || n.files.files() > 0) headline(c.getString(R.string.ready), c.getString(R.string.ready_sub), false);
        else headline(c.getString(R.string.tidy), n.lastAt == 0 ? c.getString(R.string.tidy_sub) : c.getString(R.string.last, ago(n.lastAt)), false);
        sweep.idle(sure ? grains : 0, true, c.getString(R.string.clean), animate);
        sweep.setContentDescription(c.getString(R.string.clean));
        row(false, n.canPress ? "" : c.getString(R.string.note_switch));

        cells[CACHE].show(!n.known ? "\u2026" : n.cacheApps == 0 ? c.getString(R.string.choose)
                : n.cacheBytes == Apps.UNKNOWN ? Look.apps(c, n.cacheApps) : n.cacheBytes == 0 ? c.getString(R.string.all_empty_apps, Look.apps(c, n.cacheApps)) : c.getString(R.string.with_size, Look.apps(c, n.cacheApps), Look.size(c, n.cacheBytes)),
                Cell.PLAIN, taps != null);
        cells[SLEEP].show(!n.known ? "\u2026" : n.sleepApps == 0 ? c.getString(R.string.choose)
                : c.getString(n.awake == 0 ? R.string.all_asleep : R.string.with_awake, Look.apps(c, n.sleepApps), n.awake), Cell.PLAIN, taps != null);
        cells[CLIP].show(n.clip == Clip.ASKING ? "\u2026" : c.getString(n.clip == Clip.GONE ? R.string.clip_empty : n.clip == Clip.HERE ? R.string.clip_full
                : n.clip == Clip.OLD ? R.string.clip_old : n.clip == Clip.ASLEEP ? R.string.clip_asleep : R.string.clip_silent), n.clip == Clip.OLD || n.clip == Clip.SILENT ? Cell.SETUP : Cell.PLAIN, taps != null);
        cells[FILES].show(!n.canSee ? c.getString(R.string.files_no_permission) : n.files == null ? c.getString(R.string.searching) : files(n.files),
                n.canSee ? Cell.PLAIN : Cell.SETUP, taps != null);
    }

    private String files(Leftovers.Sum s) {
        Context c = getContext();
        int n = s.files();
        if (n == 0) return c.getString(R.string.files_none);
        return c.getString(R.string.with_size, c.getResources().getQuantityString(R.plurals.files, n, n), Look.size(c, s.bytes()));
    }

    private String ago(long at) {
        long now = System.currentTimeMillis();
        return now - at < 60_000 ? getContext().getString(R.string.now) : DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString();
    }

    // ---------------------------------------------------------------------------------------------- during a cleanup, and after it

    void show(Run r, boolean animate) {
        run = r;
        if (r.state == Run.WORKING) working(r, animate);
        else over(r, animate);
    }

    private void working(Run r, boolean animate) {
        Context c = getContext();
        sweep.working(r.progress(), grains, animate);
        sweep.setContentDescription(c.getString(R.string.working));
        if (r.stopAsked()) headline(c.getString(R.string.stopping), "", false);
        else if (r.jobs == null) headline(c.getString(R.string.working), c.getString(R.string.working_apps), false);
        else if (r.at >= 0 && r.at < r.jobs.size()) {
            headline(r.jobs.get(r.at).app.label, c.getString(r.onWipe ? R.string.doing_wipe : !r.onCache ? R.string.doing_sleep : Tune.busy() ? R.string.doing_wait : R.string.doing_cache), false);
        } else if (r.at < 0) headline(c.getString(R.string.working), c.getString(R.string.working_apps), false);
        else headline(c.getString(R.string.working), c.getString(r.files == null ? R.string.working_files : R.string.working_end), false);
        row(!r.stopAsked(), "");
        cells(r);
    }

    private void over(Run r, boolean animate) {
        Context c = getContext();
        boolean whole = (r.ended == Run.ALL || r.ended == Run.NOT_ASKED) && !r.files.cut;
        sweep.over(whole, c.getString(R.string.clean), animate);
        sweep.setContentDescription(c.getString(R.string.done) + ". " + c.getString(R.string.clean));
        String time = Look.time(c, r.took());
        int bad = r.failures();
        String n = r.ended == Run.NO_SERVICE || r.ended == Run.NOT_ASKED ? c.getString(R.string.note_switch)
                : r.ended == Run.SETTINGS_DIFFERENT ? c.getString(R.string.note_different)
                : r.ended == Run.LEFT ? c.getString(R.string.note_left)
                : r.ended == Run.SCREEN_OFF ? c.getString(R.string.note_screen)
                : bad > 0 ? c.getResources().getQuantityString(R.plurals.note_failed, bad, bad)
                : r.ended == Run.STOPPED && r.freed() >= 100_000 ? c.getString(R.string.note_stopped)
                : r.clip == Clip.OLD || r.clip == Clip.SILENT ? c.getString(r.clip == Clip.OLD ? R.string.note_clip_old : R.string.note_clip_silent)
                : r.keptAwake > 0 ? c.getResources().getQuantityString(R.plurals.note_kept, r.keptAwake, r.keptAwake) : "";
        // Below the result: Android tuning apps, with Stop. The button above is free for another cleanup meanwhile. A word to the owner goes first.
        boolean tuning = r.tuning != null, told = tuning && !n.isEmpty();
        SpannableStringBuilder small = new SpannableStringBuilder(whole ? c.getString(r.freed() >= 100_000 ? R.string.freed_in : R.string.done_in, time)
                : r.freed() >= 100_000 ? c.getString(R.string.freed_in, time) : "");
        if (told) {
            int from = small.append("\n").length();
            small.append(n);
            small.setSpan(new ForegroundColorSpan(Look.AMBER), from, small.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            small.setSpan(new RelativeSizeSpan(.94f), from, small.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if (tuning) small.append("\n").append(c.getString(R.string.tuning, r.tuning, r.tuneAt + 1, r.tuneAll));
        else if (r.tuned > 0) small.append("\n").append(c.getResources().getQuantityString(R.plurals.tuned, r.tuned, r.tuned));
        if (r.freed() >= 100_000) headline(Look.size(c, r.freed()), small, true);
        else headline(c.getString(whole ? R.string.done : R.string.note_stopped), small, false);
        sub.setClickable(told && taps != null);
        setKeepScreenOn(tuning);
        row(tuning, tuning ? "" : n.isEmpty() && r.noRoom && r.tuned == 0 ? c.getString(R.string.note_room) : n);
        cells(r);
    }

    private void cells(Run r) {
        apps(r, false, cells[CACHE], r.alreadyEmpty);
        apps(r, true, cells[SLEEP], r.alreadyAsleep);
        Context c = getContext();
        boolean fresh = r.clip == Clip.HERE && r.clipWasGone && r.state == Run.OVER;
        cells[CLIP].show(c.getString(r.clip == Clip.ASKING ? R.string.clip_busy : r.clip == Clip.GONE ? R.string.clip_emptied : fresh ? R.string.clip_new
                : r.clip == Clip.OLD ? R.string.clip_old : r.clip == Clip.SILENT ? R.string.clip_silent : R.string.clip_failed),
                r.clip == Clip.ASKING ? Cell.ACTIVE : r.clip == Clip.GONE ? Cell.DONE : fresh ? Cell.PLAIN : Cell.FAILED, tappable(r));
        if (!r.canSeeFiles) cells[FILES].show(c.getString(R.string.files_no_permission), Cell.SETUP, tappable(r));
        else if (r.files == null) cells[FILES].show(c.getString(R.string.searching), Cell.ACTIVE, false);
        else if (r.files.cut && r.files.files() == 0) cells[FILES].show(c.getString(R.string.skipped), Cell.SKIPPED, tappable(r));
        else cells[FILES].show(r.files.files() == 0 ? c.getString(R.string.files_none) : c.getString(R.string.size_gone, files(r.files)), Cell.DONE, tappable(r));
    }

    private boolean tappable(Run r) {
        return taps != null && r.state == Run.OVER;
    }

    private void apps(Run r, boolean sleep, Cell cell, int already) {
        Context c = getContext();
        boolean over = r.state == Run.OVER;
        if (r.jobs == null) {
            cell.show(c.getString(R.string.waiting), Cell.PLAIN, false);
            return;
        }
        int all = 0;
        for (Run.Job j : r.jobs) if (sleep ? j.sleep : j.cache) all++;
        int done = r.count(sleep, Visit.DONE), nothing = r.count(sleep, Visit.ALREADY), failed = r.count(sleep, Visit.FAILED), settled = done + nothing + failed;
        if (all == 0) {
            cell.show(c.getString(r.ended == Run.NOT_ASKED ? R.string.skipped : already > 0 ? sleep ? R.string.all_sleeping : R.string.all_empty : R.string.no_apps),
                    already > 0 ? Cell.DONE : Cell.SKIPPED, tappable(r));
        } else if (!over && settled < all) {
            cell.show(c.getString(R.string.n_of_m, Math.min(all, settled + 1), all), Cell.ACTIVE, false);
        } else {
            String v = settled == 0 ? c.getString(R.string.skipped)
                    : settled < all || failed > 0 ? c.getString(R.string.n_of_m, done + nothing, all)
                    : done == 0 ? c.getString(sleep ? R.string.all_sleeping : R.string.all_empty)
                    : !sleep && r.exact() && over && r.cacheFreed() >= 100_000 ? c.getString(R.string.size_gone, Look.size(c, r.cacheFreed()))
                    : c.getString(sleep ? R.string.n_asleep : R.string.n_cleared, done);
            cell.show(v, failed > 0 ? Cell.FAILED : settled == 0 ? Cell.SKIPPED : Cell.DONE, tappable(r));
        }
    }

    // ---------------------------------------------------------------------------------------------- the lines of text

    private void headline(String big, CharSequence small, boolean amount) {
        CharSequence h = big;
        if (amount) {       // "312 MB": the unit small and soft beside the number
            int cut = 0;
            while (cut < big.length() && (Character.isDigit(big.charAt(cut)) || big.charAt(cut) == '.' || big.charAt(cut) == ',')) cut++;
            if (cut > 0 && cut < big.length()) {
                SpannableString s = new SpannableString(big);
                s.setSpan(new RelativeSizeSpan(.5f), cut, big.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                s.setSpan(new ForegroundColorSpan(Look.SOFT), cut, big.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                h = s;
            }
        }
        // Sized to the screen, not to the font setting: it is the largest thing there already.
        float size = amount ? 60 : big.length() > 20 ? 27 : big.length() > 13 ? 34 : 42;
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
        if (!TextUtils.equals(head.getText().toString(), big)) head.setText(h);
        if (!TextUtils.equals(sub.getText(), small)) sub.setText(small);
        sub.setClickable(false);
    }

    /** Under the big line there is Stop while it works, and otherwise a word to the owner if one is needed. */
    private void row(boolean stopping, String words) {
        stop.setVisibility(stopping ? VISIBLE : INVISIBLE);
        gear.setVisibility(run != null && run.state == Run.WORKING ? INVISIBLE : VISIBLE);
        note.setVisibility(words.isEmpty() ? INVISIBLE : VISIBLE);
        if (!TextUtils.equals(note.getText(), words)) note.setText(words);
    }
}

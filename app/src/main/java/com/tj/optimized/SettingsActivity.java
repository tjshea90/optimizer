package com.tj.optimized;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** What the button does, what Android has to allow once, and the last result. */
public final class SettingsActivity extends Activity {
    private LinearLayout body, setup;
    private View setupHead;
    private Page.Row cache, sleep, tune, files, last, press, measure, see;
    private TextView adb;
    private final Page.Row[] kinds = new Page.Row[Leftovers.KINDS];
    private Switch installers;
    private Now now;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout page = Page.of(this, getText(R.string.settings), null);
        body = Page.column(this);
        body.setPadding(0, 0, 0, Page.dp(this, 32));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(Page.middle(this, body, 620));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(page);

        // Set up once
        setupHead = Page.head(this, R.string.head_setup);
        setup = Page.plate(this);
        press = new Page.Row(this, R.drawable.ic_check, getText(R.string.setup_press));
        measure = new Page.Row(this, R.drawable.ic_check, getText(R.string.setup_measure));
        see = new Page.Row(this, R.drawable.ic_check, getText(R.string.setup_files));
        setup.addView(press, Page.wide());
        Page.rule(setup, 58);
        setup.addView(measure, Page.wide());
        Page.rule(setup, 58);
        setup.addView(see, Page.wide());
        adb = Look.text(this, 13.5f, Look.FAINT);
        adb.setText(R.string.setup_adb_text);
        adb.setTextIsSelectable(true);
        adb.setPadding(Page.dp(this, 6), Page.dp(this, 14), Page.dp(this, 6), 0);

        // What the button does
        body.addView(Page.head(this, R.string.head_apps));
        LinearLayout does = Page.plate(this);
        cache = new Page.Row(this, R.drawable.ic_cache, getText(R.string.set_cache)).tap(v -> startActivity(AppsActivity.open(this, AppsActivity.CACHE)));
        sleep = new Page.Row(this, R.drawable.ic_sleep, getText(R.string.set_sleep)).tap(v -> startActivity(AppsActivity.open(this, AppsActivity.SLEEP)));
        cache.end(Page.icon(this, R.drawable.ic_next, Look.FAINT, null));
        sleep.end(Page.icon(this, R.drawable.ic_next, Look.FAINT, null));
        Page.Row clip = new Page.Row(this, R.drawable.ic_clip, getText(R.string.set_clip)).says(getText(R.string.set_clip_text));
        does.addView(cache, Page.wide());
        Page.rule(does, 58);
        history(does, true, R.string.wipe_brave, R.string.wipe_brave_text);
        history(does, false, R.string.wipe_kestrel, R.string.wipe_kestrel_text);
        does.addView(sleep, Page.wide());
        Page.rule(does, 58);
        does.addView(clip, Page.wide());
        body.addView(does, Page.wide());

        LinearLayout left = Page.plate(this);
        files = new Page.Row(this, R.drawable.ic_files, getText(R.string.set_files)).says(getText(R.string.set_files_text));
        left.addView(files, Page.wide());
        int[] names = {R.string.kind_removed, R.string.kind_thumbs, R.string.kind_logs, R.string.kind_temp, R.string.kind_traces, R.string.kind_installers};
        for (int k = 0; k < Leftovers.KINDS; k++) {
            Page.rule(left, 58);
            left.addView(kinds[k] = small(names[k]), Page.wide());
        }
        installers = onOff(R.string.kind_installers, new Choice(this).installers());
        kinds[Leftovers.INSTALLERS].tap(v -> {
            installers.toggle();
            new Choice(this).setInstallers(installers.isChecked());
            look();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Page.dp(this, 14);
        body.addView(left, p);

        LinearLayout fast = Page.plate(this);
        tune = new Page.Row(this, R.drawable.ic_tune, getText(R.string.set_tune)).tap(v -> startActivity(AppsActivity.open(this, AppsActivity.TUNE)));
        tune.end(Page.icon(this, R.drawable.ic_next, Look.FAINT, null));
        fast.addView(tune, Page.wide());
        p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = Page.dp(this, 14);
        body.addView(fast, p);

        // Last cleanup
        body.addView(Page.head(this, R.string.head_last));
        LinearLayout ago = Page.plate(this);
        last = new Page.Row(this, R.drawable.ic_check, "").tap(v -> startActivity(new Intent(this, ReportActivity.class)));
        ago.addView(last, Page.wide());
        body.addView(ago, Page.wide());
        TextView version = Look.text(this, 13, Look.FAINT);
        version.setText(getString(R.string.version, version()));
        version.setPadding(Page.dp(this, 6), Page.dp(this, 22), 0, 0);
        body.addView(version);
    }

    /** A line that belongs to the one above it: no icon, and lower. */
    private Page.Row small(int name) {
        Page.Row r = new Page.Row(this, R.drawable.ic_none, getText(name));
        r.icon.setVisibility(View.INVISIBLE);
        r.name.setTextSize(15.5f);
        r.setMinimumHeight(Page.dp(this, 52));
        r.setPadding(r.getPaddingLeft(), Page.dp(this, 10), r.getPaddingRight(), Page.dp(this, 10));
        return r;
    }

    /** The switch at the end of a line; the whole line takes the tap. */
    private Switch onOff(int name, boolean on) {
        Switch s = new Switch(this);
        s.setThumbTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.MINT, 0xFFB4C0BD}));
        s.setTrackTintList(new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}}, new int[] {Look.TEAL, 0xFF56625F}));
        s.setChecked(on);
        s.setClickable(false);
        s.setFocusable(false);
        s.setContentDescription(getText(name));
        return s;
    }

    /** "Erase the history of" one browser. */
    private void history(LinearLayout plate, boolean ofBrave, int name, int text) {
        boolean there = Apps.hasOneOf(this, ofBrave ? Keep.BRAVE : Keep.KESTREL);
        Switch s = onOff(name, new Choice(this).wipes(ofBrave));
        Page.Row r = small(name).says(getText(there ? text : R.string.not_installed));
        r.end(s);
        s.setEnabled(there);
        if (there) r.tap(v -> {
            s.toggle();
            new Choice(this).setWipes(ofBrave, s.isChecked());
            look();         // the browser can be ticked for its cache now
        });
        plate.addView(r, Page.wide());
        Page.rule(plate, 58);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Access.tidy(this);
        boolean on = Access.isOn(this), self = Access.canSwitch(this), size = Apps.canMeasure(this), seen = Tablet.canSeeFiles(this);
        step(press, on || self, self ? R.string.setup_press_self : R.string.setup_press_text, v -> openAccessibility());
        step(measure, size, R.string.setup_measure_text, v -> openUsage());
        step(see, seen, R.string.setup_files_text, v -> askFiles());
        // First things first: what is missing stands on top, and moves out of the way once it is done.
        body.removeView(setupHead);
        body.removeView(setup);
        body.removeView(adb);
        boolean missing = !(on || self) || !size || !seen;
        int at = missing ? 0 : body.getChildCount() - 1;
        body.addView(setupHead, at);
        body.addView(setup, at + 1, Page.wide());
        body.addView(adb, at + 2);
        adb.setVisibility(self ? View.GONE : View.VISIBLE);

        Choice c = new Choice(this);
        last.name.setText(c.lastAt() == 0 ? getText(R.string.report_none)
                : DateUtils.getRelativeDateTimeString(this, c.lastAt(), DateUtils.MINUTE_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0));
        last.says(c.lastAt() == 0 ? "" : getText(R.string.report_text));
        last.end(c.lastAt() == 0 || !c.lastExact() ? null : Page.end(this, Look.size(this, c.lastBytes()), Look.INK));
        last.setEnabled(c.lastAt() != 0);
        look();
    }

    @Override
    protected void onPause() {
        if (now != null) now.stop();
        super.onPause();
    }

    private void step(Page.Row r, boolean done, int text, View.OnClickListener l) {
        r.icon(done ? R.drawable.ic_check : R.drawable.ic_warn, done ? Look.MINT : Look.AMBER);
        r.says(done && text != R.string.setup_press_self ? "" : getText(text));
        r.end(Page.end(this, getText(done ? R.string.setup_on : R.string.setup_missing), done ? Look.SOFT : Look.AMBER));
        r.tap(l);
    }

    // ---------------------------------------------------------------------------------------------- how much there is

    private void look() {
        if (now != null) now.stop();
        now = Now.look(this, this::show);
        show(now);
    }

    private void show(Now n) {
        if (n.known) {
            cache.says(n.cacheApps == 0 ? getText(R.string.no_apps) : n.cacheBytes == Apps.UNKNOWN ? Look.apps(this, n.cacheApps)
                    : n.cacheBytes == 0 ? getString(R.string.all_empty_apps, Look.apps(this, n.cacheApps))
                    : getString(R.string.with_size, Look.apps(this, n.cacheApps), Look.size(this, n.cacheBytes)));
            sleep.says(n.sleepApps == 0 ? getText(R.string.no_apps) : getString(n.awake == 0 ? R.string.all_asleep : R.string.with_awake, Look.apps(this, n.sleepApps), n.awake));
            tune.says(n.tuneApps == 0 ? getText(R.string.no_apps) : Look.apps(this, n.tuneApps));
        } else {
            if (tune.words.length() == 0) tune.says("\u2026");
            if (cache.words.length() == 0) cache.says("\u2026");
            if (sleep.words.length() == 0) sleep.says("\u2026");
        }
        boolean on = new Choice(this).installers();
        for (int k = 0; k < Leftovers.KINDS; k++) {
            CharSequence s = !n.canSee || k == Leftovers.INSTALLERS && !on ? "" : n.files == null ? "\u2026" : n.files.files[k] == 0 ? getText(R.string.nothing)
                    : Look.size(this, n.files.bytes[k]);
            boolean some = n.files != null && n.files.files[k] > 0;
            if (k == Leftovers.INSTALLERS) {
                kinds[k].says(getText(R.string.kind_installers_text) + (some ? "\n" + files(n.files.files[k]) + ", " + s : ""));
                if (kinds[k].end != installers) kinds[k].end(installers);
            } else {
                kinds[k].end(Page.end(this, s, some ? Look.INK : Look.FAINT));
                kinds[k].says(k == Leftovers.REMOVED && n.files != null && !n.files.kept.isEmpty()
                        ? getString(R.string.kept_own, String.join(", ", n.files.kept)) : some ? files(n.files.files[k]) : "");
            }
        }
    }

    private String files(int n) {
        return getResources().getQuantityString(R.plurals.files, n, n);
    }

    // ---------------------------------------------------------------------------------------------- the ways into Android's settings

    private void openAccessibility() {
        // Android scrolls to the line it is told and lights it up for a moment.
        String me = new ComponentName(this, PressService.class).flattenToString();
        Bundle b = new Bundle();
        b.putString(":settings:fragment_args_key", me);
        go(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(":settings:fragment_args_key", me).putExtra(":settings:show_fragment_args", b),
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void openUsage() {
        go(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", getPackageName(), null)), new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
    }

    private void askFiles() {
        String p = Manifest.permission.WRITE_EXTERNAL_STORAGE;
        if (checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) openAppInfo();
        else requestPermissions(new String[] {p, Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        // Refused for good: Android does not ask again, so the switch itself is shown.
        if (results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(names[0])) openAppInfo();
    }

    private void openAppInfo() {
        go(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)), new Intent(Settings.ACTION_SETTINGS));
    }

    private void go(Intent first, Intent otherwise) {
        try {
            startActivity(first);
        } catch (ActivityNotFoundException | SecurityException e) {
            startActivity(otherwise);
        }
    }
}

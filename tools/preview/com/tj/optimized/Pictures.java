package com.tj.optimized;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** The home screen in each of its states, at the tablet's size (600 x 973 without the bars, 170 dpi, font 1.2). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, qualifiers = "w565dp-h893dp-port-notnight-170dpi", fontScale = 1.2f)
public class Pictures {
    private Activity a;

    private Dash dash() {
        a = Robolectric.buildActivity(Activity.class).create().start().resume().visible().get();
        a.setTheme(R.style.Panel);
        return new Dash(a, new Dash.Taps() {
            public void clean() {}
            public void gear() {}
            public void cell(int which) {}
            public void note() {}
        });
    }

    private void save(View v, int w, int h, String name) throws Exception {
        for (int i = 0; i < 2; i++) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(System.getProperty("preview.out"), name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    private static Now now(long cache, int apps, int sleep, int awake, long files) {
        Now n = new Now();
        n.canPress = n.canMeasure = n.canSee = n.known = true;
        n.cacheApps = apps;
        n.sleepApps = sleep;
        n.awake = awake;
        n.cacheBytes = cache;
        n.clip = Clip.HERE;
        n.files = new Leftovers.Sum();
        if (files > 0) {
            n.files.files[1] = 14;
            n.files.bytes[1] = files;
        }
        return n;
    }

    static Run run(Context c, int apps) throws Exception {
        java.lang.reflect.Constructor<Run> k = Run.class.getDeclaredConstructor(Context.class, Run.Host.class);
        k.setAccessible(true);
        Run r = k.newInstance(c, null);
        r.jobs = new ArrayList<>();
        String[] names = {"Kestrel", "Brave", "VLC", "Termux", "Clock", "Solitaire", "Gallery"};
        for (int i = 0; i < apps; i++) {
            Run.Job j = new Run.Job();
            j.app = new Apps.App();
            j.app.label = names[i];
            j.app.pkg = "a.b" + i;
            j.app.info = new ApplicationInfo();
            j.sleep = i > 1;
            j.cache = i < 5;
            j.before = 60_000_000;
            j.after = 12_000;
            r.jobs.add(j);
        }
        r.clip = Clip.GONE;
        r.canSeeFiles = true;
        return r;
    }

    private static void set(Object o, String field, Object v) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(o, v);
    }

    @Test
    public void idle() throws Exception {
        Dash d = dash();
        d.show(now(312_000_000, 6, 4, 3, 21_000_000), false);
        save(d, 600, 948, "idle");
        d.show(now(2_600_000_000L, 12, 4, 3, 21_000_000), false);
        save(d, 600, 948, "idle-much");
        Now n = now(Apps.UNKNOWN, 2, 0, 0, 0);
        n.canPress = false;
        n.canSee = false;
        d.show(n, false);
        save(d, 600, 948, "idle-first");
        n = now(0, 6, 4, 0, 0);
        n.clip = Clip.GONE;
        n.lastAt = System.currentTimeMillis() - 30_000;
        d.show(n, false);
        save(d, 600, 948, "idle-clean");
        d = dash();
        d.show(now(312_000_000, 6, 4, 3, 21_000_000), false);
        save(d, 1024, 524, "idle-side");
    }

    @Test
    public void working() throws Exception {
        for (int side = 0; side < 2; side++) {
            Dash d = dash();
            d.show(now(312_000_000, 6, 4, 3, 21_000_000), false);
            Run r = run(a, 7);
            r.files = new Leftovers.Sum();
            r.files.files[1] = 14;
            r.files.bytes[1] = 21_000_000;
            r.at = 3;
            for (int i = 0; i < 3; i++) {
                if (r.jobs.get(i).sleep) r.jobs.get(i).slept = Visit.DONE;
                if (r.jobs.get(i).cache) r.jobs.get(i).cleared = Visit.DONE;
            }
            r.onCache = side == 1;
            set(null, r, .4f);
            java.lang.reflect.Field f = SweepView.class.getDeclaredField("arm");
            f.setAccessible(true);
            d.show(r, false);
            f.setFloat(null, .58f);
            java.lang.reflect.Field t = SweepView.class.getDeclaredField("armAt");
            t.setAccessible(true);
            t.setLong(null, android.os.SystemClock.uptimeMillis());
            save(d, side == 0 ? 600 : 1024, side == 0 ? 948 : 524, side == 0 ? "working" : "working-side");
        }
    }

    private static void set(Object unused, Run r, float part) throws Exception {
        set(r, "part", part);
    }

    @Test
    public void over() throws Exception {
        Dash d = dash();
        Run r = run(a, 7);
        r.files = new Leftovers.Sum();
        r.files.files[1] = 14;
        r.files.bytes[1] = 21_000_000;
        r.at = 7;
        for (Run.Job j : r.jobs) {
            if (j.sleep) j.slept = Visit.DONE;
            if (j.cache) j.cleared = Visit.DONE;
        }
        r.state = Run.OVER;
        set(r, "endedUp", (long) (long) android.os.SystemClock.elapsedRealtime() + 41_000);
        d.show(r, false);
        save(d, 600, 948, "over");
        r.tuning = "Thunderbird";
        r.tuneAt = 1;
        r.tuneAll = 3;
        d.show(r, false);
        save(d, 600, 948, "over-tuning");
        r.keptAwake = 2;
        d.show(r, false);
        save(d, 600, 948, "over-tuning-told");
        save(d, 1024, 524, "over-tuning-told-side");
        r.keptAwake = 0;
        r.tuning = null;
        r.tuned = 3;
        d.show(r, false);
        save(d, 600, 948, "over-tuned");
        save(d, 1024, 524, "over-tuned-side");
        r.tuned = 0;
        r.jobs.get(1).cleared = Visit.FAILED;
        d = dash();
        d.show(r, false);
        save(d, 600, 948, "over-failed");
        save(d, 1024, 524, "over-side");
        r.ended = Run.LEFT;
        r.jobs.get(4).slept = r.jobs.get(4).cleared = Visit.WAITING;
        java.lang.reflect.Field f = SweepView.class.getDeclaredField("arm");
        f.setAccessible(true);
        d = dash();
        d.show(r, false);
        f.setFloat(null, .7f);
        save(d, 600, 948, "over-left");
    }

    private static void install(String pkg, String label, int flags, int uid) {
        android.content.pm.PackageInfo i = new android.content.pm.PackageInfo();
        i.packageName = pkg;
        i.applicationInfo = new ApplicationInfo();
        i.applicationInfo.packageName = pkg;
        i.applicationInfo.nonLocalizedLabel = label;
        i.applicationInfo.flags = flags;
        i.applicationInfo.uid = uid;
        i.applicationInfo.enabled = true;
        i.applicationInfo.icon = 0;
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(i);
    }

    private void whole(Activity x, String name, boolean page) throws Exception {
        for (int i = 0; i < 20; i++) {
            Thread.sleep(30);
            ShadowLooper.runUiThreadTasks();
        }
        View v = x.getWindow().getDecorView();
        save(v, 600, page ? 2100 : 973, name);
    }

    private static Object get(Object o, String field) throws Exception {
        java.lang.reflect.Field f = o.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return f.get(o);
    }

    @SuppressWarnings("unchecked")
    @Test
    public void pages() throws Exception {
        String[][] apps = {{"app.kestrel.browser.gecko", "Kestrel"}, {"com.brave.browser", "Brave"}, {"com.android.gallery3d", "Gallery"}, {"com.android.calendar", "Calendar"},
                {"com.tj.launcher", "Launcher"}, {"app.swoop.keyboard", "Swoop"}, {"com.tj.swell", "Swell"}, {"org.fdroid.fdroid", "F-Droid"},
                {"com.termux", "Termux"}, {"org.videolan.vlc", "VLC"}, {"com.cloudflare.onedotonedotonedotone", "1.1.1.1 + WARP: Safer Internet"}};
        int uid = 10100;
        for (String[] p : apps) install(p[0], p[1], p[1].equals("VLC") || p[1].equals("Termux") ? ApplicationInfo.FLAG_STOPPED : 0, uid++);
        Choice c = new Choice(RuntimeEnvironment.getApplication());
        c.setSleeps("com.termux", true);
        c.setSleeps("com.android.gallery3d", true);
        c.setSleeps("org.videolan.vlc", true);
        whole(Robolectric.buildActivity(AppsActivity.class, AppsActivity.open(RuntimeEnvironment.getApplication(), AppsActivity.SLEEP)).setup().get(), "pick-sleep", false);
        whole(Robolectric.buildActivity(AppsActivity.class, AppsActivity.open(RuntimeEnvironment.getApplication(), AppsActivity.CACHE)).setup().get(), "pick-cache", false);
        for (int tab = AppsActivity.SLEEP; tab <= AppsActivity.TUNE; tab++) {
            AppsActivity x = Robolectric.buildActivity(AppsActivity.class, AppsActivity.open(RuntimeEnvironment.getApplication(), tab)).setup().get();
            whole(x, "pick", false);
            long now = System.currentTimeMillis(), day = Use.DAY_MS;
            int n = 0;
            c.setTunes("org.fdroid.fdroid", true);
            c.setTunes("com.termux", true);
            c.setTunes("org.videolan.vlc", true);
            for (Apps.App q : (java.util.List<Apps.App>) get(x, "all")) {
                q.installed = now - 40 * day;
                q.use = new Use();
                q.use.opened = now - (n * n % 11) * day;
                q.use.front = 1000 * (n * 37 % 100);
                q.use.background = n % 3 == 0 ? n * 1_900_000L : 0;
                q.use.bytes = n % 4 == 0 ? n * 3_100_000L : 0;
                q.unused = !q.stopped && q.keep == Keep.FREE && q.use.unused(now, q.installed);
                q.tune = Tune.browsers(x.getPackageManager()).contains(q.pkg) || Keep.isBrowserToClear(q.pkg) ? Tune.BROWSER : q.label.startsWith("1.1") ? Tune.HELPERS : Tune.CAN;
                q.tuned = q.label.equals("Termux") || q.label.equals("Swell") ? Tune.TUNED : Tune.PLAIN;
                if (q.label.equals("VLC")) q.use.opened = 0;
                n++;
            }
            java.lang.reflect.Method m = get(x, "lines").getClass().getDeclaredMethod("arrange");
            m.setAccessible(true);
            m.invoke(get(x, "lines"));
            whole(x, tab == AppsActivity.SLEEP ? "pick-sleep-hints" : "pick-tune", false);
        }
        whole(Robolectric.buildActivity(SettingsActivity.class).setup().get(), "settings-first", true);
        c.setLast(System.currentTimeMillis() - 7_200_000, 441_000_000, true, "   0.00  Optimized 1.0, 2026-12-29 12:00:00\n   0.03  clipboard: empty\n   0.41  apps: 5 to visit\n   1.88  Force stop pressed");
        org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.PACKAGE_USAGE_STATS", "android.permission.WRITE_SECURE_SETTINGS");
        whole(Robolectric.buildActivity(SettingsActivity.class).setup().get(), "settings", true);
        whole(Robolectric.buildActivity(ReportActivity.class).setup().get(), "report", false);
        whole(Robolectric.buildActivity(MainActivity.class).setup().get(), "main", false);
    }

    @Test
    public void icon() throws Exception {
        dash();
        android.graphics.drawable.Drawable i = a.getDrawable(R.mipmap.ic_launcher);
        android.widget.ImageView v = new android.widget.ImageView(a);
        v.setImageDrawable(i);
        v.setPadding(12, 12, 12, 12);
        v.setBackgroundColor(0xFF405060);
        save(v, 456, 456, "icon");
        save(v, 80, 80, "icon-small");
    }
}

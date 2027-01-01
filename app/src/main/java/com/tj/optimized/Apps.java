package com.tj.optimized;

import android.app.AppOpsManager;
import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.app.admin.DevicePolicyManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.VpnService;
import android.os.Process;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** The apps on the tablet: which there are, how big their caches are, which are asleep, which must stay awake. Off the main thread. */
final class Apps {
    /** Below this a cache is only its own empty folders. A visit to its page would cost seconds and free nothing. */
    static final long EMPTY = 96 * 1024;
    static final long UNKNOWN = -1;
    /** From here on an app that nobody opens is worth naming. */
    static final long LARGE = 50L << 20;

    /** What the owner should know before putting this one to sleep. */
    static final int NO_WARNING = 0, WARN_VPN = 1, WARN_ALARM = 2;

    static final class App {
        String pkg;
        String label;
        ApplicationInfo info;
        long cache = UNKNOWN;
        boolean stopped;
        int keep;
        int warning;
        /** {@link Tune}'s words: may it be tuned, and is it. Only filled for the list of apps to tune. */
        int tune = Tune.ANDROID, tuned;
        /** When it was installed or last updated. Only filled for the list of apps to tune. */
        long installed;
        /** What Android wrote down about its use; null when nobody may know. */
        Use use;
        /** Busy in the background, though it was not opened for a week. */
        boolean unused;
        /** The app and its data in bytes. Only filled by {@link #idle}. */
        long size;
    }

    private Apps() {}

    static Keep.Facts facts(Context c) {
        Keep.Facts f = new Keep.Facts();
        PackageManager pm = c.getPackageManager();
        f.self = c.getPackageName();
        try {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)) {
                f.home.add(r.activityInfo.packageName);
            }
            InputMethodManager im = c.getSystemService(InputMethodManager.class);
            for (InputMethodInfo i : im.getEnabledInputMethodList()) f.keyboards.add(i.getPackageName());
            ComponentName now = component(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD));
            if (now != null) f.keyboards.add(now.getPackageName());
            f.access.addAll(Keep.packagesIn(Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)));
            List<ComponentName> admins = c.getSystemService(DevicePolicyManager.class).getActiveAdmins();
            if (admins != null) for (ComponentName a : admins) f.admins.add(a.getPackageName());
            for (String key : new String[] {"voice_interaction_service", "assistant"}) {
                ComponentName a = component(Settings.Secure.getString(c.getContentResolver(), key));
                if (a != null) f.assistants.add(a.getPackageName());
            }
            PackageInfo web = WebView.getCurrentWebViewPackage();
            if (web != null) f.web = web.packageName;
            WallpaperInfo paper = WallpaperManager.getInstance(c).getWallpaperInfo();
            if (paper != null) f.wallpaper = paper.getPackageName();
        } catch (RuntimeException e) {
            f.unknown = true;
        }
        return f;
    }

    private static ComponentName component(String s) {
        return s == null ? null : ComponentName.unflattenFromString(s);
    }

    /** Every app the owner can know: those they installed, and Android's own that have an icon. Sorted by name. */
    static List<App> all(Context c) {
        PackageManager pm = c.getPackageManager();
        Keep.Facts facts = facts(c);
        Set<String> icons = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            icons.add(r.activityInfo.packageName);
        }
        Set<String> vpn = services(pm, new Intent(VpnService.SERVICE_INTERFACE));
        Set<String> clocks = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(AlarmClock.ACTION_SET_ALARM), 0)) clocks.add(r.activityInfo.packageName);
        List<App> out = new ArrayList<>();
        for (ApplicationInfo i : pm.getInstalledApplications(0)) {
            boolean own = (i.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
            if (!i.enabled || !own && !icons.contains(i.packageName) || i.packageName.equals(facts.self)) continue;
            App a = app(pm, i, facts);
            a.warning = vpn.contains(a.pkg) ? WARN_VPN : clocks.contains(a.pkg) ? WARN_ALARM : NO_WARNING;
            out.add(a);
        }
        out.sort((x, y) -> {
            int n = x.label.compareToIgnoreCase(y.label);
            return n != 0 ? n : x.pkg.compareTo(y.pkg);
        });
        return out;
    }

    /** The apps the owner has ticked, in the order they are visited: the browsers first, then by name. */
    static List<App> chosen(Context c, Choice choice, Keep.Facts facts) {
        PackageManager pm = c.getPackageManager();
        List<App> out = new ArrayList<>();
        for (ApplicationInfo i : pm.getInstalledApplications(0)) {
            if (i.enabled && !i.packageName.equals(facts.self) && (choice.clears(i.packageName) || choice.sleeps(i.packageName) || choice.wipes(i.packageName))) {
                out.add(app(pm, i, facts));
            }
        }
        out.sort((x, y) -> {
            boolean a = Keep.isBrowserToClear(x.pkg), b = Keep.isBrowserToClear(y.pkg);
            return a != b ? (a ? -1 : 1) : x.label.compareToIgnoreCase(y.label);
        });
        return out;
    }

    /**
     * How the apps are used, for the hints beside them. Only looked up here; running what comes back writes it into the apps, for a list on the screen on
     * the main thread: the list must not change while it is being sorted.
     */
    static Runnable findUse(Context c, List<App> apps) {
        Map<String, Use> uses = Use.all(c);
        if (uses == null) return () -> {};
        Use[] use = new Use[apps.size()];
        boolean[] unused = new boolean[use.length];
        Map<Integer, Long> bytes = Use.unseenBytes(c);
        long now = System.currentTimeMillis();
        for (int k = 0; k < use.length; k++) {
            App a = apps.get(k);
            Use u = uses.get(a.pkg);
            if (u == null) u = new Use();
            String[] same = c.getPackageManager().getPackagesForUid(a.info.uid);
            if (same != null && same.length == 1) u.bytes = bytes.getOrDefault(a.info.uid, 0L);      // counted by user id: several apps can share one
            // The install date is another question to Android: asked only when it can change the answer.
            unused[k] = !a.stopped && a.keep == Keep.FREE && u.unused(now, 0) && u.unused(now, firstInstalled(c, a.pkg));
            use[k] = u;
        }
        return () -> {
            for (int k = 0; k < use.length; k++) {
                apps.get(k).use = use[k];
                apps.get(k).unused = unused[k];
            }
        };
    }

    /** Which apps can be tuned, and which are. Written into the apps like {@link #findUse}. */
    static Runnable findTuning(Context c, List<App> apps) {
        PackageManager pm = c.getPackageManager();
        Set<String> browsers = Tune.browsers(pm);
        int[] tune = new int[apps.size()], tuned = new int[tune.length];
        long[] installed = new long[tune.length];
        for (int k = 0; k < tune.length; k++) {
            App a = apps.get(k);
            tune[k] = Tune.reason(pm, a.info, browsers);
            tuned[k] = tune[k] == Tune.CAN ? Tune.state(a.info) : Tune.UNKNOWN;
            installed[k] = Tune.installed(c, a.pkg);
        }
        return () -> {
            for (int k = 0; k < tune.length; k++) {
                App a = apps.get(k);
                a.tune = tune[k];
                a.tuned = tuned[k];
                a.installed = installed[k];
            }
        };
    }

    private static long firstInstalled(Context c, String app) {
        try {
            return c.getPackageManager().getPackageInfo(app, 0).firstInstallTime;
        } catch (PackageManager.NameNotFoundException e) {
            return Long.MAX_VALUE;
        }
    }

    /** The ticked apps that Android is to be asked about at the end of a cleanup. */
    static List<App> toTune(Context c, Choice choice) {
        List<App> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (ApplicationInfo i : pm.getInstalledApplications(0)) if (i.enabled && choice.tunes(i.packageName)) out.add(app(pm, i, new Keep.Facts()));
        if (out.isEmpty()) return out;
        findTuning(c, out).run();
        Map<String, Use> uses = Use.all(c);
        long now = System.currentTimeMillis();
        out.removeIf(a -> {
            Use u = uses == null ? null : uses.get(a.pkg);
            return a.tune != Tune.CAN || !Tune.due(now, a.installed, u == null ? 0 : u.opened, uses != null, choice.tunedAt(a.pkg), a.tuned == Tune.TUNED);
        });
        // The ones that need it most first, in case the owner does not stay for all.
        Map<String, Long> at = new HashMap<>();
        for (App a : out) at.put(a.pkg, a.tuned == Tune.TUNED ? choice.tunedAt(a.pkg) + 1 : 0);
        out.sort(Comparator.comparing((App a) -> at.get(a.pkg)).thenComparing(a -> a.label, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    /**
     * The large apps that their owner has not opened for two months, the biggest first, ten at most: named in the report, never touched.
     *
     * @param stop asked before each app; true ends it early.
     * @return null when Android does not tell enough about the use of the apps.
     */
    static List<App> idle(Context c, BooleanSupplier stop) {
        Map<String, Use> uses = Use.all(c);
        if (uses == null || uses.isEmpty()) return null;
        Keep.Facts facts = facts(c);
        if (facts.unknown) return null;
        PackageManager pm = c.getPackageManager();
        long now = System.currentTimeMillis();
        List<App> out = new ArrayList<>();
        for (ApplicationInfo i : pm.getInstalledApplications(0)) {
            if (stop.getAsBoolean()) break;
            if ((i.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || i.packageName.equals(facts.self)) continue;
            Use u = uses.getOrDefault(i.packageName, new Use());
            if (!u.forgotten(now, 0) || !u.forgotten(now, firstInstalled(c, i.packageName))) continue;
            App a = app(pm, i, facts);
            if (a.keep != Keep.FREE || (a.size = size(c, i)) < LARGE) continue;     // its size comes last: that is the slow question
            a.use = u;
            out.add(a);
        }
        out.sort((x, y) -> Long.compare(y.size, x.size));
        return out.size() > 10 ? out.subList(0, 10) : out;
    }

    private static Set<String> services(PackageManager pm, Intent i) {
        Set<String> s = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentServices(i, 0)) s.add(r.serviceInfo.packageName);
        return s;
    }

    private static App app(PackageManager pm, ApplicationInfo i, Keep.Facts facts) {
        App a = new App();
        a.pkg = i.packageName;
        a.info = i;
        a.label = i.loadLabel(pm).toString();
        a.stopped = isStopped(i);
        a.keep = Keep.reason(i.packageName, i.uid, (i.flags & ApplicationInfo.FLAG_PERSISTENT) != 0, facts);
        return a;
    }

    private static boolean isStopped(ApplicationInfo i) {
        return (i.flags & ApplicationInfo.FLAG_STOPPED) != 0;
    }

    /** Is one of these apps there and not switched off? */
    static boolean hasOneOf(Context c, String... apps) {
        for (String app : apps) try {
            if (c.getPackageManager().getApplicationInfo(app, 0).enabled) return true;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return false;
    }

    static boolean isStopped(Context c, String pkg) {
        try {
            return isStopped(c.getPackageManager().getApplicationInfo(pkg, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------- sizes

    /** May this app ask how big other apps' caches are ("Usage access")? */
    static boolean canMeasure(Context c) {
        AppOpsManager ops = c.getSystemService(AppOpsManager.class);
        int mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        if (mode == AppOpsManager.MODE_DEFAULT) {
            return c.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED;
        }
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    /** What "Clear cache" would free here, or {@link #UNKNOWN}: Android's count without what the last clearing could not take. */
    static long toClear(Context c, Choice choice, ApplicationInfo i) {
        long now = cache(c, i);
        return now == UNKNOWN ? now : toClear(choice, i.packageName, now);
    }

    /** The same for a cache that has just been measured. */
    static long toClear(Choice choice, String app, long now) {
        long noted = choice.rest(app), rest = rest(now, noted);
        if (rest != noted) choice.setRest(app, rest);       // forgotten for good: the next files in there are new ones
        return now - rest;
    }

    /** What the last clearing could not take. Less than that there now means that it has gone meanwhile, and all of it can be cleared. */
    static long rest(long now, long noted) {
        return now < noted ? 0 : noted;
    }

    /** The app's cache in bytes as Android counts it, or {@link #UNKNOWN}. */
    static long cache(Context c, ApplicationInfo i) {
        StorageStats s = stats(c, i);
        return s == null ? UNKNOWN : s.getCacheBytes();
    }

    /** The app and its data in bytes, or {@link #UNKNOWN}. Android counts the cache as a part of the data. */
    private static long size(Context c, ApplicationInfo i) {
        StorageStats s = stats(c, i);
        return s == null ? UNKNOWN : s.getAppBytes() + s.getDataBytes();
    }

    private static StorageStats stats(Context c, ApplicationInfo i) {
        try {
            return c.getSystemService(StorageStatsManager.class).queryStatsForPackage(i.storageUuid, i.packageName, Process.myUserHandle());
        } catch (Exception e) {     // not allowed, or the app has gone this moment
            return null;
        }
    }
}

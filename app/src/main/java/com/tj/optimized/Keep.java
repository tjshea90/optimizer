package com.tj.optimized;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Which apps are never put to sleep, and why. A force stop of one of these would take something away from the tablet that the owner
 * did not ask for: the keyboard, the home screen, an accessibility service (Android switches it off for good), a part of Android.
 * Asked when the list is shown and again right before the press, because a keyboard or a service can be switched on in between.
 */
final class Keep {
    static final int FREE = 0, SELF = 1, HOME = 2, KEYBOARD = 3, ACCESS = 4, ADMIN = 5, WEB = 6, SYSTEM = 7, WALLPAPER = 8, ASSISTANT = 9;

    /** The tablet's facts of this moment. Filled by {@link Apps#facts}. */
    static final class Facts {
        String self = "";
        /** Android would not answer one of the questions: then nothing is put to sleep. */
        boolean unknown;
        final Set<String> home = new HashSet<>(), keyboards = new HashSet<>(), access = new HashSet<>(), admins = new HashSet<>(), assistants = new HashSet<>();
        String web = "";
        /** The app that draws a live wallpaper; a force stop takes the wallpaper away for good. */
        String wallpaper = "";
    }

    /** The home screens of this tablet, protected even while another one is the default. */
    private static final Set<String> HOMES = new HashSet<>(Arrays.asList("com.tj.launcher", "com.android.launcher3"));
    /** Parts of Android that can have an icon or be asked about by name. */
    private static final Set<String> PARTS = new HashSet<>(Arrays.asList("android", "com.android.systemui", "com.android.settings", "com.android.phone",
            "com.android.server.telecom", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
            "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.webview", "com.google.android.webview",
            "com.android.shell", "com.android.bluetooth", "com.android.nfc", "com.android.networkstack", "com.android.captiveportallogin",
            "com.android.vpndialogs", "com.android.keychain", "com.android.certinstaller", "com.android.externalstorage", "com.android.mtp",
            "com.google.android.gms", "com.google.android.gsf"));

    private Keep() {}

    /** @param uid the app's user id; below 10000 it runs as Android itself. */
    static int reason(String app, int uid, boolean persistent, Facts f) {
        if (app.equals(f.self)) return SELF;
        if (PARTS.contains(app)) return SYSTEM;
        if (f.home.contains(app) || HOMES.contains(app)) return HOME;
        if (f.keyboards.contains(app)) return KEYBOARD;
        if (f.access.contains(app)) return ACCESS;
        if (f.admins.contains(app)) return ADMIN;
        if (app.equals(f.web)) return WEB;
        if (app.equals(f.wallpaper)) return WALLPAPER;
        if (f.assistants.contains(app)) return ASSISTANT;        // a force stop takes the choice of assistant away
        if (persistent || uid < 10_000 || app.startsWith("com.android.providers.")) return SYSTEM;
        return FREE;
    }

    /** Is this one of the browsers the button always clears, unless the owner unticks it? */
    static boolean isBrowserToClear(String app) {
        return app.equals("app.kestrel.browser") || app.startsWith("app.kestrel.browser.")
                || app.equals("com.brave.browser") || app.startsWith("com.brave.browser_");
    }

    static final String[] BRAVE = {"com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly"},
            KESTREL = {"app.kestrel.browser", "app.kestrel.browser.gecko"};

    /** The browsers whose history can be erased, by their exact names: nothing is ever pressed in an app that is only called alike. */
    static boolean isBrave(String app) {
        return Arrays.asList(BRAVE).contains(app);
    }

    static boolean isKestrel(String app) {
        return Arrays.asList(KESTREL).contains(app);
    }

    /** Apps for files and films: they keep pictures and names of files that are long gone in their cache, and nothing else of worth. */
    private static final Set<String> FILE_APPS = new HashSet<>(Arrays.asList("com.google.android.apps.nbu.files", "com.alphainventor.filemanager",
            "org.videolan.vlc", "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro"));

    /** Does the button clear this app's cache unless the owner unticks it? For every other app it is the other way round. */
    static boolean isClearedFromStart(String app) {
        return isBrowserToClear(app) || FILE_APPS.contains(app);
    }

    /** The packages named in Android's list of accessibility services ("a.b/a.b.C:d.e/.F"). */
    static Set<String> packagesIn(String list) {
        Set<String> out = new HashSet<>();
        if (list == null) return out;
        for (String one : list.split(":")) {
            int slash = one.indexOf('/');
            if (slash > 0) out.add(one.substring(0, slash));
        }
        return out;
    }

    /** Does the list name this service, in its long or its short spelling? */
    static boolean names(String list, String pkg, String cls) {
        if (list == null) return false;
        String shortCls = cls.startsWith(pkg + ".") ? cls.substring(pkg.length()) : cls;
        for (String one : list.split(":")) if (one.equals(pkg + "/" + cls) || one.equals(pkg + "/" + shortCls)) return true;
        return false;
    }
}

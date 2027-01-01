package com.tj.optimized;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** What the owner has chosen, and the last result. Kept in one small file. */
final class Choice {
    private static final String CACHE = "cache", CACHE_NOT = "cache_not", SLEEP = "sleep", INSTALLERS = "installers", TUNE = "tune", TUNED_AT = "tuned ", OURS = "ours ";
    private static final String LAST_AT = "last_at", LAST_BYTES = "last_bytes", LAST_EXACT = "last_exact", REPORT = "report", BORROWED = "borrowed", REST = "rest ";
    private static final String WIPE_BRAVE = "wipe_brave", WIPE_KESTREL = "wipe_kestrel", WIPED_USE = "wiped_use ";

    /** Held while the last result is written, or looked at to change it. Every Choice shares the one file. */
    private static final Object LAST = new Object();

    private final SharedPreferences prefs;

    Choice(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("choice", Context.MODE_PRIVATE);
    }

    private Set<String> set(String key) {
        return new HashSet<>(prefs.getStringSet(key, Collections.emptySet()));
    }

    /** Asked for every app and every line that is drawn, so nothing is copied. */
    private boolean has(String key, String app) {
        return prefs.getStringSet(key, Collections.emptySet()).contains(app);
    }

    /** Kestrel, Brave and the known file and video apps are cleared from the start; every other app only after the owner has ticked it. */
    boolean clears(String app) {
        return Keep.isClearedFromStart(app) ? !has(CACHE_NOT, app) : has(CACHE, app);
    }

    void setClears(String app, boolean on) {
        boolean start = Keep.isClearedFromStart(app);
        String key = start ? CACHE_NOT : CACHE;
        Set<String> s = set(key);
        if (on != start) s.add(app);
        else s.remove(app);
        prefs.edit().putStringSet(key, s).apply();
    }

    boolean sleeps(String app) {
        return has(SLEEP, app);
    }

    void setSleeps(String app, boolean on) {
        Set<String> s = set(SLEEP);
        if (on) s.add(app);
        else s.remove(app);
        prefs.edit().putStringSet(SLEEP, s).apply();
    }

    /**
     * What Android still counted as this app's cache right after it was cleared. Brave, for one, moves tens of megabytes from its cache
     * folder to its own files; they stay on Android's count and no "Clear cache" takes them. They are not promised to the owner again.
     */
    long rest(String app) {
        return prefs.getLong(REST + app, 0);
    }

    void setRest(String app, long bytes) {
        prefs.edit().putLong(REST + app, bytes).apply();
    }

    /** Only what the owner has ticked is ever tuned. */
    boolean tunes(String app) {
        return has(TUNE, app);
    }

    Set<String> allTunes() {
        return set(TUNE);
    }

    void setTunes(String app, boolean on) {
        Set<String> s = set(TUNE);
        if (on) s.add(app);
        else s.remove(app);
        prefs.edit().putStringSet(TUNE, s).apply();
    }

    /** Ticks or unticks all of these apps at once in one of the lists of {@link AppsActivity}. */
    void setAll(int list, List<String> apps, boolean on) {
        SharedPreferences.Editor e = prefs.edit();
        if (list == AppsActivity.CACHE) {
            Set<String> yes = set(CACHE), not = set(CACHE_NOT);
            for (String app : apps) {
                if (Keep.isClearedFromStart(app)) put(not, app, !on);
                else put(yes, app, on);
            }
            e.putStringSet(CACHE, yes).putStringSet(CACHE_NOT, not);
        } else {
            String key = list == AppsActivity.SLEEP ? SLEEP : TUNE;
            Set<String> s = set(key);
            for (String app : apps) put(s, app, on);
            e.putStringSet(key, s);
        }
        e.apply();
    }

    private static void put(Set<String> s, String app, boolean in) {
        if (in) s.add(app);
        else s.remove(app);
    }

    /** When this app was tuned last, 0 when never. */
    long tunedAt(String app) {
        return prefs.getLong(TUNED_AT + app, 0);
    }

    void setTunedAt(String app, long at) {
        prefs.edit().putLong(TUNED_AT + app, at).apply();
    }

    /** Since when the app's machine code is this app's doing, 0 when it is not. Only that is ever undone. */
    long ours(String app) {
        return prefs.getLong(OURS + app, 0);
    }

    void setOurs(String app, long at) {
        if (at == 0) prefs.edit().remove(OURS + app).apply();
        else prefs.edit().putLong(OURS + app, at).apply();
    }

    boolean installers() {
        return prefs.getBoolean(INSTALLERS, false);
    }

    void setInstallers(boolean on) {
        prefs.edit().putBoolean(INSTALLERS, on).apply();
    }

    /** Is the history of this browser erased in every cleanup? Off until the owner switches it on. By its exact name: other apps never. */
    boolean wipes(String app) {
        String key = Keep.isBrave(app) ? WIPE_BRAVE : Keep.isKestrel(app) ? WIPE_KESTREL : null;
        return key != null && prefs.getBoolean(key, false);
    }

    boolean wipes(boolean brave) {
        return prefs.getBoolean(brave ? WIPE_BRAVE : WIPE_KESTREL, false);
    }

    /** "History and cache" is one wish: switched on, the browser is ticked for its cache too. There it can be unticked again. */
    void setWipes(boolean brave, boolean on) {
        SharedPreferences.Editor e = prefs.edit().putBoolean(brave ? WIPE_BRAVE : WIPE_KESTREL, on);
        if (on) {
            Set<String> not = set(CACHE_NOT);
            not.removeIf(app -> brave ? Keep.isBrave(app) : Keep.isKestrel(app));
            e.putStringSet(CACHE_NOT, not);
        }
        e.apply();
    }

    /** When this browser had been used last, in Android's words, as its history was erased; 0 when that is not known. */
    long wipedUse(String app) {
        return prefs.getLong(WIPED_USE + app, 0);
    }

    void setWipedUse(String app, long opened) {
        prefs.edit().putLong(WIPED_USE + app, opened).apply();
    }

    void setLast(long at, long bytes, boolean exact, String report) {
        synchronized (LAST) {
            prefs.edit().putLong(LAST_AT, at).putLong(LAST_BYTES, bytes).putBoolean(LAST_EXACT, exact).putString(REPORT, report).apply();
        }
    }

    /** More of the report of the cleanup that was over at this time. Nothing happens when a later one has its own by now. */
    void setReportIf(long at, String report) {
        synchronized (LAST) {
            if (lastAt() == at) prefs.edit().putString(REPORT, report).apply();
        }
    }

    /** This app has switched its own service on and has to switch it off again, also if it was ended in between. Written at once. */
    void setBorrowed(boolean on) {
        prefs.edit().putBoolean(BORROWED, on).commit();
    }

    boolean borrowed() {
        return prefs.getBoolean(BORROWED, false);
    }

    long lastAt() {
        return prefs.getLong(LAST_AT, 0);
    }

    long lastBytes() {
        return prefs.getLong(LAST_BYTES, 0);
    }

    /** False when some caches could only be cleared, not measured (no Usage access). */
    boolean lastExact() {
        return prefs.getBoolean(LAST_EXACT, true);
    }

    String report() {
        return prefs.getString(REPORT, "");
    }
}

package com.tj.optimized;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

/** What the owner has chosen, and the last result. Kept in one small file. */
final class Choice {
    private static final String CACHE = "cache", CACHE_NOT = "cache_not", SLEEP = "sleep", INSTALLERS = "installers", TUNE = "tune", TUNED_AT = "tuned ", OURS = "ours ";
    private static final String LAST_AT = "last_at", LAST_BYTES = "last_bytes", LAST_EXACT = "last_exact", REPORT = "report", BORROWED = "borrowed", REST = "rest ";

    private final SharedPreferences prefs;

    Choice(Context c) {
        prefs = c.getApplicationContext().getSharedPreferences("choice", Context.MODE_PRIVATE);
    }

    private Set<String> set(String key) {
        return new HashSet<>(prefs.getStringSet(key, new HashSet<>()));
    }

    /** Kestrel and Brave are cleared from the start; every other app only after the owner has ticked it. */
    boolean clears(String app) {
        return Keep.isBrowserToClear(app) ? !set(CACHE_NOT).contains(app) : set(CACHE).contains(app);
    }

    void setClears(String app, boolean on) {
        boolean browser = Keep.isBrowserToClear(app);
        String key = browser ? CACHE_NOT : CACHE;
        Set<String> s = set(key);
        if (on != browser) s.add(app);
        else s.remove(app);
        prefs.edit().putStringSet(key, s).apply();
    }

    boolean sleeps(String app) {
        return set(SLEEP).contains(app);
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
        return set(TUNE).contains(app);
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

    void setLast(long at, long bytes, boolean exact, String report) {
        prefs.edit().putLong(LAST_AT, at).putLong(LAST_BYTES, bytes).putBoolean(LAST_EXACT, exact).putString(REPORT, report).apply();
    }

    void setReport(String report) {
        prefs.edit().putString(REPORT, report).apply();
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

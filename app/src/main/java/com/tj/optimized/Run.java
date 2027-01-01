package com.tj.optimized;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * One cleanup, from the press of the button to its result. It lives on the main thread; the searching, measuring and deleting happen on
 * threads of its own that end with it, and the pages in Settings are worked by {@link Presser}. When it is over nothing is left running.
 */
final class Run {
    static final int WORKING = 1, OVER = 2;

    interface Listener {
        void onRun(Run r);
    }

    /** The screen that started it: the pages of Settings open on top of it, and close onto it. */
    interface Host {
        /** Opens a page of Settings on top of this screen. False when the screen is no longer there. */
        boolean open(Intent page);

        /** Opens a browser, in a task of its own. False when this screen is no longer there. */
        boolean browse(Intent launch);

        /** The browser is done with: pages of Settings open on top of this screen again. */
        void browsed();

        /** Closes whatever is on top of this screen. */
        void comeBack();

        /** Closes this screen and whatever is on top of it, because the owner has gone elsewhere. */
        void leave();

        /**
         * True when the owner went Home, or another app came up, like an alarm or a call. Android notes that at once, long before that screen has
         * drawn itself and can be seen as the window in front. Any thread.
         */
        boolean away();

        /** Where this screen sits on the display, so that the cover lies exactly over it. */
        Rect place();
    }

    /** One app and what is to be done with it. */
    static final class Job {
        Apps.App app;
        boolean sleep, cache;
        /** Its history is to be erased: a browser, and the owner has switched that on. */
        boolean wipe;
        /** The results, in {@link Visit}'s words. */
        int slept, cleared, wiped;
        long before = Apps.UNKNOWN, after = Apps.UNKNOWN;
        String why = "";

        long freed() {
            return before == Apps.UNKNOWN || after == Apps.UNKNOWN ? 0 : Math.max(0, before - after);
        }

        boolean failed() {
            return slept == Visit.FAILED || cleared == Visit.FAILED || wiped == Visit.FAILED;
        }
    }

    /** Why the apps were not visited, or not all of them. */
    static final int ALL = 0, NO_SERVICE = 1, STOPPED = 2, LEFT = 3, SCREEN_OFF = 4, SETTINGS_DIFFERENT = 5, NOT_ASKED = 6;

    /** The run that goes on, or the last one of this process. Main thread only. */
    static volatile Run current;

    static final Handler MAIN = new Handler(Looper.getMainLooper());

    final Context c;
    /** Null once the run is over, so that a closed screen can go. */
    Host host;
    final long started = System.currentTimeMillis();
    private final long startedUp = SystemClock.elapsedRealtime();
    private long endedUp;
    volatile int state = WORKING;

    List<Job> jobs;                 // null until they are known
    int at = -1;                    // the job being worked on
    boolean onCache;                // it is at its cache, not its sleep
    boolean onWipe;                 // it is at its history, before both
    private float part;             // how far that job is
    int ended = ALL;
    /** Ticked apps that needed nothing: asleep already, or an empty cache. */
    int alreadyAsleep, alreadyEmpty;
    /** Ticked for sleep, but the tablet needs them awake at this moment. */
    int keptAwake;

    /** What can still be pasted, in {@link Clip}'s words; and whether nothing could be, once: what is there after that is new. */
    int clip = Clip.ASKING;
    boolean clipWasGone;
    private int swoop = Clip.ASKING, asked;
    /** The clipboard was emptied for the second time, at the end. */
    private boolean emptiedLast;
    boolean canSeeFiles;
    Leftovers.Sum files;            // null while it searches
    private volatile Leftovers search;
    private boolean appsDone;
    private volatile boolean stopAsked, left;

    /** After the result: the app that Android is preparing now, or null; how many there are, and how many are through. */
    String tuning;
    int tuneAll, tuneAt, tuned;
    /** Nothing was tuned, because too little storage is free. */
    boolean noRoom;
    private volatile boolean tuneStopped;
    private final List<Listener> listeners = new ArrayList<>();
    private final StringBuilder log = new StringBuilder();

    private Run(Context c, Host host) {
        this.c = c.getApplicationContext();
        this.host = host;
    }

    static boolean isWorking() {
        Run r = current;
        return r != null && r.state == WORKING;
    }

    /** @param withApps false when the owner chose to go on without the accessibility service. */
    static Run start(Context c, Host host, boolean withApps) {
        if (isWorking()) return current;
        if (current != null) current.stopTuning();
        Run r = current = new Run(c, host);
        r.begin(withApps);
        return r;
    }

    void add(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    void remove(Listener l) {
        listeners.remove(l);
    }

    private void tell() {
        for (Listener l : new ArrayList<>(listeners)) l.onRun(this);
    }

    // ---------------------------------------------------------------------------------------------- the steps

    private void begin(boolean withApps) {
        note("Optimized " + version() + ", " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(started)));
        emptyClipboard();
        canSeeFiles = Tablet.canSeeFiles(c);
        Choice choice = new Choice(c);
        if (canSeeFiles) thread("leftovers", () -> clearFiles(choice.installers()));
        else {
            files = new Leftovers.Sum();
            note("leftovers: no permission to see files");
        }
        if (withApps) thread("apps", () -> {
            try {
                List<Job> found = findJobs(choice);
                MAIN.post(() -> jobsFound(found));
            } catch (RuntimeException e) {      // Android did not answer: the files are still cleaned, and the result says that it is not whole
                note("apps: " + e);
                MAIN.post(() -> {
                    jobs = new ArrayList<>();
                    appsOver(STOPPED);
                });
            }
        });
        else {
            jobs = new ArrayList<>();
            appsOver(NOT_ASKED);
        }
        tell();
    }

    /** Android's clipboard, and what the Swoop keyboard keeps. The end of the cleanup waits for Swoop's answer. */
    private void emptyClipboard() {
        Clip.clear(c);
        int mine = ++asked;
        clip = Clip.ASKING;
        Clip.Told told = left -> {
            if (mine != asked) return;
            boolean android = Clip.holds(c);
            swoop = left;
            clip = Clip.left(android, left);
            clipWasGone |= clip == Clip.GONE && MainActivity.canRead();      // without the focus Android's clipboard only looks empty
            note("clipboard: Android " + Clip.WORD[android ? Clip.HERE : Clip.GONE] + ", Swoop " + Clip.WORD[left]);
            tell();
            finishIfDone();
        };
        // Emptied at the start and put to sleep since: it can't have taken a new copy, and is left asleep.
        if (swoop == Clip.GONE && Clip.asleep(c)) told.swoop(Clip.GONE);
        else Clip.swoop(c, true, told);
    }

    /** With the result on the screen: has a copy come in, or was there no telling before? */
    void lookAtClipboard() {
        if (state != OVER) return;
        int mine = ++asked;
        Clip.swoop(c, false, left -> {
            int was = clip;
            if (mine != asked) return;
            if (left != Clip.ASLEEP) swoop = left;      // asleep, it holds what it held
            clip = Clip.left(Clip.holds(c), swoop);
            clipWasGone |= clip == Clip.GONE && MainActivity.canRead();
            if (clip != was && this == current) tell();
        });
    }

    private void clearFiles(boolean installers) {
        Leftovers.Sum gone = null;
        try {
            // Names first: the preview of a picture goes only when the picture is off Android's list.
            note(Tablet.forget(c, () -> stopAsked));
            Leftovers l = Tablet.finder(c);
            search = l;
            if (stopAsked) l.stop = true;
            long from = SystemClock.elapsedRealtime();
            l.search(installers);
            note("leftovers: looked at " + l.looked + " entries in " + (SystemClock.elapsedRealtime() - from) + " ms"
                    + (l.unseen > 0 ? ", " + l.unseen + " could not be looked at" : "")
                    + (l.tooMany ? ", more than " + Leftovers.MAX_ENTRIES + " in all or " + Leftovers.MAX_ITEMS + " to delete, the rest was not looked at" : ""));
            gone = Tablet.delete(c, l, () -> note(Tablet.forget(c, () -> stopAsked)));
            note("leftovers: found " + l.found.files() + " files, " + l.found.bytes() + " B; deleted " + gone.files() + ", " + gone.bytes() + " B; by kind "
                    + java.util.Arrays.toString(gone.files) + (gone.kept.isEmpty() ? "" : "; left alone, own files inside: " + gone.kept));
            nameBigFiles(l);
        } catch (RuntimeException e) {          // the result has to come all the same, and says that it is not whole
            note("leftovers: " + e);
            if (gone == null) gone = new Leftovers.Sum();
            gone.cut = true;
        } finally {
            search = null;      // what was found can be many thousand files: not kept behind the result
        }
        Leftovers.Sum sum = gone;
        MAIN.post(() -> {
            files = sum;
            tell();
            finishIfDone();
        });
    }

    /** The search came by them anyway. Only the owner can decide about them. */
    private void nameBigFiles(Leftovers l) {
        List<Leftovers.Item> there = new ArrayList<>();
        for (Leftovers.Item i : l.big) if (i.file.exists()) there.add(i);       // a used installer has just gone
        note(there.isEmpty() ? "big files: none found" : "big files, nothing was done to them, only you can decide:");
        int root = android.os.Environment.getExternalStorageDirectory().getPath().length() + 1;
        for (Leftovers.Item i : there) {
            note("  " + (Leftovers.isPart(i.file) ? "unfinished download: " : "") + i.file.getPath().substring(root) + ", " + Look.size(c, i.bytes) + ", from " + day(i.changed));
        }
    }

    private static String day(long at) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(at));
    }

    /**
     * After the result, beside the tuning so that neither waits for the other: large apps nobody opens are named in the report, nothing more. It ends
     * early like the tuning, when the owner presses Stop, starts another cleanup or leaves.
     */
    private void nameIdleApps(long mine) {
        try {
            List<Apps.App> idle = Apps.idle(c, () -> tuneStopped);
            String cut = tuneStopped ? " (not all were looked at)" : "";
            if (idle == null) note("big apps you do not open: not known, " + (Apps.canMeasure(c) ? "Android did not answer" : "no Usage access"));
            else note(idle.isEmpty() ? "big apps you do not open: none found" + cut : "big apps not opened for 60 days or more, nothing was done to them, only you can decide:" + cut);
            if (idle != null) for (Apps.App a : idle) {
                note("  " + a.label + ", " + Look.size(c, a.size) + ", " + (a.use.opened > 0 ? "last opened " + day(a.use.opened) : "never opened as far as Android remembers")
                        + (a.use.background >= Use.SOME_MS ? ", but busy in the background this week" : ""));
            }
        } catch (RuntimeException e) {      // only a hint: never worth a crash
            note("big apps you do not open: " + e);
        }
        saveReport(new Choice(c), mine);
    }

    /** What was noted after the result goes into the saved report too, unless a later cleanup has its own by now. */
    private void saveReport(Choice choice, long mine) {
        synchronized (log) {        // two threads save: the later one must have the longer text
            choice.setReportIf(mine, log.toString());
        }
    }

    /** What there is to do in Settings. An app that is asleep already, or whose cache is empty, is not visited at all. */
    private List<Job> findJobs(Choice choice) {
        List<Job> out = new ArrayList<>();
        Keep.Facts facts = Apps.facts(c);
        boolean measure = Apps.canMeasure(c);
        java.util.Map<String, Use> uses = null;
        for (Apps.App a : Apps.chosen(c, choice, facts)) {
            Job j = new Job();
            j.app = a;
            // Opening a browser wakes it and fills its cache: both come after that, whatever they are now.
            if (j.wipe = choice.wipes(a.pkg)) {
                if (uses == null) uses = uses();
                Use u = uses.get(a.pkg);
                if (u != null && u.opened != 0 && u.opened == choice.wipedUse(a.pkg)) {
                    j.wipe = false;
                    note("apps: " + a.pkg + " was not used since its history was erased");
                }
            }
            if (choice.sleeps(a.pkg)) {
                if (a.keep != Keep.FREE || facts.unknown) keptAwake++;
                else if (a.stopped && !j.wipe) alreadyAsleep++;
                else j.sleep = true;
            }
            if (choice.clears(a.pkg)) {
                if (measure) j.before = Apps.cache(c, a.info);
                if (!j.wipe && j.before != Apps.UNKNOWN && Apps.toClear(choice, a.pkg, j.before) < Apps.EMPTY) alreadyEmpty++;
                else j.cache = true;
            }
            if (j.sleep || j.cache || j.wipe) out.add(j);
        }
        note("apps: " + out.size() + " to visit, " + alreadyAsleep + " asleep already, " + alreadyEmpty + " caches empty already, " + keptAwake + " kept awake"
                + (measure ? "" : "; sizes not known, no Usage access"));
        return out;
    }

    private java.util.Map<String, Use> uses() {
        java.util.Map<String, Use> u = Use.all(c);
        return u == null ? java.util.Collections.emptyMap() : u;
    }

    /** After the last page: when was each of the browsers whose history has gone last used? As long as that stays the same there is no new one. */
    void noteWiped() {
        boolean any = false;
        for (Job j : jobs) any |= j.wipe;
        if (!any) return;
        java.util.Map<String, Use> uses = uses();
        Choice choice = new Choice(c);
        for (Job j : jobs) if (j.wipe) {
            Use u = uses.get(j.app.pkg);
            choice.setWipedUse(j.app.pkg, u == null || j.wiped != Visit.DONE ? 0 : u.opened);
        }
    }

    private void jobsFound(List<Job> found) {
        jobs = found;
        if (jobs.isEmpty()) appsOver(ALL);
        else if (left || !MainActivity.isFront()) appsOver(LEFT);
        else if (stopAsked) appsOver(STOPPED);
        else {
            if (!Access.isOn(c) && !Access.switchOn(c)) appsOver(NO_SERVICE);
            else PressService.whenReady(4_000, s -> {
                if (s == null) appsOver(NO_SERVICE);
                else if (stopAsked) appsOver(STOPPED);
                else if (left || !MainActivity.isFront()) appsOver(LEFT);
                else s.begin(this);
            });
        }
        tell();
    }

    /** The presser is at this job now. */
    void working(int job, boolean wipe, boolean cache, float part) {
        if (state != WORKING || job == at && wipe == onWipe && cache == onCache && part <= this.part) return;
        at = job;
        onWipe = wipe;
        onCache = cache;
        this.part = part;
        tell();
    }

    /** Every page is closed again (or there was none to open). */
    void appsOver(int how) {
        if (appsDone) return;
        appsDone = true;
        ended = how;
        at = jobs.size();
        note("apps: over, " + new String[] {"all visited", "the accessibility service is not running", "stopped by hand", "the owner went somewhere else",
                "the screen went off", "Settings looks different here", "not asked for"}[how]);
        PressService s = PressService.self;
        if (s != null) s.goIfBorrowed();
        tell();
        finishIfDone();
    }

    private void finishIfDone() {
        if (!appsDone || files == null || state == OVER) return;
        if (!emptiedLast) {
            emptiedLast = true;
            if (MainActivity.isFront() && !left && ended != LEFT) {       // once the owner has been elsewhere, a new copy is theirs, even when they are back
                emptyClipboard();               // and its answer leads back here
                return;
            }
        }
        if (clip == Clip.ASKING) return;
        for (Job j : jobs) note(j.app.pkg + ": " + (j.wipe ? "history " + WORD[j.wiped] + ", " : "") + (j.sleep ? "sleep " + WORD[j.slept] + ", " : "") + (j.cache ? "cache " + WORD[j.cleared] + " "
                    + j.before + " -> " + j.after + " B" : "") + (j.why.isEmpty() ? "" : " (" + j.why + ")"));
        over();
        if (MainActivity.canRead()) lookAtClipboard();      // the focus can have come while the answer was still out
    }

    private static final String[] WORD = {"not tried", "done", "nothing to do", "FAILED"};

    private void over() {
        endedUp = SystemClock.elapsedRealtime();
        state = OVER;
        host = null;
        PressService s = PressService.self;
        if (s != null) s.goIfBorrowed();        // it can have come too late to be of use
        note("over after " + (endedUp - startedUp) + " ms, freed " + freed() + " B");
        String report;
        synchronized (log) {
            report = log.toString();
        }
        long now = System.currentTimeMillis();
        new Choice(c).setLast(now, freed(), exact(), report);
        tell();
        if (ended == ALL && !stopAsked && MainActivity.isFront()) {
            thread("tune", () -> {
                try {
                    tune(now);
                } catch (RuntimeException e) {
                    note("tune: " + e);
                    saveReport(new Choice(c), now);
                    MAIN.post(() -> tuning(null, 0, 0, 0));
                }
            });
            thread("idle", () -> nameIdleApps(now));
        }
    }

    /**
     * The cleanup is over and its result is on the screen. Now Android is asked, one app after the other, to prepare the apps that are ticked for
     * it. That ends with the app in hand when the owner presses Stop, starts another cleanup or leaves.
     *
     * @param mine when this cleanup was over; a later one has its own report.
     */
    private void tune(long mine) {
        Choice choice = new Choice(c);
        List<Apps.App> apps = Apps.toTune(c, choice);
        if (apps.isEmpty()) return;
        boolean roomy = true;
        int done = 0;
        for (int i = 0; i < apps.size() && !tuneStopped; i++) {
            Apps.App a = apps.get(i);
            if (!(roomy = Tune.roomy())) break;
            int n = i, before = done;
            MAIN.post(() -> tuning(a.label, n, apps.size(), before));
            long from = SystemClock.elapsedRealtime();
            boolean ok = Tune.tune(choice, a);
            note("tune " + a.pkg + ": " + (ok ? "" : "FAILED or nothing to go by yet, ") + (SystemClock.elapsedRealtime() - from) + " ms");
            if (ok && choice.tunes(a.pkg)) done++;
            else if (ok) Tune.undo(c, a.pkg);       // unticked meanwhile
        }
        if (!roomy) note("tune: less than 1 GB is free");
        int all = done;
        boolean room = roomy;
        saveReport(choice, mine);
        MAIN.post(() -> {
            noRoom = !room;
            tuning(null, apps.size(), apps.size(), all);
        });
    }

    private void tuning(String app, int at, int all, int done) {
        tuning = tuneStopped ? null : app;
        tuneAt = at;
        tuneAll = all;
        tuned = done;
        if (this == current) tell();
    }

    /** No app after the one in hand. That one Android finishes by itself, in the background. */
    void stopTuning() {
        if (tuneStopped) return;
        tuneStopped = true;
        tuning = null;
        if (this == current) tell();
    }

    void stop() {
        if (state == OVER) stopTuning();
        if (stopAsked || state == OVER) return;
        stopAsked = true;
        Leftovers l = search;
        if (l != null) l.stop = true;
        tell();
    }

    boolean stopAsked() {
        return stopAsked;
    }

    /** The owner went Home: no more pages are opened. */
    void ownerLeft() {
        if (left || state == OVER) return;
        left = true;
        tell();
    }

    /** A page of Settings is gone, and not because this app closed it: that was Back, even if the page had not been seen yet. */
    void pageClosed() {
        if (jobs == null || at < 0 || at >= jobs.size()) return;
        try {
            c.getPackageManager().getApplicationInfo(jobs.get(at).app.pkg, 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return;         // the page of an app that has just been removed closes by itself
        }
        note("the page of " + jobs.get(at).app.pkg + " was closed");
        stop();
    }

    boolean hasLeft() {
        return left;
    }

    // ---------------------------------------------------------------------------------------------- the figures

    /** 0 to 1. The pages in Settings are nearly all of it; the files count for a tenth. */
    float progress() {
        if (state == OVER) return 1;
        float f = files != null ? 1 : .3f, a = 0;
        if (appsDone) a = 1;
        else if (jobs != null && !jobs.isEmpty()) a = (Math.max(0, at) + part) / jobs.size();
        return Math.min(.99f, .03f + .10f * f + .87f * a);
    }

    int count(boolean sleep, int result) {
        int n = 0;
        if (jobs != null) for (Job j : jobs) if ((sleep ? j.slept : j.cleared) == result) n++;
        return n;
    }

    /** Apps where something did not work. */
    int failures() {
        int n = 0;
        if (jobs != null) for (Job j : jobs) if (j.failed()) n++;
        return n;
    }

    long cacheFreed() {
        long n = 0;
        if (jobs != null) for (Job j : jobs) n += j.freed();
        return n;
    }

    long freed() {
        return cacheFreed() + (files == null ? 0 : files.bytes());
    }

    /** False when a cache was cleared whose size nobody could tell. */
    boolean exact() {
        if (jobs != null) for (Job j : jobs) if (j.cleared == Visit.DONE && (j.before == Apps.UNKNOWN || j.after == Apps.UNKNOWN)) return false;
        return true;
    }

    long took() {
        return (state == OVER ? endedUp : SystemClock.elapsedRealtime()) - startedUp;
    }

    // ---------------------------------------------------------------------------------------------- the report

    /** A line for the report under Settings > Last cleanup. Any thread. */
    void note(String line) {
        synchronized (log) {
            if (log.length() < 24_000) log.append(String.format(Locale.US, "%7.2f  ", (SystemClock.elapsedRealtime() - startedUp) / 1000f)).append(line).append('\n');
        }
    }

    private String version() {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private static void thread(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }
}

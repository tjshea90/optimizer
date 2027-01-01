package com.tj.optimized;

import android.content.Context;

/** What there is to clean at this moment, for the screen before the button is pressed. Looked up on a thread that ends when it knows. */
final class Now {
    boolean canPress, canMeasure, canSee;
    /** False until the apps have been looked at. */
    boolean known;
    /** The history of an installed browser is to be erased. */
    boolean wipes;
    int cacheApps, sleepApps, awake, tuneApps;
    /** What the ticked apps' caches add up to, or {@link Apps#UNKNOWN}. */
    long cacheBytes = Apps.UNKNOWN;
    /** What can be pasted, in {@link Clip}'s words. */
    int clip = Clip.ASKING;
    private int asked;
    /** The leftover files; null until the search is over. */
    Leftovers.Sum files;
    long lastAt;

    private volatile Leftovers finder;
    private volatile boolean stop;

    interface Told {
        void now(Now n);
    }

    /** The quick answers at once, the slow ones through {@code told}, on the main thread. */
    static Now look(Context context, Told told) {
        Context c = context.getApplicationContext();
        Now n = new Now();
        n.canPress = Access.canPress(c);
        n.canMeasure = Apps.canMeasure(c);
        n.canSee = Tablet.canSeeFiles(c);
        n.readClip(c, told);
        Choice choice = new Choice(c);
        n.lastAt = choice.lastAt();
        if (!n.canSee) n.files = new Leftovers.Sum();
        Thread t = new Thread(() -> n.run(c, choice, told), "now");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
        return n;
    }

    /** Asked again when the screen has the focus: before that, Android's clipboard looks empty to it. */
    void readClip(Context c, Told told) {
        int mine = ++asked;
        Clip.swoop(c, false, left -> {
            if (stop || mine != asked) return;
            clip = Clip.left(Clip.holds(c), left);
            told.now(this);
        });
    }

    private void run(Context c, Choice choice, Told told) {
        int cacheApps = 0, sleepApps = 0, awake = 0;
        long bytes = 0;
        boolean unknown = false, wipe = false;
        for (Apps.App a : Apps.chosen(c, choice, Apps.facts(c))) {
            if (stop) return;
            if (choice.clears(a.pkg)) {
                cacheApps++;
                long b = canMeasure ? Apps.toClear(c, choice, a.info) : Apps.UNKNOWN;
                if (b == Apps.UNKNOWN) unknown = true;
                else if (b >= Apps.EMPTY) bytes += b;
            }
            wipe |= choice.wipes(a.pkg);
            if (choice.sleeps(a.pkg) && a.keep == Keep.FREE) {
                sleepApps++;
                if (!a.stopped) awake++;
            }
        }
        int tunes = 0;
        for (String app : choice.allTunes()) if (Tune.installed(c, app) != Long.MAX_VALUE) tunes++;
        int ca = cacheApps, sa = sleepApps, aw = awake, tu = tunes;
        // Some known: their sum stands. None known: nobody may say "empty".
        long by = !canMeasure || unknown && bytes == 0 ? Apps.UNKNOWN : bytes;
        boolean wi = wipe;
        Run.MAIN.post(() -> {
            wipes = wi;
            this.cacheApps = ca;
            this.sleepApps = sa;
            this.awake = aw;
            tuneApps = tu;
            cacheBytes = by;
            known = true;
            if (!stop) told.now(this);
        });
        if (!canSee || stop) return;
        Leftovers l = Tablet.finder(c);
        finder = l;
        if (stop) return;
        try {
            Leftovers.Sum sum = l.search(choice.installers()).found;
            Run.MAIN.post(() -> {
                if (stop) return;
                files = sum;
                told.now(this);
            });
        } finally {
            finder = null;      // the sums are all that is shown; the list of the files itself can go
        }
    }

    /** The screen has gone, or a cleanup starts: whatever is still being looked up is not needed. */
    void stop() {
        stop = true;
        Leftovers l = finder;
        if (l != null) l.stop = true;
    }

    boolean complete() {
        return known && files != null && clip != Clip.ASKING;
    }

    /** What the button would free, as far as anybody knows. */
    long bytes() {
        return (cacheBytes == Apps.UNKNOWN ? 0 : cacheBytes) + (files == null ? 0 : files.bytes());
    }

    /** How much dust lies around the button, 0 to 1: ten times as many bytes make about a third more. */
    static float dust(long bytes) {
        double mb = bytes / 1e6;
        return mb < .1 ? 0 : (float) Math.min(1, .08 + .92 * Math.log10(1 + mb) / 3.1);
    }

    float dust() {
        float f = dust(bytes());
        if (known && cacheApps > 0 && cacheBytes == Apps.UNKNOWN) f = Math.max(f, .45f);        // something, nobody can say how much
        return f;
    }
}

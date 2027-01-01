package com.tj.optimized;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Environment;
import android.os.StatFs;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Has Android turn the parts of an app that its owner really uses into machine code, so that the app opens faster. Android does this by
 * itself only at night, while the tablet charges and nobody uses it, and throws it away with every update of the app. Any app may ask for it.
 *
 * Never for a browser, nor for any other app with walled-off helper processes: those may not read machine code made from the owner's use, and
 * Brave took more than twice as long to open (docs/RESEARCH.md). An app says itself whether it has such helpers.
 */
final class Tune {
    /** May this app be tuned, and if not, why not. */
    static final int CAN = 0, ANDROID = 1, BROWSER = 2, HELPERS = 3;
    /** What there is of machine code. */
    static final int UNKNOWN = 0, PLAIN = 1, TUNED = 2;
    /** With less than this free, Android's nightly job takes machine code away again (twice its low-storage mark). */
    static final long ROOM = 1L << 30;
    /** Not more often than Android itself would: asking again on the same day would only follow the day's use. */
    static final long AGAIN_MS = 24 * 3_600_000L;

    private Tune() {}

    static Set<String> browsers(PackageManager pm) {
        Set<String> out = new HashSet<>();
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com/")).addCategory(Intent.CATEGORY_BROWSABLE);
        for (ResolveInfo r : pm.queryIntentActivities(web, PackageManager.MATCH_ALL)) out.add(r.activityInfo.packageName);
        return out;
    }

    static int reason(PackageManager pm, ApplicationInfo i, Set<String> browsers) {
        // What came with the tablet has its machine code. Its updates from the Play Store do not.
        if ((i.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == ApplicationInfo.FLAG_SYSTEM) return ANDROID;
        if (browsers.contains(i.packageName) || Keep.isBrowserToClear(i.packageName)) return BROWSER;
        try {
            PackageInfo p = pm.getPackageInfo(i.packageName, PackageManager.GET_SERVICES | PackageManager.MATCH_DISABLED_COMPONENTS);
            if (p.services != null) for (ServiceInfo s : p.services) if ((s.flags & ServiceInfo.FLAG_ISOLATED_PROCESS) != 0) return HELPERS;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return HELPERS;         // nobody knows, so better not
        }
        return CAN;
    }

    /**
     * The machine code made from the owner's use is closed to other apps; what an install leaves behind is not, and says "speed-profile" even
     * though nothing has been compiled yet, for want of a profile.
     */
    static int state(ApplicationInfo i) {
        return state(new File(i.sourceDir == null ? "" : i.sourceDir));
    }

    static int state(File apk) {
        String name = apk.getName().replace(".apk", ".odex");
        for (String kind : new String[] {"arm", "arm64", "x86", "x86_64"}) {
            File f = new File(apk.getParentFile(), "oat/" + kind + "/" + name);
            if (!f.exists()) continue;
            if (!f.canRead()) return TUNED;
            byte[] head = new byte[32 * 1024];
            try (FileInputStream in = new FileInputStream(f)) {
                int n = Math.max(0, in.read(head));
                return new String(head, 0, n, StandardCharsets.ISO_8859_1).contains("compiler-filter\0speed\0") ? TUNED : PLAIN;
            } catch (IOException e) {
                return UNKNOWN;
            }
        }
        return UNKNOWN;
    }

    static boolean roomy() {
        return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes() > ROOM;
    }

    /** Is there anything to ask Android for? Without a use since the last install or update there is nothing it could go by. */
    static boolean due(long now, long installed, long opened, boolean knowsUse, long tuned, boolean isTuned) {
        if (knowsUse && opened < installed) return false;
        return !isTuned || tuned < installed || now - tuned >= AGAIN_MS || tuned > now;
    }

    /** How many times Android is at work for this app at the moment. It clears no app's cache meanwhile, but lets that wait. */
    private static final AtomicInteger asking = new AtomicInteger();

    static boolean busy() {
        return asking.get() > 0;
    }

    /**
     * Waits until Android is through: half a minute the first time, a tenth of a second when it finds nothing new. It works in the background
     * of the tablet, and goes on when nobody waits any more: after {@link #PATIENCE_MS} nobody does.
     *
     * @param on false throws the machine code away again; the app is then as it was after its install.
     * @return {@link #DONE}, {@link #REFUSED} or {@link #LATE}.
     */
    private static int ask(String app, boolean on) {
        asking.incrementAndGet();
        try {
            return hear(on ? new ProcessBuilder("/system/bin/cmd", "package", "compile", "-m", "speed-profile", app)
                    : new ProcessBuilder("/system/bin/cmd", "package", "compile", "-m", "quicken", "-f", app), new Clock() {
                        @Override
                        public void in(long ms, Runnable r) {
                            Run.MAIN.postDelayed(r, ms);
                        }

                        @Override
                        public void not(Runnable r) {
                            Run.MAIN.removeCallbacks(r);
                        }
                    }, PATIENCE_MS);
        } finally {
            asking.decrementAndGet();
        }
    }

    /** What Android answered: it did it, it did not, or it had not answered when the time was up and may still do it. */
    static final int DONE = 0, REFUSED = 1, LATE = 2;
    /** The slowest app in the lab took 154 s, on a busy emulator. Without an end, a command that hangs would hold the next cleanup for ever. */
    private static final long PATIENCE_MS = 180_000;

    /** Runs something later, unless it is told not to. */
    interface Clock {
        void in(long ms, Runnable r);

        void not(Runnable r);
    }

    /** Runs a command to its end, or ends it when it takes longer than this. */
    static int hear(ProcessBuilder command, Clock clock, long patience) {
        AtomicBoolean late = new AtomicBoolean();
        Runnable kill = null;
        try {
            Process p = command.redirectErrorStream(true).start();
            kill = () -> {
                late.set(true);
                p.destroy();
            };
            clock.in(patience, kill);
            p.getOutputStream().close();
            ByteArrayOutputStream said = new ByteArrayOutputStream();
            byte[] b = new byte[512];
            try (InputStream in = p.getInputStream()) {
                for (int n; (n = in.read(b)) > 0; ) if (said.size() < 4_096) said.write(b, 0, n);
            }
            p.waitFor();
            return said.toString().contains("Success") ? DONE : late.get() ? LATE : REFUSED;
        } catch (IOException e) {           // the pipe of a command that was ended can break like this too
            return late.get() ? LATE : REFUSED;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return late.get() ? LATE : REFUSED;
        } finally {
            if (kill != null) clock.not(kill);
        }
    }

    /** Is the app's machine code certainly not this app's doing after this answer to the wish to tune it? After a late one Android may still make it. */
    static boolean notOurs(int answer, boolean wasTuned) {
        return !wasTuned && answer != LATE;
    }

    /**
     * Has an app tuned that its owner has ticked. That this app did it is written down before, in case it is ended in between. What Android had
     * tuned by itself stays Android's: it gets only the newest profile, and no undo.
     *
     * @return the app is tuned now.
     */
    static boolean tune(Choice choice, Apps.App a) {
        long now = System.currentTimeMillis();
        boolean was = a.tuned == TUNED;
        if (!was) choice.setOurs(a.pkg, now);
        int answer = ask(a.pkg, true);
        if (answer != DONE || state(a.info) == PLAIN) {        // refused, or nothing to go by yet: Android notes the use of an app a little later
            if (notOurs(answer, was)) choice.setOurs(a.pkg, 0);
            return false;
        }
        choice.setTunedAt(a.pkg, now);
        return true;
    }

    /** Takes back what this app has had done, unless the owner has ticked the app again. In the way of a cleanup it waits for another time. */
    static void undo(Context c, String app) {
        Choice choice = new Choice(c);
        long ours = choice.ours(app);
        if (ours == 0 || choice.tunes(app)) return;
        if (installed(c, app) > ours) choice.setOurs(app, 0);       // updated or removed since: Android has thrown it away itself
        else if (!Run.isWorking() && ask(app, false) == DONE) choice.setOurs(app, 0);
    }

    static long installed(Context c, String app) {
        try {
            return c.getPackageManager().getPackageInfo(app, 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return Long.MAX_VALUE;
        }
    }
}

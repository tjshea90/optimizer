package com.tj.optimized.probe;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import android.util.Log;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Does one thing per start (extra "do") and writes what came of it to the log, tag SPROBE. */
public final class Probe extends Activity {
    private static void say(String s) {
        Log.i("SPROBE", s);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText(getPackageName());
        setContentView(t);
        go(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        go(i);
    }

    private void go(Intent i) {
        String what = i.getStringExtra("do"), pkg = i.getStringExtra("pkg"), id = i.getStringExtra("id");
        if (what == null) return;
        if (what.equals("hog")) {
            Intent h = new Intent(this, Hog.class).putExtra("mb", i.getIntExtra("mb", 40)).putExtra("front", i.getBooleanExtra("front", true));
            if (i.getBooleanExtra("front", true)) startForegroundService(h);
            else startService(h);
            if (i.getBooleanExtra("alarm", false)) Tick.next(this);
            return;
        }
        new Thread(() -> {
            try {
                if (what.equals("compile")) {
                    String f = i.getStringExtra("filter");
                    long at = System.nanoTime();
                    String out = i.getBooleanExtra("force", true) ? run("/system/bin/cmd", "package", "compile", "-m", f, "-f", pkg)
                            : run("/system/bin/cmd", "package", "compile", "-m", f, pkg);
                    say("compile " + id + " " + pkg + " " + f + " uid=" + android.os.Process.myUid() + " ms=" + (System.nanoTime() - at) / 1000000 + " said=[" + out + "]");
                } else if (what.equals("state")) {
                    say("state " + id + " " + pkg + " " + state(pkg));
                } else if (what.equals("kill")) {
                    ActivityManager am = getSystemService(ActivityManager.class);
                    int n = 0;
                    for (ApplicationInfo a : getPackageManager().getInstalledApplications(0)) {
                        if (a.packageName.equals(getPackageName())) continue;
                        am.killBackgroundProcesses(a.packageName);
                        n++;
                    }
                    say("kill " + id + " asked for " + n);
                } else if (what.equals("usage")) {
                    long now = System.currentTimeMillis();
                    List<UsageStats> l = getSystemService(UsageStatsManager.class).queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86400000L, now + 1000);
                    for (UsageStats u : l) {
                        if (u.getTotalTimeForegroundServiceUsed() > 0 || u.getTotalTimeVisible() > 0) {
                            say("usage " + id + " " + u.getPackageName() + " service=" + u.getTotalTimeForegroundServiceUsed() / 1000 + "s visible=" + u.getTotalTimeVisible() / 1000
                                    + "s lastVisible=" + (u.getLastTimeVisible() == 0 ? -1 : (now - u.getLastTimeVisible()) / 1000) + "s ago");
                        }
                    }
                    say("usage " + id + " end " + l.size());
                }
            } catch (Throwable e) {
                say(what + " " + id + " " + pkg + " FAILED " + e);
            }
        }).start();
    }

    /** What an ordinary app can see of another app's machine code: the size and the level written in the file's head. */
    private String state(String pkg) throws Exception {
        File apk = new File(getPackageManager().getApplicationInfo(pkg, 0).sourceDir);
        StringBuilder s = new StringBuilder();
        for (String isa : new String[] {"arm", "arm64", "x86", "x86_64"}) {
            File f = new File(apk.getParentFile(), "oat/" + isa + "/" + apk.getName().replace(".apk", ".odex"));
            if (!f.exists()) continue;
            byte[] head = new byte[65536];
            int n;
            try (FileInputStream in = new FileInputStream(f)) {
                n = in.read(head);
            }
            String h = new String(head, 0, Math.max(n, 0), StandardCharsets.ISO_8859_1);
            int k = h.indexOf("compiler-filter\0");
            String level = k < 0 ? "?" : h.substring(k + 16, h.indexOf('\0', k + 16));
            s.append(isa).append(" size=").append(f.length()).append(" level=").append(level);
        }
        return s.length() == 0 ? "nothing visible beside " + apk : s.toString();
    }

    private static String run(String... c) throws Exception {
        Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
        p.getOutputStream().close();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        InputStream in = p.getInputStream();
        byte[] b = new byte[4096];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        int r = p.waitFor();
        return o.toString().trim().replace('\n', ' ') + " rc=" + r;
    }
}

package com.tj.optimized;

import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.RemoteException;
import java.util.HashMap;
import java.util.Map;

/** How an app was used, as Android wrote it down: when it was last opened, and what it did in the background. Needs "Usage access". */
final class Use {
    static final long DAY_MS = 24 * 3_600_000L, WEEK_MS = 7 * DAY_MS;
    /** Less than this is not worth a word. */
    static final long SOME_MS = 60_000, SOME_BYTES = 100_000;

    /** When its screen was last seen; 0 when Android remembers no time. */
    long opened;
    /** Over the last seven days: its screen in front; a service of it running, as its notice says, without its screen; bytes over Wi-Fi without either. */
    long front, background, bytes;

    /** @return null without "Usage access", or when Android does not answer. */
    static Map<String, Use> all(Context c) {
        try {
            return Apps.canMeasure(c) ? read(c) : null;
        } catch (RuntimeException e) {      // only hints hang on it: never worth a crash
            return null;
        }
    }

    private static Map<String, Use> read(Context c) {
        Map<String, Use> out = new HashMap<>();
        long now = System.currentTimeMillis();
        UsageStatsManager m = c.getSystemService(UsageStatsManager.class);
        for (UsageStats s : m.queryUsageStats(UsageStatsManager.INTERVAL_YEARLY, now - 700 * DAY_MS, now + 1_000)) {
            Use u = of(out, s.getPackageName());
            // Never seen counts from 1970, or from a moment before Android began to write.
            if (s.getTotalTimeVisible() > 0 || s.getTotalTimeInForeground() > 0) u.opened = Math.max(u.opened, Math.max(s.getLastTimeVisible(), s.getLastTimeUsed()));
        }
        for (UsageStats s : m.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - WEEK_MS, now + 1_000)) {
            if (s.getFirstTimeStamp() < now - WEEK_MS) continue;        // the day that had begun before
            Use u = of(out, s.getPackageName());
            u.front += s.getTotalTimeInForeground();
            u.background += Math.max(0, s.getTotalTimeForegroundServiceUsed() - s.getTotalTimeVisible());
        }
        return out;
    }

    private static Use of(Map<String, Use> all, String app) {
        Use u = all.get(app);
        if (u == null) all.put(app, u = new Use());
        return u;
    }

    /** Bytes over Wi-Fi in the last seven days while the app was neither on the screen nor showing that it runs, by user id. */
    static Map<Integer, Long> unseenBytes(Context c) {
        Map<Integer, Long> out = new HashMap<>();
        long now = System.currentTimeMillis();
        NetworkStats s = null;
        try {
            s = c.getSystemService(NetworkStatsManager.class).querySummary(ConnectivityManager.TYPE_WIFI, null, now - WEEK_MS, now);
            NetworkStats.Bucket b = new NetworkStats.Bucket();
            while (s != null && s.hasNextBucket()) {
                s.getNextBucket(b);
                if (b.getState() != NetworkStats.Bucket.STATE_FOREGROUND) out.merge(b.getUid(), b.getRxBytes() + b.getTxBytes(), Long::sum);
            }
        } catch (RemoteException | RuntimeException e) {
            return out;         // then the hint says less
        } finally {
            if (s != null) s.close();
        }
        return out;
    }

    /** Busy in the background, though its owner has not opened it for a week (nor installed it since): worth a thought about sleep. */
    boolean unused(long now, long installed) {
        return now - Math.max(opened, installed) >= WEEK_MS && (background >= 10 * 60_000 || bytes >= 1_000_000);
    }

    /** Not opened for two months, nor installed since. */
    boolean forgotten(long now, long installed) {
        return now - Math.max(opened, installed) >= 60 * DAY_MS;
    }

    /** 0 today, 1 yesterday, and so on, by the calendar of the tablet; -1 when nobody knows. */
    static int daysAgo(long then, long now) {
        if (then <= 0 || then > now) return then <= 0 ? -1 : 0;
        java.util.TimeZone z = java.util.TimeZone.getDefault();
        return (int) (Math.floorDiv(now + z.getOffset(now), DAY_MS) - Math.floorDiv(then + z.getOffset(then), DAY_MS));
    }
}

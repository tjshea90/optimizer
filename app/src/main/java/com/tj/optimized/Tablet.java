package com.tj.optimized;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Answers the leftover finder's questions about this tablet, and keeps Android's list of files in step with what was deleted. */
final class Tablet implements Leftovers.World, Leftovers.Gone {
    private final Context c;
    private final PackageManager pm;
    /** A file was deleted that Android may have had on its list. */
    private boolean listed;

    Tablet(Context c) {
        this.c = c.getApplicationContext();
        pm = c.getPackageManager();
    }

    /** May this app see the shared storage? */
    static boolean canSeeFiles(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
    }

    /** A finder for this tablet; nothing is read until it is told to search. */
    static Leftovers finder(Context c) {
        return new Leftovers(Environment.getExternalStorageDirectory(), new Tablet(c), System.currentTimeMillis());
    }

    /** @param forget told when something went that can be on Android's list of files. */
    static Leftovers.Sum delete(Context c, Leftovers found, Runnable forget) {
        Tablet t = new Tablet(c);
        Leftovers.Sum sum = found.delete(t);
        if (t.listed) forget.run();
        return sum;
    }

    // ---------------------------------------------------------------------------------------------- Android's list of files

    private static final int ASK_AT_MOST = 500, AT_ONCE = 50;
    private static final long PATIENCE_MS = 20_000, YOUNG_S = 600;

    /**
     * Has Android take the names of files that are gone off its list: the file picker and every app that shows that list go on naming them otherwise.
     * Only the list changes, never a file: Android is asked to look at a path again that is surely missing. (Deleting the line itself would delete a
     * file of that name as well.) Which paths may be asked for is in {@link Ghosts}.
     *
     * @return for the report: how many, never which.
     */
    static String forget(Context c, BooleanSupplier stop) {
        long from = SystemClock.elapsedRealtime();
        File root = Environment.getExternalStorageDirectory();
        if (!canSeeFiles(c) || root.list() == null) return "traces: the storage can't be looked at";
        Ghosts g = new Ghosts(root.getPath(), p -> Files.notExists(Paths.get(p), LinkOption.NOFOLLOW_LINKS));
        long young = System.currentTimeMillis() / 1000 - YOUNG_S;
        try (Cursor q = c.getContentResolver().query(MediaStore.setIncludePending(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)),
                new String[] {MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.MEDIA_TYPE,
                        MediaStore.MediaColumns.IS_PENDING, MediaStore.MediaColumns.DATE_ADDED}, null, null, MediaStore.Files.FileColumns.DATA + " COLLATE NOCASE")) {
            if (q == null) return "traces: Android does not show its list";
            while (q.moveToNext()) {
                if (stop.getAsBoolean()) return "traces: stopped";
                g.row(q.getLong(0), q.getString(1), q.getInt(2) != MediaStore.Files.FileColumns.MEDIA_TYPE_PLAYLIST && q.getInt(3) == 0 && q.getLong(4) < young);
            }
        } catch (RuntimeException e) {
            return "traces: " + e;
        }
        List<Ghosts.Ask> ask = g.end();
        String looked = "traces: looked at " + g.rows + " names, " + g.missing + " of files that are gone";
        if (g.missing == 0) return looked + ", " + (SystemClock.elapsedRealtime() - from) + " ms";
        if (g.there == 0) return looked + ", and not one that is there: nothing was done";

        List<Ghosts.Ask> asked = new ArrayList<>();
        long end = SystemClock.elapsedRealtime() + PATIENCE_MS;
        int at = 0, beside = 0;
        while (at < ask.size() && asked.size() < ASK_AT_MOST && SystemClock.elapsedRealtime() < end && !stop.getAsBoolean()) {
            List<String> paths = new ArrayList<>();
            for (; at < ask.size() && paths.size() < AT_ONCE && asked.size() < ASK_AT_MOST; at++) {
                Ghosts.Ask a = ask.get(at);
                if (!g.stillAlone(a.path, p -> new File(p).list())) {      // looked at on the storage itself, right before
                    beside += a.ids.size();
                    continue;
                }
                paths.add(a.path);
                asked.add(a);
            }
            if (!paths.isEmpty() && !scan(c, paths, end, stop)) break;
        }
        int off = 0, kept = 0, waits = 0;
        long[] now = new Tablet(c).mediaIds();
        for (Ghosts.Ask a : asked) for (long id : a.ids) if (now != null && Arrays.binarySearch(now, id) < 0) off++; else kept++;
        for (; at < ask.size(); at++) waits += ask.get(at).ids.size();
        return looked + "; " + (now == null ? "Android does not say what came of it" : off + " taken off the list, " + kept + " kept by Android") + ", " + (g.crowded + beside)
                + " left because something that is there begins the same, " + waits + " for the next cleanup, " + (SystemClock.elapsedRealtime() - from) + " ms";
    }

    /** False when the time was up, or the owner pressed Stop, before Android had looked at all of them. */
    private static boolean scan(Context c, List<String> paths, long end, BooleanSupplier stop) {
        CountDownLatch open = new CountDownLatch(paths.size());
        MediaScannerConnection.scanFile(c, paths.toArray(new String[0]), null, (path, uri) -> open.countDown());
        try {
            while (!open.await(200, TimeUnit.MILLISECONDS)) if (stop.getAsBoolean() || SystemClock.elapsedRealtime() >= end) return false;
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public boolean installed(String packageName) {
        try {
            pm.getPackageInfo(packageName, PackageManager.MATCH_UNINSTALLED_PACKAGES | PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return spelledOtherwise(packageName);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private Set<String> all;

    /** The shared storage does not tell Com.App from com.app, so a folder made by hand can carry an installed app's name in other letters. */
    private boolean spelledOtherwise(String name) {
        if (all == null) {
            Set<String> s = new HashSet<>();
            for (PackageInfo p : pm.getInstalledPackages(PackageManager.MATCH_UNINSTALLED_PACKAGES)) s.add(p.packageName.toLowerCase(Locale.ROOT));
            all = s;
        }
        return all.contains(name.toLowerCase(Locale.ROOT));
    }

    @Override
    public long[] mediaIds() {
        try (Cursor q = c.getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[] {MediaStore.Files.FileColumns._ID}, null, null, null)) {
            if (q == null) return null;
            long[] ids = new long[q.getCount()];
            int n = 0;
            while (n < ids.length && q.moveToNext()) ids[n++] = q.getLong(0);
            if (n != ids.length) return null;
            Arrays.sort(ids);
            return ids;
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public boolean usedUp(File apk) {
        try {
            PackageInfo in = pm.getPackageArchiveInfo(apk.getPath(), 0);
            if (in == null) return false;
            return pm.getPackageInfo(in.packageName, 0).getLongVersionCode() >= in.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public void gone(File f, int kind) {
        // Files in Android/ and in hidden folders were never on that list.
        if (kind != Leftovers.REMOVED && kind != Leftovers.THUMBS) listed = true;
    }
}

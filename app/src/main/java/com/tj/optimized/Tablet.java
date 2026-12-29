package com.tj.optimized;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Answers the leftover finder's questions about this tablet, and keeps Android's list of files in step with what was deleted. */
final class Tablet implements Leftovers.World, Leftovers.Gone {
    private final Context c;
    private final PackageManager pm;
    private final List<String> gone = new ArrayList<>();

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

    static Leftovers.Sum delete(Context c, Leftovers found) {
        Tablet t = new Tablet(c);
        Leftovers.Sum sum = found.delete(t);
        // Android looks at these paths again and forgets the files that are gone.
        if (!t.gone.isEmpty()) MediaScannerConnection.scanFile(t.c, t.gone.toArray(new String[0]), null, null);
        return sum;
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
        if (kind != Leftovers.REMOVED && kind != Leftovers.THUMBS) gone.add(f.getPath());
    }
}

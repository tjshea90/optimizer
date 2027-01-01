package com.tj.optimized;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds and deletes what nothing on the tablet needs any more, in the shared storage. Every kind below, and why it is safe, is in
 * docs/DESIGN.md; anything that is not one of these kinds is left alone. No Android in here: {@link World} answers the questions about
 * the tablet, so the rules are tested on the computer (LeftoversTest).
 */
final class Leftovers {
    /** Folders in Android/data and Android/obb whose app is gone. Android deletes them itself when an app is removed. */
    static final int REMOVED = 0;
    /** Thumbnails of pictures, films and songs that are gone. The same rule as Android's own nightly job. */
    static final int THUMBS = 1;
    /** MediaTek's debug and crash logs in /sdcard/mtklog and the log folders of /sdcard/debuglogger, a day old or more. */
    static final int LOGS = 2;
    /** .tmp and .temp files that nobody has written to for a week: saves that were cut off. */
    static final int TEMP = 3;
    /** Folder notes of Windows and macOS (Thumbs.db, desktop.ini, .DS_Store). Android never reads them. */
    static final int TRACES = 4;
    /** Installers (.apk) in Download of apps that are installed in that version or a newer one. Only when the owner has switched it on. */
    static final int INSTALLERS = 5;
    static final int KINDS = 6;

    static final long HOUR = 3_600_000L, DAY = 24 * HOUR;
    /** So much is looked at in one search, and so much is kept of it: the tablet's memory is small. The rest waits for the next cleanup. */
    static final int MAX_ENTRIES = 300_000, MAX_ITEMS = 50_000;
    private static final int MAX_DEPTH = 24;

    /** What only the tablet knows. */
    interface World {
        /** Is there an app of this name, switched off or removed with its data kept included? True when Android will not say. */
        boolean installed(String packageName);

        /** The numbers of all media files Android knows, sorted; null when it will not say. */
        long[] mediaIds();

        /** Is this installer's app here in the same version or a newer one? False when the file can't be read. */
        boolean usedUp(File apk);
    }

    /** One file that may go, as it was when it was found. */
    static final class Item {
        final File file;
        final int kind;
        final long bytes, changed;
        /** The removed app whose folder it lies in, or null. */
        final String app;

        Item(File file, int kind, long bytes, long changed, String app) {
            this.file = file;
            this.kind = kind;
            this.bytes = bytes;
            this.changed = changed;
            this.app = app;
        }
    }

    /** What was found, or what is gone. */
    static final class Sum {
        final int[] files = new int[KINDS];
        final long[] bytes = new long[KINDS];
        /** Folders of removed apps that hold what looks like the owner's own files: left alone. */
        final List<String> kept = new ArrayList<>();
        /** Stopped before everything was looked at or deleted. */
        boolean cut;

        void add(Item i) {
            files[i.kind]++;
            bytes[i.kind] += i.bytes;
        }

        int files() {
            int n = 0;
            for (int f : files) n += f;
            return n;
        }

        long bytes() {
            long n = 0;
            for (long b : bytes) n += b;
            return n;
        }
    }

    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+");
    /** Kinds of files people make or save themselves. */
    private static final Set<String> PERSONAL = new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "dng",
            "mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v", "ts", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr", "mid", "pdf",
            "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "txt", "rtf", "csv", "md", "epub", "mobi", "zip", "7z", "rar", "tar",
            "gz", "apk", "apks", "xapk", "vcf", "ics", "kdbx", "key", "pem", "bak", "backup", "json", "html",
            "tif", "tiff", "avif", "mpg", "mpeg", "wmv", "flv", "wma", "cbz", "cbr", "azw3", "djvu", "fb2", "iso", "torrent",
            "db", "db3", "sqlite", "sqlite3"));

    /** From here on a file is worth naming; a download that was never finished already from {@link #PART} on, when it is a month old. */
    static final long BIG = 50L << 20, PART = 1L << 20;
    private static final int NAMED = 10;
    private static final Set<String> PARTS = new HashSet<>(Arrays.asList("crdownload", "part", "partial", "opdownload"));

    private final File root;
    private final World world;
    private final long now;
    final List<Item> items = new ArrayList<>();
    final Sum found = new Sum();
    /** Files of the owner that take much room, the biggest first: named in the report, never deleted, never counted. */
    final List<Item> big = new ArrayList<>();
    /** Files and folders the search came to; a place it walks twice counts twice. */
    int looked;
    /** Those it could not see into or would not follow: an error, too deep, or a link. */
    int unseen;
    /** The search reached {@link #MAX_ENTRIES} or {@link #MAX_ITEMS} and ended there. */
    boolean tooMany;
    /** What a test sets lower. */
    int maxEntries = MAX_ENTRIES, maxItems = MAX_ITEMS;
    long askAgainNs = 2_000_000_000L;
    private int made;
    /** Set from another thread to end a search early; what it found until then stands. */
    volatile boolean stop;

    Leftovers(File root, World world, long now) {
        this.root = root;
        this.world = world;
        this.now = now;
    }

    // ---------------------------------------------------------------------------------------------- finding

    Leftovers search(boolean installers) {
        removedApps(new File(root, "Android/data"));
        removedApps(new File(root, "Android/obb"));
        thumbnails();
        logs();
        loose();
        if (installers) installers();
        return this;
    }

    private void found(File f, int kind, long bytes, long changed) {
        Item i = new Item(f, kind, bytes, changed, null);
        made++;
        items.add(i);
        found.add(i);
    }

    private boolean full() {
        return tooMany |= looked > maxEntries || made >= maxItems;
    }

    private void removedApps(File dir) {
        String[] names = dir.list();
        if (names == null) return;
        for (String name : names) {
            File d = new File(dir, name);
            if (stop || tooMany || !PACKAGE.matcher(name).matches() || !isDir(d) || world.installed(name)) continue;
            List<Item> in = new ArrayList<>(), folders = new ArrayList<>();
            boolean[] own = {false};
            boolean whole = walk(d, null, new Each() {
                @Override
                public void file(File f, BasicFileAttributes a) {
                    made++;
                    in.add(new Item(f, REMOVED, a.size(), a.lastModifiedTime().toMillis(), name));
                    if (a.size() > 0 && PERSONAL.contains(ending(f)) && !inCache(d, f)) own[0] = true;
                }

                @Override
                public void folder(File f) {
                    made++;
                    folders.add(new Item(f, REMOVED, 0, -1, name));
                }
            });
            if (!whole) continue;
            long newest = Math.max(d.lastModified(), newestFolder);
            for (Item i : in) newest = Math.max(newest, i.changed);
            if (newest > now - DAY) continue;                   // something is using it, or an app is just being put there
            if (own[0]) {
                found.kept.add(name);
                continue;
            }
            for (Item i : in) {
                items.add(i);
                found.add(i);
            }
            for (int k = folders.size() - 1; k >= 0; k--) items.add(folders.get(k));        // the empty folders go last, the innermost first
        }
    }

    private static boolean inCache(File app, File f) {
        return f.getPath().startsWith(app.getPath() + "/cache/");
    }

    private void thumbnails() {
        // The lists of files first, the list of media after them: a thumbnail made meanwhile can't look like one without a picture.
        List<File> numbered = new ArrayList<>();
        for (String place : new String[] {"Music", "Movies", "Pictures"}) {
            File[] in = new File(new File(root, place), ".thumbnails").listFiles();
            if (in != null) looked += in.length;
            if (in != null) for (File f : in) if (number(f.getName()) >= 0) numbered.add(f);
        }
        if (stop || full()) return;
        long[] ids = numbered.isEmpty() ? null : world.mediaIds();      // all media there are: asked for once, and only when it matters
        if (ids != null && ids.length > 0) for (File f : numbered) {
            if (stop || full()) return;
            if (Arrays.binarySearch(ids, number(f.getName())) >= 0) continue;
            BasicFileAttributes a = file(f);
            if (a != null) found(f, THUMBS, a.size(), a.lastModifiedTime().toMillis());
        }
        File[] old = new File(root, "DCIM/.thumbnails").listFiles();
        if (old != null) looked += old.length;
        if (old != null) for (File f : old) {
            if (stop || full()) return;
            BasicFileAttributes a = f.getName().startsWith(".thumbdata") ? file(f) : null;
            if (a != null) found(f, THUMBS, a.size(), a.lastModifiedTime().toMillis());
        }
    }

    /** "123.jpg" is 123; anything else is -1. */
    static long number(String name) {
        int dot = name.lastIndexOf('.');
        String n = dot < 0 ? name : name.substring(0, dot);
        if (n.isEmpty() || n.length() > 18) return -1;
        for (int i = 0; i < n.length(); i++) if (n.charAt(i) < '0' || n.charAt(i) > '9') return -1;
        return Long.parseLong(n);
    }

    /** The folders in /sdcard/debuglogger that are known to hold nothing but logs. Whatever else may lie there is left alone. */
    private static final Pattern NEWER_LOGS = Pattern.compile("mobilelog|mdlog[0-9]*|netlog|gpsdbglog");

    /** "mtklog" belongs to MediaTek's older logger, "debuglogger" to the one that took its place with Android 10. */
    private List<File> logFolders() {
        List<File> out = new ArrayList<>();
        out.add(new File(root, "mtklog"));
        File newer = new File(root, "debuglogger");
        String[] in = isDir(newer) ? newer.list() : null;
        if (in != null) for (String name : in) if (NEWER_LOGS.matcher(name).matches()) out.add(new File(newer, name));
        return out;
    }

    private void logs() {
        for (File dir : logFolders()) {
            if (stop || !isDir(dir)) continue;
            walk(dir, null, (f, a) -> {
                long changed = a.lastModifiedTime().toMillis();
                if (changed < now - DAY) found(f, LOGS, a.size(), changed);
            });
        }
    }

    /** Everything outside Android/ and the logs: old temp files, what Windows and macOS left, and the owner's biggest files, only to name them. */
    private void loose() {
        // The shared storage ignores the case of letters: "android" is "Android" there.
        Set<String> skip = new HashSet<>();
        for (File f : logFolders()) skip.add(lower(f.getPath()));
        skip.add(lower(new File(root, "Android").getPath()));
        walk(root, skip, (f, a) -> {
            String name = f.getName();
            long changed = a.lastModifiedTime().toMillis();
            String end = ending(f);
            if ((end.equals("tmp") || end.equals("temp")) && changed < now - 7 * DAY) found(f, TEMP, a.size(), changed);
            else if (isTrace(name) && changed < now - HOUR) found(f, TRACES, a.size(), changed);
            else big(f, end, a.size(), changed);
        });
    }

    private void big(File f, String end, long bytes, long changed) {
        boolean worth = bytes >= BIG || bytes >= PART && PARTS.contains(end) && changed < now - 30 * DAY;
        if (!worth || big.size() == NAMED && bytes <= big.get(NAMED - 1).bytes) return;
        big.add(new Item(f, -1, bytes, changed, null));
        big.sort((x, y) -> Long.compare(y.bytes, x.bytes));
        if (big.size() > NAMED) big.remove(NAMED);
    }

    /** Does its name say that a browser never finished this download? */
    static boolean isPart(File f) {
        return PARTS.contains(ending(f));
    }

    static boolean isTrace(String name) {
        return name.equals(".DS_Store") || name.equalsIgnoreCase("Thumbs.db") || name.equalsIgnoreCase("desktop.ini");
    }

    private void installers() {
        File dir = new File(root, "Download");
        if (!isDir(dir)) return;        // a folder that is not there is not one that could not be looked at
        walk(dir, null, (f, a) -> {
            long changed = a.lastModifiedTime().toMillis();
            if (ending(f).equals("apk") && changed < now - HOUR && world.usedUp(f)) found(f, INSTALLERS, a.size(), changed);
        });
    }

    // ---------------------------------------------------------------------------------------------- deleting

    /** Tells who keeps Android's list of files that this one is gone. */
    interface Gone {
        void gone(File f, int kind);
    }

    /** Deletes what the search found, each file only if it is still exactly the one that was found. */
    Sum delete(Gone tell) {
        Sum gone = new Sum();
        gone.kept.addAll(found.kept);
        gone.cut = stop;
        for (Item i : items) {
            if (stop) {
                gone.cut = true;
                break;
            }
            if (cameBack(i)) continue;
            if (i.changed == -1) {
                if (isDir(i.file)) i.file.delete();     // refuses by itself when something is in it, like a folder made since
                continue;
            }
            BasicFileAttributes a = file(i.file);
            if (a == null || a.size() != i.bytes || a.lastModifiedTime().toMillis() != i.changed) continue;
            if (i.kind == INSTALLERS && !world.usedUp(i.file)) continue;        // its app has been removed since
            if (i.file.delete()) {
                gone.add(i);
                if (tell != null) tell.gone(i.file, i.kind);
            }
        }
        return gone;
    }

    private final Set<String> back = new HashSet<>();
    private final Map<String, Long> goneAt = new HashMap<>();

    /** Has the app of this folder been installed since the search? Then the folder is its own again. A no is asked again after two seconds, a yes stands. */
    private boolean cameBack(Item i) {
        if (i.app == null) return false;
        if (back.contains(i.app)) return true;
        Long asked = goneAt.get(i.app);
        if (asked != null && System.nanoTime() - asked < askAgainNs) return false;
        goneAt.put(i.app, System.nanoTime());
        return world.installed(i.app) && back.add(i.app);
    }

    // ---------------------------------------------------------------------------------------------- files

    private interface Each {
        void file(File f, BasicFileAttributes a);

        default void folder(File f) {}
    }

    /** When something was last put into or taken out of any folder that the last {@link #walk} came through. */
    private long newestFolder;

    /** Every ordinary file under dir; links are never followed. False when it could not see everything. */
    private boolean walk(File dir, Set<String> skip, Each each) {
        boolean[] whole = {true};
        newestFolder = 0;
        try {
            Files.walkFileTree(dir.toPath(), new HashSet<>(), MAX_DEPTH, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                    looked++;
                    newestFolder = Math.max(newestFolder, a.lastModifiedTime().toMillis());
                    if (stop || full()) return end();
                    if (skip != null && skip.contains(lower(d.toString()))) return FileVisitResult.SKIP_SUBTREE;
                    each.folder(d.toFile());
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    looked++;
                    if (stop || full()) return end();
                    if (a.isRegularFile()) each.file(f.toFile(), a);
                    else {                      // a folder too deep, or a link
                        whole[0] = false;
                        unseen++;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path f, IOException e) {
                    whole[0] = false;
                    unseen++;
                    return FileVisitResult.CONTINUE;
                }

                private FileVisitResult end() {
                    whole[0] = false;
                    return FileVisitResult.TERMINATE;
                }
            });
        } catch (IOException | SecurityException e) {
            unseen++;
            return false;
        }
        return whole[0];
    }

    private static BasicFileAttributes file(File f) {
        try {
            BasicFileAttributes a = Files.readAttributes(f.toPath(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return a.isRegularFile() ? a : null;
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    private static boolean isDir(File f) {
        return Files.isDirectory(f.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    private static String ending(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}

package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** What is found and deleted in a make-believe shared storage, and above all what is not. */
public class LeftoversTest {
    private static final long NOW = System.currentTimeMillis();

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final Set<String> installed = new HashSet<>(Arrays.asList("com.tj.launcher", "com.here"));
    private long[] media = {5, 77};
    private boolean usedUp = true;
    private int askedForMedia;

    private File file(String path, int bytes, long age) throws IOException {
        File f = new File(folder.getRoot(), path);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), new byte[bytes]);
        f.setLastModified(NOW - age);
        return f;
    }

    /** Folders get the age of the newest file by themselves on a tablet; here they are made old by hand. */
    private void age(String dir, long age) throws IOException {
        try (java.util.stream.Stream<java.nio.file.Path> all = Files.walk(new File(folder.getRoot(), dir).toPath())) {
            for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) all::iterator) if (Files.isDirectory(p)) p.toFile().setLastModified(NOW - age);
        }
    }

    private Leftovers finder() {
        return new Leftovers(folder.getRoot(), new Leftovers.World() {
            @Override
            public boolean installed(String p) {
                return installed.contains(p);
            }

            @Override
            public long[] mediaIds() {
                askedForMedia++;
                return media;
            }

            @Override
            public boolean usedUp(File apk) {
                return usedUp;
            }
        }, NOW);
    }

    private Leftovers.Sum clean(boolean installers) {
        return finder().search(installers).delete(null);
    }

    @Test
    public void foldersOfRemovedApps() throws IOException {
        File gone = file("Android/data/com.gone/files/engine.bin", 500, 3 * Leftovers.DAY);
        File goneCache = file("Android/data/com.gone/cache/pic.jpg", 300, 3 * Leftovers.DAY);
        File here = file("Android/data/com.here/files/engine.bin", 500, 90 * Leftovers.DAY);
        File obb = file("Android/obb/com.gone/main.1.com.gone.obb", 900, 3 * Leftovers.DAY);
        file("Android/data/.nomedia", 0, 3 * Leftovers.DAY);
        age("Android/data/com.gone", 3 * Leftovers.DAY);
        age("Android/obb/com.gone", 3 * Leftovers.DAY);
        Leftovers.Sum s = clean(false);
        assertFalse(gone.exists());
        assertFalse(goneCache.exists());
        assertFalse(obb.exists());
        assertFalse("the empty folders go too", new File(folder.getRoot(), "Android/data/com.gone").exists());
        assertTrue(here.exists());
        assertTrue(new File(folder.getRoot(), "Android/data/.nomedia").exists());
        assertEquals(3, s.files[Leftovers.REMOVED]);
        assertEquals(1_700, s.bytes());
    }

    @Test
    public void ownFilesInARemovedAppsFolderStay() throws IOException {
        File song = file("Android/data/com.gone/files/song.mp3", 500, 30 * Leftovers.DAY);
        File other = file("Android/data/com.gone/files/engine.bin", 500, 30 * Leftovers.DAY);
        age("Android/data/com.gone", 30 * Leftovers.DAY);
        Leftovers.Sum s = clean(false);
        assertTrue(song.exists());
        assertTrue("the whole folder is left alone", other.exists());
        assertEquals(Arrays.asList("com.gone"), s.kept);
    }

    @Test
    public void moreKindsOfOwnFilesKeepARemovedAppsFolder() throws IOException {
        for (String end : new String[] {"tif", "tiff", "avif", "mpg", "mpeg", "wmv", "flv", "wma", "cbz", "cbr", "azw3", "djvu", "fb2", "iso", "torrent"}) {
            File own = file("Android/data/com.gone/files/x." + end, 500, 30 * Leftovers.DAY);
            age("Android/data/com.gone", 30 * Leftovers.DAY);
            Leftovers.Sum s = clean(false);
            assertTrue(end, own.exists());
            assertEquals(end, Arrays.asList("com.gone"), s.kept);
            assertTrue(own.delete());
        }
    }

    @Test
    public void aDatabaseKeepsARemovedAppsFolderUnlessItIsInItsCache() throws IOException {
        for (String end : new String[] {"db", "db3", "sqlite", "sqlite3"}) {
            File own = file("Android/data/com.gone/files/x." + end, 500, 30 * Leftovers.DAY), other = file("Android/data/com.gone/files/engine.bin", 500, 30 * Leftovers.DAY);
            File cached = file("Android/data/com.lost/cache/x." + end, 500, 30 * Leftovers.DAY);
            age("Android/data", 30 * Leftovers.DAY);
            Leftovers.Sum s = clean(false);
            assertTrue(end, own.exists());
            assertTrue(end, other.exists());
            assertFalse(end, cached.exists());
            assertEquals(end, Arrays.asList("com.gone"), s.kept);
            assertTrue(own.delete());
        }
    }

    @Test
    public void androidInSmallLettersIsAndroid() throws IOException {
        File f = file("android/data/a/x.tmp", 50, 90 * Leftovers.DAY);
        assertEquals(0, clean(false).files());
        assertTrue(f.exists());
    }

    @Test
    public void aFolderInUseStays() throws IOException {
        File f = file("Android/data/com.gone/files/engine.bin", 500, Leftovers.HOUR);
        clean(false);
        assertTrue(f.exists());
    }

    @Test
    public void anAppThatIsBackKeepsItsFolder() throws IOException {
        File f = file("Android/data/com.gone/files/engine.bin", 500, 3 * Leftovers.DAY), other = file("Android/data/com.lost/files/engine.bin", 500, 3 * Leftovers.DAY);
        new File(folder.getRoot(), "Android/data/com.gone/files/empty").mkdirs();
        age("Android/data", 3 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        assertEquals(2, l.found.files());
        installed.add("com.gone");
        Leftovers.Sum s = l.delete(null);
        assertTrue(f.exists());
        assertTrue("its empty folders too", new File(folder.getRoot(), "Android/data/com.gone/files/empty").isDirectory());
        assertFalse(other.exists());
        assertEquals(1, s.files());
    }

    @Test
    public void aFolderFilledLatelyWithOldFilesStays() throws IOException {
        File f = file("Android/data/com.gone/files/deep/engine.bin", 500, 30 * Leftovers.DAY);
        age("Android/data/com.gone", 30 * Leftovers.DAY);
        assertTrue(f.getParentFile().setLastModified(NOW - Leftovers.HOUR));
        assertEquals(0, clean(false).files());
        assertTrue(f.exists());
        age("Android/data/com.gone", 30 * Leftovers.DAY);
        assertEquals(1, clean(false).files());
    }

    @Test
    public void thumbnails() throws IOException {
        File stale = file("Pictures/.thumbnails/12.jpg", 100, 0), used = file("Pictures/.thumbnails/77.jpg", 100, 0);
        File song = file("Music/.thumbnails/13.jpg", 100, 0), film = file("Movies/.thumbnails/5.jpg", 100, 0);
        File named = file("Pictures/.thumbnails/holiday.jpg", 100, 0), nomedia = file("Pictures/.thumbnails/.nomedia", 0, 0);
        File old = file("DCIM/.thumbnails/.thumbdata4--1967290299", 5_000, 400 * Leftovers.DAY);
        Leftovers.Sum s = clean(false);
        assertFalse(stale.exists());
        assertFalse(song.exists());
        assertFalse(old.exists());
        assertTrue(used.exists());
        assertTrue(film.exists());
        assertTrue(named.exists());
        assertTrue(nomedia.exists());
        assertEquals(3, s.files[Leftovers.THUMBS]);
        assertEquals("one question for all three folders", 1, askedForMedia);
    }

    @Test
    public void androidIsNotAskedForItsMediaWithoutNeed() throws IOException {
        file("Pictures/.thumbnails/.nomedia", 0, 0);
        file("Music/.thumbnails/cover.jpg", 10, 0);
        assertEquals(0, clean(false).files());
        assertEquals(0, askedForMedia);
    }

    @Test
    public void theOldThumbnailStoreNeedsNoMediaList() throws IOException {
        File old = file("DCIM/.thumbnails/.thumbdata4-1", 5_000, 400 * Leftovers.DAY), numbered = file("Pictures/.thumbnails/12.jpg", 100, 0);
        media = null;
        assertEquals(1, clean(false).files());
        assertFalse(old.exists());
        assertTrue(numbered.exists());
    }

    @Test
    public void theNewerLoggersFolder() throws IOException {
        File log = file("debuglogger/mobilelog/APLog_1/main_log", 4_000, 2 * Leftovers.DAY), modem = file("debuglogger/mdlog1/MDLog1_1/a.muxz", 4_000, 2 * Leftovers.DAY);
        File fresh = file("debuglogger/mobilelog/APLog_2/main_log", 4_000, Leftovers.HOUR);
        File unknown = file("debuglogger/config/filter.bin", 40, 90 * Leftovers.DAY), beside = file("debuglogger/notes", 40, 90 * Leftovers.DAY);
        File named = file("Documents/debuglogger/mobilelog/x", 40, 90 * Leftovers.DAY), temp = file("debuglogger/config/a.tmp", 40, 8 * Leftovers.DAY);
        Leftovers.Sum s = clean(false);
        for (File f : new File[] {log, modem, temp}) assertFalse(f.getPath(), f.exists());
        for (File f : new File[] {fresh, unknown, beside, named}) assertTrue(f.getPath(), f.exists());
        assertEquals(2, s.files[Leftovers.LOGS]);
        assertEquals("a temp file beside the logs, as ever", 1, s.files[Leftovers.TEMP]);
    }

    @Test
    public void anOrdinaryFileOfThatNameStays() throws IOException {
        File f = file("debuglogger", 40, 90 * Leftovers.DAY);
        assertEquals(0, clean(false).files());
        assertTrue(f.exists());
    }

    @Test
    public void noThumbnailGoesWhenAndroidDoesNotSayWhatThereIs() throws IOException {
        File stale = file("Pictures/.thumbnails/12.jpg", 100, 0);
        media = null;
        clean(false);
        assertTrue(stale.exists());
        media = new long[0];
        clean(false);
        assertTrue(stale.exists());
    }

    @Test
    public void logsTempAndTraces() throws IOException {
        File log = file("mtklog/mobilelog/APLog_1/main_log", 4_000, 2 * Leftovers.DAY), fresh = file("mtklog/mobilelog/APLog_2/main_log", 4_000, Leftovers.HOUR);
        File tmp = file("Download/save.tmp", 50, 8 * Leftovers.DAY), young = file("Download/save2.tmp", 50, 2 * Leftovers.DAY);
        File temp = file("Documents/x/OLD.TEMP", 50, 8 * Leftovers.DAY), inApp = file("Android/media/com.gone/a.tmp", 50, 90 * Leftovers.DAY);
        File mac = file("Pictures/.DS_Store", 6_000, 2 * Leftovers.HOUR), win = file("Pictures/Thumbs.db", 6_000, 2 * Leftovers.HOUR);
        Leftovers.Sum s = clean(false);
        for (File f : new File[] {log, tmp, temp, mac, win}) assertFalse(f.getPath(), f.exists());
        for (File f : new File[] {fresh, young, inApp}) assertTrue(f.getPath(), f.exists());
        assertEquals(1, s.files[Leftovers.LOGS]);
        assertEquals(2, s.files[Leftovers.TEMP]);
        assertEquals(2, s.files[Leftovers.TRACES]);
    }

    /** Everything people keep, however old, and names that only look like rubbish. */
    @Test
    public void ownFilesStay() throws IOException {
        String[] own = {"DCIM/Camera/a.jpg", "Download/book.pdf", "Download/app.apk", "Download/film.mkv.part", "Download/x.crdownload", "Documents/tmp", "Documents/temp/letter.odt",
                "Documents/notes.tmp.txt", "Music/a.mp3", "Pictures/Thumbs.db.jpg", "backup/data.db", "Download/.pending-1-a", "WhatsApp/Databases/msgstore.db.crypt14",
                "log.txt", "Movies/.nomedia", "Launcher/report.txt", "empty/.keep"};
        for (String o : own) file(o, 10, 900 * Leftovers.DAY);
        new File(folder.getRoot(), "empty folder").mkdirs();
        Leftovers.Sum s = clean(false);
        assertEquals(0, s.files());
        for (String o : own) assertTrue(o, new File(folder.getRoot(), o).exists());
        assertTrue(new File(folder.getRoot(), "empty folder").isDirectory());
    }

    @Test
    public void installersOnlyWhenAskedAndUsedUp() throws IOException {
        File apk = file("Download/a/Kestrel.apk", 1_000, 2 * Leftovers.DAY), elsewhere = file("Documents/Kestrel.apk", 1_000, 2 * Leftovers.DAY);
        assertEquals(0, clean(false).files());
        usedUp = false;
        assertEquals(0, clean(true).files());
        usedUp = true;
        assertEquals(1, clean(true).files[Leftovers.INSTALLERS]);
        assertFalse(apk.exists());
        assertTrue(elsewhere.exists());
    }

    @Test
    public void aFileThatChangedSinceIsLeftAlone() throws IOException {
        File a = file("Download/a.tmp", 50, 8 * Leftovers.DAY), b = file("Download/b.tmp", 50, 8 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        Files.write(a.toPath(), new byte[60]);
        b.setLastModified(NOW);
        assertEquals(0, l.delete(null).files());
        assertTrue(a.exists());
        assertTrue(b.exists());
    }

    @Test
    public void linksAreNeverFollowed() throws IOException {
        File outside = Files.createTempDirectory("outside").toFile(), victim = new File(outside, "x.tmp");
        Files.write(victim.toPath(), new byte[9]);
        victim.setLastModified(NOW - 90 * Leftovers.DAY);
        Files.createSymbolicLink(new File(folder.getRoot(), "link").toPath(), outside.toPath());
        new File(folder.getRoot(), "Android/data").mkdirs();
        Files.createSymbolicLink(new File(folder.getRoot(), "Android/data/com.gone").toPath(), outside.toPath());
        assertEquals(0, clean(true).files());
        assertTrue(victim.exists());
    }

    @Test
    public void theSearchSaysWhatItCouldNotLookAt() throws IOException {
        File outside = Files.createTempDirectory("outside").toFile();
        // At the top of the storage only the walk for loose files comes by, so the link is met once.
        Files.createSymbolicLink(new File(folder.getRoot(), "link").toPath(), outside.toPath());
        Leftovers l = finder().search(true);
        assertEquals(1, l.unseen);
        assertTrue(l.looked > 0);
        assertFalse(l.tooMany);
    }

    @Test
    public void aStoppedSearchDeletesNothing() throws IOException {
        File a = file("Download/a.tmp", 50, 8 * Leftovers.DAY);
        Leftovers l = finder();
        l.stop = true;
        Leftovers.Sum gone = l.search(true).delete(null);
        assertEquals(0, gone.files());
        assertTrue(gone.cut);
        assertFalse("stopped is not the same as too many", l.tooMany);
        assertTrue(a.exists());
    }

    /** A file that says it is this big but takes no room here. */
    private File hollow(String path, long bytes, long age) throws IOException {
        File f = file(path, 0, 0);
        try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "rw")) {
            r.setLength(bytes);
        }
        f.setLastModified(NOW - age);
        return f;
    }

    @Test
    public void bigFilesAreNamedAndStay() throws IOException {
        File[] films = new File[12];
        for (int k = 0; k < 12; k++) films[(k * 5) % 12] = hollow("Movies/" + k + ".mkv", Leftovers.BIG + (k * 5) % 12, 400 * Leftovers.DAY);
        hollow("Android/data/com.here/files/big.bin", Leftovers.BIG * 9, 400 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        assertEquals(10, l.big.size());
        for (int k = 0; k < 10; k++) assertEquals(films[11 - k], l.big.get(k).file);
        assertEquals("not counted", 0, l.found.files());
        assertEquals(0, l.delete(null).files());
        for (File f : films) assertTrue(f.exists());
    }

    @Test
    public void oldUnfinishedDownloadsAreNamedAndStay() throws IOException {
        File old = hollow("Download/film.mkv.crdownload", 2 << 20, 40 * Leftovers.DAY);
        hollow("Download/new.crdownload", 2 << 20, 5 * Leftovers.DAY);
        hollow("Download/small.part", 1_000, 40 * Leftovers.DAY);
        hollow("Download/book.pdf", 2 << 20, 40 * Leftovers.DAY);
        File tmp = hollow("Download/big.tmp", Leftovers.BIG, 40 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        assertEquals(1, l.big.size());
        assertEquals(old, l.big.get(0).file);
        assertTrue(Leftovers.isPart(old));
        l.delete(null);
        assertTrue(old.exists());
        assertFalse("a temp file goes as ever, and is not named", tmp.exists());
    }

    @Test
    public void anInstallerStaysWhenItsAppIsRemovedMeanwhile() throws IOException {
        File apk = file("Download/Kestrel.apk", 1_000, 2 * Leftovers.DAY);
        Leftovers l = finder().search(true);
        assertEquals(1, l.found.files());
        usedUp = false;
        assertEquals(0, l.delete(null).files());
        assertTrue(apk.exists());
    }

    @Test
    public void anAppThatComesBackInTheMiddleKeepsTheRest() throws IOException {
        for (int k = 0; k < 5; k++) file("Android/data/com.gone/files/" + k + ".bin", 10, 3 * Leftovers.DAY);
        age("Android/data", 3 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        l.askAgainNs = 0;
        int[] n = {0};
        Leftovers.Sum s = l.delete((f, kind) -> {
            if (++n[0] == 2) installed.add("com.gone");
        });
        assertEquals(2, s.files());
        assertEquals(3, new File(folder.getRoot(), "Android/data/com.gone/files").list().length);
    }

    @Test
    public void aFolderMadeMeanwhileStays() throws IOException {
        File old = file("Android/data/com.gone/files/deep/a.bin", 10, 3 * Leftovers.DAY);
        age("Android/data", 3 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        File fresh = new File(folder.getRoot(), "Android/data/com.gone/files/new");
        assertTrue(fresh.mkdirs());
        l.delete(null);
        assertTrue(fresh.isDirectory());
        assertFalse(old.getParentFile().exists());
    }

    @Test
    public void stopBetweenTheFolders() throws IOException {
        File f = file("Android/data/com.gone/files/deep/a.bin", 10, 3 * Leftovers.DAY);
        age("Android/data", 3 * Leftovers.DAY);
        Leftovers l = finder().search(false);
        Leftovers.Sum s = l.delete((x, kind) -> l.stop = true);
        assertTrue(s.cut);
        assertFalse(f.exists());
        assertTrue("its folder waits for the next cleanup", f.getParentFile().isDirectory());
    }

    @Test
    public void oneLimitForTheWholeSearch() throws IOException {
        for (int k = 0; k < 20; k++) file("Android/data/com.gone/files/" + k + ".bin", 10, 3 * Leftovers.DAY);
        age("Android/data", 3 * Leftovers.DAY);
        File tmp = file("Download/a.tmp", 50, 8 * Leftovers.DAY);
        for (boolean entries : new boolean[] {true, false}) {
            Leftovers l = finder();
            if (entries) l.maxEntries = 10;
            else l.maxItems = 10;
            l.search(true);
            assertTrue(l.tooMany);
            assertEquals("the folder stays whole", 0, l.delete(null).files());
            assertEquals(20, new File(folder.getRoot(), "Android/data/com.gone/files").list().length);
            assertTrue(tmp.exists());
        }
        assertEquals(21, clean(false).files());
    }

    @Test
    public void numbers() {
        assertEquals(123, Leftovers.number("123.jpg"));
        assertEquals(-1, Leftovers.number("12a.jpg"));
        assertEquals(-1, Leftovers.number(".jpg"));
        assertEquals(-1, Leftovers.number("-5.jpg"));
        assertEquals(-1, Leftovers.number("99999999999999999999.jpg"));
    }
}

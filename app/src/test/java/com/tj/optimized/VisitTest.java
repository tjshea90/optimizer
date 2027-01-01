package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/** One app's visit against a make-believe Settings that can be slow, odd or closed by the owner. */
public class VisitTest {
    /** Settings as the visit can find it: which page is up, and how long everything takes. */
    private static final class Settings {
        static final int NONE = 0, INFO = 1, DIALOG = 2, STORAGE = 3, HOME = 4;
        int page = NONE, coming = NONE;
        long comingAt, stopAt, clearAt;
        boolean running = true, stopped, full = true, rowBelow;
        int pageMs = 600, askMs = 200, stopMs = 300, storageMs = 500, computeMs = 400, clearMs = 300;
        boolean opens = true, dialogComes = true, comesBack, protectedApp, ignoresFirstRow, ignoresFirstForce, refusesFirst, turned, held;
        int refused;
        long storageAt;
        final List<Integer> did = new ArrayList<>();
        int storagePressed, forces, rows;

        void tick(long now) {
            if (coming != NONE && now >= comingAt) {
                page = coming;
                coming = NONE;
                if (page == STORAGE) storageAt = now;
            }
            if (stopAt > 0 && now >= stopAt) {
                stopAt = 0;
                stopped = !comesBack;
                running = comesBack;
            }
            if (clearAt > 0 && now >= clearAt) {
                clearAt = 0;
                full = false;
            }
        }

        Screen look(long now) {
            Screen s = new Screen();
            s.stopped = stopped;
            s.held = held && clearAt > 0;
            s.front = page == NONE ? Screen.OURS : page == HOME ? Screen.OTHER : Screen.SETTINGS;
            if (page == INFO) {
                s.page = true;
                s.force = running && !protectedApp ? Screen.ON : Screen.GREY;
                s.row = !rowBelow;
            } else if (page == DIALOG) {
                s.asks = true;
            } else if (page == STORAGE) {
                s.page = true;
                s.computing = now - storageAt < computeMs;
                s.clear = s.computing || !full || clearAt > 0 ? Screen.GREY : Screen.ON;
                if (clearAt > 0) s.computing = false;
                if (clearAt > 0) s.clear = Screen.ON;      // Android greys it only when the cache is gone
            }
            return s;
        }

        void go(int to, long when) {
            coming = to;
            comingAt = when;
        }

        void act(int what, long now) {
            if (what == Visit.NOTHING || what == Visit.END) return;
            did.add(what);
            switch (what) {
                case Visit.OPEN_PAGE:
                    if (opens) go(INFO, now + pageMs);
                    break;
                case Visit.PRESS_FORCE:
                    assertEquals("Force stop is pressed on App info only", INFO, page);
                    if (dialogComes && !(ignoresFirstForce && forces++ == 0)) go(DIALOG, now + askMs);
                    break;
                case Visit.PRESS_OK:
                    assertEquals("OK is pressed on the question only", DIALOG, page);
                    page = INFO;
                    stopAt = now + stopMs;
                    break;
                case Visit.PRESS_ROW:
                    assertEquals("the storage line is pressed on App info only", INFO, page);
                    if (!(ignoresFirstRow && rows++ == 0)) go(STORAGE, now + storageMs);
                    break;
                case Visit.SCROLL:
                    rowBelow = false;
                    break;
                case Visit.PRESS_CLEAR:
                    assertEquals("Clear cache is pressed on the storage page only", STORAGE, page);
                    if (clearAt == 0) clearAt = now + clearMs;
                    if (turned) {       // the page is built anew: its button stays on, whatever becomes of the cache
                        turned = false;
                        clearAt = 0;
                    }
                    break;
                default:
                    throw new AssertionError("unknown action " + what);
            }
        }
    }

    /** Runs the visit to its end, looking every 150 ms, and returns how long it took. */
    private static long run(Visit v, Settings s) {
        long now = 1_000;
        for (int i = 0; i < 2_000; i++, now += 150) {
            s.tick(now);
            float before = v.progress();
            int what = v.next(s.look(now), now);
            assertTrue("the ring never goes back", v.progress() >= before - .35f);
            if (s.refusesFirst && what != Visit.NOTHING && what != Visit.OPEN_PAGE && what != Visit.END && s.refused++ % 2 == 0) v.refused();
            else s.act(what, now);
            if (what == Visit.END) return now - 1_000;
        }
        throw new AssertionError("the visit never ended: " + s.did);
    }

    @Test
    public void sleepsAndClears() {
        Settings s = new Settings();
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.DONE, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertTrue(s.stopped);
        assertFalse(s.full);
        assertEquals(List.of(Visit.OPEN_PAGE, Visit.PRESS_FORCE, Visit.PRESS_OK, Visit.PRESS_ROW, Visit.PRESS_CLEAR), s.did);
        assertEquals("", v.why);
    }

    @Test
    public void onlyWhatWasAsked() {
        Settings s = new Settings();
        Visit v = new Visit(false, true);
        run(v, s);
        assertEquals(Visit.WAITING, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertFalse("an app that is only to be cleared is never stopped", s.stopped);
        assertFalse(s.did.contains(Visit.PRESS_FORCE));

        s = new Settings();
        v = new Visit(true, false);
        run(v, s);
        assertEquals(Visit.DONE, v.sleep);
        assertTrue("an app that is only to sleep keeps its cache", s.full);
        assertFalse(s.did.contains(Visit.PRESS_ROW));
    }

    @Test
    public void slowTabletIsWaitedFor() {
        Settings s = new Settings();
        s.pageMs = 6_000;
        s.askMs = 2_000;
        s.stopMs = 4_000;
        s.storageMs = 3_500;
        s.computeMs = 9_000;
        s.clearMs = 12_000;
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.DONE, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertEquals("nothing is pressed twice only because it is slow", 5, s.did.size());
    }

    @Test
    public void emptyCacheAndSleepingApp() {
        Settings s = new Settings();
        s.full = false;
        s.stopped = true;
        s.running = false;
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.ALREADY, v.sleep);
        assertEquals(Visit.ALREADY, v.cache);
        assertFalse(s.did.contains(Visit.PRESS_FORCE));
        assertFalse(s.did.contains(Visit.PRESS_CLEAR));
    }

    @Test
    public void rowFurtherDown() {
        Settings s = new Settings();
        s.rowBelow = true;
        Visit v = new Visit(false, true);
        run(v, s);
        assertEquals(Visit.DONE, v.cache);
        assertTrue(s.did.contains(Visit.SCROLL));
    }

    @Test
    public void lostPressesAreRepeatedOnce() {
        Settings s = new Settings();
        s.ignoresFirstForce = s.ignoresFirstRow = true;
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.DONE, v.sleep);
        assertEquals(Visit.DONE, v.cache);
    }

    @Test
    public void turnedWhileItClears() {
        Settings s = new Settings();
        s.turned = true;
        Visit v = new Visit(false, true);
        assertTrue(run(v, s) < 20_000);
        assertEquals(Visit.DONE, v.cache);
    }

    @Test
    public void waitsAsLongAsAndroidTunesAnApp() {
        Settings s = new Settings();
        s.held = true;
        s.clearMs = 200_000;
        Visit v = new Visit(false, true);
        run(v, s);
        assertEquals(Visit.DONE, v.cache);
        assertEquals("pressed once", 1, Collections.frequency(s.did, Visit.PRESS_CLEAR));
    }

    @Test
    public void whatCannotBeClearedIsNotCountedAgain() {
        assertEquals(72_000, Apps.rest(73_000, 72_000));
        assertEquals(72_000, Apps.rest(72_000, 72_000));
        assertEquals(0, Apps.rest(5, 0));
        long rest = Apps.rest(0, 10);
        assertEquals("the rest itself has gone", 0, rest);
        assertEquals("and what comes after it is new", 10, 10 - Apps.rest(10, rest));
    }

    @Test
    public void refusedPressesAreRepeatedSoon() {
        Settings s = new Settings();
        s.refusesFirst = true;
        Visit v = new Visit(true, true);
        long took = run(v, s);
        assertEquals(Visit.DONE, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertTrue("took " + took, took < 8_000);
    }

    @Test
    public void appThatCannotBeStoppedStillGetsItsCacheCleared() {
        Settings s = new Settings();
        s.protectedApp = true;
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.FAILED, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertFalse(v.why.isEmpty());
    }

    @Test
    public void appThatComesBackAtOnce() {
        Settings s = new Settings();
        s.comesBack = true;
        Visit v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.FAILED, v.sleep);
        assertEquals(Visit.DONE, v.cache);
        assertTrue(s.did.stream().filter(d -> d == Visit.PRESS_FORCE).count() <= 2);
    }

    @Test
    public void everythingEndsWhenSettingsDoesNothing() {
        Settings s = new Settings();
        s.opens = false;
        Visit v = new Visit(true, true);
        long took = run(v, s);
        assertEquals(Visit.FAILED, v.sleep);
        assertEquals(Visit.FAILED, v.cache);
        assertTrue(took <= 2 * Visit.PAGE_MS + 1_000);

        s = new Settings();
        s.dialogComes = false;
        v = new Visit(true, true);
        run(v, s);
        assertEquals(Visit.FAILED, v.sleep);
        assertEquals(Visit.DONE, v.cache);

        s = new Settings();
        s.storageMs = 1_000_000;
        v = new Visit(false, true);
        assertTrue(run(v, s) < 20_000);
        assertEquals(Visit.FAILED, v.cache);

        s = new Settings();
        s.computeMs = 1_000_000;
        v = new Visit(false, true);
        assertTrue(run(v, s) < 45_000);
        assertEquals(Visit.FAILED, v.cache);

        s = new Settings();
        s.clearMs = 10_000_000;
        v = new Visit(false, true);
        assertTrue(run(v, s) < 100_000);
        assertEquals(Visit.FAILED, v.cache);
    }

    /** Back on the storage page brings App info up again: that is the owner, and nothing more is pressed. */
    @Test
    public void backOnTheStoragePageEndsIt() {
        Settings s = new Settings();
        s.computeMs = 5_000;
        Visit v = new Visit(false, true);
        long now = 1_000;
        while (s.page != Settings.STORAGE) {
            s.tick(now);
            s.act(v.next(s.look(now), now), now);
            now += 150;
        }
        assertEquals(Visit.NOTHING, v.next(s.look(now), now));
        assertFalse(v.backedOut());
        s.page = Settings.INFO;
        assertEquals(Visit.END, v.next(s.look(now), now));
        assertTrue(v.backedOut());
    }

    /** Screens that are not the app's own page never get a press. */
    @Test
    public void neverPressesOnAnotherScreen() {
        Settings s = new Settings();
        Visit v = new Visit(true, true);
        long now = 1_000;
        assertEquals(Visit.OPEN_PAGE, v.next(s.look(now), now));
        s.page = Settings.HOME;
        for (int i = 0; i < 40; i++) {
            now += 150;
            assertEquals(Visit.NOTHING, v.next(s.look(now), now));
        }
        Screen wrong = new Screen();        // Settings, but another app's page
        wrong.front = Screen.SETTINGS;
        assertEquals(Visit.NOTHING, v.next(wrong, now + 100));
    }
}

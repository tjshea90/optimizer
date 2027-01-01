package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** The way to a browser's last button, against a make-believe browser that can be slow, changed, or closed by the owner. */
public class WipeTest {
    private static final String COOKIES = "Cookies and site data", CACHE = "Cached images and files", TABS = "Tabs", FORMS = "Autofill form data", SITES = "Site settings";

    private static final class Browser {
        static final int NONE = 0, WEB = 1, MENU = 2, LIST = 3, PAGE = 4, CHOICES = 5, WAIT = 6, OURS = 7, HOME = 8;
        final boolean range;
        int at = NONE, coming = -1;
        long comingAt;
        final Map<String, Boolean> boxes = new LinkedHashMap<>();
        boolean allTime;
        /** How many boxes fit on the screen, and the first of them. */
        int fits = 99, top;
        int lag = 300, clearMs = 1_500;
        boolean noMenu, noHistory, noDoor, otherPage, stubborn, unreadable, noAllTime, never, refusesClear, staysAway, lastSaysMore, listGone;
        int cleared, opensAt = WEB;
        long loadsFrom, loadsUntil, clearedAt;
        int opensIn = 2_000;
        final List<Integer> did = new ArrayList<>();

        Browser(boolean range) {
            this.range = range;
            allTime = !range;
            boxes.put(Wipe.THE_HISTORY, true);
            boxes.put(COOKIES, true);
            boxes.put(CACHE, true);
            boxes.put(SITES, false);
        }

        void go(int to, long when) {
            coming = to;
            comingAt = when;
        }

        Wipe.Sight look(long now) {
            if (coming >= 0 && now >= comingAt) {
                if (at == WAIT && coming == LIST) cleared++;
                at = coming;
                coming = -1;
            }
            Wipe.Sight s = new Wipe.Sight();
            s.front = at == NONE ? Wipe.Sight.NOBODY : at == OURS ? Wipe.Sight.OURS : at == HOME ? Wipe.Sight.OTHER : Wipe.Sight.BROWSER;
            s.menu = at == WEB && !noMenu;
            s.history = at == MENU && !noHistory;
            s.door = at == LIST && !noDoor && cleared == 0;
            s.list = at == LIST && !listGone;
            s.choices = at == CHOICES && !noAllTime;
            s.asks = at == WAIT;
            s.loading = now >= loadsFrom && now < loadsUntil;
            if (at == PAGE && !otherPage) {
                s.page = true;
                int i = 0;
                for (Map.Entry<String, Boolean> b : boxes.entrySet()) {
                    if (i >= top && i < top + fits) s.boxes.put(b.getKey(), unreadable && b.getKey().equals(COOKIES) ? null : b.getValue());
                    i++;
                }
                s.up = top > 0;
                s.down = top + fits < boxes.size();
                s.range = !range || top > 0 ? Wipe.Sight.NONE : allTime ? Wipe.Sight.ALL : Wipe.Sight.ELSE;
                s.last = boxes.containsValue(true) && !lastSaysMore;
            }
            return s;
        }

        void act(Wipe w, int what, long now) {
            if (what == Wipe.NOTHING || what == Wipe.END) return;
            did.add(what);
            switch (what) {
                case Wipe.LAUNCH: go(opensAt, now + opensIn); break;
                case Wipe.MENU: go(MENU, now + lag); break;
                case Wipe.HISTORY: go(LIST, now + lag); break;
                case Wipe.DOOR: go(PAGE, now + lag); break;
                case Wipe.BOX:
                    assertEquals(PAGE, at);
                    if (!stubborn) boxes.put(w.box, !boxes.get(w.box));
                    break;
                case Wipe.RANGE: go(CHOICES, now + lag); break;
                case Wipe.ALL_TIME: allTime = true; go(PAGE, now + lag); break;
                case Wipe.DOWN: top = Math.min(boxes.size() - fits, top + fits); break;
                case Wipe.UP: top = Math.max(0, top - fits); break;
                case Wipe.CLEAR:
                    clearedAt = now;
                    for (Map.Entry<String, Boolean> b : boxes.entrySet()) assertEquals("cleared with " + b, b.getKey().equals(Wipe.THE_HISTORY), b.getValue());
                    assertTrue("cleared for all time", allTime);
                    assertFalse("the button said something else", lastSaysMore);
                    if (refusesClear) {
                        w.refused();
                        break;
                    }
                    at = WAIT;
                    if (!never) go(LIST, now + clearMs);
                    break;
                case Wipe.CLOSE: go(WEB, now + lag); break;
                case Wipe.BACK: if (!staysAway) go(OURS, now + lag); break;
                default: throw new AssertionError("" + what);
            }
        }
    }

    private long took;

    private Wipe run(Browser b) {
        Wipe w = new Wipe(b.range);
        for (long now = 1_000; now < 400_000; now += 150) {
            int what = w.next(b.look(now), now);
            if (what == Wipe.END) {
                took = now - 1_000;
                return w;
            }
            b.act(w, what, now);
        }
        throw new AssertionError("it never ends, at " + w.step());
    }

    private void works(Browser b) {
        Wipe w = run(b);
        assertEquals(w.why, Visit.DONE, w.result);
        assertEquals(1, b.cleared);
        assertFalse(w.stuck);
        assertTrue("no login was touched", !b.boxes.get(COOKIES));
    }

    private void fails(Browser b, String step) {
        Wipe w = run(b);
        assertEquals(Visit.FAILED, w.result);
        assertEquals("its history was not erased, it ended at: " + step, w.why);
        assertFalse("the last button was pressed", b.did.contains(Wipe.CLEAR));
        assertEquals("nothing more is pressed, back it goes", Wipe.BACK, (int) b.did.get(b.did.size() - 1));
    }

    @Test
    public void braveFromTheFirstPageToTheLast() {
        Browser b = new Browser(true);
        works(b);
        assertEquals(List.of(Wipe.LAUNCH, Wipe.MENU, Wipe.HISTORY, Wipe.DOOR, Wipe.BOX, Wipe.BOX, Wipe.RANGE, Wipe.ALL_TIME, Wipe.CLEAR, Wipe.CLOSE, Wipe.BACK), b.did);
        assertTrue("" + took, took < 15_000);
    }

    @Test
    public void kestrelHasNoTimeRange() {
        Browser b = new Browser(false);
        works(b);
        assertFalse(b.did.contains(Wipe.RANGE));
    }

    @Test
    public void theBoxesAsTheyWereLeftLastTime() {
        Browser b = new Browser(true);
        b.boxes.put(COOKIES, false);
        b.boxes.put(CACHE, false);
        b.allTime = true;
        works(b);
        assertFalse(b.did.contains(Wipe.BOX));
    }

    @Test
    public void theHistoryIsTickedLast() {
        Browser b = new Browser(true);
        b.boxes.put(Wipe.THE_HISTORY, false);
        b.boxes.put(TABS, true);
        b.boxes.put(FORMS, true);
        works(b);
    }

    @Test
    public void aLongPageIsReadToItsEndAndOnceMore() {
        for (int fits = 1; fits < 7; fits++) {
            Browser b = new Browser(true);
            b.boxes.put(TABS, true);
            b.boxes.put(FORMS, true);
            b.boxes.put(SITES, true);
            b.fits = fits;
            works(b);
        }
    }

    @Test
    public void aTickedBoxThatStaysTicked() {
        Browser b = new Browser(true);
        b.stubborn = true;
        fails(b, "boxes");
    }

    @Test
    public void aBoxThatCannotBeRead() {
        Browser b = new Browser(true);
        b.unreadable = true;
        fails(b, "boxes");
    }

    @Test
    public void aBoxFurtherUpThatTicksItselfAgain() {
        Browser b = new Browser(false);
        b.boxes.put(TABS, true);
        b.fits = 2;             // the cookies are off the screen when they come back
        b.boxes.put(SITES, true);
        Wipe w = new Wipe(false);
        boolean done = false;
        for (long now = 1_000; now < 200_000; now += 150) {
            int what = w.next(b.look(now), now);
            if (what == Wipe.END) break;
            b.act(w, what, now);
            if (b.top >= 3 && !done) done = b.boxes.put(COOKIES, true) != null;
        }
        assertTrue(done);
        assertEquals(Visit.FAILED, w.result);
        assertFalse(b.did.contains(Wipe.CLEAR));
    }

    @Test
    public void everyPageThatDoesNotCome() {
        Browser b = new Browser(true);
        b.noMenu = true;
        fails(b, "open");
        b = new Browser(true);
        b.noHistory = true;     // a private window
        fails(b, "menu");
        b = new Browser(true);
        b.noDoor = true;
        fails(b, "history");
        b = new Browser(true);
        b.otherPage = true;
        fails(b, "page");
        b = new Browser(true);
        b.boxes.remove(Wipe.THE_HISTORY);
        fails(b, "page");
        b = new Browser(true);
        b.noAllTime = true;
        fails(b, "time range");
    }

    @Test
    public void aButtonThatSaysMore() {
        Browser b = new Browser(false);
        b.lastSaysMore = true;      // "Clear data, keep 2 sites"
        fails(b, "reading");
    }

    @Test
    public void aPageWithoutCookiesAndCacheIsNotTheOne() {
        Browser b = new Browser(true);
        b.boxes.remove(COOKIES);
        b.boxes.remove(SITES);
        fails(b, "reading");
    }

    @Test
    public void clearingThatNeverEnds() {
        Browser b = new Browser(true);
        b.never = true;
        Wipe w = run(b);
        assertEquals(Visit.FAILED, w.result);
        assertEquals("pressed once, never again", 1, b.did.stream().filter(d -> d == Wipe.CLEAR).count());
        assertTrue(took < 90_000);
        b = new Browser(true);
        b.refusesClear = true;
        assertEquals(Visit.FAILED, run(b).result);
    }

    @Test
    public void aHistoryPageThatHasClosedByItself() {
        Browser b = new Browser(true);
        b.listGone = true;
        works(b);
        assertFalse(b.did.contains(Wipe.CLOSE));
    }

    @Test
    public void aBrowserThatDoesNotMakeWay() {
        Browser b = new Browser(true);
        b.staysAway = true;
        Wipe w = run(b);
        assertTrue(w.stuck);
        assertEquals("erased all the same", Visit.DONE, w.result);
    }

    @Test
    public void slowPagesArePressedAgainButNotForever() {
        Browser b = new Browser(true);
        b.lag = 2_000;
        works(b);
        b = new Browser(true);
        b.lag = 30_000;
        fails(b, "menu");
    }

    @Test
    public void nothingIsPressedWhileSomethingElseIsInFront() {
        Wipe w = new Wipe(true);
        assertEquals(Wipe.LAUNCH, w.next(new Wipe.Sight(), 1_000));
        for (int front : new int[] {Wipe.Sight.NOBODY, Wipe.Sight.OURS, Wipe.Sight.OTHER}) {
            Wipe.Sight s = new Wipe.Sight();
            s.front = front;
            s.menu = s.history = s.door = true;
            assertEquals(Wipe.NOTHING, w.next(s, 2_000));
        }
    }

    @Test
    public void itStandsWhereItWasLeft() {
        for (int at : new int[] {Browser.LIST, Browser.PAGE}) {
            Browser b = new Browser(true);
            b.opensAt = at;
            works(b);
            assertFalse(b.did.contains(Wipe.MENU));
        }
    }

    @Test
    public void aPageThatIsLoadingIsWaitedForButNotForEver() {
        Browser b = new Browser(false);
        b.loadsUntil = 9_000;
        works(b);
        assertTrue("" + b.clearedAt, b.clearedAt >= 9_000 && b.clearedAt < 9_500);
        b = new Browser(false);         // its engine comes up late, and only then it says that it loads
        b.loadsFrom = 9_000;
        b.loadsUntil = 11_000;
        works(b);
        assertTrue("" + b.clearedAt, b.clearedAt >= 11_000 && b.clearedAt < 11_500);
        b = new Browser(false);         // it was running: nothing to wait for
        b.opensIn = 400;
        works(b);
        assertTrue("" + took, took < 10_000);
        b = new Browser(false);
        b.loadsUntil = Long.MAX_VALUE;
        works(b);
        assertTrue("" + took, took < 25_000);
    }

    @Test
    public void aQuestionOfItsOwnIsNotAnswered() {
        Wipe w = new Wipe(false);
        w.next(new Wipe.Sight(), 1_000);
        Wipe.Sight s = new Wipe.Sight();
        s.front = Wipe.Sight.BROWSER;
        s.asks = s.menu = true;
        long now = 2_000;
        int what;
        while ((what = w.next(s, now)) == Wipe.NOTHING) now += 150;
        assertEquals(Wipe.BACK, what);
        assertTrue("" + now, now < 7_000);
        assertEquals(Visit.FAILED, w.result);
        assertTrue(w.why, w.why.contains("question"));
    }

    @Test
    public void backMeansStop() {
        for (int page : new int[] {Browser.LIST, Browser.PAGE}) {
            Browser b = new Browser(true);
            b.lag = 1_000;
            Wipe w = new Wipe(true);
            long closed = 0;
            for (long now = 1_000; now < 60_000 && !w.backedOut; now += 150) {
                int what = w.next(b.look(now), now);
                assertTrue("it goes on", what != Wipe.END);
                b.act(w, what, now);
                if (closed == 0 && b.at == page) {
                    b.go(page == Browser.LIST ? Browser.WEB : Browser.LIST, now);
                    closed = now;
                }
                assertTrue(closed == 0 || now - closed < 2_000);
            }
            assertTrue(w.backedOut);
            assertFalse(b.did.contains(Wipe.CLEAR));
        }
    }

    @Test
    public void backBeforeThePageWasRead() {
        Browser b = new Browser(true);
        Wipe w = new Wipe(true);
        long closed = 0, now = 1_000;
        for (; now < 60_000 && !w.backedOut; now += 150) {
            Wipe.Sight s = b.look(now);
            if (b.at == Browser.PAGE) {         // up, but still empty; and Back at once
                s.page = s.last = false;
                s.boxes.clear();
                b.go(Browser.LIST, now);
                closed = now;
            }
            b.act(w, w.next(s, now), now);
        }
        assertTrue(w.backedOut && closed > 0 && now - closed < 2_000);
        assertEquals(1, java.util.Collections.frequency(b.did, Wipe.DOOR));
    }

    @Test
    public void theLastLookDecides() {
        Wipe.Sight s = new Wipe.Sight();
        s.front = Wipe.Sight.BROWSER;
        s.page = s.last = true;
        s.boxes.put(Wipe.THE_HISTORY, true);
        s.boxes.put(COOKIES, false);
        assertTrue(Wipe.onlyHistory(s));
        s.boxes.put(COOKIES, null);
        assertFalse(Wipe.onlyHistory(s));
        s.boxes.put(COOKIES, true);
        assertFalse(Wipe.onlyHistory(s));
        s.boxes.put(COOKIES, false);
        s.boxes.put(Wipe.THE_HISTORY, false);
        assertFalse(Wipe.onlyHistory(s));
        s.boxes.put(Wipe.THE_HISTORY, true);
        s.range = Wipe.Sight.ELSE;
        assertFalse(Wipe.onlyHistory(s));
        s.range = Wipe.Sight.ALL;
        s.asks = true;
        assertFalse(Wipe.onlyHistory(s));
    }
}

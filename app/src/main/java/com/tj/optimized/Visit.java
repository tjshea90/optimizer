package com.tj.optimized;

/**
 * One app's visit to its pages in Settings: App info, there "Force stop" and its OK, then "Storage & cache", there "Clear cache".
 * {@link #next} is asked again and again with what the screen shows now and answers with the one thing to do. It holds no Android, so
 * every path is tested on the computer (VisitTest). Every wait in here has an end, so a visit always ends.
 */
final class Visit {
    /** What to do now. */
    static final int NOTHING = 0, OPEN_PAGE = 1, PRESS_FORCE = 2, PRESS_OK = 3, PRESS_ROW = 4, SCROLL = 5, PRESS_CLEAR = 6, END = 7;
    /** How a part of the visit went. */
    static final int WAITING = 0, DONE = 1, ALREADY = 2, FAILED = 3;

    /** Settings starting cold took the real tablet 3.4 s; twice that and more, then the page is asked for once again. */
    static final long PAGE_MS = 9_000, GREY_MS = 2_500, ASK_MS = 9_000, STOP_MS = 8_000, STORAGE_MS = 12_000, COMPUTING_MS = 30_000,
            EMPTY_MS = 1_500, CLEARING_MS = 90_000, AGAIN_MS = 4_000, REFUSED_MS = 400, CLEAR_AGAIN_MS = 15_000;

    private static final int OPENING = 0, ASKED = 1, STOPPING = 2, TO_STORAGE = 3, CLEARING = 4, OVER = 5;

    final boolean wantSleep, wantCache;
    int sleep = WAITING, cache = WAITING;
    /** Why something failed, for the report. */
    String why = "";

    private int phase = OPENING;
    private long phaseAt, pageAt, greyAt, lastPress;
    private boolean storageSeen, backedOut, refused;
    private int opened, presses, scrolls;

    Visit(boolean wantSleep, boolean wantCache) {
        this.wantSleep = wantSleep;
        this.wantCache = wantCache;
    }

    /** How far the visit is, 0 to 1, for the ring on the screen. */
    float progress() {
        float steps = (wantSleep ? 2 : 0) + (wantCache ? 2 : 0) + 1, done = opened > 0 ? .5f : 0;
        if (pageAt > 0) done = 1;
        if (wantSleep) done += sleep != WAITING ? 2 : phase == ASKED ? .7f : phase == STOPPING ? 1.4f : 0;
        if (wantCache) done += cache != WAITING ? 2 : phase == TO_STORAGE ? .7f : phase == CLEARING ? 1.2f : 0;
        return Math.min(1, done / steps);
    }

    /** True from the moment the visit turns to the cache. */
    boolean atCache() {
        return wantCache && (!wantSleep || sleep != WAITING);
    }

    /** The page has been there. If it is gone later although nobody asked for that, the owner has left it. */
    boolean pageSeen() {
        return pageAt > 0;
    }

    /** Settings did not take the last press: it may be repeated soon. One that was taken is only repeated when nothing came of it for long. */
    void refused() {
        refused = true;
    }

    private boolean again(long now) {
        return presses < 3 && now - lastPress >= (refused ? REFUSED_MS : AGAIN_MS);
    }

    /** The owner pressed Back on the storage page: App info is in front again although the cache was not settled. */
    boolean backedOut() {
        return backedOut;
    }

    int next(Screen s, long now) {
        if (s.page && s.clear != Screen.NONE) storageSeen = true;
        else if (storageSeen && s.page && s.row && !s.asks && phase != OVER) {
            backedOut = true;
            return end();
        }
        switch (phase) {
            case OPENING: return opening(s, now);
            case ASKED: return asked(s, now);
            case STOPPING: return stopping(s, now);
            case TO_STORAGE: return toStorage(s, now);
            case CLEARING: return clearing(s, now);
            default: return END;
        }
    }

    private int go(int to, long now, int action) {
        phase = to;
        phaseAt = now;
        presses = 1;
        greyAt = 0;
        lastPress = now;
        refused = false;
        return action;
    }

    private int openPage(long now) {
        opened++;
        pageAt = 0;
        greyAt = 0;
        scrolls = 0;
        return go(OPENING, now, OPEN_PAGE);
    }

    private int end() {
        phase = OVER;
        return END;
    }

    private int opening(Screen s, long now) {
        if (opened == 0) return openPage(now);
        boolean page = s.front == Screen.SETTINGS && s.page && s.force != Screen.NONE && !s.asks;
        if (!page) {
            if (now - phaseAt < PAGE_MS) return NOTHING;
            if (opened < 2) return openPage(now);
            return giveUp("its page in Settings did not open");
        }
        if (pageAt == 0) pageAt = now;
        if (wantSleep && sleep == WAITING) {
            if (s.stopped) sleep = ALREADY;
            else if (s.force == Screen.ON) return go(ASKED, now, PRESS_FORCE);
            else {
                if (greyAt == 0) greyAt = now;
                if (now - greyAt < GREY_MS) return NOTHING;
                sleep = FAILED;
                why = "Android does not let this app be stopped";
            }
        }
        return onwards(s, now);
    }

    /** The app's page is in front and its sleep is settled: to the cache, or done. */
    private int onwards(Screen s, long now) {
        if (!wantCache || cache != WAITING) return end();
        if (s.row) return go(TO_STORAGE, now, PRESS_ROW);
        if (now - pageAt < 600 || now - lastPress < 400) return NOTHING;    // the page may still be filling in
        if (scrolls++ < 5) {
            lastPress = now;
            return SCROLL;
        }
        cache = FAILED;
        why = "no \"Storage\" line on its page in Settings";
        return end();
    }

    private int asked(Screen s, long now) {
        if (s.asks) return go(STOPPING, now, PRESS_OK);
        if (now - phaseAt >= ASK_MS) return sleepFailed("Android's question before a force stop did not come up", now);
        if (s.page && s.force == Screen.ON && again(now)) return repeat(now, PRESS_FORCE);
        return NOTHING;
    }

    private int repeat(long now, int action) {
        presses++;
        lastPress = now;
        refused = false;
        return action;
    }

    private int stopping(Screen s, long now) {
        if (s.stopped && !s.asks) {
            sleep = DONE;
            if (!wantCache) return end();
            phase = OPENING;        // the page of this app is still there
            phaseAt = now;
            pageAt = now - 600;
            return s.page && s.front == Screen.SETTINGS && s.force != Screen.NONE ? onwards(s, now) : NOTHING;
        }
        if (s.asks) {
            if (now - phaseAt >= STOP_MS) return sleepFailed("Android's question before a force stop stayed open", now);
            return again(now) ? repeat(now, PRESS_OK) : NOTHING;
        }
        if (now - phaseAt >= STOP_MS) return sleepFailed("it started again at once", now);
        return NOTHING;
    }

    /** The sleep did not work: the cache still gets its try, from a page opened anew (which also closes whatever is open). */
    private int sleepFailed(String reason, long now) {
        sleep = FAILED;
        why = reason;
        if (!wantCache) return end();
        opened = 1;
        return openPage(now);
    }

    private int toStorage(Screen s, long now) {
        if (s.front == Screen.SETTINGS && s.page && s.clear != Screen.NONE) {
            if (s.clear == Screen.ON) return go(CLEARING, now, PRESS_CLEAR);
            if (s.computing) {
                greyAt = 0;
                if (now - phaseAt < COMPUTING_MS) return NOTHING;
                return cacheFailed("Settings kept adding up its size");
            }
            if (greyAt == 0) greyAt = now;
            if (now - greyAt < EMPTY_MS) return NOTHING;
            cache = ALREADY;
            return end();
        }
        greyAt = 0;
        if (now - phaseAt >= STORAGE_MS) return cacheFailed("its storage page in Settings did not open");
        if (s.page && s.row && again(now)) return repeat(now, PRESS_ROW);
        return NOTHING;
    }

    private int clearing(Screen s, long now) {
        if (s.page && s.clear == Screen.GREY && !s.computing) {
            cache = DONE;
            return end();
        }
        if (now - phaseAt >= CLEARING_MS) return cacheFailed("clearing its cache took over a minute and a half");
        // Turning the tablet builds the page anew, and the new one does not know that its cache is being cleared. A second press does no harm.
        if (s.page && s.clear == Screen.ON && (refused ? again(now) : presses < 3 && now - lastPress >= CLEAR_AGAIN_MS)) return repeat(now, PRESS_CLEAR);
        return NOTHING;
    }

    private int cacheFailed(String reason) {
        cache = FAILED;
        why = reason;
        return end();
    }

    private int giveUp(String reason) {
        if (wantSleep && sleep == WAITING) sleep = FAILED;
        if (wantCache && cache == WAITING) cache = FAILED;
        why = reason;
        return end();
    }
}

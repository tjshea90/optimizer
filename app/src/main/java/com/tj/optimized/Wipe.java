package com.tj.optimized;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The way through a browser's own pages to its "Clear data" button: open it, its menu, "History", the page with the boxes, there only
 * "Browsing history" ticked and the time range at "All time", then the button. Built like {@link Visit}: {@link #next} gets what the screen shows
 * and answers with the one thing to do, and every path is tested on the computer (WipeTest).
 *
 * The one rule: the last button is pressed only when "Browsing history" was just read as the only ticked box of the whole page. So cookies and logins
 * are never touched, and the browser's question about important sites never comes up. Anything unknown, unreadable or too slow ends it there.
 */
final class Wipe {
    static final int NOTHING = 0, LAUNCH = 1, MENU = 2, HISTORY = 3, DOOR = 4, BOX = 5, RANGE = 6, ALL_TIME = 7, DOWN = 8, UP = 9, CLEAR = 10, CLOSE = 11, BACK = 12, END = 13;

    static final long OPEN_MS = 20_000, MENU_MS = 8_000, LIST_MS = 8_000, PAGE_MS = 12_000, BOXES_MS = 8_000, RANGE_MS = 8_000, READ_MS = 8_000, CLEAR_MS = 60_000,
            BACK_MS = 5_000, AGAIN_MS = 2_500, REFUSED_MS = 400, SETTLE_MS = 400, GONE_MS = 700, CLOSED_MS = 900, ASKS_MS = 4_000, LOAD_MS = 8_000, COLD_MS = 1_000;
    private static final int MOST = 30;

    /** What one look at the browser found. */
    static final class Sight {
        static final int NOBODY = 0, OURS = 1, BROWSER = 2, OTHER = 3;
        /** The time range on the page: none to be seen, "All time", or another one. */
        static final int NONE = 0, ALL = 1, ELSE = 2;

        int front;
        /** The button that opens the menu; "History" in the open menu; the button in the history that leads to the page with the boxes. */
        boolean menu, history, door;
        /** The page with the boxes is in front, with nothing over it. */
        boolean page;
        /** Its boxes on the screen by their names, "Browsing history" as {@link #THE_HISTORY}: ticked or not, null when that could not be read. */
        final Map<String, Boolean> boxes = new LinkedHashMap<>();
        int range;
        /** The open list of time ranges, with "All time" in it. */
        boolean choices;
        /** The page goes on below, or above. */
        boolean down, up;
        /** The last button is there, can be pressed and says what it has to say. */
        boolean last;
        /** A question or a "please wait" is up. */
        boolean asks;
        /** The browser's list of visited pages is still open. */
        boolean list;
        /** A page is still loading. */
        boolean loading;
    }

    static final String THE_HISTORY = "";

    private static final int OPENING = 0, TO_MENU = 1, TO_LIST = 2, TO_PAGE = 3, SETTING = 4, CHOOSING = 5, CHOSEN = 6, READING = 7, CLEARING = 8, CLOSING = 9, RETURNING = 10, OVER = 11;
    private static final String[] NAME = {"open", "menu", "history", "page", "boxes", "time range", "time range", "reading", "clear", "close", "back", "over"};

    /** Kestrel has no time range: it always clears everything. */
    private final boolean hasRange;
    /** In {@link Visit}'s words. */
    int result = Visit.WAITING;
    /** The step it failed in, for the report; never a word of what the browser showed. */
    String why = "";
    /** The browser did not make way for Optimized again. */
    boolean stuck;
    /** The owner has closed a page of the browser: that means stop. */
    boolean backedOut;
    /** The box to be pressed. */
    String box;

    private int phase = OPENING, presses, all;
    private long phaseAt, lastPress, goneAt, beforeAt, askedAt, loadingFrom;
    private boolean refused, launched;
    /** The browser took long to come up, so it was not running; a page was seen loading. */
    private boolean cold, loaded, through;
    private final Map<String, Boolean> read = new LinkedHashMap<>();
    private boolean allTime;

    Wipe(boolean hasRange) {
        this.hasRange = hasRange;
    }

    String step() {
        return NAME[phase];
    }

    /** From here on Optimized is meant to be in front. */
    boolean returning() {
        return phase >= RETURNING;
    }

    float progress() {
        return Math.min(1, phase / 10f);
    }

    void refused() {
        refused = true;
    }

    int next(Sight s, long now) {
        if (!launched) {
            launched = true;
            return go(OPENING, now, LAUNCH);
        }
        if (phase == OVER) return END;
        if (phase == RETURNING) return returning(s, now);
        if (now - phaseAt >= limit() || all > MOST) return fail(now);
        if (s.front != Sight.BROWSER) {
            goneAt = 0;
            return NOTHING;
        }
        if (phase == OPENING) cold = now - phaseAt >= COLD_MS;
        loaded |= s.loading;
        // A question of the browser's own, like one about its update, is only the owner's to answer.
        if (!s.asks || phase >= CLEARING) askedAt = 0;
        else if (askedAt == 0) askedAt = now;
        else if (now - askedAt >= ASKS_MS) {
            result = Visit.FAILED;
            why = "its history was not erased, because it shows a question of its own: open it once and answer that, then clean again";
            return back(now);
        }
        // A page that had been reached is closed again, and the one before it stands there: that was the owner's Back.
        through |= phase == TO_PAGE && !s.door;       // the list has made way, so the page was coming up
        boolean before = phase == TO_PAGE && (s.door ? through : s.menu) || phase >= SETTING && phase <= READING && !s.page && (s.door || s.list || s.menu);
        if (!before) beforeAt = 0;
        else if (beforeAt == 0) beforeAt = now;
        else if (now - beforeAt >= CLOSED_MS) {
            backedOut = true;
            return NOTHING;
        }
        switch (phase) {
            case OPENING:       // it can stand where it was left, in its history or on the very page
                if (s.page && s.boxes.containsKey(THE_HISTORY)) return go(SETTING, now, NOTHING);
                if (!s.page && s.door) return go(TO_PAGE, now, DOOR);
                return s.menu && !s.asks ? go(TO_MENU, now, MENU) : NOTHING;
            case TO_MENU: return s.history ? go(TO_LIST, now, HISTORY) : s.menu && !s.asks && again(now) ? repeat(now, MENU) : NOTHING;
            case TO_LIST: return s.door ? go(TO_PAGE, now, DOOR) : s.history && again(now) ? repeat(now, HISTORY) : NOTHING;
            case TO_PAGE:
                if (s.page && s.boxes.containsKey(THE_HISTORY)) return go(SETTING, now, NOTHING);
                return !s.page && s.door && again(now) ? repeat(now, DOOR) : NOTHING;
            case SETTING: return setting(s, now);
            case CHOOSING: return s.choices ? go(CHOSEN, now, ALL_TIME) : s.page && s.range == Sight.ELSE && again(now) ? repeat(now, RANGE) : NOTHING;
            case CHOSEN: return s.choices && again(now) ? repeat(now, ALL_TIME) : s.page && s.range == Sight.ALL ? go(SETTING, now, NOTHING) : NOTHING;
            case READING: return reading(s, now);
            case CLEARING: return clearing(s, now);
            default: return now - phaseAt >= SETTLE_MS ? back(now) : NOTHING;       // CLOSING
        }
    }

    private long limit() {
        switch (phase) {
            case OPENING: return OPEN_MS;
            case TO_MENU: return MENU_MS;
            case TO_LIST: return LIST_MS;
            case TO_PAGE: return PAGE_MS;
            case SETTING: return BOXES_MS;
            case CHOOSING: case CHOSEN: return RANGE_MS;
            case READING: return READ_MS + LOAD_MS;
            default: return CLEAR_MS;
        }
    }

    private int go(int to, long now, int action) {
        through = false;
        phase = to;
        phaseAt = now;
        presses = 1;
        refused = false;
        if (action != NOTHING) {
            lastPress = now;
            all++;
        }
        return action;
    }

    private int repeat(long now, int action) {
        presses++;
        all++;
        lastPress = now;
        refused = false;
        return action;
    }

    private boolean again(long now) {
        return presses < 3 && now - lastPress >= (refused ? REFUSED_MS : AGAIN_MS);
    }

    private int fail(long now) {
        if (result == Visit.WAITING) {
            result = Visit.FAILED;
            why = "its history was not erased, it ended at: " + NAME[phase];
        }
        return back(now);
    }

    private int back(long now) {
        return go(RETURNING, now, BACK);
    }

    /** Everything but the history is unticked and the history ticked, one press at a time, each read back; on the way down the whole page. */
    private int setting(Sight s, long now) {
        if (!s.page || s.asks) return NOTHING;
        String wrong = null;
        for (Map.Entry<String, Boolean> b : s.boxes.entrySet()) {
            if (b.getValue() == null) return NOTHING;       // it may still be filling in
            if (b.getValue() != b.getKey().equals(THE_HISTORY) && (wrong == null || wrong.equals(THE_HISTORY))) wrong = b.getKey();      // the history last
        }
        if (wrong != null) {
            if (!wrong.equals(box)) {
                box = wrong;
                return go(SETTING, now, BOX);
            }
            return again(now) ? repeat(now, BOX) : NOTHING;
        }
        box = null;
        if (now - lastPress < SETTLE_MS) return NOTHING;
        if (hasRange && s.range == Sight.ELSE) return go(CHOOSING, now, RANGE);
        if (s.down) return go(SETTING, now, DOWN);
        read.clear();
        allTime = !hasRange;
        return go(READING, now, NOTHING);
    }

    /** From the bottom to the top everything is read once more. Nothing is put right any more: a page that changes by itself is not understood. */
    private int reading(Sight s, long now) {
        if (!s.page || s.asks || now - phaseAt < SETTLE_MS || now - lastPress < SETTLE_MS) return NOTHING;
        for (Map.Entry<String, Boolean> b : s.boxes.entrySet()) {
            if (b.getValue() == null) return NOTHING;
            if (b.getValue() != b.getKey().equals(THE_HISTORY)) return fail(now);
            read.put(b.getKey(), b.getValue());
        }
        if (s.range == Sight.ELSE && hasRange) return fail(now);
        allTime |= s.range == Sight.ALL;
        if (s.up) return repeat(now, UP);
        if (!read.containsKey(THE_HISTORY) || !allTime || read.size() < 3) return fail(now);      // history, cookies and the cache are on every such page
        if (!s.last) return NOTHING;
        // Kestrel, just started, loads the page it was left on, and writes that down when it is through: cleared before, it would be on the list again.
        // It shows that it loads only once its engine is up, some seconds later.
        if (loadingFrom == 0) loadingFrom = now;
        return (s.loading || cold && !loaded && !hasRange) && now - loadingFrom < LOAD_MS ? NOTHING : go(CLEARING, now, CLEAR);
    }

    /** Asked once more with a look of its own, right before the last button is pressed: is all that can be seen as it has to be? */
    static boolean onlyHistory(Sight s) {
        if (s.front != Sight.BROWSER || !s.page || s.asks || !s.last || s.range == Sight.ELSE || s.boxes.isEmpty()) return false;
        for (Map.Entry<String, Boolean> b : s.boxes.entrySet()) if (b.getValue() == null || b.getValue() != b.getKey().equals(THE_HISTORY)) return false;
        return true;
    }

    private int clearing(Sight s, long now) {
        if (refused) return fail(now);
        if (s.page || s.asks || s.choices) {
            goneAt = 0;
            return NOTHING;
        }
        if (goneAt == 0) goneAt = now;
        if (now - goneAt < GONE_MS) return NOTHING;
        result = Visit.DONE;
        return s.list ? go(CLOSING, now, CLOSE) : back(now);
    }

    private int returning(Sight s, long now) {
        if (s.front == Sight.OURS) {
            phase = OVER;
            return END;
        }
        if (now - phaseAt < BACK_MS) return NOTHING;
        stuck = true;
        phase = OVER;
        return END;
    }
}

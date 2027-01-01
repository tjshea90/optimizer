package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.TimeZone;
import org.junit.Test;

public class UseTest {
    private static final long NOW = 1_798_570_000_000L, DAY = Use.DAY_MS;      // 2026-12-29, evening in Europe, noon in New York

    private static Use use(long opened, long background, long bytes) {
        Use u = new Use();
        u.opened = opened;
        u.background = background;
        u.bytes = bytes;
        return u;
    }

    @Test
    public void busyAndNotOpenedForAWeekIsWorthAThought() {
        assertTrue(use(NOW - 9 * DAY, 3_600_000, 0).unused(NOW, NOW - 90 * DAY));
        assertTrue(use(NOW - 9 * DAY, 0, 34_000_000).unused(NOW, NOW - 90 * DAY));
        assertTrue("never opened since it was installed", use(0, 3_600_000, 0).unused(NOW, NOW - 8 * DAY));
    }

    @Test
    public void whatIsUsedOrQuietIsNot() {
        assertFalse("opened the day before yesterday", use(NOW - 2 * DAY, 3_600_000, 34_000_000).unused(NOW, NOW - 90 * DAY));
        assertFalse("quiet", use(NOW - 60 * DAY, 0, 0).unused(NOW, NOW - 90 * DAY));
        assertFalse("nearly quiet", use(NOW - 60 * DAY, 120_000, 40_000).unused(NOW, NOW - 90 * DAY));
        assertFalse("installed yesterday", use(0, 3_600_000, 34_000_000).unused(NOW, NOW - DAY));
    }

    @Test
    public void forgottenAfterSixtyDays() {
        assertTrue(use(NOW - 60 * DAY, 0, 0).forgotten(NOW, NOW - 90 * DAY));
        assertFalse(use(NOW - 59 * DAY, 0, 0).forgotten(NOW, NOW - 90 * DAY));
        assertTrue("never opened", use(0, 0, 0).forgotten(NOW, NOW - 61 * DAY));
        assertFalse("installed yesterday", use(0, 0, 0).forgotten(NOW, NOW - DAY));
        assertFalse("removed this moment", use(0, 0, 0).forgotten(NOW, Long.MAX_VALUE));
    }

    /** Apps asks for the install date only when the answer without one is yes. */
    @Test
    public void anInstallDateNeverTurnsNoIntoYes() {
        long[] times = {0, NOW - 90 * DAY, NOW - 60 * DAY, NOW - 59 * DAY, NOW - 7 * DAY, NOW - 2 * DAY, NOW, Long.MAX_VALUE};
        for (long opened : times) for (long background : new long[] {0, 3_600_000}) {
            Use u = use(opened == Long.MAX_VALUE ? NOW : opened, background, 0);
            for (long installed : times) {
                if (!u.unused(NOW, 0)) assertFalse(u.unused(NOW, installed));
                if (!u.forgotten(NOW, 0)) assertFalse(u.forgotten(NOW, installed));
            }
        }
    }

    @Test
    public void daysAreCountedByTheCalendar() {
        TimeZone was = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
            long midnight = 1_798_520_400_000L;     // 2026-12-29, 0:00 in New York
            assertEquals(0, Use.daysAgo(midnight, midnight + 3_600_000));
            assertEquals(1, Use.daysAgo(midnight - 60_000, midnight + 60_000));
            assertEquals(7, Use.daysAgo(midnight - 6 * DAY - 60_000, midnight));
            assertEquals("a clock that was set back", 0, Use.daysAgo(midnight + DAY, midnight));
            assertEquals("nobody knows", -1, Use.daysAgo(0, midnight));
        } finally {
            TimeZone.setDefault(was);
        }
    }
}

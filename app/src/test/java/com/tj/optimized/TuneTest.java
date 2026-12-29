package com.tj.optimized;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TuneTest {
    private static final long NOW = 1_798_570_000_000L, HOUR = 3_600_000, DAY = 24 * HOUR;

    @Test
    public void aNewlyTickedAppIsDueOnceItHasBeenOpened() {
        assertTrue(Tune.due(NOW, NOW - 9 * DAY, NOW - DAY, true, 0, false));
        assertFalse("not opened since it was installed", Tune.due(NOW, NOW - 9 * DAY, 0, true, 0, false));
        assertFalse("not opened since its update", Tune.due(NOW, NOW - DAY, NOW - 2 * DAY, true, NOW - 9 * DAY, false));
        assertTrue("nobody may know whether it was opened: ask", Tune.due(NOW, NOW - DAY, 0, false, 0, false));
    }

    @Test
    public void aTunedAppIsLeftInPeaceForADay() {
        assertFalse(Tune.due(NOW, NOW - 9 * DAY, NOW - HOUR, true, NOW - 3 * HOUR, true));
        assertTrue("more of it has been used meanwhile, Android decides", Tune.due(NOW, NOW - 9 * DAY, NOW - HOUR, true, NOW - 25 * HOUR, true));
        assertTrue("tuned by Android, never by this app", Tune.due(NOW, NOW - 9 * DAY, NOW - HOUR, true, 0, true));
        assertTrue("updated since", Tune.due(NOW, NOW - 2 * HOUR, NOW - HOUR, true, NOW - 3 * HOUR, false));
        assertTrue("the clock was set back", Tune.due(NOW, NOW - 9 * DAY, NOW - HOUR, true, NOW + DAY, true));
    }
}

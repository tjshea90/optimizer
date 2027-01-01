package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

    @Test
    public void whatAnInstallLeavesBehindIsNotTuned() throws IOException {
        File app = Files.createTempDirectory("app").toFile(), apk = new File(app, "base.apk"), oat = new File(app, "oat/arm/base.odex");
        assertEquals("no such file", Tune.UNKNOWN, Tune.state(apk));
        assertTrue(oat.getParentFile().mkdirs());
        assertEquals("Android writes this at every install, and compiles nothing", Tune.PLAIN, says(apk, oat, "speed-profile"));
        assertEquals(Tune.PLAIN, says(apk, oat, "quicken"));
        assertEquals("compiled whole", Tune.TUNED, says(apk, oat, "speed"));
    }

    private static int says(File apk, File oat, String filter) throws IOException {
        Files.write(oat.toPath(), ("\177ELF...classpath\0PCL[]\0compiler-filter\0" + filter + "\0concurrent-copying\0true\0").getBytes(StandardCharsets.ISO_8859_1));
        return Tune.state(apk);
    }

    /** Runs on this computer what would be Android's command on the tablet. */
    private static int hear(long patience, String command) {
        java.util.Timer t = new java.util.Timer(true);
        return Tune.hear(new ProcessBuilder("/bin/sh", "-c", command), new Tune.Clock() {
            private java.util.TimerTask last;

            @Override
            public void in(long ms, Runnable r) {
                t.schedule(last = new java.util.TimerTask() {
                    @Override
                    public void run() {
                        r.run();
                    }
                }, ms);
            }

            @Override
            public void not(Runnable r) {
                last.cancel();
            }
        }, patience);
    }

    @Test(timeout = 20_000)
    public void aCommandThatHangsIsGivenUp() {
        assertEquals(Tune.DONE, hear(10_000, "echo Success"));
        assertEquals(Tune.REFUSED, hear(10_000, "echo Failure: no"));
        assertEquals(Tune.REFUSED, hear(10_000, "exit 1"));
        assertEquals(Tune.LATE, hear(200, "exec sleep 60"));
        assertEquals("no such command", Tune.REFUSED, Tune.hear(new ProcessBuilder("/no/such/command"), null, 1));
    }

    @Test
    public void afterALateAnswerItCanStillBeUndone() {
        assertTrue(Tune.notOurs(Tune.REFUSED, false));
        assertTrue("it said yes, but there was nothing to go by", Tune.notOurs(Tune.DONE, false));
        assertFalse("Android may still finish it", Tune.notOurs(Tune.LATE, false));
        assertFalse("tuned before: what was noted stays", Tune.notOurs(Tune.REFUSED, true));
    }
}

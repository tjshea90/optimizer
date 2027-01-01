package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;
import org.junit.Test;

public class KeepTest {
    private static Keep.Facts tablet() {
        Keep.Facts f = new Keep.Facts();
        f.self = "com.tj.optimized";
        f.home.add("com.other.home");
        f.keyboards.add("app.swoop.keyboard");
        f.access.addAll(Keep.packagesIn("com.tj.launcher/com.tj.launcher.Sleeper:com.reader/.Voice"));
        f.admins.add("com.find.tablet");
        f.web = "org.other.webview";
        f.wallpaper = "com.moving.picture";
        f.assistants.add("com.listens.always");
        return f;
    }

    private static int reason(String app) {
        return Keep.reason(app, 10123, false, tablet());
    }

    @Test
    public void whatTheTabletNeedsStaysAwake() {
        assertEquals(Keep.SELF, reason("com.tj.optimized"));
        assertEquals(Keep.HOME, reason("com.tj.launcher"));
        assertEquals(Keep.HOME, reason("com.other.home"));
        assertEquals(Keep.KEYBOARD, reason("app.swoop.keyboard"));
        assertEquals(Keep.ACCESS, reason("com.reader"));
        assertEquals(Keep.ADMIN, reason("com.find.tablet"));
        assertEquals(Keep.SYSTEM, reason("com.android.webview"));
        assertEquals(Keep.WEB, reason("org.other.webview"));
        assertEquals(Keep.WALLPAPER, reason("com.moving.picture"));
        assertEquals(Keep.ASSISTANT, reason("com.listens.always"));
        assertEquals(Keep.SYSTEM, reason("com.android.systemui"));
        assertEquals(Keep.SYSTEM, reason("com.android.providers.media"));
        assertEquals(Keep.SYSTEM, Keep.reason("some.vendor.thing", 1000, false, tablet()));
        assertEquals(Keep.SYSTEM, Keep.reason("some.vendor.thing", 10044, true, tablet()));
        assertEquals(Keep.FREE, reason("com.brave.browser"));
        assertEquals(Keep.FREE, reason("org.videolan.vlc"));
    }

    @Test
    public void theLauncherIsKeptEvenWhenItIsNotTheHomeScreenNow() {
        assertEquals(Keep.HOME, Keep.reason("com.tj.launcher", 10100, false, new Keep.Facts()));
    }

    @Test
    public void browsers() {
        assertTrue(Keep.isBrowserToClear("app.kestrel.browser"));
        assertTrue(Keep.isBrowserToClear("app.kestrel.browser.gecko"));
        assertTrue(Keep.isBrowserToClear("com.brave.browser"));
        assertTrue(Keep.isBrowserToClear("com.brave.browser_beta"));
        assertFalse(Keep.isBrowserToClear("app.kestrel.courier"));
        assertFalse(Keep.isBrowserToClear("com.brave.browserish"));
    }

    @Test
    public void historyIsErasedInBrowsersOfExactlyTheseNames() {
        assertTrue(Keep.isBrave("com.brave.browser") && Keep.isBrave("com.brave.browser_beta") && Keep.isBrave("com.brave.browser_nightly"));
        assertTrue(Keep.isKestrel("app.kestrel.browser") && Keep.isKestrel("app.kestrel.browser.gecko"));
        for (String app : new String[] {"com.brave.browser_other", "app.kestrel.browser.gecko.debug", "app.kestrel.courier", "com.android.chrome", ""}) {
            assertFalse(app, Keep.isBrave(app) || Keep.isKestrel(app));
        }
    }

    @Test
    public void accessibilityList() {
        assertEquals(Set.of("com.tj.launcher", "a.b"), Keep.packagesIn("com.tj.launcher/.Sleeper:a.b/c.D"));
        assertTrue(Keep.packagesIn(null).isEmpty());
        assertTrue(Keep.packagesIn("").isEmpty());
        String c = "com.tj.optimized.PressService";
        assertTrue(Keep.names("x/.Y:com.tj.optimized/.PressService", "com.tj.optimized", c));
        assertTrue(Keep.names("com.tj.optimized/com.tj.optimized.PressService:x/.Y", "com.tj.optimized", c));
        assertFalse(Keep.names("com.tj.optimized2/com.tj.optimized.PressService", "com.tj.optimized", c));
        assertFalse(Keep.names(null, "com.tj.optimized", c));
    }

    @Test
    public void whatIsClearedFromTheStart() {
        for (String app : new String[] {"com.brave.browser", "app.kestrel.browser.gecko", "com.google.android.apps.nbu.files", "com.alphainventor.filemanager", "org.videolan.vlc",
                "com.mxtech.videoplayer.ad", "com.mxtech.videoplayer.pro"}) assertTrue(app, Keep.isClearedFromStart(app));
        for (String app : new String[] {"com.android.documentsui", "com.google.android.apps.photos", "org.videolan.vlc.beta", "com.tj.launcher"}) assertFalse(app, Keep.isClearedFromStart(app));
        assertFalse("only browsers are treated as browsers", Keep.isBrowserToClear("org.videolan.vlc"));
    }
}

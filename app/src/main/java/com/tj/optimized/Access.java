package com.tj.optimized;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * The accessibility service that presses the buttons in Settings: is it on, and may this app switch it on by itself?
 * With the permission WRITE_SECURE_SETTINGS (one adb command, once) it is on only while a cleanup runs. Without it the owner switches it on
 * in Android's settings and it stays on, asleep until the button is pressed.
 */
final class Access {
    private Access() {}

    private static String list(Context c) {
        return Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    }

    /** Does Android's list name the service? */
    static boolean listed(Context c) {
        return Keep.names(list(c), c.getPackageName(), PressService.class.getName());
    }

    /**
     * The mark that the service was only borrowed has outlived its entry: this app was ended between taking itself out and noting it. It goes, or the
     * service would take itself out again after the owner has switched it on by hand.
     */
    static void tidy(Context c) {
        Choice choice = new Choice(c);
        if (choice.borrowed() && !Run.isWorking() && !listed(c)) choice.setBorrowed(false);
    }

    static boolean isOn(Context c) {
        return listed(c)
                && Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
    }

    static boolean canSwitch(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean canPress(Context c) {
        return isOn(c) || canSwitch(c);
    }

    /**
     * Adds the service to Android's list. Every other entry, the launcher's above all, keeps its place and its spelling. The list is read
     * back, and written once more if another app changed it at the same moment. (Taking the service out again is left to Android itself:
     * {@link android.accessibilityservice.AccessibilityService#disableSelf}.)
     * An entry that is there already is the owner's, or marked from before: it is never marked now.
     */
    static boolean switchOn(Context c) {
        String mine = c.getPackageName() + "/" + PressService.class.getName();
        try {
            if (!listed(c)) new Choice(c).setBorrowed(true);
            for (int i = 0; i < 2 && !isOn(c); i++) {
                String now = list(c);
                if (!Keep.names(now, c.getPackageName(), PressService.class.getName())) {
                    Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                            now == null || now.isEmpty() ? mine : now + ":" + mine);
                }
                Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            }
        } catch (RuntimeException e) {
            tidyUp(c);
            return false;       // the permission was taken back
        }
        tidyUp(c);
        return isOn(c);
    }

    private static void tidyUp(Context c) {
        if (!listed(c)) new Choice(c).setBorrowed(false);       // it did not get onto the list, so there is nothing to take out
    }
}

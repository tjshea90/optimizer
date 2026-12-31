package com.tj.optimized;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

/**
 * Everything that can be pasted: Android's own clipboard, which holds one copy, and what the owner's keyboard Swoop keeps for itself (the copies of the
 * last hour, the pinned ones, and the newest one above its keys). Only Swoop can empty its own, so it is told to, and says whether anything is left.
 * No copied text comes back, and nothing listens between two cleanups. Main thread.
 */
final class Clip {
    /** What can still be pasted: not known yet, nothing, something; or Swoop is too old to be told, did not answer, or sleeps and was not asked. */
    static final int ASKING = 0, GONE = 1, HERE = 2, OLD = 3, SILENT = 4, ASLEEP = 5;
    static final String[] WORD = {"not known yet", "nothing left", "still holds copies", "is an older version, which can't be told", "did not answer", "is asleep"};

    /** Android ends a receiver after ten seconds; a keyboard that is running answers in a few hundredths of one. */
    private static final long PATIENCE = 8_000;

    private static final String SWOOP = "app.swoop.keyboard";
    private static final ComponentName EAR = new ComponentName(SWOOP, SWOOP + ".CopiesReceiver");
    /** What Swoop's CopiesReceiver hears, and what it answers: no copies, or some. */
    private static final String ERASE = SWOOP + ".ERASE_COPIES", LOOK = SWOOP + ".LOOK_FOR_COPIES", FROM = "from";
    private static final int NOBODY = 0, NONE = 1, SOME = 2;

    /** The kind of the blank clip: no app knows it, so none takes it for text, a link or a picture. */
    private static final String BLANK = "application/x-nothing";

    private Clip() {}

    interface Told {
        void swoop(int left);
    }

    /**
     * Empties Android's clipboard: a blank clip takes the place of the copy, not "no clip". Brave, and web pages inside other apps, keep the last copy they pasted in their own
     * memory and look whether it is still the newest only when there is a clip to look at: with none they went on pasting the old one (docs/CLIPBOARD.md). The blank one pastes nothing.
     */
    static void clear(Context c) {
        ClipboardManager m = c.getSystemService(ClipboardManager.class);
        try {
            m.setPrimaryClip(new ClipData("", new String[] {BLANK}, new ClipData.Item("")));
        } catch (RuntimeException e) {
            try {
                m.clearPrimaryClip();
            } catch (RuntimeException f) {
                // holds() tells
            }
        }
    }

    /** Is there a copy on Android's clipboard? Android answers only the app in front; to any other it looks empty. */
    static boolean holds(Context c) {
        try {
            ClipDescription d = c.getSystemService(ClipboardManager.class).getPrimaryClipDescription();
            return d != null && !d.hasMimeType(BLANK);
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Both together. */
    static int left(boolean android, int swoop) {
        return android ? HERE : swoop;
    }

    /** Is Swoop put to sleep? Only the order to erase wakes it, never a question. */
    static boolean asleep(Context c) {
        ApplicationInfo a = swoop(c);
        return a != null && (a.flags & ApplicationInfo.FLAG_STOPPED) != 0;
    }

    private static ApplicationInfo swoop(Context c) {
        try {
            ApplicationInfo a = c.getPackageManager().getApplicationInfo(SWOOP, 0);
            return a.enabled ? a : null;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /**
     * Tells Swoop to erase every copy it has, or only asks whether it has any. The answer comes exactly once, at once when there is nobody to ask.
     * Android does not tell a receiver who sent something, so a {@link PendingIntent} goes along: that one Android vouches for.
     */
    static void swoop(Context c, boolean erase, Told told) {
        if (swoop(c) == null) {
            told.swoop(GONE);
            return;
        }
        try {
            c.getPackageManager().getReceiverInfo(EAR, 0);
        } catch (PackageManager.NameNotFoundException e) {
            told.swoop(OLD);
            return;
        }
        if (!erase && asleep(c)) {
            told.swoop(ASLEEP);
            return;
        }
        Runnable[] late = new Runnable[1];
        boolean[] over = new boolean[1];
        Told once = left -> {
            if (over[0]) return;
            over[0] = true;
            Run.MAIN.removeCallbacks(late[0]);
            told.swoop(left);
        };
        late[0] = () -> once.swoop(SILENT);
        Run.MAIN.postDelayed(late[0], PATIENCE);
        try {
            PendingIntent me = PendingIntent.getBroadcast(c, 0, new Intent().setPackage(c.getPackageName()), PendingIntent.FLAG_IMMUTABLE);
            Intent i = new Intent(erase ? ERASE : LOOK).setComponent(EAR).putExtra(FROM, me)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND | (erase ? Intent.FLAG_INCLUDE_STOPPED_PACKAGES : 0));
            c.sendOrderedBroadcast(i, null, new BroadcastReceiver() {
                @Override
                public void onReceive(Context x, Intent y) {
                    once.swoop(meaning(getResultCode()));
                }
            }, Run.MAIN, NOBODY, null, null);
        } catch (RuntimeException e) {
            once.swoop(SILENT);
        }
    }

    static int meaning(int answer) {
        return answer == NONE ? GONE : answer == SOME ? HERE : SILENT;
    }
}

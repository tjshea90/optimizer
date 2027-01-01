package com.tj.optimized;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.util.List;

/** The home screen: the button, what it would clean, and what it has cleaned. The pages in Settings open and close on top of it. */
public final class MainActivity extends Activity implements Run.Listener, Run.Host, Dash.Taps {
    private Dash dash;
    private Now now;
    /** Only while this screen is open: a copy that comes in makes "Empty" or "Emptied" untrue. */
    private final ClipboardManager.OnPrimaryClipChangedListener copied = this::lookAtClipboard;

    /** The screen in front, if it is this one; and who waits for it to be there again. */
    private static volatile MainActivity front;
    private static Runnable waiting;
    /** A page of Settings was asked for since this screen was last in front: it can be on its way still. */
    private boolean opened;
    /** A browser is open for its history to be erased. Its task is not this one, so this one is not in front, and that is right. */
    private volatile boolean visiting;
    private int task;
    /** This Android marks the task in front, as Android 10 does: seen when the button was pressed, with this screen surely in front. */
    private volatile boolean tellsAll;
    /** When the button was pressed. */
    private volatile long since = Long.MAX_VALUE;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        task = getTaskId();
        dash = new Dash(this, this);
        setContentView(dash);
    }

    /** The launcher's icon, or {@link #comeBack}: everything on top of this screen is closed. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Access.tidy(this);
        getSystemService(ClipboardManager.class).addPrimaryClipChangedListener(copied);
        if (Run.current != null) {
            Run.current.add(this);
            dash.show(Run.current, false);
        } else look();
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = this;
        boolean was = opened;
        opened = false;
        overridePendingTransition(0, 0);
        Runnable w = waiting;
        waiting = null;
        if (w != null) dash.post(w);        // after this screen has been drawn below the cover
        else if (was && Run.isWorking()) Run.current.pageClosed();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) lookAtClipboard();
    }

    private void lookAtClipboard() {
        if (now != null) now.readClip(this, n -> dash.show(n, false));
        else if (Run.current != null) Run.current.lookAtClipboard();
    }

    /** Back while it cleans means stop, not away. */
    @Override
    public void onBackPressed() {
        if (Run.isWorking()) Run.current.stop();
        else super.onBackPressed();
    }

    /** Home, before the first page of Settings is there. (The pages are opened with NO_USER_ACTION, so they do not count as leaving.) */
    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Run.isWorking()) Run.current.ownerLeft();
    }

    @Override
    protected void onPause() {
        if (front == this) front = null;
        super.onPause();
    }

    @Override
    protected void onStop() {
        getSystemService(ClipboardManager.class).removePrimaryClipChangedListener(copied);
        if (now != null) now.stop();
        now = null;
        if (Run.current != null) {
            Run.current.remove(this);       // nothing is drawn while this screen cannot be seen; onStart listens again
            if (Run.current.state == Run.OVER) {        // a result stays until the owner has left it
                Run.current.stopTuning();
                Run.current = null;
            }
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (Run.current != null) Run.current.remove(this);
        super.onDestroy();
    }

    static boolean isFront() {
        return front != null;
    }

    /** Does Android tell this app what is on the clipboard? Only the window with the focus may look; to all others it seems empty. */
    static boolean canRead() {
        return front != null && front.hasWindowFocus();
    }

    private void look() {
        if (now != null) now.stop();
        now = Now.look(this, n -> dash.show(n, true));
        dash.show(now, false);
    }

    // ---------------------------------------------------------------------------------------------- the taps

    @Override
    public void clean() {
        if (Run.isWorking()) return;
        if (!Access.canPress(this) && hasApps()) {
            new AlertDialog.Builder(this).setTitle(R.string.ask_title).setMessage(R.string.ask_text)
                    .setPositiveButton(R.string.ask_setup, (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton(R.string.ask_without, (d, w) -> start(false)).show();
        } else start(true);
    }

    private boolean hasApps() {
        return now == null || !now.known || now.cacheApps > 0 || now.sleepApps > 0 || now.wipes;
    }

    private void start(boolean withApps) {
        if (now != null) now.stop();
        now = null;
        visiting = false;
        since = SystemClock.elapsedRealtime();
        tellsAll = front() == Screen.OURS;
        Run r = Run.start(this, this, withApps);
        r.note("who is in front: Android tells " + (tellsAll ? "always" : "only after Home"));
        r.add(this);
        dash.show(r, true);
    }

    @Override
    public void gear() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override
    public void cell(int which) {
        if (which == Dash.CACHE || which == Dash.SLEEP) startActivity(AppsActivity.open(this, which == Dash.SLEEP ? AppsActivity.SLEEP : AppsActivity.CACHE));
        else gear();
    }

    @Override
    public void note() {
        Run r = Run.current;
        boolean report = r != null && r.state == Run.OVER && (r.failures() > 0 || r.ended == Run.SETTINGS_DIFFERENT);
        startActivity(new Intent(this, report ? ReportActivity.class : SettingsActivity.class));
    }

    @Override
    public void onRun(Run r) {
        dash.show(r, true);
    }

    // ---------------------------------------------------------------------------------------------- for the presser

    @Override
    public boolean open(Intent page) {
        if (isDestroyed() || isFinishing()) return false;
        if (away()) {
            if (Run.isWorking()) Run.current.ownerLeft();
            return true;
        }
        try {
            opened = true;
            startActivity(page);
            overridePendingTransition(0, 0);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean browse(Intent launch) {
        if (isDestroyed() || isFinishing()) return false;
        if (away()) {
            if (Run.isWorking()) Run.current.ownerLeft();
            return true;
        }
        try {
            visiting = true;
            opened = false;         // the page of the app before closes with the way back, and that is not the owner's Back
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_NO_USER_ACTION));
            overridePendingTransition(0, 0);
            return true;
        } catch (RuntimeException e) {
            visiting = false;
            return false;
        }
    }

    @Override
    public void browsed() {
        visiting = false;
    }

    /** This screen in front of everything again. */
    static Intent back(android.content.Context c) {
        return new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Override
    public void comeBack() {
        if (front == this && !opened) {     // nothing is on top of it, or will be in a moment
            Runnable w = waiting;
            waiting = null;
            if (w != null) w.run();
            return;
        }
        if (away()) {                     // the owner went Home in this very moment, and is not called back
            Runnable w = waiting;
            waiting = null;
            if (w != null) w.run();
            leave();
            return;
        }
        // From behind a browser Android lets only an accessibility service bring a screen up.
        if (visiting && PressService.self != null) PressService.self.startActivity(back(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        else startActivity(back(this));
        visiting = false;
    }

    @Override
    public boolean away() {
        if (isDestroyed() || isFinishing()) return false;       // the pages are in a task of their own then
        int up = front();
        return up == Screen.OTHER || up == Screen.NOBODY && tellsAll && !visiting;
    }

    /** {@link Screen#OURS}, {@link Screen#OTHER} for the home screen, or {@link Screen#NOBODY}: this task, but Android has not marked it as the one in front. */
    @SuppressWarnings("deprecation")
    private int front() {
        try {
            long now = SystemClock.elapsedRealtime();
            // An app is told of its own tasks and of the home screen, and whichever is in front is marked with the time of this very question.
            List<ActivityManager.RunningTaskInfo> t = getSystemService(ActivityManager.class).getRunningTasks(6);
            if (t.isEmpty()) return Screen.OURS;
            if (t.get(0).taskId != task) return Screen.OTHER;
            Field at = ActivityManager.RunningTaskInfo.class.getField("lastActiveTime");
            // Home in the very milliseconds of a press: the press brought its page back up. A home screen that was used since the start tells.
            for (ActivityManager.RunningTaskInfo i : t) if (i.taskId != task && at.getLong(i) > since) return Screen.OTHER;
            return at.getLong(t.get(0)) >= now ? Screen.OURS : Screen.NOBODY;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return Screen.NOBODY;
        }
    }

    /** The owner is somewhere else: this task, with a page of Settings on top of it, goes from the list of recent apps. */
    @Override
    public void leave() {
        for (ActivityManager.AppTask t : getSystemService(ActivityManager.class).getAppTasks()) t.finishAndRemoveTask();
    }

    @Override
    public Rect place() {
        int[] at = new int[2];
        dash.getLocationOnScreen(at);
        return new Rect(at[0], at[1], at[0] + dash.getWidth(), at[1] + dash.getHeight());
    }

    /** Runs this once the home screen is in front again, at the latest after two and a half seconds: the cover never stays. */
    static void whenBack(Runnable r) {
        waiting = r;
        Run.MAIN.postDelayed(() -> {
            if (waiting != r) return;
            waiting = null;
            r.run();
        }, 2_500);
    }
}

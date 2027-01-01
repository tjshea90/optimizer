package com.tj.optimized;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * Android's permission to press "Force stop" and "Clear cache" in Settings. Between two cleanups it listens to nothing: Android sends it no
 * event, and it has no timer, so it costs a little memory and no battery. {@link Presser} does the work while a cleanup runs.
 */
public final class PressService extends AccessibilityService {
    interface Ready {
        /** @param s the running service, or null when Android did not start it in time. */
        void ready(PressService s);
    }

    /** The running service. Main thread. */
    static PressService self;
    private static Ready waiting;

    private Presser presser;
    private boolean watching;
    private Runnable watcher;

    /** Calls back as soon as Android has started the service, at the latest after this time. */
    static void whenReady(long wait, Ready r) {
        if (self != null) {
            r.ready(self);
            return;
        }
        waiting = r;
        Run.MAIN.postDelayed(() -> {
            if (waiting == r) {
                waiting = null;
                r.ready(self);
            }
        }, wait);
    }

    @Override
    protected void onServiceConnected() {
        self = this;
        listen(false);
        Ready r = waiting;
        waiting = null;
        if (r != null) r.ready(this);
        else if (!Run.isWorking()) goIfBorrowed();      // too late, or its app was ended in the middle of a cleanup
    }

    /** Takes itself off Android's list when it was put there for one cleanup only. */
    void goIfBorrowed() {
        Choice c = new Choice(this);
        if (watching || !c.borrowed()) return;
        disableSelf();              // Android has written its list when this returns
        c.setBorrowed(false);       // only now: if this app is ended in between, Access.tidy finds the mark without its entry
    }

    /**
     * The owner went Home in the very moment a page of Settings was asked for. Android holds such a page back for five seconds and then shows it
     * after all: if it comes, it is closed again. Nothing is done before that time, and nothing after it.
     */
    void closeLate(String app, String force) {
        if (watching) return;
        watching = true;
        long from = SystemClock.uptimeMillis();
        Run.MAIN.postDelayed(watcher = new Runnable() {
            private boolean came;

            @Override
            public void run() {
                boolean mine = self == PressService.this && !Run.isWorking(), there = mine && Presser.isPageOf(getRootInActiveWindow(), app, force);
                if (there) {
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    came = true;        // and one look more: a Back that meets a page still on its way up is lost
                }
                if (mine && (there || !came) && SystemClock.uptimeMillis() - from < 8_000) {
                    Run.MAIN.postDelayed(this, there ? 1_000 : 250);
                    return;
                }
                watching = false;
                if (!Run.isWorking()) goIfBorrowed();
            }
        }, 3_000);
    }

    /** Hears what happens in Settings, and nothing else, while a cleanup runs; hears nothing at all otherwise. */
    void listen(boolean on) {
        listen(on, null);
    }

    /** @param browser the one browser that is heard too, while its history is erased; null for none. */
    void listen(boolean on, String browser) {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        i.eventTypes = on ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED : 0;
        // Browsers and other apps do extra work while Android lists an accessibility service as on. Without feedback it is connected, but not listed.
        i.feedbackType = on ? AccessibilityServiceInfo.FEEDBACK_GENERIC : 0;
        i.packageNames = browser == null ? new String[] {Presser.SETTINGS} : new String[] {Presser.SETTINGS, browser};
        i.flags = on ? AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS : 0;
        i.notificationTimeout = browser == null ? 0 : 100;      // a web page can change all the time
        setServiceInfo(i);
    }

    void begin(Run run) {
        listen(true);
        presser = new Presser(this, run);
        presser.start();
    }

    void presserOver() {
        presser = null;
        listen(false);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (presser != null) presser.lookSoon();
    }

    @Override
    public void onInterrupt() {}

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (presser != null) presser.screenChanged();
    }

    @Override
    public boolean onUnbind(Intent i) {
        gone();
        return super.onUnbind(i);
    }

    @Override
    public void onDestroy() {
        gone();
        super.onDestroy();
    }

    private void gone() {
        if (self == this) self = null;
        if (presser != null) presser.serviceGone();
        presser = null;
        if (watcher != null) Run.MAIN.removeCallbacks(watcher);
        watcher = null;
        watching = false;
    }
}

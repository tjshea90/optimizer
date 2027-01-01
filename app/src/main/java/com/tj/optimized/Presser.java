package com.tj.optimized;

import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Works through the pages in Settings, app by app, under Optimized's own screen. {@link Visit} decides what to do, this class looks and
 * presses. It presses three things only: "Force stop", the OK of the question that follows, and "Clear cache", each found by Settings'
 * own wording on a page that names the right app. "Clear storage", the button beside it, is never pressed. In a browser whose history the
 * owner wants erased it works by {@link Wipe}'s one rule, with {@link Browser}'s hands.
 *
 * Looking and pressing happen on a thread of its own that ends with the run; the cover and everything it shows are on the main thread.
 */
final class Presser implements Runnable, Run.Listener {
    static final String SETTINGS = "com.android.settings";
    private static final int TICK_MS = 150, SOON_MS = 25;
    private static final long LEFT_MS = 300, BACK_MS = 900;

    private final PressService service;
    private final Run run;
    private final PackageManager pm;
    private final PowerManager power;
    private final KeyguardManager guard;
    private final WindowManager windows;

    // The worker thread's own.
    private HandlerThread thread;
    private Handler hands;
    private int at = -1;
    private Visit visit;
    private long visitFrom;
    private Wipe wipe;                      // the history of this job's browser, before its visit
    private Browser browser;
    private boolean browserSeen;
    private final Set<Integer> seen = new HashSet<>(), before = new HashSet<>();    // window numbers of this visit, and of all earlier ones
    private long otherFrom, oursFrom;
    private int failedInARow;
    private boolean closing;
    private boolean opened;                 // a new page of Settings has been in front since the last one was asked for
    private volatile boolean soon, gone;
    private AccessibilityNodeInfo force, ok, row, clear, list;

    // Settings' own wording, read from its resources, so it is right in every language and on MediaTek's version.
    private final String sForce, sAsk, sOk, sRow, sClear, sComputing;

    // The main thread's own.
    private Dash cover;
    private boolean uncovered;

    Presser(PressService service, Run run) {
        this.service = service;
        this.run = run;
        pm = service.getPackageManager();
        power = service.getSystemService(PowerManager.class);
        guard = service.getSystemService(KeyguardManager.class);
        windows = service.getSystemService(WindowManager.class);
        sForce = says("force_stop", "Force stop");
        sAsk = says("force_stop_dlg_title", "Force stop?");
        sOk = says("dlg_ok", "OK");
        String storage = text("storage_settings_for_app");
        sRow = storage != null ? storage : says("storage_settings", "Storage");
        sClear = says("clear_cache_btn_text", "Clear cache");
        sComputing = says("computing_size", "Computing\u2026");
    }

    private String says(String name, String otherwise) {
        String s = text(name);
        if (s != null) return s;
        run.note("Settings has no text " + name + ", taking \"" + otherwise + "\"");
        return otherwise;
    }

    private String text(String name) {
        try {
            Resources r = pm.getResourcesForApplication(SETTINGS);
            int id = r.getIdentifier(name, "string", SETTINGS);
            return id == 0 ? null : r.getString(id).trim();
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------------------------------------- the cover (main thread)

    void start() {
        cover();
        run.add(this);
        thread = new HandlerThread("presser");
        thread.start();
        hands = new Handler(thread.getLooper());
        hands.post(this);
    }

    private void cover() {
        Rect r = run.host == null ? null : run.host.place();
        Dash d = new Dash(new ContextThemeWrapper(service, R.style.Panel), null);
        d.show(run, false);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                r == null || r.isEmpty() ? WindowManager.LayoutParams.MATCH_PARENT : r.width(),
                r == null || r.isEmpty() ? WindowManager.LayoutParams.MATCH_PARENT : r.bottom,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.setTitle("Optimized");
        if (r != null) {
            p.x = r.left;
            d.setPadding(0, r.top, 0, 0);
        }
        try {
            windows.addView(d, p);
            cover = d;
        } catch (RuntimeException e) {
            run.note("no cover: " + e);     // the work is the same, only in plain view
        }
    }

    private void uncover() {
        if (uncovered) return;
        uncovered = true;
        run.remove(this);
        if (cover != null) try {
            windows.removeViewImmediate(cover);
        } catch (RuntimeException ignored) {
        }
        cover = null;
    }

    @Override
    public void onRun(Run r) {
        if (cover != null) cover.show(r, true);
        if (r.stopAsked() || r.hasLeft()) lookSoon();
    }

    /** The tablet was turned, or its look was changed: the cover is laid out anew, over everything but the bar with Back and Home. */
    void screenChanged() {
        if (cover == null) return;
        View v = cover;
        WindowManager.LayoutParams p = (WindowManager.LayoutParams) v.getLayoutParams();
        Point room = new Point(), all = new Point();
        Display screen = windows.getDefaultDisplay();
        screen.getSize(room);
        screen.getRealSize(all);
        p.x = screen.getRotation() == Surface.ROTATION_270 ? all.x - room.x : 0;        // that way round the bar is on the left
        p.width = room.x;
        p.height = room.y;
        int id = service.getResources().getIdentifier("status_bar_height", "dimen", "android");
        v.setPadding(0, id == 0 ? 0 : service.getResources().getDimensionPixelSize(id), 0, 0);
        windows.updateViewLayout(v, p);
    }

    void serviceGone() {
        gone = true;
        uncover();
        close(Run.NO_SERVICE);
    }

    // ---------------------------------------------------------------------------------------------- the worker

    /** Something changed in Settings: look again in a moment. Many changes at once make one look. */
    void lookSoon() {
        Handler h = hands;
        if (soon || h == null) return;
        soon = true;
        h.postDelayed(this, SOON_MS);
    }

    @Override
    public void run() {
        soon = false;
        if (closing) return;
        hands.removeCallbacks(this);
        try {
            step();
        } catch (RuntimeException e) {
            run.note("error: " + e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "?"));
            finish(Run.SETTINGS_DIFFERENT);
        }
        if (!closing) hands.postDelayed(this, TICK_MS);
    }

    private void step() {
        if (gone) {
            finish(Run.NO_SERVICE);
            return;
        }
        if (run.hasLeft() || run.stopAsked()) {
            finish(run.hasLeft() ? Run.LEFT : Run.STOPPED);
            return;
        }
        if (!power.isInteractive() || guard.isKeyguardLocked()) {
            finish(Run.SCREEN_OFF);
            return;
        }
        if (visit == null && wipe == null && !nextJob()) {
            // Whoever went Home in the last moment is not called back for the result.
            finish(look(run.jobs.get(run.jobs.size() - 1)).front == Screen.OTHER || away() ? Run.LEFT : Run.ALL);
            return;
        }
        long now = SystemClock.uptimeMillis();
        Run.Job job = run.jobs.get(at);
        if (wipe != null) {
            wiping(job, now);
            return;
        }
        Screen s = look(job);
        if (left(s, now) || s.front == Screen.OTHER) return;        // nothing is opened or pressed while something else is in front
        int what = visit.next(s, now);
        if (visit.backedOut()) {
            finish(Run.STOPPED);
            return;
        }
        if (what != Visit.NOTHING && what != Visit.END && away()) {
            finish(Run.LEFT);
            return;
        }
        act(what, job);
        boolean cache = visit.atCache();
        float part = job.wipe ? .5f + .5f * visit.progress() : visit.progress();
        int n = at;
        Run.MAIN.post(() -> run.working(n, false, cache, part));
        if (what == Visit.END) visitOver(job, now);
    }

    private boolean nextJob() {
        before.addAll(seen);
        seen.clear();
        while (++at < run.jobs.size()) {
            Run.Job j = run.jobs.get(at);
            if (j.wipe) {
                browser = new Browser(service, j.app.pkg);
                wipe = new Wipe(browser.hasRange());
                browserSeen = false;
                visitFrom = SystemClock.uptimeMillis();
                return true;
            }
            if (startVisit(j)) return true;
        }
        return false;
    }

    /** False when there is nothing to do in Settings for this app. */
    private boolean startVisit(Run.Job j) {
        boolean sleep = j.sleep;
        if (sleep) {
            // Asked again right before the press: it may have become the keyboard, or have a service on, since the list was made.
            Keep.Facts facts = Apps.facts(service);
            if (facts.unknown || Keep.reason(j.app.pkg, j.app.info.uid, false, facts) != Keep.FREE) {
                sleep = false;
                j.why = "needed awake now";
            }
        }
        if (!sleep && !j.cache) return false;
        visit = new Visit(sleep, j.cache);
        visitFrom = SystemClock.uptimeMillis();
        return true;
    }

    // ---------------------------------------------------------------------------------------------- a browser's history

    private void wiping(Run.Job j, long now) {
        Wipe.Sight s = browser.look();
        if (wipe.returning() && s.front == Wipe.Sight.OURS && !MainActivity.isFront()) s.front = Wipe.Sight.NOBODY;       // seen, but not ready yet
        if (leftBrowser(s, now)) return;
        int what = wipe.next(s, now);
        if (wipe.backedOut) {
            finish(Run.STOPPED);
            return;
        }
        if (what != Wipe.NOTHING && what != Wipe.END && away()) {
            finish(Run.LEFT);
            return;
        }
        boolean did = true;
        if (what == Wipe.LAUNCH) launch();
        else if (what == Wipe.BACK) comeBack();
        else if (what == Wipe.END) {
            wipeOver(j, now);
            return;
        } else if (what != Wipe.NOTHING) did = browser.act(what, wipe);
        if (!did) wipe.refused();
        if (what != Wipe.NOTHING) run.note("  history: " + WIPE_STEP[what] + (did ? "" : ": refused"));
        float part = .5f * wipe.progress();
        int n = at;
        Run.MAIN.post(() -> run.working(n, true, false, part));
    }

    private static final String[] WIPE_STEP = {"", "browser asked for", "menu pressed", "History pressed", "on to the boxes", "a box pressed", "time range pressed",
            "All time pressed", "scrolled", "scrolled back", "last button pressed", "list closed", "back", ""};

    /** Like {@link #left}, with the browser where Settings is there. */
    private boolean leftBrowser(Wipe.Sight s, long now) {
        if (s.front == Wipe.Sight.BROWSER) browserSeen = true;
        if (!browserSeen && browser.behindSettings) s.front = Wipe.Sight.NOBODY;        // the page of the app before, until the browser lies over it
        if (s.front != Wipe.Sight.OTHER) otherFrom = 0;
        else if (otherFrom == 0) otherFrom = now;
        if (s.front != Wipe.Sight.OURS || !browserSeen || wipe.returning()) oursFrom = 0;
        else if (oursFrom == 0) oursFrom = now;
        if (otherFrom != 0 && now - otherFrom >= LEFT_MS) finish(Run.LEFT);
        else if (oursFrom != 0 && now - oursFrom >= BACK_MS) finish(Run.STOPPED);
        else return false;
        return true;
    }

    private void launch() {
        service.listen(true, browser.pkg);
        Intent i = browser.launch();
        if (i != null) Run.MAIN.post(() -> {
            Run.Host h = run.host;
            if (run.hasLeft() || run.stopAsked() || h == null) return;
            if (!h.browse(i)) run.note("  history: the browser could not be opened");
        });
    }

    private void comeBack() {
        Run.MAIN.post(() -> {
            if (run.hasLeft() || run.stopAsked()) return;
            try {
                service.startActivity(MainActivity.back(service).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                run.note("  history: no way back: " + e);
            }
        });
    }

    private void wipeOver(Run.Job j, long now) {
        j.wiped = wipe.result;
        if (!wipe.why.isEmpty()) j.why = wipe.why;
        run.note(j.app.pkg + ": history " + (now - visitFrom) + " ms" + (wipe.why.isEmpty() ? "" : ", " + wipe.why));
        boolean stuck = wipe.stuck;
        wipe = null;
        browser = null;
        otherFrom = oursFrom = 0;
        service.listen(true);
        if (stuck) {
            finish(Run.STOPPED);
            return;
        }
        Run.Host h = run.host;
        if (h != null) h.browsed();
        if (j.cache && j.before != Apps.UNKNOWN) j.before = Apps.cache(service, j.app.info);       // the browser has filled it since
        startVisit(j);
    }

    /** True when the owner has gone somewhere else, or back: then the run ends there and nothing more is pressed. */
    private boolean left(Screen s, long now) {
        if (s.front != Screen.OTHER) otherFrom = 0;
        else if (otherFrom == 0) otherFrom = now;
        if (s.front != Screen.OURS || !opened) oursFrom = 0;
        else if (oursFrom == 0) oursFrom = now;
        if (otherFrom != 0 && now - otherFrom >= LEFT_MS) {
            finish(Run.LEFT);
            return true;
        }
        if (oursFrom != 0 && now - oursFrom >= BACK_MS) {
            finish(Run.STOPPED);
            return true;
        }
        return false;
    }

    /**
     * Asked right before every press: has the owner gone, although it cannot be seen yet? Android brings the page that is pressed to the front
     * (AccessibilityManagerService calls setFocusedActivity), so a press in that moment would undo Home.
     */
    private boolean away() {
        Run.Host h = run.host;
        return h != null && h.away();
    }

    private void visitOver(Run.Job j, long now) {
        j.slept = visit.sleep;
        j.cleared = visit.cache;
        if (!visit.why.isEmpty()) j.why = j.why.isEmpty() ? visit.why : j.why + "; " + visit.why;
        boolean worked = visit.sleep == Visit.DONE || visit.cache == Visit.DONE || visit.sleep == Visit.ALREADY || visit.cache == Visit.ALREADY;
        run.note(j.app.pkg + ": " + (now - visitFrom) + " ms" + (visit.why.isEmpty() ? "" : ", " + visit.why));
        if (j.cleared == Visit.DONE && j.before != Apps.UNKNOWN) {
            j.after = Apps.cache(service, j.app.info);      // now, before a running app fills it again
            if (j.after != Apps.UNKNOWN) new Choice(service).setRest(j.app.pkg, j.after < Apps.EMPTY ? 0 : j.after);
        }
        if (j.slept == Visit.FAILED || j.cleared == Visit.FAILED) dump();
        failedInARow = worked ? 0 : failedInARow + 1;
        visit = null;
        if (failedInARow >= 3) finish(Run.SETTINGS_DIFFERENT);     // never minutes of waiting on pages that are not what we know
    }

    private void act(int what, Run.Job j) {
        boolean did = true;
        switch (what) {
            case Visit.OPEN_PAGE: open(j); break;
            case Visit.PRESS_FORCE: did = press(force); break;
            case Visit.PRESS_OK: did = press(ok); break;
            case Visit.PRESS_ROW: did = press(row); break;
            case Visit.PRESS_CLEAR: did = press(clear); break;
            case Visit.SCROLL: did = list != null && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD); break;
            default: return;
        }
        if (!did) visit.refused();
        run.note("  " + STEP[what] + (did ? "" : ": refused"));
    }

    private static final String[] STEP = {"", "App info asked for", "Force stop pressed", "OK pressed", "Storage pressed", "scrolled", "Clear cache pressed", ""};

    private static boolean press(AccessibilityNodeInfo n) {
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    /** App info of this app, on top of our own screen and in its task, in place of the pages of the app before. */
    private void open(Run.Job j) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", j.app.pkg, null)).setPackage(SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        before.addAll(seen);
        seen.clear();
        opened = false;
        Run.MAIN.post(() -> {
            if (run.hasLeft() || run.stopAsked()) return;
            Run.Host h = run.host;
            if (h != null && h.open(new Intent(i).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))) return;
            try {
                service.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
            } catch (RuntimeException e) {
                run.note("App info could not be opened: " + e);
            }
        });
    }

    // ---------------------------------------------------------------------------------------------- looking

    private Screen look(Run.Job j) {
        Screen s = new Screen();
        force = ok = row = clear = list = null;
        s.stopped = Apps.isStopped(service, j.app.pkg);
        s.held = Tune.busy();
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        String pkg = root == null || root.getPackageName() == null ? "" : root.getPackageName().toString();
        if (!pkg.equals(SETTINGS)) {
            AccessibilityNodeInfo r = settingsWindow();     // Settings can be there without being the active window for a moment
            if (r != null) {
                root = r;
                pkg = SETTINGS;
            }
        }
        s.front = pkg.isEmpty() ? Screen.NOBODY : pkg.equals(SETTINGS) ? Screen.SETTINGS : pkg.equals(service.getPackageName()) ? Screen.OURS : Screen.OTHER;
        if (s.front == Screen.OTHER && otherFrom == 0) run.note("  in front: " + pkg);
        if (s.front != Screen.SETTINGS) return s;

        // A question is up: only "Force stop?" is ever answered, and only with its OK. (The title's id depends on who built the dialog.)
        List<AccessibilityNodeInfo> yes = root.findAccessibilityNodeInfosByViewId("android:id/button1");
        if (!yes.isEmpty() || !root.findAccessibilityNodeInfosByViewId(SETTINGS + ":id/alertTitle").isEmpty()) {
            if (!yes.isEmpty() && text(root, sAsk) != null && is(yes.get(0), sOk) && yes.get(0).isEnabled()) {
                ok = yes.get(0);
                s.asks = true;
            }
            return s;
        }
        if (before.contains(root.getWindowId())) return s;          // still a page of the app before
        opened = true;
        if (!names(root, j.app.label)) return s;
        seen.add(root.getWindowId());
        s.page = true;
        clear = button(root, sClear);
        if (clear != null) {
            s.clear = clear.isEnabled() ? Screen.ON : Screen.GREY;
            s.computing = s.clear == Screen.GREY && text(root, sComputing) != null;      // Visit asks only why a button is grey
            return s;
        }
        force = button(root, sForce);
        if (force != null) s.force = force.isEnabled() ? Screen.ON : Screen.GREY;
        row = clickable(text(root, sRow));
        s.row = row != null;
        if (row == null) list = scrolling(root, 0);
        return s;
    }

    private AccessibilityNodeInfo settingsWindow() {
        for (AccessibilityWindowInfo w : service.getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && SETTINGS.contentEquals(r.getPackageName() == null ? "" : r.getPackageName())) return r;
        }
        return null;
    }

    /** Is this window the App info page of the app with this name? Other pages name the app too; only this one has the "Force stop" button. */
    static boolean isPageOf(AccessibilityNodeInfo root, String label, String force) {
        return root != null && root.getPackageName() != null && SETTINGS.contentEquals(root.getPackageName()) && names(root, label)
                && button(root, force) != null;
    }

    /** Is this app's name the title of the page? */
    private static boolean names(AccessibilityNodeInfo root, String label) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId(SETTINGS + ":id/entity_header_title")) if (is(n, label)) return true;
        return text(root, label) != null;
    }

    private static boolean is(AccessibilityNodeInfo n, String text) {
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        return t != null && t.toString().trim().equalsIgnoreCase(text.trim());
    }

    /** The piece of the page that says exactly this. */
    private static AccessibilityNodeInfo text(AccessibilityNodeInfo root, String text) {
        if (text.trim().isEmpty()) return null;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text.trim())) if (is(n, text)) return n;
        return null;
    }

    /** A button that says exactly this: the thing itself must be pressable, not something around it. */
    private static AccessibilityNodeInfo button(AccessibilityNodeInfo root, String text) {
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
            if (is(n, text) && (n.isClickable() || !n.isEnabled() && "android.widget.Button".contentEquals(n.getClassName()))) return n;
        }
        return null;
    }

    /** The line of a list that this text stands in. */
    private static AccessibilityNodeInfo clickable(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 4; i++, n = n.getParent()) {
            if (n.isScrollable()) return null;
            if (n.isClickable()) return n;
        }
        return null;
    }

    private static AccessibilityNodeInfo scrolling(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 12) return null;
        if (n.isScrollable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo s = scrolling(n.getChild(i), depth + 1);
            if (s != null) return s;
        }
        return null;
    }

    /** What Settings showed when something did not work, for the report: a tablet's Settings can differ from Android's own. */
    private void dump() {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !SETTINGS.contentEquals(root.getPackageName())) {
            run.note("  in front: " + (root == null ? "nothing" : root.getPackageName()));
            return;
        }
        StringBuilder b = new StringBuilder("  page:");
        dump(root, b, new int[1], 0);
        run.note(b.toString());
    }

    private static void dump(AccessibilityNodeInfo n, StringBuilder b, int[] count, int depth) {
        if (n == null || depth > 20 || count[0] > 40) return;
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        if (t != null && t.length() > 0) {
            count[0]++;
            b.append(" [").append(t.length() > 40 ? t.subSequence(0, 40) : t).append(n.isClickable() ? " c" : "").append(n.isEnabled() ? "" : " grey").append(']');
        }
        for (int i = 0; i < n.getChildCount(); i++) dump(n.getChild(i), b, count, depth + 1);
    }

    // ---------------------------------------------------------------------------------------------- the end

    private void finish(int how) {
        if (closing) return;
        closing = true;
        hands.removeCallbacksAndMessages(null);
        if (visit != null && at < run.jobs.size()) {
            Run.Job j = run.jobs.get(at);       // what was done to this app counts, even if the rest was not
            j.slept = visit.sleep;
            j.cleared = visit.cache;
            if (!opened) late = j.app.label;
        }
        if (wipe != null && at < run.jobs.size()) {
            run.jobs.get(at).wiped = wipe.result;
            run.note("  history: ended at: " + wipe.step());
            if (how == Run.LEFT) homeAgain();
        }
        run.noteWiped();
        Run.MAIN.post(() -> close(how));
        thread.quitSafely();
    }

    /**
     * Home in the very milliseconds of a press: the press has brought the browser back up (see {@link #away}). A page of Settings goes with this app's task,
     * a browser has a task of its own, so Home is pressed once more. Not when something else came up, and not while the home screen is on its way.
     */
    private void homeAgain() {
        for (int i = 0; i < 10; i++) {
            if (browser.look().front != Wipe.Sight.BROWSER || !away()) return;
            SystemClock.sleep(50);
        }
        run.note("  history: Home again");
        service.performGlobalAction(PressService.GLOBAL_ACTION_HOME);
    }

    private boolean closed;
    private volatile String late;           // the app whose page was asked for and has not come

    /** Main thread. The pages close under the cover, then the cover goes; when the owner went elsewhere, it goes at once and nobody is called back. */
    private void close(int how) {
        if (closed) return;
        closed = true;
        if (thread != null) thread.quitSafely();
        Run.Host h = run.host;
        if (how == Run.LEFT && late != null && !gone) {
            run.note("  its page may still come: closed then");
            service.closeLate(late, sForce);
        }
        if (how == Run.LEFT || how == Run.SCREEN_OFF || h == null) {
            over(how);
            if (h != null && how == Run.LEFT) h.leave();
            else if (h != null) h.comeBack();       // so that the result is there when the screen goes on again
            return;
        }
        MainActivity.whenBack(() -> over(how));
        h.comeBack();
    }

    private void over(int how) {
        uncover();
        run.appsOver(how);
        if (!gone) service.presserOver();
    }
}

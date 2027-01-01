package com.tj.optimized;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * Eyes and hands in one browser for {@link Wipe}, on the presser's thread. It reads only the window in front, and only when that is this browser's; it
 * never notes what stands there. Things are found by their names inside the app, then by the app's own words, then by the English ones; nothing in a web
 * page is ever taken for a part of the browser.
 */
final class Browser {
    final String pkg;
    private final PressService service;
    private final PackageManager pm;
    private final boolean kestrel;
    private final String[] history, box, all, last;
    /** A page of Settings is in front. */
    boolean behindSettings;
    private AccessibilityNodeInfo menu, line, door, range, choice, list, button, close;
    private final List<AccessibilityNodeInfo> rows = new ArrayList<>();
    private final List<String> names = new ArrayList<>();

    /** Kestrel's four boxes. Those of its list "Stay signed in to these sites" are the owner's: never read, never pressed. */
    private static final String[] BOXES = {"Browsing history", "Cookies and other site data", "Cached images and files", "Site permissions"};

    Browser(PressService service, String pkg) {
        this.service = service;
        this.pkg = pkg;
        pm = service.getPackageManager();
        kestrel = Keep.isKestrel(pkg);
        history = says("menu_history", "History");
        box = says("clear_history_title", "Browsing history");
        all = says("clear_browsing_data_tab_period_everything", "All time");
        last = kestrel ? new String[] {"Clear data"} : says("clear_data_delete", "Delete data", "Clear data");
    }

    boolean hasRange() {
        return !kestrel;
    }

    Intent launch() {
        return pm.getLaunchIntentForPackage(pkg);
    }

    private String[] says(String name, String... english) {
        if (!kestrel) try {
            Resources r = pm.getResourcesForApplication(pkg);
            int id = r.getIdentifier(name, "string", pkg);
            if (id != 0) {
                String[] out = java.util.Arrays.copyOf(english, english.length + 1);
                out[english.length] = r.getString(id).trim();
                return out;
            }
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        return english;
    }

    // ---------------------------------------------------------------------------------------------- looking

    Wipe.Sight look() {
        Wipe.Sight s = new Wipe.Sight();
        menu = line = door = range = choice = list = button = close = null;
        rows.clear();
        names.clear();
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        String in = root == null || root.getPackageName() == null ? "" : root.getPackageName().toString();
        s.front = in.isEmpty() ? Wipe.Sight.NOBODY : in.equals(pkg) ? Wipe.Sight.BROWSER : in.equals(service.getPackageName()) ? Wipe.Sight.OURS : Wipe.Sight.OTHER;
        behindSettings = in.equals(Presser.SETTINGS);
        if (s.front != Wipe.Sight.BROWSER) return s;
        s.asks = id(root, "android:id/progress") != null || id(root, "android:id/alertTitle") != null || id(root, "android:id/button1") != null || id(root, "android:id/message") != null;
        if (s.asks) return s;
        if (kestrel) kestrel(root, s);
        else brave(root, s);
        s.menu = menu != null && menu.isEnabled();
        s.history = line != null;
        s.door = door != null;
        s.list = close != null;
        s.choices = choice != null;
        return s;
    }

    private void brave(AccessibilityNodeInfo root, Wipe.Sight s) {
        button = id(root, pkg + ":id/clear_button");
        if (button != null) {
            s.page = true;
            s.last = button.isClickable() && button.isEnabled() && is(button, last);
            boxes(root, s, 0);
            AccessibilityNodeInfo spinner = id(root, pkg + ":id/spinner");
            if (spinner != null) {
                boolean any = false;
                for (String a : all) any |= text(spinner, a) != null;
                s.range = any ? Wipe.Sight.ALL : Wipe.Sight.ELSE;
                range = clickable(spinner);
            }
            return;
        }
        close = id(root, pkg + ":id/close_menu_id");
        door = id(root, pkg + ":id/clear_browsing_data_button");
        if (close != null || door != null) return;
        menu = id(root, pkg + ":id/menu_button");
        if (menu != null) return;
        // A small window over the browser: its menu, or the list of time ranges.
        if (id(root, pkg + ":id/app_menu_list") != null || id(root, pkg + ":id/menu_item_text") != null) line = clickable(text(root, history));
        else if (rangeList(root)) choice = clickable(text(root, all));
    }

    /** More than one line, and nothing but time ranges has "All time" among them. */
    private boolean rangeList(AccessibilityNodeInfo root) {
        return root.findAccessibilityNodeInfosByViewId("android:id/text1").size() > 2;
    }

    /** Every box of the page that Android has laid out, with the name that stands in its line. */
    private void boxes(AccessibilityNodeInfo n, Wipe.Sight s, int depth) {
        if (n == null || depth > 25) return;
        if (n.isCheckable()) {
            box(n, s);
            return;
        }
        for (int i = 0; i < n.getChildCount(); i++) boxes(n.getChild(i), s, depth + 1);
    }

    private void box(AccessibilityNodeInfo b, Wipe.Sight s) {
        boolean fresh = b.refresh();
        AccessibilityNodeInfo row = clickable(b), title = row == null ? null : id(row, "android:id/title");
        if (title == null && row != null) title = id(row, pkg + ":id/title");
        String name = title == null || title.getText() == null ? "?" : title.getText().toString().trim();
        add(s, is(title, box) ? Wipe.THE_HISTORY : name.isEmpty() ? "?" : name, row, fresh ? b.isChecked() : null);
        if (list == null) {
            list = scrolling(b);
            if (list != null) {
                s.down = can(list, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                s.up = can(list, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            }
        }
    }

    /** Two boxes of one name, or a box without a line to press: nobody can tell then, and that counts as not readable. */
    private void add(Wipe.Sight s, String name, AccessibilityNodeInfo row, Boolean on) {
        if (row == null || name.equals("?") || s.boxes.containsKey(name)) on = null;
        s.boxes.put(name, on);
        names.add(name);
        rows.add(row);
    }

    private void kestrel(AccessibilityNodeInfo root, Wipe.Sight s) {
        s.loading = text(root, "Stop loading") != null;
        // Its panels lie over each other in one window, and two things in it say "Clear data": the one that counts is in the panel with this title.
        AccessibilityNodeInfo title = text(root, "Clear browsing data");
        if (title != null) {
            s.page = true;
            AccessibilityNodeInfo panel = title.getParent();
            for (int i = 0; panel != null && i < 6 && text(panel, box) == null; i++) panel = panel.getParent();
            if (panel == null || text(panel, box) == null) return;
            for (String name : BOXES) {
                AccessibilityNodeInfo row = clickable(text(panel, name)), b = row == null ? null : checkBox(row);
                boolean fresh = b != null && b.refresh();
                add(s, name.equals(BOXES[0]) ? Wipe.THE_HISTORY : name, row, fresh ? b.isChecked() : null);
            }
            button = text(panel, last);
            s.last = button != null && button.isClickable() && button.isEnabled();
            return;
        }
        AccessibilityNodeInfo clear = text(root, "Clear data"), head = text(root, "History");
        if (clear != null && clear.isClickable() && head != null) {
            door = close = clear;
            return;
        }
        line = clickable(head);
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText("Menu")) {
            if (is(n, "Menu") && n.isClickable() && "android.widget.ImageButton".contentEquals(n.getClassName()) && !inWeb(n)) menu = n;
        }
    }

    private static AccessibilityNodeInfo checkBox(AccessibilityNodeInfo row) {
        AccessibilityNodeInfo found = null;
        for (int i = 0; i < row.getChildCount(); i++) {
            AccessibilityNodeInfo n = row.getChild(i);
            if (n == null || !n.isCheckable()) continue;
            if (found != null) return null;
            found = n;
        }
        return found;
    }

    private static AccessibilityNodeInfo id(AccessibilityNodeInfo root, String id) {
        List<AccessibilityNodeInfo> l = root.findAccessibilityNodeInfosByViewId(id);
        return l.isEmpty() ? null : l.get(0);
    }

    private static boolean is(AccessibilityNodeInfo n, String... texts) {
        if (n == null) return false;
        CharSequence t = n.getText() != null ? n.getText() : n.getContentDescription();
        if (t != null) for (String x : texts) if (t.toString().trim().equals(x)) return true;
        return false;
    }

    private static AccessibilityNodeInfo text(AccessibilityNodeInfo root, String... texts) {
        for (String x : texts) for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(x)) if (is(n, x) && !inWeb(n)) return n;
        return null;
    }

    /** A web page can say anything, "Clear data" too: what stands in one is no part of the browser. */
    private static boolean inWeb(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 40; i++, n = n.getParent()) {
            String c = n.getClassName() == null ? "" : n.getClassName().toString();
            if (c.contains("WebView") || c.contains("GeckoView")) return true;
        }
        return false;
    }

    /** The thing itself or the line it stands in, whichever takes a press; never the list around it. */
    private static AccessibilityNodeInfo clickable(AccessibilityNodeInfo n) {
        for (int i = 0; n != null && i < 5; i++, n = n.getParent()) {
            if (n.isClickable()) return n;
            if (i > 0 && n.isScrollable()) return null;
        }
        return null;
    }

    private static AccessibilityNodeInfo scrolling(AccessibilityNodeInfo n) {
        for (n = n.getParent(); n != null; n = n.getParent()) if (n.isScrollable()) return n;
        return null;
    }

    private static boolean can(AccessibilityNodeInfo n, int action) {
        for (AccessibilityNodeInfo.AccessibilityAction a : n.getActionList()) if (a.getId() == action) return true;
        return false;
    }

    // ---------------------------------------------------------------------------------------------- pressing

    /** Carries out one of {@link Wipe}'s steps with what the last look found. False when it was not taken. */
    boolean act(int what, Wipe w) {
        switch (what) {
            case Wipe.MENU: return press(menu);
            case Wipe.HISTORY: return press(line);
            case Wipe.DOOR: return press(door);
            case Wipe.BOX: return names.contains(w.box) && press(rows.get(names.indexOf(w.box)));
            case Wipe.RANGE: return press(range);
            case Wipe.ALL_TIME: return press(choice);
            case Wipe.DOWN: return list != null && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            case Wipe.UP: return list != null && list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            case Wipe.CLEAR: return Wipe.onlyHistory(look()) && press(button);
            case Wipe.CLOSE: return kestrel ? service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) : press(close);
            default: return true;
        }
    }

    private static boolean press(AccessibilityNodeInfo n) {
        return n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }
}

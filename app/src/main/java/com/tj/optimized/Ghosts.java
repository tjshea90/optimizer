package com.tj.optimized;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Finds the names on Android's list of files whose files are gone, and says which paths Android may be asked to look at again. Asked about a missing
 * path, Android takes off its list every name that merely begins the same, in large or small letters: a missing folder "Trip" would take the
 * pictures in "Trip 2026" with it. So a path is asked for only when nothing that is there begins like it. No Android in here (GhostsTest).
 */
final class Ghosts {
    /** Only the disk knows. */
    interface Disk {
        /** Surely missing. False when it is there, and when nobody can tell. */
        boolean gone(String path);
    }

    /** What lies in a folder, or null. */
    interface Folder {
        String[] names(String path);
    }

    /** A path to ask for, and the numbers of the names that go with it. */
    static final class Ask {
        final String path;
        final List<Long> ids = new ArrayList<>();

        Ask(String path) {
            this.path = path;
        }
    }

    /** A missing path, while names that begin like it can still come. */
    private static final class Open {
        final Ask ask;
        final String low;
        /** Something that is there begins like it. */
        boolean crowded;
        /** What may be asked for beneath it. */
        final List<Ask> in = new ArrayList<>();

        Open(String path, String low) {
            ask = new Ask(path);
            this.low = low;
        }
    }

    private final String root;
    private final Disk disk;
    private final Deque<Open> open = new ArrayDeque<>();
    private final List<Ask> out = new ArrayList<>();
    /** Names looked at, those that are there, those whose file is gone, and of these the ones that can't be asked for. */
    int rows, there, missing, crowded;

    Ghosts(String root, Disk disk) {
        this.root = root + "/";
        this.disk = disk;
    }

    /**
     * The next name on the list, in the order of the paths, A to Z equal to a to z.
     *
     * @param usable false for what is never asked for: it counts as there.
     */
    void row(long id, String path, boolean usable) {
        if (path == null) return;
        rows++;
        String low = low(path);
        while (!open.isEmpty() && !low.startsWith(open.peek().low)) settle(open.pop());
        boolean ours = path.startsWith(root) && path.length() > root.length() && !path.contains("/../") && !path.contains("/./") && !path.endsWith("/..") && !path.endsWith("/");
        if (ours && usable && disk.gone(path)) {
            missing++;
            Open o = new Open(path, low);
            o.ask.ids.add(id);
            open.push(o);
            return;
        }
        if (ours && usable) there++;
        for (Open o : open) o.crowded = true;
    }

    /** After the last name. */
    List<Ask> end() {
        while (!open.isEmpty()) settle(open.pop());
        return out;
    }

    private void settle(Open o) {
        List<Ask> up = open.isEmpty() ? out : open.peek().in;
        if (o.crowded) {
            crowded++;
            up.addAll(o.in);
        } else {
            for (Ask a : o.in) o.ask.ids.addAll(a.ids);     // Android takes these off together with it
            up.add(o.ask);
        }
    }

    private String folder;
    private String[] names;

    /** Once more, right before Android is asked, and with what the list does not hold: is the path missing, and does nothing beside it begin the same? */
    boolean stillAlone(String path, Folder look) {
        if (!disk.gone(path)) return false;
        int cut = path.lastIndexOf('/');
        String in = path.substring(0, cut), name = low(path.substring(cut + 1));
        if (!in.equals(folder)) {       // they come folder by folder
            folder = in;
            names = look.names(in);
        }
        if (names != null) for (String n : names) if (low(n).startsWith(name)) return false;
        return true;
    }

    /** A to Z made small and nothing else, as the list compares. */
    static String low(String s) {
        StringBuilder b = null;
        for (int i = 0; i < s.length(); i++) {
            char k = s.charAt(i);
            if (k < 'A' || k > 'Z') continue;
            if (b == null) b = new StringBuilder(s);
            b.setCharAt(i, (char) (k + 32));
        }
        return b == null ? s : b.toString();
    }
}

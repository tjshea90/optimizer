package com.tj.optimized;

/** What one look at the tablet's screen found. Filled by {@link Presser}, judged by {@link Visit}. */
final class Screen {
    static final int NOBODY = 0, OURS = 1, SETTINGS = 2, OTHER = 3;
    /** A button: not on the page, there but grey, or ready to press. */
    static final int NONE = 0, GREY = 1, ON = 2;

    /** Whose window is in front. */
    int front;
    /** The page names the app of this visit, and it is not a page of the visit before. */
    boolean page;
    /** "Force stop" on the App info page. */
    int force;
    /** Android's question "Force stop?" is up, with its OK button. */
    boolean asks;
    /** "Storage & cache" on the App info page. */
    boolean row;
    /** "Clear cache" on the storage page. */
    int clear;
    /** The storage page is still adding up sizes. */
    boolean computing;
    /** Android's own mark on the app: stopped until somebody opens it. */
    boolean stopped;
    /** Android is tuning an app for this one, and clears no cache until it is through. */
    boolean held;
}

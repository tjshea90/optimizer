package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.Test;

/** Which paths Android is asked to look at again. Each that is asked for takes every name off the list that begins the same. */
public class GhostsTest {
    private static final String ROOT = "/storage/emulated/0";
    private final Set<String> there = new TreeSet<>(), list = new TreeSet<>(String.CASE_INSENSITIVE_ORDER), notUsable = new TreeSet<>();
    private Ghosts g;

    private void live(String... paths) {
        for (String p : paths) {
            there.add(ROOT + "/" + p);
            list.add(ROOT + "/" + p);
        }
    }

    private void gone(String... paths) {
        for (String p : paths) list.add(ROOT + "/" + p);
    }

    private List<String> ask() {
        g = new Ghosts(ROOT, p -> !there.contains(p));
        int id = 1;
        for (String p : list) g.row(id++, p, !notUsable.contains(p));
        List<String> out = new ArrayList<>();
        for (Ghosts.Ask a : g.end()) {
            out.add(a.path.substring(ROOT.length() + 1));
            // Whatever else is decided: nothing that is there may begin like a path that is asked for.
            for (String p : there) assertFalse(a.path + " takes " + p, Ghosts.low(p).startsWith(Ghosts.low(a.path)));
        }
        return out;
    }

    @Test
    public void aMissingFileIsAskedForAndALiveOneIsNot() {
        live("DCIM", "DCIM/a.jpg", "DCIM/c.jpg");
        gone("DCIM/b.jpg");
        assertEquals(Arrays.asList("DCIM/b.jpg"), ask());
        assertEquals(4, g.rows);
        assertEquals(1, g.missing);
        assertEquals(3, g.there);
    }

    @Test
    public void aMissingFolderBesideOneThatBeginsTheSame() {
        live("Trip 2026", "Trip 2026/a.jpg");
        gone("Trip");
        assertEquals(Arrays.asList(), ask());
        assertEquals(1, g.crowded);
        gone("Trip/x.jpg", "Trip/y.jpg");
        assertEquals("what lay in it can be asked for by itself", Arrays.asList("Trip/x.jpg", "Trip/y.jpg"), ask());
    }

    @Test
    public void aMissingFileBesideItsCopy() {
        live("a.jpg.bak");
        gone("a.jpg");
        assertEquals(Arrays.asList(), ask());
        assertEquals(1, g.crowded);
    }

    @Test
    public void largeAndSmallLettersAreTheSame() {
        live("trip 2026/a.jpg");
        gone("TRIP");
        assertEquals(Arrays.asList(), ask());
    }

    @Test
    public void aMissingFolderIsOnePath() {
        live("Z.jpg");
        gone("Old", "Old/a.jpg", "Old/b.jpg", "Old/deep/c.jpg");
        g = null;
        assertEquals(Arrays.asList("Old"), ask());
        assertEquals(4, g.end().get(0).ids.size());
    }

    @Test
    public void whatIsNotUsableCountsAsThere() {
        live("z.jpg");
        gone("List", "List 2.m3u");
        notUsable.add(ROOT + "/List 2.m3u");
        assertEquals(Arrays.asList(), ask());
        assertEquals(1, g.missing);
    }

    @Test
    public void nothingOutsideTheStorageIsAskedFor() {
        g = new Ghosts(ROOT, p -> true);
        for (String p : new String[] {"/data/x", "Download/x", ROOT, ROOT + "/", ROOT + "/a/../b", ROOT + "/a/..", "/storage/emulated/00/x", "/storage/1234-5678/x", null}) g.row(1, p, true);
        assertTrue(g.end().isEmpty());
        assertEquals(0, g.missing);
        assertEquals("nothing proves that the storage is there", 0, g.there);
    }

    @Test
    public void manyMissing() {
        live("a.jpg");
        for (int k = 0; k < 600; k++) gone(String.format("Pictures/%04d.jpg", k));
        assertEquals(600, ask().size());
    }

    @Test
    public void lookedAtOnceMoreRightBefore() {
        g = new Ghosts(ROOT, p -> !there.contains(p));
        String[] beside = {"other.jpg"};
        assertTrue(g.stillAlone(ROOT + "/D/a.jpg", p -> beside));
        assertFalse("not on the list, but there", g.stillAlone(ROOT + "/E/a.jpg", p -> new String[] {"A.JPG.part"}));
        there.add(ROOT + "/D/b.jpg");
        assertFalse("it is back", g.stillAlone(ROOT + "/D/b.jpg", p -> beside));
        assertTrue("its folder is gone too", g.stillAlone(ROOT + "/F/a.jpg", p -> null));
    }
}

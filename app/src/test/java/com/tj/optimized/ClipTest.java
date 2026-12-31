package com.tj.optimized;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

/** "Empty" may be said only when nobody holds a copy, and everybody has said so. */
public class ClipTest {
    @Test
    public void emptyOnlyWhenBothAre() {
        assertEquals(Clip.GONE, Clip.left(false, Clip.GONE));
        for (int swoop : new int[] {Clip.ASKING, Clip.HERE, Clip.OLD, Clip.SILENT, Clip.ASLEEP}) assertNotEquals(Clip.GONE, Clip.left(false, swoop));
        for (int swoop = Clip.ASKING; swoop <= Clip.ASLEEP; swoop++) assertEquals("a copy on Android's clipboard counts always", Clip.HERE, Clip.left(true, swoop));
    }

    @Test
    public void whatSwoopAnswers() {
        assertEquals(Clip.GONE, Clip.meaning(1));
        assertEquals(Clip.HERE, Clip.meaning(2));
        assertEquals("nobody heard it", Clip.SILENT, Clip.meaning(0));
        assertEquals("an answer nobody knows is none", Clip.SILENT, Clip.meaning(3));
    }
}

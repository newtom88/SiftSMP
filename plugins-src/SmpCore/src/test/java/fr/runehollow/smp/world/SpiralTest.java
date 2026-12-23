package fr.runehollow.smp.world;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class SpiralTest {
    @Test public void everyChunkIsVisitedOnce() {
        Set<Long> seen = new HashSet<>();
        int radius = 20;
        long total = (2L * radius + 1) * (2 * radius + 1);
        for (long i = 0; i < total; i++) {
            int[] at = Spiral.at(i);
            assertTrue(Math.abs(at[0]) <= radius && Math.abs(at[1]) <= radius);
            assertTrue("deux fois : " + i, seen.add(((long) at[0] << 32) ^ (at[1] & 0xffffffffL)));
        }
        assertEquals(total, seen.size());
    }

    @Test public void theWholeMapIsCovered() {
        long total = Spiral.total(10_000);
        int[] last = Spiral.at(total - 1);
        assertTrue(Math.max(Math.abs(last[0]), Math.abs(last[1])) * 16 >= 5000);
        int[] beyond = Spiral.at(total);
        assertTrue(Math.max(Math.abs(beyond[0]), Math.abs(beyond[1])) > Math.max(Math.abs(last[0]), Math.abs(last[1])));
    }
}

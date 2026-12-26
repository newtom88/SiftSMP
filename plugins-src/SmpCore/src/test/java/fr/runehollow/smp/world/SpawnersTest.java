package fr.runehollow.smp.world;

import org.junit.Test;

import java.util.stream.IntStream;

import static org.junit.Assert.*;

public class SpawnersTest {

    @Test public void onlyAQuarterOfTheExpOnAverage() {
        for (int exp : new int[]{1, 2, 3, 5, 80}) {
            int total = 0;
            for (int draw = 0; draw < 100; draw++) total += Spawners.share(exp, 25, draw);
            assertEquals(exp * 25, total);
        }
        assertEquals(20, Spawners.share(80, 25, 0));
        assertTrue(IntStream.range(0, 100).allMatch(draw -> Spawners.share(5, 100, draw) == 5 && Spawners.share(5, 0, draw) == 0));
    }
}

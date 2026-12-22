package fr.runehollow.smp.world;

import fr.runehollow.smp.util.Durations;
import org.junit.Test;

import static org.junit.Assert.*;

public class WorldTest {
    @Test public void durations() {
        assertEquals(30 * 60_000, Durations.parse("30m"));
        assertEquals(36 * 3_600_000L, Durations.parse("1j12h"));
        assertEquals(3 * 86_400_000L, Durations.parse("3J"));
        for (String bad : new String[]{"", "12", "h", "0m", "1h x", "x1h", "-5m"}) assertEquals(bad, -1, Durations.parse(bad));
    }

    @Test public void spawnersOnlyGetFaster() {
        for (int level = 2; level <= SpawnerLevel.MAX; level++) {
            assertTrue(SpawnerLevel.of(level).perMinute() > SpawnerLevel.of(level - 1).perMinute());
            assertTrue(SpawnerLevel.of(level).minDelay() < SpawnerLevel.of(level).maxDelay());
        }
        assertEquals(200, SpawnerLevel.of(0).minDelay());
        assertEquals(SpawnerLevel.of(SpawnerLevel.MAX), SpawnerLevel.of(99));
    }
}

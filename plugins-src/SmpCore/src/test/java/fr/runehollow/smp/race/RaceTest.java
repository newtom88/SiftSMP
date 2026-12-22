package fr.runehollow.smp.race;

import fr.runehollow.smp.hardcore.HardcoreRules;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.Assert.*;

public class RaceTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void raceIsSavedReplacedAndForgotten() throws Exception {
        Path file = folder.getRoot().toPath().resolve("races.db");
        UUID tom = UUID.randomUUID();
        UUID lea = UUID.randomUUID();
        try (RaceStore store = new RaceStore(file)) {
            store.set(tom, Race.CREEPER);
            store.set(tom, Race.BLAZE);
            store.set(lea, Race.PHANTOM);
            store.set(lea, null);
            store.exile(tom, true);
            store.exile(tom, true);
            store.exile(lea, true);
            store.exile(lea, false);
        }
        try (RaceStore store = new RaceStore(file)) {
            assertEquals(Map.of(tom, Race.BLAZE), store.all());
            assertEquals(java.util.Set.of(tom), store.exiles());
        }
    }

    @Test public void phantomHeartsAndRevivals() {
        HardcoreRules rules = new HardcoreRules(20, 4, 8, 5);
        int bonus = Race.PHANTOM.healthBonus();
        assertEquals(14, rules.maxHealth(0, bonus));
        assertEquals(10, rules.maxHealth(1, bonus));
        assertEquals(8, rules.maxHealth(2, bonus));
        assertEquals(20, rules.maxHealth(0, Race.HUMAIN.healthBonus()));
    }

    @Test public void waterNeverKills() {
        assertEquals(2, Race.harmless(2, 20), 0);
        assertEquals(1, Race.harmless(2, 3), 0);
        assertEquals(0, Race.harmless(2, 2), 0);
        assertEquals(0, Race.harmless(2, 0.5), 0);
    }

    @Test public void nightHoursAndNames() {
        assertFalse(Race.isNight(0));
        assertFalse(Race.isNight(12_999));
        assertTrue(Race.isNight(13_000));
        assertTrue(Race.isNight(18_000));
        assertFalse(Race.isNight(23_000));
        assertEquals(Optional.of(Race.ENDER), Race.parse("ender"));
        assertTrue(Race.parse("aucune").isEmpty());
        for (Race race : Race.values()) {
            assertNotNull(race.icon(), org.bukkit.Material.getMaterial(race.icon()));
        }
    }
}

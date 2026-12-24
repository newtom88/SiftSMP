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

    @Test public void masteryNeedsBranchesAndIsUnique() throws Exception {
        RaceTree.Skills skills = RaceTree.Skills.NONE.gain(RaceTree.need(9));
        assertFalse(skills.canMaster());
        for (int i = 0; i < 3; i++) skills = skills.learn(RaceTree.Branch.CORPS).learn(RaceTree.Branch.VOLONTE);
        assertTrue(skills.canMaster());
        skills = skills.master(2);
        assertEquals(0, skills.free());
        assertFalse(skills.canMaster());
        assertEquals(9, skills.reset().free());
        for (Race race : Race.values()) {
            assertEquals(2, Mastery.of(race).size());
            for (Mastery mastery : Mastery.of(race)) assertNotNull(mastery.icon(), org.bukkit.Material.getMaterial(mastery.icon()));
        }
        assertEquals(Mastery.VETERAN, Mastery.of(Race.HUMAIN, 2));
        assertNull(Mastery.of(Race.HUMAIN, 0));

        Path file = folder.getRoot().toPath().resolve("races.db");
        UUID tom = UUID.randomUUID();
        UUID lea = UUID.randomUUID();
        try (RaceStore store = new RaceStore(file)) {
            store.saveSkills(Map.of(tom, skills, lea, RaceTree.Skills.NONE.gain(300)));
        }
        try (RaceStore store = new RaceStore(file)) {
            assertEquals(skills, store.skills().get(tom));
            assertEquals(0, store.skills().get(lea).mastery());
            store.saveSkills(Map.of(tom, skills.reset()));
            assertEquals(0, store.skills().get(tom).mastery());
        }
    }

    @Test public void heartsDependOnRaceOnly() {
        HardcoreRules rules = new HardcoreRules(20, 5);
        assertEquals(14, rules.maxHealth(Race.PHANTOM.healthBonus()));
        assertEquals(20, rules.maxHealth(Race.HUMAIN.healthBonus()));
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

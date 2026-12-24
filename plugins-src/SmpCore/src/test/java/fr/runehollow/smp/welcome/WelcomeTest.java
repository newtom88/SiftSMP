package fr.runehollow.smp.welcome;

import fr.runehollow.smp.clan.ClanLevel;
import fr.runehollow.smp.race.RaceTree;
import fr.runehollow.smp.util.Items;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.UUID;

import static org.junit.Assert.*;

public class WelcomeTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void streaks() throws Exception {
        UUID id = UUID.randomUUID();
        assertEquals(1, WelcomeStore.Streak.next(null, 100));
        assertEquals(5, WelcomeStore.Streak.next(new WelcomeStore.Streak(id, 99, 4), 100));
        assertEquals(1, WelcomeStore.Streak.next(new WelcomeStore.Streak(id, 98, 4), 100));
        try (WelcomeStore store = new WelcomeStore(folder.getRoot().toPath().resolve("accueil.db"))) {
            assertEquals(-1, store.radius());
            store.radius(0);
            assertEquals(0, store.radius());
            store.claim(new WelcomeStore.Streak(id, 100, 5));
            assertEquals(5, store.streaks().get(id).streak());
        }
    }

    @Test public void raceTree() {
        assertEquals(0, RaceTree.points(199));
        assertEquals(1, RaceTree.points(200));
        assertEquals(12, RaceTree.points(1_000_000));
        RaceTree.Skills skills = RaceTree.Skills.NONE.gain(600);
        assertEquals(2, skills.free());
        skills = skills.learn(RaceTree.Branch.CORPS).learn(RaceTree.Branch.CORPS);
        assertFalse(skills.canLearn(RaceTree.Branch.POUVOIR));
        assertEquals(2, skills.reset().free());
    }

    @Test public void clanLevelsAlwaysGiveSomething() {
        for (int level = 2; level <= ClanLevel.MAX; level++) assertFalse("" + level, ClanLevel.gains(level).isEmpty());
        assertEquals(0, ClanLevel.chest(1));
        assertEquals(7, ClanLevel.claims(ClanLevel.MAX));
    }

    @Test public void wrapsText() {
        assertEquals(java.util.List.of("un deux", "trois"), Items.wrap("un deux trois", 9));
    }
}

package fr.runehollow.smp.job;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class JobTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();

    @Test public void levelsMatchTotals() {
        assertEquals(1, Levels.level(0));
        for (int level = 2; level <= Levels.MAX; level++) {
            assertEquals(level, Levels.level(Levels.total(level)));
            assertEquals(level - 1, Levels.level(Levels.total(level) - 1));
            assertEquals(level == Levels.MAX ? 100 : 0, Levels.percent(Levels.total(level)));
        }
        assertEquals(100, Levels.level(Long.MAX_VALUE));
    }

    @Test public void payAndPerksGrow() {
        assertEquals(1010, Levels.pay(1000, 1));
        assertEquals(2000, Levels.pay(1000, 100));
        assertEquals(0, Levels.perk(0, 20), 0);
        assertEquals(10, Levels.perk(50, 20), 0);
        assertEquals(20, Levels.anvilCost(39, 100, 50));
        assertEquals(1, Levels.anvilCost(1, 100, 50));
        assertEquals(0, Levels.anvilCost(0, 100, 50));
        assertTrue(Levels.anvilCost(30, 100, 500) >= 1);
    }

    @Test public void progressSurvivesQuittingAndRestart() throws Exception {
        try (JobStore store = new JobStore(folder.getRoot().toPath().resolve("jobs.db"))) {
            JobBook book = new JobBook(store);
            book.setActive(tom, Job.MINEUR, true, 5);
            book.setActive(tom, Job.FERMIER, true, 6);
            book.addXp(tom, Job.MINEUR, Levels.total(7));
            assertEquals(7, book.activeLevel(tom, Job.MINEUR));
            assertEquals(1, new JobBook(store).activeLevel(tom, Job.MINEUR));
            book.flush();
            book.setActive(tom, Job.MINEUR, false, 9);

            JobBook again = new JobBook(store);
            assertEquals(List.of(Job.FERMIER), again.active(tom));
            assertEquals(0, again.activeLevel(tom, Job.MINEUR));
            assertEquals(Levels.total(7), again.get(tom, Job.MINEUR).xp());
            assertEquals(1, again.top(Job.MINEUR, 10).size());
        }
    }

    @Test public void quittingKeepsUnsavedXp() throws Exception {
        try (JobStore store = new JobStore(folder.getRoot().toPath().resolve("jobs2.db"))) {
            JobBook book = new JobBook(store);
            book.setActive(tom, Job.PECHEUR, true, 5);
            book.addXp(tom, Job.PECHEUR, 1234);
            book.setActive(tom, Job.PECHEUR, false, 9);
            assertEquals(1234, new JobBook(store).get(tom, Job.PECHEUR).xp());
            book.addXp(tom, Job.PECHEUR, Long.MAX_VALUE / 2);
            assertEquals(Levels.total(100), book.get(tom, Job.PECHEUR).xp());
        }
    }

    @Test public void placedBlocksAreExact() {
        int[] list = {};
        for (int y : new int[]{-64, 0, 319}) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            int before = list.length;
            list = PlacedBlocks.with(list, PlacedBlocks.pack(x - 160, y, z + 320));
            assertEquals("collision", before + 1, list.length);
        }
        assertSame(list, PlacedBlocks.with(list, PlacedBlocks.pack(3, 0, 4)));
        int[] less = PlacedBlocks.without(list, PlacedBlocks.pack(3, 0, 4));
        assertEquals(list.length - 1, less.length);
        assertSame(less, PlacedBlocks.without(less, PlacedBlocks.pack(3, 0, 4)));
        assertNotSame(less, PlacedBlocks.without(less, PlacedBlocks.pack(3, -64, 4)));
        assertEquals(0, PlacedBlocks.without(new int[]{7}, 7).length);
    }

    /** Tous les noms de metiers.yml existent dans la vraie API. */
    @Test public void shippedFileIsValid() {
        List<String> warnings = new ArrayList<>();
        Rewards rewards = Rewards.read(YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/metiers.yml"), StandardCharsets.UTF_8)), warnings::add);
        assertEquals(List.of(), warnings);
        assertEquals(new Rewards.Reward(60, 15_000), rewards.get(Job.MINEUR, Rewards.Source.BLOCS, "DIAMOND_ORE"));
        assertNull(rewards.get(Job.FERMIER, Rewards.Source.BLOCS, "DIAMOND_ORE"));
        for (Job job : Job.values()) {
            assertFalse(rewards.of(job).isEmpty());
            assertNotNull(job.icon(), org.bukkit.Material.getMaterial(job.icon()));
            int entries = rewards.of(job).values().stream().mapToInt(java.util.Map::size).sum();
            assertTrue(job + " : " + entries, entries > 0);
        }
    }
}

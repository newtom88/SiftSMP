package fr.runehollow.smp.job;

import org.bukkit.Material;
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

    private static DailyQuests day(long day, int bonus, int... progress) {
        List<DailyQuests.Entry> entries = new ArrayList<>();
        for (int p : progress) entries.add(new DailyQuests.Entry(Job.MINEUR, "q" + entries.size(), p, 10));
        return new DailyQuests(day, bonus, entries);
    }

    @Test public void levelsMatchTotals() {
        assertEquals(1, Levels.level(0));
        for (int level = 2; level <= Levels.MAX; level++) {
            assertEquals(level, Levels.level(Levels.total(level)));
            assertEquals(level - 1, Levels.level(Levels.total(level) - 1));
            assertEquals(level == Levels.MAX ? 100 : 0, Levels.percent(Levels.total(level)));
            assertTrue(Levels.percent(Levels.total(level) - 1) == 99);
        }
        assertEquals(20, Levels.level(Long.MAX_VALUE));
    }

    @Test public void questsGiveOnePercentWhenAllDone() {
        DailyQuests day = day(5, 7, 0, 10, 10);
        assertEquals(7, day.advance(0, 9, 30).bonus());
        DailyQuests done = day.advance(0, 500, 30);
        assertEquals(8, done.bonus());
        assertEquals(10, done.entries().getFirst().progress());
        // Une quête finie ne rapporte pas deux fois.
        assertSame(done, done.advance(0, 5, 30));
        assertEquals(30, day(5, 30, 9, 10, 10).advance(0, 1, 30).bonus());
        assertFalse(day(5, 0).complete());
    }

    @Test public void missingADayHalvesTheBonus() {
        assertEquals(12, day(5, 12, 10, 10, 10).bonusOn(6));
        assertEquals(6, day(5, 12, 10, 9, 10).bonusOn(6));
        assertEquals(6, day(5, 12, 10, 10, 10).bonusOn(7));
        assertEquals(3, day(5, 12, 0, 0, 0).bonusOn(7));
        assertEquals(0, day(5, 12, 0, 0, 0).bonusOn(5000));
        assertEquals(12, day(5, 12, 0, 0, 0).bonusOn(5));
    }

    @Test public void everythingSurvivesRestart() throws Exception {
        try (JobStore store = new JobStore(folder.getRoot().toPath().resolve("p.db"))) {
            JobBook book = new JobBook(store);
            book.addXp(tom, Job.MINEUR, Levels.total(7));
            book.setDay(tom, day(9, 4, 3, 10));
            assertEquals(1, new JobBook(store).level(tom, Job.MINEUR));
            book.flush();
            JobBook again = new JobBook(store);
            assertEquals(7, again.level(tom, Job.MINEUR));
            assertEquals(1, again.level(tom, Job.FERMIER));
            assertEquals(day(9, 4, 3, 10), again.day(tom));
            again.setDay(tom, day(10, 5, 1));
            again.flush();
            assertEquals(day(10, 5, 1), new JobBook(store).day(tom));
            again.addXp(tom, Job.MINEUR, Long.MAX_VALUE / 2);
            assertEquals(Levels.total(20), again.xp(tom, Job.MINEUR));
            assertEquals(1, again.top(Job.MINEUR, 10).size());
            assertTrue(again.top(Job.CHASSEUR, 10).isEmpty());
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

    @Test public void enchantsFitTheRightTools() {
        for (Job job : Job.values()) {
            assertEquals(2, java.util.Arrays.stream(JobEnchant.values()).filter(e -> e.job() == job).count());
        }
        assertTrue(JobEnchant.FILON.fits("DIAMOND_PICKAXE"));
        assertFalse(JobEnchant.ABATTAGE.fits("DIAMOND_PICKAXE"));
        assertTrue(JobEnchant.ABATTAGE.fits("IRON_AXE"));
        assertTrue(JobEnchant.TREMPE.fits("NETHERITE_BOOTS"));
        assertFalse(JobEnchant.TREMPE.fits("ELYTRA"));
        for (JobEnchant enchant : JobEnchant.values()) {
            assertEquals(0, enchant.value(0));
            assertTrue(enchant.value(1) < enchant.value(2) && enchant.value(2) < enchant.value(3));
            for (int level = 1; level <= 3; level++) {
                assertTrue(enchant.describe(level).contains("" + enchant.value(level)));
                assertFalse(enchant.describe(level).contains("%%"));
                assertTrue(Enchanter.isLine(enchant.label() + " " + JobEnchant.roman(level), enchant));
            }
        }
        assertFalse(Enchanter.isLine("Filon d'or de Tom", JobEnchant.FILON));
        assertEquals("IRON_ORE", EnchantListener.family("DEEPSLATE_IRON_ORE"));
        assertEquals("NETHER_GOLD_ORE", EnchantListener.family("NETHER_GOLD_ORE"));
    }

    @Test public void hammersAimWhereExpected() {
        assertEquals(2, CustomItem.MARTEAU_FER.hammerSize());
        assertEquals(3, CustomItem.MARTEAU_DIAMANT.hammerSize());
        assertEquals(5, CustomItem.MARTEAU_NETHERITE.hammerSize());
        assertEquals(0, CustomItem.PIOCHE_FOURNAISE.hammerSize());
        assertEquals(-1, ToolListener.start(3, 0.9));
        assertEquals(-2, ToolListener.start(5, 0.1));
        // 2 x 2 : le bloc visé (0) et son voisin du côté visé.
        assertEquals(-1, ToolListener.start(2, 0.2));
        assertEquals(0, ToolListener.start(2, 0.8));
        // Joueur debout en 64, visant à hauteur des yeux (65) : la zone part de ses pieds.
        assertEquals(-1, ToolListener.aboveFeet(-2, 65, 64));
        assertEquals(0, ToolListener.aboveFeet(-1, 64, 64));
        assertEquals(-2, ToolListener.aboveFeet(-2, 70, 64));
        // Viser sous ses pieds creuse normalement.
        assertEquals(-2, ToolListener.aboveFeet(-2, 63, 64));
    }

    /** Les fichiers livrés n'ont aucun nom inconnu, et chaque niveau 1 a de quoi commencer. */
    @Test public void shippedFilesAreValid() {
        List<String> warnings = new ArrayList<>();
        JobConfig config = JobConfig.read(job -> YamlConfiguration.loadConfiguration(new InputStreamReader(
                getClass().getResourceAsStream("/metiers/" + job.key() + ".yml"), StandardCharsets.UTF_8)), warnings::add);
        assertEquals(List.of(), warnings);
        assertEquals(new JobConfig.Action(60, 6), config.action(Job.MINEUR, JobConfig.Source.BLOCS, "DIAMOND_ORE"));
        for (Job job : Job.values()) {
            assertNotNull(Material.getMaterial(job.icon()));
            assertEquals(19, config.tiers(job).size());
            assertTrue(job + "", config.quests(job).values().stream().filter(q -> q.level() == 1).count() >= 3);
        }
        for (CustomItem item : CustomItem.values()) {
            assertNotNull(item + " sans niveau", config.lock(item.name()));
            assertNotNull(Material.getMaterial(item.base()));
            item.ingredients().values().forEach(name -> assertNotNull(name, Material.getMaterial(name)));
            assertTrue(item + " : 9 cases maximum", item.shape().stream().allMatch(r -> r.length() == item.shape().getFirst().length()));
            for (String row : item.shape()) for (char c : row.toCharArray()) {
                assertTrue(item + " " + c, c == ' ' || item.ingredients().containsKey(c));
            }
        }
    }
}

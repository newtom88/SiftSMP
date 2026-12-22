package fr.runehollow.smp.quest;

import fr.runehollow.smp.job.Job;
import fr.runehollow.smp.job.JobConfig;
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

public class QuestTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final List<String> warnings = new ArrayList<>();

    private static YamlConfiguration resource(String path) {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                QuestTest.class.getResourceAsStream(path), StandardCharsets.UTF_8));
    }

    private QuestConfig read(String text) throws Exception {
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString(text);
        return QuestConfig.read(file, name -> name.equals("STONE"), warnings::add);
    }

    private static final String TWO = """
            chapitres:
              un:
                quetes:
                  a: { type: blocs, cibles: [STONE], nombre: 10, argent: 5 }
                  b: { type: etat, cibles: [CLAN] }
              deux:
                apres: un
                quetes:
                  c: { type: resurrection }
            """;

    @Test public void shippedFileIsValid() {
        JobConfig jobs = JobConfig.read(job -> resource("/metiers/" + job.key() + ".yml"), warnings::add);
        QuestConfig config = QuestConfig.read(resource("/quetes.yml"),
                name -> Material.getMaterial(name) != null && jobs.hasBlock(Material.getMaterial(name)), warnings::add);
        assertEquals(List.of(), warnings);
        assertEquals(6, config.chapters().size());
        assertEquals(28, config.chapters().values().stream().mapToInt(c -> c.quests().size()).sum());
        assertEquals(6, config.clan().size());
        // La quête de niveau doit rester atteignable.
        assertTrue(Job.values().length > 0);
    }

    @Test public void chaptersOpenInOrder() throws Exception {
        QuestConfig config = read(TWO);
        QuestConfig.Quest a = config.chapters().get("un").quests().get(0);
        QuestConfig.Quest b = config.chapters().get("un").quests().get(1);
        try (QuestStore store = new QuestStore(folder.getRoot().toPath().resolve("q.db"))) {
            QuestBook book = new QuestBook(store);
            assertEquals(List.of(a), book.active(tom, config));
            assertFalse(book.add(tom, a, 9));
            assertTrue(book.add(tom, a, Integer.MAX_VALUE));
            // Terminée une seule fois : pas de double récompense.
            assertFalse(book.add(tom, a, 5));
            assertFalse(book.set(tom, a, 10));
            assertEquals(List.of(b), book.active(tom, config));
            assertFalse(book.unlocked(tom, config, config.chapters().get("deux")));
            assertTrue(book.set(tom, b, 1));
            assertEquals("c", book.active(tom, config).getFirst().id());
            assertEquals(List.of(a), book.active(UUID.randomUUID(), config));
        }
    }

    @Test public void progressSurvivesRestart() throws Exception {
        QuestConfig config = read(TWO);
        QuestConfig.Quest a = config.chapters().get("un").quests().getFirst();
        UUID clan = UUID.randomUUID();
        try (QuestStore store = new QuestStore(folder.getRoot().toPath().resolve("r.db"))) {
            QuestBook book = new QuestBook(store);
            book.add(tom, a, 4);
            book.setWeek(clan, new QuestStore.Week(7, "x", 0, 10, 500).add(3));
            book.flush();
            book = new QuestBook(store);
            assertEquals(4, book.progress(tom, a));
            assertEquals(new QuestStore.Week(7, "x", 3, 10, 500), book.week(clan));
            assertTrue(book.week(clan).add(Integer.MAX_VALUE).done());
            book.add(tom, a, 6);
            book.forgetClan(clan);
            book.flush();
            book = new QuestBook(store);
            assertTrue(book.done(tom, a));
            assertNull(book.week(clan));
        }
    }

    /** Situation qui redescend : l'avancement suit, mais une quête finie le reste. */
    @Test public void watchedValueCanGoDown() throws Exception {
        QuestConfig config = read("chapitres: { un: { quetes: { a: { type: etat, cibles: [ARGENT], nombre: 100 } } } }");
        QuestConfig.Quest a = config.chapters().get("un").quests().getFirst();
        try (QuestStore store = new QuestStore(folder.getRoot().toPath().resolve("w.db"))) {
            QuestBook book = new QuestBook(store);
            book.set(tom, a, 80);
            book.set(tom, a, 20);
            assertEquals(20, book.progress(tom, a));
            assertTrue(book.set(tom, a, 100));
            book.set(tom, a, 0);
            assertEquals(100, book.progress(tom, a));
        }
    }

    @Test public void mistakesAreReportedAndSkipped() throws Exception {
        QuestConfig config = read("""
                chapitres:
                  boucle: { apres: plus_bas, quetes: { a: { type: resurrection } } }
                  bon:
                    quetes:
                      b: { type: blocs, cibles: [DIRT] }
                      c: { type: nimporte, cibles: [STONE] }
                      d: { type: monstres, cibles: [DRAGONFLY] }
                      e: { type: livraison }
                      f: { type: resurrection }
                clan:
                  g: { type: livraison, cibles: [STONE] }
                """);
        assertEquals(6, warnings.size());
        assertEquals(1, config.chapters().size());
        assertEquals("f", config.chapters().get("bon").quests().getFirst().id());
        assertTrue(config.clan().isEmpty());
    }
}

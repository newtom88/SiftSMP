package fr.runehollow.smp.war;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.Assert.*;

public class WarStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void scoresAndWinner() throws Exception {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Path file = folder.getRoot().toPath().resolve("guerres.db");
        try (WarStore store = new WarStore(file)) {
            WarStore.War war = store.open(a, b, 500, 1000, 2000);
            assertNull(war.winner());
            assertFalse(war.running(999));
            assertTrue(war.running(1000));
            assertFalse(war.running(2000));
            war = war.scored(b, 1);
            store.score(war);
            assertEquals(b, war.winner());
            assertEquals(1, war.kills(b));
            assertEquals(a, war.enemy(b));
        }
        try (WarStore store = new WarStore(file)) {
            WarStore.War war = store.all().getFirst();
            assertEquals(0, war.firstKills());
            assertEquals(1, war.secondKills());
            assertEquals(500, war.stake());
            store.close(war);
            assertTrue(store.all().isEmpty());
        }
    }
}

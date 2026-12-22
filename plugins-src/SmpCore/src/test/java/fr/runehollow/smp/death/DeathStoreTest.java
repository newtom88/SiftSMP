package fr.runehollow.smp.death;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.Assert.*;

public class DeathStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final UUID lea = UUID.randomUUID();

    @Test public void everythingSurvivesARestart() throws Exception {
        Path file = folder.getRoot().toPath().resolve("mort.db");
        try (DeathStore store = new DeathStore(file)) {
            DeathStore.Grave first = store.bury("world", 1, -60, 3, tom, "Tom", null, lea, 1000, new byte[]{1, 2});
            DeathStore.Grave second = store.bury("world", 1, -59, 3, lea, "Léa", tom, null, 2000, new byte[]{3});
            store.content(first.id(), new byte[0]);
            store.unbury(second.id());
            store.record(new DeathStore.Death(tom, "Tom", "lave", 1000, 500));
            store.record(new DeathStore.Death(lea, "Léa", "zombie", 2000, 900));
            store.record(new DeathStore.Death(tom, "Tom", "chute", 3000, 100));
            store.setBounty(new DeathStore.Bounty(tom, "Tom", 500));
            store.setBounty(new DeathStore.Bounty(tom, "Tom", 800));
        }
        try (DeathStore store = new DeathStore(file)) {
            assertEquals(1, store.graves().size());
            DeathStore.Grave grave = store.graves().getFirst();
            assertEquals(-60, grave.y());
            assertNull(grave.clan());
            assertEquals(lea, grave.killer());
            assertEquals(0, grave.items().length);
            assertEquals("chute", store.lastDeaths(2).getFirst().cause());
            assertEquals(2, store.lastDeaths(2).size());
            assertEquals("Léa", store.longestLife().orElseThrow().name());
            assertEquals(3, store.deathCount());
            assertEquals(800, store.bounties().get(tom).amount());
            store.clearBounty(tom);
            assertTrue(store.bounties().isEmpty());
        }
    }
}

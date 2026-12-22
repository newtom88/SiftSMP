package fr.runehollow.smp.stall;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.sql.SQLException;
import java.util.UUID;

import static org.junit.Assert.*;

public class StallStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void oneStallPerChest() throws Exception {
        try (StallStore store = new StallStore(folder.getRoot().toPath().resolve("boutiques.db"))) {
            StallStore.Stall stall = store.create("world", 1, 2, 3, UUID.randomUUID(), "Tom", new byte[]{7}, 16, 250);
            assertThrows(SQLException.class, () -> store.create("world", 1, 2, 3, UUID.randomUUID(), "Léa", new byte[]{7}, 1, 1));
            assertEquals(250, store.all().getFirst().price());
            store.delete(stall.id());
            assertTrue(store.all().isEmpty());
        }
    }
}

package fr.runehollow.smp.hardcore;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class SqliteSoulStoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void savesUpdatesAndReloads() throws Exception {
        Path file = folder.getRoot().toPath().resolve("ames.db");
        Soul dead = Soul.fresh(UUID.randomUUID(), ".Léa 42").die(".Léa 42", "tuée par l'Ender Dragon", 123456789012L, "end 1 2 3");
        try (SqliteSoulStore store = new SqliteSoulStore(file)) {
            store.save(Soul.fresh(dead.id(), ".Léa 42"));
            store.save(dead);
        }
        try (SqliteSoulStore store = new SqliteSoulStore(file)) {
            assertEquals(List.of(dead), store.loadAll());
        }
    }
}

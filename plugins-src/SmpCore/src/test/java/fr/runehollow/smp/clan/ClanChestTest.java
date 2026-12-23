package fr.runehollow.smp.clan;

import fr.runehollow.smp.util.SqliteStore;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class ClanChestTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void historyRightsAndSafeCopy() throws Exception {
        Path root = folder.getRoot().toPath();
        UUID clan = UUID.randomUUID();
        try (ClanLevelStore store = new ClanLevelStore(root.resolve("clans-niveaux.db"))) {
            assertFalse(store.officersOnly(clan));
            store.officersOnly(clan, true);
            assertTrue(store.officersOnly(clan));
            for (int i = 0; i < 210; i++) store.log(clan, i, "Tom", Map.of("diamond", -i));
            assertEquals(200, store.log(clan, 1000).size());
            assertEquals(-209, store.log(clan, 1).getFirst().delta());
            // Deux fois : la copie précédente est remplacée.
            SqliteStore.copyAll(root.resolve("sauvegarde"));
            SqliteStore.copyAll(root.resolve("sauvegarde"));
        }
        Path copy = root.resolve("sauvegarde").resolve("clans-niveaux.db.copie");
        assertTrue(Files.exists(copy));
        try (ClanLevelStore store = new ClanLevelStore(copy)) {
            assertEquals(200, store.log(clan, 1000).size());
            store.delete(clan);
            assertTrue(store.log(clan, 1).isEmpty());
        }
    }
}

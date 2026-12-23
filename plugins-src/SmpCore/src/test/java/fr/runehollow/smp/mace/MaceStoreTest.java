package fr.runehollow.smp.mace;

import fr.runehollow.smp.mace.MaceStore.Kind;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

public class MaceStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void oneOfEachKindAtMost() throws Exception {
        var file = folder.getRoot().toPath().resolve("masses.db");
        try (MaceStore store = new MaceStore(file)) {
            store.save(new MaceStore.Mace(Kind.DENSITE, "a", "Tom", 1));
            store.save(new MaceStore.Mace(Kind.DENSITE, "b", "Lea", 2));
            store.save(new MaceStore.Mace(Kind.BRECHE, "c", "Tom", 3));
        }
        try (MaceStore store = new MaceStore(file)) {
            assertEquals(2, store.all().size());
            assertEquals("b", store.all().get(Kind.DENSITE).id());
            store.free(Kind.BRECHE);
            assertFalse(store.all().containsKey(Kind.BRECHE));
        }
    }
}

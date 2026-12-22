package fr.runehollow.smp.hardcore;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class SoulRegistryTest {

    private static final class MemoryStore implements SoulStore {
        final Map<UUID, Soul> saved = new HashMap<>();
        boolean broken;

        @Override public List<Soul> loadAll() { return new ArrayList<>(saved.values()); }
        @Override public void save(Soul soul) {
            if (broken) throw new IllegalStateException("disque plein");
            saved.put(soul.id(), soul);
        }
        @Override public void close() { }
    }

    private final UUID tom = UUID.randomUUID();
    private final MemoryStore store = new MemoryStore();
    private SoulRegistry registry;

    @Before public void setUp() throws Exception { registry = new SoulRegistry(store); }

    @Test public void fullCycleSurvivesRestart() throws Exception {
        registry.die(tom, "Tom", "lave", 10, "world 0 0 0");
        registry = new SoulRegistry(store);
        assertTrue(registry.dead(tom).isPresent());

        assertTrue(registry.revive(tom, "Lea", true));
        registry = new SoulRegistry(store);
        assertFalse(registry.dead(tom).isPresent());
        assertEquals(Soul.State.RETURNING, registry.get(tom, "Tom").state());

        registry.settle(tom);
        Soul soul = new SoulRegistry(store).get(tom, "Tom");
        assertEquals(Soul.State.ALIVE, soul.state());
        assertEquals(1, soul.revivals());
        assertEquals(1, soul.deaths());
    }

    @Test public void secondReviveIsRefused() throws Exception {
        registry.die(tom, "Tom", "lave", 10, "");
        assertTrue(registry.revive(tom, "Lea", true));
        assertFalse(registry.revive(tom, "Max", true));
        assertEquals(1, registry.get(tom, "Tom").revivals());
    }

    @Test public void adminReviveIsFree() throws Exception {
        registry.die(tom, "Tom", "lag", 10, "");
        registry.revive(tom, "Admin", false);
        assertEquals(0, registry.get(tom, "Tom").revivals());
    }

    @Test public void deathHoldsEvenIfDiskFails() {
        store.broken = true;
        assertThrows(IllegalStateException.class, () -> registry.die(tom, "Tom", "lave", 10, ""));
        assertTrue(registry.dead(tom).isPresent());
    }

    @Test public void failedReviveChangesNothing() throws Exception {
        registry.die(tom, "Tom", "lave", 10, "");
        store.broken = true;
        assertThrows(IllegalStateException.class, () -> registry.revive(tom, "Lea", true));
        assertTrue(registry.dead(tom).isPresent());
    }

    @Test public void exactCaseWinsAndNewestFirst() throws Exception {
        UUID other = UUID.randomUUID();
        registry.die(tom, "Tom", "", 10, "");
        registry.die(other, "tom", "", 20, "");
        assertEquals(tom, registry.deadByName("Tom").orElseThrow().id());
        assertEquals(other, registry.deadByName("tom").orElseThrow().id());
        assertEquals(other, registry.deadByName("TOM").orElseThrow().id());
        assertEquals(other, registry.allDead().getFirst().id());
    }
}

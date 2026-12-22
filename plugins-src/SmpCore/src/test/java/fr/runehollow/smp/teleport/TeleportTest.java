package fr.runehollow.smp.teleport;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Path;
import java.util.Random;
import java.util.UUID;

import static org.junit.Assert.*;

public class TeleportTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final UUID lea = UUID.randomUUID();
    private final UUID max = UUID.randomUUID();

    private static Place home(String name, double x) {
        return new Place(name, "world", x, 64.5, -3.25, 90.5f, -12f);
    }

    @Test public void homesAreLimitedButMovable() throws Exception {
        Path file = folder.getRoot().toPath().resolve("tp.db");
        try (TeleportStore store = new TeleportStore(file)) {
            for (int i = 0; i < 5; i++) assertTrue(store.setHome(tom, home("h" + i, i), 5));
            assertFalse(store.setHome(tom, home("h5", 5), 5));
            assertTrue(store.setHome(tom, home("h0", 99.75), 5));
            assertTrue(store.setHome(lea, home("h0", 1), 5));
            assertFalse(store.deleteHome(tom, "absent"));
            assertTrue(store.deleteHome(tom, "h4"));
            assertTrue(store.setHome(tom, home("h5", 5), 5));
        }
        try (TeleportStore store = new TeleportStore(file)) {
            assertEquals(5, store.homes(tom).size());
            assertEquals(home("h0", 99.75), store.homes(tom).getFirst());
            assertEquals(1, store.homes(lea).size());
        }
    }

    @Test public void cooldownsAreIndependentAndSurviveRestart() throws Exception {
        Path file = folder.getRoot().toPath().resolve("cd.db");
        try (TeleportStore store = new TeleportStore(file)) {
            assertEquals(0, store.remaining(tom, "rtp-nether", 1000));
            store.startCooldown(tom, "rtp-nether", 5000);
        }
        try (TeleportStore store = new TeleportStore(file)) {
            assertEquals(4000, store.remaining(tom, "rtp-nether", 1000));
            assertEquals(0, store.remaining(tom, "rtp-nether", 6000));
            assertEquals(0, store.remaining(tom, "rtp-end", 1000));
            assertEquals(0, store.remaining(lea, "rtp-nether", 1000));
        }
    }

    @Test public void visitsArePerPlayerAndWorld() throws Exception {
        try (TeleportStore store = new TeleportStore(folder.getRoot().toPath().resolve("v.db"))) {
            store.visit(tom, "world_nether");
            store.visit(tom, "world_nether");
            assertTrue(store.visited(tom, "world_nether"));
            assertFalse(store.visited(tom, "world_the_end"));
            assertFalse(store.visited(lea, "world_nether"));
        }
    }

    @Test public void randomPointsStayInTheRing() {
        Random random = new Random(1);
        int far = 0;
        for (int i = 0; i < 10_000; i++) {
            int[] p = Travel.randomPoint(random, 100, -200, 1000, 3000);
            double distance = Math.hypot(p[0] - 100, p[1] + 200);
            assertTrue(distance >= 998 && distance <= 3000);
            if (distance > 2236) far++;
        }
        // La moitié de la surface de l'anneau est au-delà de 2236 blocs.
        assertEquals(5000, far, 300);
    }

    @Test public void requestsExpireAndAreUsedOnce() {
        Requests requests = new Requests();
        assertTrue(requests.send(tom, max, false, 0, 60));
        assertFalse(requests.send(tom, max, false, 1, 61));
        assertTrue(requests.send(lea, max, false, 1, 61));
        assertEquals(lea, requests.take(max, null, 2).orElseThrow().from());
        assertEquals(tom, requests.take(max, tom, 2).orElseThrow().from());
        assertTrue(requests.take(max, null, 2).isEmpty());

        requests.send(tom, max, false, 0, 60);
        assertTrue(requests.take(max, tom, 60).isEmpty());
        requests.send(tom, max, false, 0, 60);
        requests.send(tom, lea, false, 0, 60);
        assertTrue(requests.take(max, tom, 1).isEmpty());
        // /tpahere après /tpa vers le même joueur : nouvelle demande, qui remplace l'autre.
        assertTrue(requests.send(tom, lea, true, 0, 60));
        assertTrue(requests.take(lea, tom, 1).orElseThrow().here());
        assertTrue(requests.take(lea, tom, 1).isEmpty());
        requests.send(tom, lea, false, 0, 60);
        requests.forget(tom);
        assertTrue(requests.take(lea, tom, 1).isEmpty());
    }

    @Test public void texts() {
        assertEquals("1 h 02 min", Travel.duration(3_725_000));
        assertEquals("1 min 05 s", Travel.duration(65_000));
        assertEquals("1 s", Travel.duration(900));
        assertEquals("1 h 00 min", Travel.duration(3_600_000));
        assertTrue(Travel.validHome("base_2"));
        for (String bad : new String[]{"", "Base", "é", "a b", "12345678901234567"}) assertFalse(bad, Travel.validHome(bad));
    }
}

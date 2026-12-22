package fr.runehollow.smp.claim;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class ClaimTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID loups = UUID.randomUUID();
    private final UUID ours = UUID.randomUUID();
    private ClaimStore store;
    private ClaimRegistry registry;

    private static Claim.Spot spot(int x) { return new Claim.Spot("world", x, -3); }

    @Before public void setUp() throws Exception {
        store = new ClaimStore(folder.getRoot().toPath().resolve("claims.db"));
        registry = new ClaimRegistry(store);
    }

    @Test public void oneThenOneEveryTwoMembers() {
        int[] expected = {1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6};
        for (int members = 0; members < expected.length; members++) {
            assertEquals(members + " membres", expected[members], ClaimRegistry.limit(members, 10, 1, 2));
        }
        // Accumuler des membres morts ne donne pas de claims sans fin.
        assertEquals(6, ClaimRegistry.limit(50, 10, 1, 2));
        assertEquals(11, ClaimRegistry.limit(10, 10, 1, 0));
    }

    @Test public void claimsAreExclusiveLimitedAndSaved() throws Exception {
        assertTrue(registry.claim(spot(0), loups, 2, 1));
        assertFalse(registry.claim(spot(0), ours, 2, 2));
        assertTrue(registry.claim(spot(1), loups, 2, 3));
        assertFalse(registry.claim(spot(2), loups, 2, 4));
        assertTrue(registry.claim(new Claim.Spot("world_nether", 0, -3), ours, 1, 5));
        registry = new ClaimRegistry(store);
        assertEquals(loups, registry.owner(spot(0)));
        assertNull(registry.owner(spot(2)));
        assertEquals(List.of(spot(0), spot(1)), registry.of(loups).stream().map(Claim::spot).toList());
        registry.release(spot(0));
        assertTrue(registry.claim(spot(0), ours, 5, 6));
    }

    @Test public void goneClanFreesItsLand() throws Exception {
        registry.claim(spot(0), loups, 5, 1);
        registry.claim(spot(1), ours, 5, 1);
        registry.releaseAll(loups);
        assertNull(new ClaimRegistry(store).owner(spot(0)));
        registry.prune(id -> false);
        assertTrue(new ClaimRegistry(store).isEmpty());
    }

    @Test public void excessIsReleasedAfterDelayNewestFirst() throws Exception {
        for (int i = 0; i < 4; i++) registry.claim(spot(i), loups, 4, 10 + i);
        assertEquals(ClaimRegistry.Excess.NONE, registry.checkExcess(loups, 4, 100, 50));
        assertEquals(ClaimRegistry.Excess.STARTED, registry.checkExcess(loups, 2, 100, 50));
        // Le délai survit à un redémarrage.
        registry = new ClaimRegistry(store);
        assertEquals(ClaimRegistry.Excess.WAITING, registry.checkExcess(loups, 2, 149, 50));
        assertEquals(4, registry.of(loups).size());
        assertEquals(ClaimRegistry.Excess.RELEASED, registry.checkExcess(loups, 2, 150, 50));
        assertEquals(List.of(spot(0), spot(1)), registry.of(loups).stream().map(Claim::spot).toList());
    }

    @Test public void recruitingInTimeResetsTheDelay() throws Exception {
        registry.claim(spot(0), loups, 2, 1);
        registry.claim(spot(1), loups, 2, 2);
        registry.checkExcess(loups, 1, 100, 50);
        assertEquals(ClaimRegistry.Excess.NONE, registry.checkExcess(loups, 2, 120, 50));
        assertEquals(ClaimRegistry.Excess.STARTED, registry.checkExcess(loups, 1, 200, 50));
        assertEquals(2, registry.of(loups).size());
    }
}

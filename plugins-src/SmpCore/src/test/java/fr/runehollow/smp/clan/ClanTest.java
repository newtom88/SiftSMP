package fr.runehollow.smp.clan;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;

public class ClanTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final UUID lea = UUID.randomUUID();
    private final UUID max = UUID.randomUUID();
    private final Set<UUID> dead = new HashSet<>();
    private ClanStore store;
    private ClanRegistry registry;
    private Clan loups;

    @Before public void setUp() throws Exception {
        store = new ClanStore(folder.getRoot().toPath().resolve("clans.db"));
        registry = new ClanRegistry(store);
        loups = registry.create(UUID.randomUUID(), "Loups", "LPS", tom, "Tom", 1);
        registry.join(loups, lea, "Lea", 2);
        registry.join(loups, max, "Max", 3);
    }

    private boolean alive(UUID id) { return !dead.contains(id); }

    /** Relit tout depuis le disque : la mémoire et la base doivent toujours dire pareil. */
    private Clan reload() throws Exception {
        registry = new ClanRegistry(store);
        loups = registry.find("loups").orElseThrow();
        return loups;
    }

    private Role role(UUID id) { return loups.member(id).orElseThrow().role(); }

    @Test public void namesAreUniqueAndValid() {
        assertTrue(registry.taken("LOUPS", "XX"));
        assertTrue(registry.taken("Autre", "lps"));
        assertTrue(registry.taken("LPS", "ZZ"));
        assertFalse(registry.taken("Ours", "ORS"));
        assertTrue(ClanRegistry.validName("Les-Loups_1"));
        assertFalse(ClanRegistry.validName("a b c"));
        assertFalse(ClanRegistry.validTag("TROPL"));
        assertThrows(IllegalStateException.class, () -> registry.join(loups, tom, "Tom", 9));
        assertThrows(IllegalStateException.class, () -> registry.create(UUID.randomUUID(), "Ours", "ORS", tom, "Tom", 9));
    }

    @Test public void rolesAndTransferSurviveRestart() throws Exception {
        registry.setRole(loups, loups.member(max).orElseThrow(), Role.OFFICIER);
        registry.transfer(loups, loups.member(lea).orElseThrow());
        reload();
        assertEquals(Role.CHEF, role(lea));
        assertEquals(Role.OFFICIER, role(tom));
        assertEquals(Role.OFFICIER, role(max));
        assertEquals(List.of("Lea", "Tom", "Max"), loups.ranked().stream().map(Clan.Member::name).toList());
        assertThrows(IllegalStateException.class,
                () -> registry.setRole(loups, loups.member(lea).orElseThrow(), Role.MEMBRE));
    }

    @Test public void leaderDeathPromotesBestLivingMember() throws Exception {
        registry.setRole(loups, loups.member(max).orElseThrow(), Role.OFFICIER);
        dead.add(tom);
        ClanRegistry.Fate fate = registry.settle(loups, this::alive);
        assertFalse(fate.extinct());
        assertEquals("Max", fate.leader().name());
        reload();
        assertEquals(Role.CHEF, role(max));
        assertEquals(1, loups.members().stream().filter(m -> m.role() == Role.CHEF).count());
        // Le mort garde sa place dans le clan.
        assertTrue(loups.member(tom).isPresent());
        assertNull(registry.settle(loups, this::alive).leader());
    }

    @Test public void clanDiesWithLastLivingMember() throws Exception {
        dead.addAll(List.of(tom, lea));
        assertFalse(registry.settle(loups, this::alive).extinct());
        dead.add(max);
        assertTrue(registry.settle(loups, this::alive).extinct());
        registry.dissolve(loups);
        registry = new ClanRegistry(store);
        assertTrue(registry.all().isEmpty());
        assertTrue(registry.of(tom).isEmpty());
        // Le nom et les joueurs sont de nouveau libres.
        registry.create(UUID.randomUUID(), "Loups", "LPS", tom, "Tom", 5);
    }

    @Test public void alliancesAreMutualAndCleaned() throws Exception {
        UUID zoe = UUID.randomUUID();
        Clan ours = registry.create(UUID.randomUUID(), "Ours", "ORS", zoe, "Zoe", 4);
        assertFalse(registry.friends(tom, zoe));
        registry.ally(ours, loups, true);
        reload();
        assertTrue(registry.friends(tom, zoe));
        assertTrue(registry.friends(tom, lea));
        assertFalse(registry.friends(tom, UUID.randomUUID()));
        registry.dissolve(registry.find("ORS").orElseThrow());
        assertTrue(loups.allies().isEmpty());
        assertTrue(reload().allies().isEmpty());
    }

    @Test public void leavingAndRenaming() throws Exception {
        registry.leave(loups, lea);
        registry.rename(max, "Maxou");
        reload();
        assertTrue(registry.of(lea).isEmpty());
        assertTrue(loups.memberByName("maxou").isPresent());
    }

    @Test public void pendingRequestsExpireAndAreUsedOnce() {
        Pending pending = new Pending();
        pending.add(tom, lea, 100);
        assertEquals(List.of(tom), pending.sendersTo(lea, 50));
        assertFalse(pending.take(lea, tom, 50));
        assertTrue(pending.take(tom, lea, 50));
        assertFalse(pending.take(tom, lea, 50));
        pending.add(tom, lea, 100);
        assertTrue(pending.sendersTo(lea, 100).isEmpty());
    }
}

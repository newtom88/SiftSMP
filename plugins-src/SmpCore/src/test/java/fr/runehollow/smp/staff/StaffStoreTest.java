package fr.runehollow.smp.staff;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.*;

public class StaffStoreTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final UUID lea = UUID.randomUUID();

    @Test public void sanctionsExpireAndCanBeLifted() throws Exception {
        var file = folder.getRoot().toPath().resolve("staff.db");
        try (StaffStore store = new StaffStore(file)) {
            store.punish(tom, "Tom", Sanction.Type.WARN, "langage", "Admin", 1000, 0);
            store.punish(tom, "Tom", Sanction.Type.MUTE, "spam", "Admin", 2000, 5000);
            Sanction ban = store.punish(lea, "Léa", Sanction.Type.BAN, "x-ray", "Admin", 3000, 0);
            assertEquals(2, store.active(4000).size());
            assertEquals("le muet a fini sa peine", 1, store.active(6000).size());
            store.lift(ban.id(), "Admin");
            store.rank(tom, "moderateur");
            store.rank(lea, "guide");
            store.rank(lea, null);
        }
        try (StaffStore store = new StaffStore(file)) {
            assertTrue(store.active(4000).stream().noneMatch(s -> s.player().equals(lea)));
            assertEquals("spam", store.record(tom).getFirst().reason());
            assertEquals("Admin", store.record(lea).getFirst().lifted());
            assertEquals(Map.of(tom, "moderateur"), store.ranks());
        }
    }

    @Test public void aReportIsClosedOnlyOnce() throws Exception {
        try (StaffStore store = new StaffStore(folder.getRoot().toPath().resolve("r.db"))) {
            store.report(tom, "Tom", lea, "Léa", "triche", 1000, "world;1.0;2.0;3.0;0.0;0.0");
            store.report(tom, "Tom", null, "Bug", "coffre", 2000, "world;1.0;2.0;3.0;0.0;0.0");
            Report first = store.reports().getFirst();
            store.handle(first.id(), "Admin");
            assertEquals("Admin", store.reports().getFirst().handler());
            assertTrue(store.close(first.id(), "Admin : résolu"));
            assertFalse(store.close(first.id(), "Autre : sans suite"));
            assertEquals(1, store.reports().size());
            assertNull(store.reports().getFirst().target());
        }
    }

    @Test public void staffBelongingsSurviveACrash() throws Exception {
        var file = folder.getRoot().toPath().resolve("service.db");
        try (DutyStore store = new DutyStore(file)) {
            store.save(tom, new DutyStore.Saved("0,38", new byte[]{1, 2, 3}, "world;1.5;64.0;-3.5;90.0;0.0", 12, 0.25f, 17.5, 18));
            Luck luck = new Luck("Tom", 10, 1, 0, 0);
            luck.add(Luck.Kind.DIAMOND, 5);
            store.luck(Map.of(tom, luck));
        }
        try (DutyStore store = new DutyStore(file)) {
            DutyStore.Saved saved = store.saved(tom).orElseThrow();
            assertArrayEquals(new byte[]{1, 2, 3}, saved.items());
            assertEquals(17.5, saved.health(), 0);
            assertEquals(0.25f, saved.progress(), 0);
            store.forget(tom);
            assertTrue(store.saved(tom).isEmpty());
            assertEquals(2, store.luck().get(tom).total(Luck.Kind.DIAMOND));
        }
    }

    @Test public void onlyUnlikelyMinersAreReported() {
        Luck honest = new Luck("Léa", 0, 0, 0, 0);
        for (int i = 0; i < 1500; i++) honest.add(Luck.Kind.DEEP, 100 + i / 50);
        for (int i = 0; i < 18; i++) honest.add(Luck.Kind.DIAMOND, 110);
        assertFalse(honest.suspicious(Luck.Kind.DIAMOND, Luck.Kind.DEEP, 130, 16, 5));

        Luck cheater = new Luck("Tom", 50_000, 400, 0, 0);
        for (int i = 0; i < 150; i++) cheater.add(Luck.Kind.DEEP, 100);
        for (int i = 0; i < 20; i++) cheater.add(Luck.Kind.DIAMOND, 101);
        assertTrue("son passé honnête ne le cache pas", cheater.suspicious(Luck.Kind.DIAMOND, Luck.Kind.DEEP, 102, 16, 5));
        assertFalse("une heure plus tard, plus rien de récent", cheater.suspicious(Luck.Kind.DIAMOND, Luck.Kind.DEEP, 170, 16, 5));
        assertEquals(420, cheater.total(Luck.Kind.DIAMOND));
    }
}

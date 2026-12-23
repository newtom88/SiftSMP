package fr.runehollow.smp.beyond;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.Assert.*;

public class BeyondTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    @Test public void theDrawIsStableButChangesEachWeek() {
        List<String> pool = List.of("a", "b", "c", "d", "e", "f", "g", "h");
        UUID tom = UUID.randomUUID();
        List<String> first = Weekly.draw(pool, tom, 20000, 3);
        assertEquals(first, Weekly.draw(pool.reversed(), tom, 20000, 3));
        assertEquals(3, new HashSet<>(first).size());
        Set<List<String>> weeks = new HashSet<>();
        for (int week = 0; week < 20; week++) weeks.add(Weekly.draw(pool, tom, 20000 + 7 * week, 3));
        assertTrue(weeks.size() > 5);
        assertEquals(2, Weekly.draw(List.of("a", "b"), tom, 1, 3).size());
    }

    @Test public void theHeraldComesOnceAWeek() {
        ZonedDateTime before = ZonedDateTime.of(2026, 12, 26, 20, 59, 0, 0, PARIS);
        assertEquals(LocalDate.of(2026, 12, 19), Weekly.last(before, DayOfWeek.SATURDAY, 21).toLocalDate());
        assertEquals(LocalDate.of(2026, 12, 26), Weekly.next(before, DayOfWeek.SATURDAY, 21).toLocalDate());
        ZonedDateTime sharp = before.plusMinutes(1);
        assertEquals(sharp, Weekly.last(sharp, DayOfWeek.SATURDAY, 21));
        assertEquals(LocalDate.of(2027, 1, 2), Weekly.next(sharp, DayOfWeek.SATURDAY, 21).toLocalDate());
        assertEquals(LocalDate.of(2026, 12, 21).toEpochDay(), Weekly.monday(LocalDate.of(2026, 12, 27)));
    }

    @Test public void everythingSurvivesARestart() throws Exception {
        var file = folder.getRoot().toPath().resolve("vide.db");
        UUID tom = UUID.randomUUID();
        BeyondStore.Contract contract = new BeyondStore.Contract(tom, 70, "fer");
        try (BeyondStore store = new BeyondStore(file)) {
            assertEquals(0, store.herald());
            store.shards(tom, 5);
            store.shards(tom, 3);
            store.contracts(Map.of(contract, 12));
            store.herald(100);
            store.herald(107);
        }
        try (BeyondStore store = new BeyondStore(file)) {
            assertEquals(Map.of(tom, 3), store.shards());
            assertEquals(Map.of(contract, 12), store.contracts(70));
            assertTrue(store.contracts(77).isEmpty());
            assertEquals(107, store.herald());
        }
    }
}

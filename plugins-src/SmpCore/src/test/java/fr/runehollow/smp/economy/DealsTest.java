package fr.runehollow.smp.economy;

import org.junit.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.*;

public class DealsTest {

    @Test public void sameAllDayAndDifferentNextDay() {
        Map<String, Long> buy = new HashMap<>();
        for (int i = 0; i < 100; i++) buy.put("OBJET_" + i, 100L);
        Map<String, Long> today = Deals.pick(20_000, 5, 25, buy, Map.of(), List.of());
        assertEquals(5, today.size());
        assertTrue(today.values().stream().allMatch(price -> price == 75));
        assertEquals(today, Deals.pick(20_000, 5, 25, buy, Map.of(), List.of()));
        assertNotEquals(today.keySet(), Deals.pick(20_001, 5, 25, buy, Map.of(), List.of()).keySet());
        assertTrue(Deals.pick(20_000, 0, 25, buy, Map.of(), List.of()).isEmpty());
        assertTrue(Deals.pick(20_000, 5, 0, buy, Map.of(), List.of()).isEmpty());
    }

    /** Une bûche à 24 en promo à 18 donne 4 planches : si elles se vendent 5, la promo créerait de l'argent. */
    @Test public void neverCreatesMoney() {
        List<Arbitrage.Craft> crafts = List.of(new Arbitrage.Craft(List.of(Set.of("BUCHE")), "PLANCHE", 4));
        Map<String, Long> buy = Map.of("BUCHE", 24L, "TERRE", 40L);
        assertEquals(Set.of("TERRE"), Deals.pick(1, 5, 25, buy, Map.of("PLANCHE", 5.0), crafts).keySet());
        assertEquals(Set.of("BUCHE", "TERRE"), Deals.pick(1, 5, 25, buy, Map.of("PLANCHE", 4.0), crafts).keySet());
    }
}

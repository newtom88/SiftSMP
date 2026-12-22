package fr.runehollow.smp.villager;

import org.junit.Test;

import static org.junit.Assert.*;

public class TradeLimitTest {
    @Test public void pausesAtTheLimit() {
        assertEquals(1000, TradeLimit.left(0, 1000));
        assertEquals(1, TradeLimit.left(999, 1000));
        assertFalse(TradeLimit.reached(999, 1000));
        assertTrue(TradeLimit.reached(1000, 1000));
        // Limite baissée dans la config après coup.
        assertEquals(1, TradeLimit.left(800, 500));
        assertTrue(TradeLimit.reached(801, 500));
    }

    @Test public void zeroMeansNoPause() {
        assertFalse(TradeLimit.reached(5_000_000, 0));
        assertEquals(TradeLimit.UNLIMITED, TradeLimit.left(5_000_000, 0));
    }
}

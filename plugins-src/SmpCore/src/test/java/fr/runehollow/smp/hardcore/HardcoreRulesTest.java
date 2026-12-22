package fr.runehollow.smp.hardcore;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HardcoreRulesTest {
    private final HardcoreRules rules = new HardcoreRules(20, 4, 8, 5);

    @Test public void costGrowsThenCaps() {
        assertEquals(1, rules.cost(0));
        assertEquals(2, rules.cost(1));
        assertEquals(5, rules.cost(4));
        assertEquals(5, rules.cost(50));
    }

    @Test public void healthDropsToFloor() {
        assertEquals(20, rules.maxHealth(0));
        assertEquals(16, rules.maxHealth(1));
        assertEquals(8, rules.maxHealth(3));
        assertEquals(8, rules.maxHealth(1_000_000_000));
    }

    @Test public void brokenConfigStaysPlayable() {
        HardcoreRules bad = new HardcoreRules(-5, -1, 99, 0);
        assertEquals(1, bad.maxHealth(3));
        assertEquals(1, bad.cost(0));
    }

    @Test public void heartsText() {
        assertEquals("8", HardcoreRules.hearts(16));
        assertEquals("6.5", HardcoreRules.hearts(13));
    }
}

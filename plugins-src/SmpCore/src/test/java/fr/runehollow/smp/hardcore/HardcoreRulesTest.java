package fr.runehollow.smp.hardcore;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HardcoreRulesTest {
    private final HardcoreRules rules = new HardcoreRules(20, 5);

    @Test public void costGrowsThenCaps() {
        assertEquals(1, rules.cost(0));
        assertEquals(2, rules.cost(1));
        assertEquals(5, rules.cost(4));
        assertEquals(5, rules.cost(50));
    }

    @Test public void brokenConfigStaysPlayable() {
        HardcoreRules bad = new HardcoreRules(-5, 0);
        assertEquals(2, bad.maxHealth(-6));
        assertEquals(1, bad.cost(0));
    }
}

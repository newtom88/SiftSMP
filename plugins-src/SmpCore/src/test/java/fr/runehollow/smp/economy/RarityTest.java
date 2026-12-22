package fr.runehollow.smp.economy;

import org.junit.Test;

import static org.junit.Assert.*;

public class RarityTest {
    private final Rarity common = new Rarity("commun", 400, 1500, 500);

    @Test public void movesWithSales() {
        assertEquals(1050, common.next(1000, 0, 5, 15));
        assertEquals(1025, common.next(1000, 250, 5, 15));
        assertEquals(1000, common.next(1000, 500, 5, 15));
        assertEquals(925, common.next(1000, 750, 5, 15));
        assertEquals(850, common.next(1000, 1000, 5, 15));
        assertEquals(850, common.next(1000, 1_000_000, 5, 15));
    }

    @Test public void staysInBoundsAndReachesThem() {
        int up = 1000, down = 1000;
        for (int hour = 0; hour < 100; hour++) {
            up = common.next(up, 0, 5, 15);
            down = common.next(down, 9999, 5, 15);
        }
        assertEquals(1500, up);
        assertEquals(400, down);
        for (int hour = 0; hour < 100; hour++) down = common.next(down, 0, 5, 15);
        assertEquals(1500, down);
    }

    @Test public void splittingNeverPaysMore() {
        assertEquals(0, Rarity.total(1, 400, 1));
        assertEquals(25, Rarity.total(1, 400, 64));
        assertTrue(64 * Rarity.total(3, 1333, 1) <= Rarity.total(3, 1333, 64));
        assertTrue(Rarity.total(Money.MAX / 64, 100_000, 2304) > 0);
    }

    @Test public void brokenConfigIsSafe() {
        Rarity bad = new Rarity("x", 0, 0, 0);
        assertEquals(1000, bad.max());
        assertTrue(bad.next(1000, 5, 5, 15) >= 1);
    }

    @Test public void unitPrices() {
        assertEquals("5,20 $", Money.formatUnit(5200, "$"));
        assertEquals("0,40 $", Money.formatUnit(400, "$"));
        assertEquals("1 250 $", Money.formatUnit(1_250_000, "$"));
    }

    @Test
    public void capLimitsTheAmount() {
        // 250 $ pièce, 5000 $ restants : 20 diamants, jamais 21.
        assertEquals(20, Rarity.affordable(250, 1000, 5000, 64));
        assertEquals(5, Rarity.affordable(250, 1000, 5000, 5));
        assertEquals(0, Rarity.affordable(250, 1000, 249, 64));
        assertEquals(0, Rarity.affordable(250, 1000, 0, 64));
        assertTrue(Rarity.total(3, 1370, Rarity.affordable(3, 1370, 100, 9999)) <= 100);
        assertEquals(2304, Rarity.affordable(1, 400, Money.MAX, 2304));
    }
}

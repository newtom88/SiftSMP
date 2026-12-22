package fr.runehollow.smp.economy;

import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;

import static org.junit.Assert.*;

public class MoneyTest {
    @Test public void parsesOnlySaneAmounts() {
        assertEquals(OptionalLong.of(250), Money.parse("250"));
        assertEquals(OptionalLong.of(10_000), Money.parse("10k"));
        assertEquals(OptionalLong.of(2_000_000), Money.parse("2M"));
        for (String bad : List.of("", "0", "-5", "1.5", "k", "NaN", "1e9", "9999999999m", "99999999999999999999", "1000000001")) {
            assertEquals(bad, OptionalLong.empty(), Money.parse(bad));
        }
    }

    @Test public void formats() {
        assertEquals("1 234 567 $", Money.format(1234567, "$"));
        assertEquals("0 $", Money.format(0, "$"));
    }

    @Test public void taxIsBounded() {
        assertEquals(10, Money.tax(200, 5));
        assertEquals(1, Money.tax(1, 5));
        assertEquals(0, Money.tax(100, -3));
        assertEquals(100, Money.tax(100, 250));
        assertEquals(50_000_000, Money.tax(Money.MAX, 5));
    }

    @Test public void findsChainedExploit() {
        // bûche 8 -> 4 planches -> 2 planches = 4 bâtons : un bâton coûte 1.
        var crafts = List.of(
                new Arbitrage.Craft(List.of(Set.of("PLANK"), Set.of("PLANK")), "STICK", 4),
                new Arbitrage.Craft(List.of(Set.of("LOG", "RARE")), "PLANK", 4));
        assertEquals(Set.of("STICK"), Arbitrage.exploits(Map.of("LOG", 8L), Map.of("STICK", 2.0, "LOG", 3.0), crafts));
        assertEquals(Set.of(), Arbitrage.exploits(Map.of("LOG", 8L), Map.of("STICK", 1.0), crafts));
        assertEquals(Set.of("LOG"), Arbitrage.exploits(Map.of("LOG", 8L), Map.of("LOG", 8.5), List.of()));
    }
}

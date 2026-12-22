package fr.runehollow.smp.villager;

import org.junit.Test;

import static org.junit.Assert.*;

public class HaggleTest {
    @Test public void pricesFollowReputation() {
        assertEquals(20, Haggle.price(20, 64, 0.05f, 0, -1));
        // Villageois soigné : 20 de réputation majeure, soit 100 + 25.
        assertEquals(14, Haggle.price(20, 64, 0.05f, 125, -1));
        assertEquals(1, Haggle.price(20, 64, 0.2f, 125, -1));
        assertEquals(25, Haggle.price(20, 64, 0.05f, -100, -1));
        // Jamais plus qu'une pile, jamais gratuit.
        assertEquals(64, Haggle.price(60, 64, 0.2f, -500, -1));
        assertEquals(1, Haggle.price(1, 64, 0.05f, 0, 4));
        assertEquals(14, Haggle.price(20, 64, 0.05f, 0, 0));
    }

    @Test public void levelsUpWithExperience() {
        assertEquals(1, Haggle.level(1, 9));
        assertEquals(2, Haggle.level(1, 10));
        assertEquals(3, Haggle.level(2, 70));
        assertEquals(5, Haggle.level(1, 250));
        assertEquals(4, Haggle.level(4, 0));
        assertEquals(5, Haggle.level(5, 9999));
    }

    @Test public void restockWaits() {
        assertEquals(400, Haggle.restockIn(1000, 1200, 600));
        assertEquals(0, Haggle.restockIn(1000, 1600, 600));
        assertEquals(0, Haggle.restockIn(1000, 1000, 0));
    }
}

package fr.runehollow.smp.trade;

import org.junit.Test;

import static org.junit.Assert.*;

public class OfferTest {
    @Test public void aSlotIsOfferedOnlyOnce() {
        Offer<String> offer = new Offer<>();
        assertTrue(offer.add(4, "épée"));
        assertFalse(offer.add(4, "épée"));
        for (int slot = 10; slot < 10 + Offer.MAX - 1; slot++) assertTrue(offer.add(slot, "pierre"));
        assertFalse("plein", offer.add(30, "pierre"));
        offer.remove(4);
        assertTrue(offer.add(30, "pierre"));
    }

    @Test public void moneyStaysWithinTheBalance() {
        Offer<String> offer = new Offer<>();
        offer.money(5000, 1200);
        assertEquals(1200, offer.money());
        offer.money(-50, 1200);
        assertEquals(0, offer.money());
    }
}

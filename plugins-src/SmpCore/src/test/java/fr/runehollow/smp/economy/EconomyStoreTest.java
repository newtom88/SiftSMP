package fr.runehollow.smp.economy;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.sql.SQLException;
import java.util.UUID;

import static org.junit.Assert.*;

public class EconomyStoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final UUID tom = UUID.randomUUID();
    private final UUID lea = UUID.randomUUID();
    private final byte[] item = {1, 2, 3};
    private EconomyStore store;

    @Before public void setUp() throws Exception {
        store = new EconomyStore(folder.getRoot().toPath().resolve("eco.db"));
        store.open(tom, "Tom", 500);
        store.open(lea, "Lea", 500);
    }

    @After public void tearDown() throws Exception { store.close(); }

    private long sale(int limit) throws Exception {
        assertTrue(store.publish(tom, "Tom", item, 200, 1000, limit));
        return store.listingsOf(tom).getFirst().id();
    }

    @Test public void startMoneyIsGivenOnce() throws Exception {
        store.change(tom, -500, "test");
        store.open(tom, "Tom2", 500);
        assertEquals(0, store.balance(tom));
    }

    @Test public void balanceNeverGoesNegative() throws Exception {
        assertFalse(store.change(tom, -501, "test"));
        assertFalse(store.transfer(tom, lea, 501));
        assertFalse(store.transfer(tom, lea, -10));
        assertFalse(store.transfer(tom, tom, 10));
        assertEquals(500, store.balance(tom));
        assertEquals(500, store.balance(lea));
    }

    @Test public void transferToMissingAccountIsRolledBack() throws Exception {
        assertThrows(SQLException.class, () -> store.transfer(tom, UUID.randomUUID(), 100));
        assertEquals(500, store.balance(tom));
        assertTrue(store.transfer(tom, lea, 100));
        assertEquals(400, store.balance(tom));
        assertEquals(600, store.balance(lea));
    }

    @Test public void saleHappensOnceWithTax() throws Exception {
        long id = sale(10);
        assertEquals(EconomyStore.Purchase.OWN, store.buy(id, tom, 0, 5));
        assertEquals(EconomyStore.Purchase.DONE, store.buy(id, lea, 0, 5));
        assertEquals(EconomyStore.Purchase.GONE, store.buy(id, lea, 0, 5));
        assertEquals(300, store.balance(lea));
        assertEquals(690, store.balance(tom));
        assertFalse(store.withdraw(id, tom));
        assertTrue(store.mail(tom).isEmpty());
    }

    @Test public void poorBuyerChangesNothing() throws Exception {
        long id = sale(10);
        store.change(lea, -400, "test");
        assertEquals(EconomyStore.Purchase.TOO_POOR, store.buy(id, lea, 0, 5));
        assertEquals(100, store.balance(lea));
        assertEquals(1, store.countListings(0));
    }

    @Test public void withdrawnItemIsTakenOnce() throws Exception {
        long id = sale(10);
        assertFalse(store.withdraw(id, lea));
        assertTrue(store.withdraw(id, tom));
        assertFalse(store.withdraw(id, tom));
        assertEquals(EconomyStore.Purchase.GONE, store.buy(id, lea, 0, 5));
        long mail = store.mail(tom).getFirst().id();
        assertTrue(store.takeMail(mail, lea).isEmpty());
        assertArrayEquals(item, store.takeMail(mail, tom).orElseThrow());
        assertTrue(store.takeMail(mail, tom).isEmpty());
    }

    @Test public void expiredSaleGoesBackToSeller() throws Exception {
        long id = sale(10);
        assertEquals(EconomyStore.Purchase.GONE, store.buy(id, lea, 1000, 5));
        store.expire(1000);
        store.expire(1000);
        assertEquals(1, store.mail(tom).size());
        assertTrue(store.listingsOf(tom).isEmpty());
    }

    @Test public void limitCountsMailToo() throws Exception {
        store.withdraw(sale(1), tom);
        assertFalse(store.publish(tom, "Tom", item, 200, 1000, 1));
    }

    @Test public void marketCountsSalesThenResets() throws Exception {
        assertEquals(0, store.marketHour());
        assertTrue(store.sellToShop(tom, "WHEAT", 64, 256, 7));
        assertTrue(store.sellToShop(lea, "WHEAT", 10, 40, 7));
        assertFalse(store.sellToShop(UUID.randomUUID(), "WHEAT", 999, 1, 7));
        assertEquals(756, store.balance(tom));
        assertEquals(java.util.Map.of("WHEAT", 74L), store.soldThisHour());
        store.saveMarket(java.util.Map.of("WHEAT", 850, "BONE", 1050), 42);
        assertTrue(store.soldThisHour().isEmpty());
        assertEquals(java.util.Map.of("WHEAT", 850, "BONE", 1050), store.rates());
        assertEquals(42, store.marketHour());
    }

    @Test public void deathErasesEverythingOfThatPlayerOnly() throws Exception {
        store.withdraw(sale(10), tom);
        sale(10);
        store.wipe(tom);
        store.wipe(tom);
        assertEquals(0, store.balance(tom));
        assertTrue(store.listingsOf(tom).isEmpty());
        assertTrue(store.mail(tom).isEmpty());
        assertEquals(500, store.balance(lea));
        assertEquals("Lea", store.top(10).getFirst().name());
        assertEquals(1, store.top(10).size());
        UUID clan = UUID.randomUUID();
        store.open(clan, "clan:Test", 0);
        assertTrue(store.transfer(lea, clan, 400));
        assertEquals(400, store.balance(clan));
        assertEquals(1, store.top(10).size());
    }

    @Test
    public void shopIncomeCountsOneHour() throws Exception {
        assertEquals(0, store.shopIncome(tom, 7));
        assertTrue(store.sellToShop(tom, "WHEAT", 64, 256, 7));
        assertTrue(store.sellToShop(tom, "COAL", 1, 8, 7));
        assertEquals(264, store.shopIncome(tom, 7));
        assertEquals(0, store.shopIncome(lea, 7));
        assertEquals(0, store.shopIncome(tom, 8));
        assertTrue(store.sellToShop(tom, "COAL", 1, 8, 8));
        assertEquals(8, store.shopIncome(tom, 8));
    }

    @org.junit.Test public void gainsAreFollowed() throws Exception {
        java.util.UUID tom = java.util.UUID.randomUUID();
        java.util.UUID clan = java.util.UUID.randomUUID();
        java.nio.file.Path file = java.nio.file.Files.createTempDirectory("suivi").resolve("suivi.db");
        try (EconomyStore store = new EconomyStore(file)) {
            store.open(tom, "Tom", 0);
            store.open(clan, "clan:Loups", 0);
            store.change(tom, 300, "metier MINEUR 4");
            store.change(tom, 200, "quete x");
            store.change(tom, 9000, "remboursement prime");
            store.change(tom, 9000, "eco give par Admin");
            store.change(tom, -100, "shop achat 1 STONE");
            store.transfer(tom, clan, 5000);
            org.junit.Assert.assertEquals(1, store.gains(0, 10).size());
            org.junit.Assert.assertEquals(500, store.gains(0, 10).getFirst().total());
            org.junit.Assert.assertEquals(Long.valueOf(300), store.sources(tom, 0).get("Niveaux de métier"));
            org.junit.Assert.assertEquals(100, store.flow(0).destroyed());
            org.junit.Assert.assertEquals(18400, store.flow(0).total());
            org.junit.Assert.assertEquals("départ compris", 7, store.journal(tom, 27).size());
            store.purgeJournal(Long.MAX_VALUE);
            org.junit.Assert.assertTrue(store.journal(tom, 27).isEmpty());
        }
    }
}

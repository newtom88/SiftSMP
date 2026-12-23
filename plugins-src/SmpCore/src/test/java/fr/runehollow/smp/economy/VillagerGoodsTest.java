package fr.runehollow.smp.economy;

import org.bukkit.Material;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.Assert.*;

public class VillagerGoodsTest {
    @Test public void aClanMateCannotSellThemEither() {
        VillagerGoods goods = new VillagerGoods();
        UUID tom = UUID.randomUUID();
        UUID lea = UUID.randomUUID();
        goods.add(tom, Material.REDSTONE, 64, 100);
        goods.add(tom, Material.REDSTONE, 64, 100);
        goods.add(lea, Material.REDSTONE, 10, 110);
        assertEquals(138, goods.recent(List.of(tom, lea), Material.REDSTONE, 110));
        assertEquals(10, goods.recent(List.of(lea), Material.REDSTONE, 110));
        assertEquals(0, goods.recent(List.of(tom), Material.LAPIS_LAZULI, 110));
        assertEquals("oublié après 24 h", 10, goods.recent(List.of(tom, lea), Material.REDSTONE, 124));
        assertEquals(2, goods.drain(110).size());
        assertTrue(goods.drain(110).isEmpty());
        assertEquals("toujours retenu en mémoire", 128, goods.recent(List.of(tom), Material.REDSTONE, 110));
    }
}

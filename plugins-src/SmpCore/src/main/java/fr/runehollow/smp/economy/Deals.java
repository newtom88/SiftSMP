package fr.runehollow.smp.economy;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/** Promotions du jour : les mêmes toute la journée pour tout le monde, même après un redémarrage. */
public final class Deals {

    /** En dessous, l'arrondi rendrait la réduction ridicule. */
    private static final long CHEAPEST = 20;
    /** Essais au plus : chaque objet demande de revérifier toutes les recettes. */
    private static final int TRIES = 15;

    private Deals() {
    }

    /** Objet -> prix réduit. Un objet qu'une promotion rendrait revendable avec profit est écarté. */
    public static Map<String, Long> pick(long day, int count, int percent, Map<String, Long> buy, Map<String, Double> sell,
                                         Collection<Arbitrage.Craft> crafts) {
        Map<String, Long> deals = new LinkedHashMap<>();
        int off = Math.clamp(percent, 0, 90);
        if (off == 0 || count <= 0) return deals;
        List<String> pool = new ArrayList<>(new TreeSet<>(buy.keySet()));
        pool.removeIf(item -> buy.get(item) < CHEAPEST);
        Collections.shuffle(pool, new Random(day * 31 + 7));
        Map<String, Long> prices = new HashMap<>(buy);
        for (String item : pool.subList(0, Math.min(TRIES, pool.size()))) {
            if (deals.size() >= count) break;
            long price = buy.get(item) * (100 - off) / 100;
            prices.put(item, price);
            if (Arbitrage.exploits(prices, sell, crafts).isEmpty()) deals.put(item, price);
            else prices.put(item, buy.get(item));
        }
        return deals;
    }
}

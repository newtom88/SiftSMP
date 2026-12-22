package fr.runehollow.smp.economy;

import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/** Cours de vente de la boutique, recalculés au début de chaque heure. */
public final class Market {

    private static final long HOUR = 3_600_000L;

    private final JavaPlugin plugin;
    private final EconomyStore store;
    private final Map<String, Integer> rates;
    private long hour;
    private boolean active;

    public Market(JavaPlugin plugin, EconomyStore store) throws SQLException {
        this.plugin = plugin;
        this.store = store;
        this.rates = new HashMap<>(store.rates());
        this.hour = store.marketHour();
        if (hour == 0) {
            hour = System.currentTimeMillis() / HOUR;
            store.saveMarket(Map.of(), hour);
        }
    }

    public static Rarity rarity(JavaPlugin plugin, String name) {
        var config = plugin.getConfig();
        String path = "cours.raretes." + name + ".";
        return new Rarity(name, config.getInt(path + "min") * 10, config.getInt(path + "max") * 10,
                config.getInt(path + "volume"));
    }

    public int rate(Shop.Offer offer) {
        return offer.rarity().clamp(rates.getOrDefault(offer.material().name(), Rarity.NORMAL));
    }

    /** Appelé chaque seconde ; ne fait un vrai travail qu'au changement d'heure. */
    public void tick(Shop shop) throws SQLException {
        if (!plugin.getServer().getOnlinePlayers().isEmpty()) active = true;
        long now = System.currentTimeMillis() / HOUR;
        if (now <= hour) return;
        Map<String, Long> sold = store.soldThisHour();
        // Personne connecté : cours gelés, sinon tout serait au maximum chaque matin.
        Map<String, Integer> next = active || !sold.isEmpty() ? compute(shop, sold) : Map.of();
        store.saveMarket(next, now);
        rates.putAll(next);
        hour = now;
        active = false;
    }

    private Map<String, Integer> compute(Shop shop, Map<String, Long> sold) {
        int rise = plugin.getConfig().getInt("cours.hausse-max");
        int drop = plugin.getConfig().getInt("cours.baisse-max");
        Map<String, Integer> next = new HashMap<>();
        for (Shop.Category category : shop.categories()) {
            for (Shop.Offer offer : category.offers()) {
                if (offer.sell() == 0) continue;
                Material material = offer.material();
                next.put(material.name(), offer.rarity().next(rate(offer),
                        sold.getOrDefault(material.name(), 0L), rise, drop));
            }
        }
        return next;
    }

    /** L'heure en cours, celle des prix et du plafond de ventes. */
    public static long currentHour() {
        return System.currentTimeMillis() / HOUR;
    }

    public static long minutesLeft() {
        return (HOUR - System.currentTimeMillis() % HOUR + 59_999) / 60_000;
    }
}

package fr.runehollow.smp.economy;

import org.bukkit.Material;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Retient ce que chacun a acheté aux villageois depuis 24 h. La boutique ne rachète pas ces quantités :
 * avec des échanges illimités, ce serait de l'argent sans fin. Sans dépendance au serveur en marche.
 */
public final class VillagerGoods {

    public static final int HOURS = 24;

    /** Une ligne de la base : achats d'un joueur, pour un objet, pendant une heure donnée. */
    public record Key(UUID player, Material material, long hour) {
    }

    private final Map<Key, Integer> bought = new HashMap<>();
    private final Map<Key, Integer> changed = new HashMap<>();

    public void load(Map<Key, Integer> saved) {
        bought.putAll(saved);
    }

    public void add(UUID player, Material material, int amount, long hour) {
        Key key = new Key(player, material, hour);
        changed.put(key, bought.merge(key, amount, Integer::sum));
    }

    /** Total encore retenu pour ce groupe : le joueur et les membres de son clan, qui pourraient vendre à sa place. */
    public int recent(Iterable<UUID> group, Material material, long hour) {
        int total = 0;
        for (UUID player : group) {
            for (int back = 0; back < HOURS; back++) total += bought.getOrDefault(new Key(player, material, hour - back), 0);
        }
        return total;
    }

    /** Ce qu'il faut écrire, puis oublie. Les achats trop anciens sont retirés au passage. */
    public Map<Key, Integer> drain(long hour) {
        bought.keySet().removeIf(key -> key.hour() <= hour - HOURS);
        Map<Key, Integer> copy = Map.copyOf(changed);
        changed.clear();
        return copy;
    }
}

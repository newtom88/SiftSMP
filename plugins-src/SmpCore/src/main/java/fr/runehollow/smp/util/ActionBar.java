package fr.runehollow.smp.util;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Le texte au-dessus de la barre d'objets est unique : un message fait taire la barre d'âme un instant. */
public final class ActionBar {

    private static final Map<UUID, Long> BUSY = new HashMap<>();

    private ActionBar() {
    }

    public static void show(Player player, Component message) {
        BUSY.put(player.getUniqueId(), System.currentTimeMillis() + 2000);
        player.sendActionBar(message);
    }

    /** Affichage permanent, à renouveler chaque seconde. */
    public static void background(Player player, Component message) {
        if (BUSY.getOrDefault(player.getUniqueId(), 0L) < System.currentTimeMillis()) player.sendActionBar(message);
    }

    public static void forget(UUID id) {
        BUSY.remove(id);
    }
}

package fr.runehollow.smp.util;

import org.bukkit.entity.Player;

import java.util.function.Predicate;

/** Joueurs qu'on ne peut pas attaquer (débutant, race en cours de choix, gelé) : ils ne disputent rien aux autres. */
public final class Sheltered {

    private static Predicate<Player> rule = player -> false;

    private Sheltered() {
    }

    public static void rule(Predicate<Player> sheltered) {
        rule = sheltered;
    }

    public static boolean is(Player player) {
        return rule.test(player);
    }
}

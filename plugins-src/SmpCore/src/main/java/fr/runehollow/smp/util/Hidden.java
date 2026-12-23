package fr.runehollow.smp.util;

import org.bukkit.entity.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Membres du staff invisibles : les autres modules doivent faire comme s'ils n'étaient pas là. */
public final class Hidden {

    private static final Set<UUID> PLAYERS = ConcurrentHashMap.newKeySet();

    private static final Set<UUID> ON_DUTY = ConcurrentHashMap.newKeySet();

    private Hidden() {
    }

    public static boolean is(Player player) {
        return PLAYERS.contains(player.getUniqueId());
    }

    public static void set(Player player, boolean hidden) {
        if (hidden) PLAYERS.add(player.getUniqueId());
        else PLAYERS.remove(player.getUniqueId());
    }

    /** En mode staff : ses affaires sont rangées, il ne participe plus au jeu. */
    public static boolean onDuty(Player player) {
        return ON_DUTY.contains(player.getUniqueId());
    }

    public static void duty(Player player, boolean on) {
        if (on) ON_DUTY.add(player.getUniqueId());
        else ON_DUTY.remove(player.getUniqueId());
    }

    /** true si target doit rester inconnu de viewer. */
    public static boolean from(Player viewer, Player target) {
        return is(target) && !viewer.equals(target) && !viewer.hasPermission("smp.staff");
    }
}

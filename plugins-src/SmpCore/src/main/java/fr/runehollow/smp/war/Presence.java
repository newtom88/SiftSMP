package fr.runehollow.smp.war;

import fr.runehollow.smp.util.Sheltered;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Hidden;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Qui tient une zone : le clan présent, s'il est seul. */
final class Presence {

    private Presence() {
    }

    /** Clans des joueurs vivants dans ce cercle, à moins de 12 blocs de hauteur. */
    static Set<UUID> clans(HardcoreModule hardcore, ClanModule clans, Location center, double radius) {
        Set<UUID> found = new HashSet<>();
        for (Player player : center.getWorld().getPlayers()) {
            Location at = player.getLocation();
            double dx = at.getX() - center.getX();
            double dz = at.getZ() - center.getZ();
            if (dx * dx + dz * dz > radius * radius || Math.abs(at.getY() - center.getY()) > 12) continue;
            if (player.isDead() || player.getGameMode() != GameMode.SURVIVAL || Hidden.is(player) || Sheltered.is(player)
                    || hardcore.registry().dead(player.getUniqueId()).isPresent()) continue;
            clans.registry().of(player.getUniqueId()).map(Clan::id).ifPresent(found::add);
        }
        return found;
    }

    /** null si la zone est vide ou disputée. */
    static UUID alone(Set<UUID> present) {
        return present.size() == 1 ? present.iterator().next() : null;
    }

    /** Cercle visible de près, et colonne visible de loin. */
    static void draw(Location center, double radius, Particle ring) {
        if (center.getWorld().getNearbyPlayers(center, 64).isEmpty()) return;
        for (int i = 0; i < 40; i++) {
            double angle = Math.PI * 2 * i / 40;
            center.getWorld().spawnParticle(ring, center.clone().add(radius * Math.cos(angle), 0.4, radius * Math.sin(angle)), 1, 0, 0.1, 0, 0);
        }
        for (int up = 3; up < 30; up += 3) center.getWorld().spawnParticle(Particle.END_ROD, center.clone().add(0, up, 0), 1, 0.1, 0.5, 0.1, 0);
    }
}

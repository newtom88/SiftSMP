package fr.runehollow.smp.hardcore;

import fr.runehollow.smp.util.Messages;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Empêche de se déconnecter pour échapper à un combat entre joueurs. */
public final class CombatTracker implements Listener {

    private final JavaPlugin plugin;
    private final Messages messages;
    private final Map<UUID, Long> until = new HashMap<>();
    private final Set<UUID> fleeing = new HashSet<>();

    public CombatTracker(JavaPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    /** Appelé chaque seconde. */
    public void tick() {
        long now = System.currentTimeMillis();
        until.entrySet().removeIf(entry -> {
            if (entry.getValue() > now) return false;
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player != null) player.sendMessage(messages.get("combat-fin"));
            return true;
        });
    }

    public boolean isFleeing(UUID id) {
        return fleeing.contains(id);
    }

    public boolean inCombat(UUID id) {
        return until.getOrDefault(id, 0L) > System.currentTimeMillis();
    }

    public void clear(UUID id) {
        until.remove(id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = attacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        tag(victim);
        tag(attacker);
    }

    private void tag(Player player) {
        if (!player.isOnline() || player.isDead()) return;
        long end = System.currentTimeMillis() + plugin.getConfig().getLong("combat.duree", 15) * 1000;
        if (until.put(player.getUniqueId(), end) == null) player.sendMessage(messages.get("combat-debut"));
    }

    /** Le joueur derrière une attaque : main, projectile, TNT ou animal. null sinon. */
    public Player attacker(Entity damager) {
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile p && p.getShooter() instanceof Player player) return player;
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player player) return player;
        if (damager instanceof Tameable pet && pet.getOwnerUniqueId() != null) {
            return plugin.getServer().getPlayer(pet.getOwnerUniqueId());
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Long end = until.remove(player.getUniqueId());
        if (end == null || end <= System.currentTimeMillis() || player.isDead()) return;
        if (event.getReason() != PlayerQuitEvent.QuitReason.DISCONNECTED) return;
        if (plugin.getServer().isStopping()) return;
        if (!plugin.getConfig().getBoolean("combat.mort-si-deconnexion", true)) return;
        fleeing.add(player.getUniqueId());
        try {
            player.setHealth(0); // déclenche une vraie mort : le stuff tombe sur place
        } finally {
            fleeing.remove(player.getUniqueId());
        }
    }
}

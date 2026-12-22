package fr.runehollow.smp.teleport;

import fr.runehollow.smp.hardcore.HardcoreModule;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;

/** Attente immobile avant chaque téléportation. Bouger, être blessé ou combattre l'annule. */
public final class Warmup implements Listener {

    private final JavaPlugin plugin;
    private final HardcoreModule hardcore;
    private final Map<UUID, BukkitTask> waiting = new HashMap<>();

    public Warmup(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.plugin = hardcore.plugin();
    }

    /** true, avec un message, si le joueur est en combat. */
    public boolean blocked(Player player) {
        if (!inCombat(player)) return false;
        player.sendMessage(hardcore.messages().get("tp-combat"));
        return true;
    }

    public boolean inCombat(Player player) {
        return hardcore.combat().inCombat(player.getUniqueId());
    }

    /**
     * "destination" est lue au moment de partir ; null annule (elle a déjà prévenu le joueur).
     * "arrived" n'est appelé que si la téléportation a réussi.
     */
    public void start(Player player, Supplier<Location> destination, Runnable arrived) {
        if (blocked(player)) return;
        stop(player.getUniqueId());
        int seconds = Math.max(0, plugin.getConfig().getInt("teleportation.attente"));
        if (seconds > 0) player.sendMessage(hardcore.messages().get("tp-attente", "secondes", seconds));
        waiting.put(player.getUniqueId(), plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            waiting.remove(player.getUniqueId());
            if (!player.isOnline() || player.isDead() || blocked(player)) return;
            Location to = destination.get();
            if (to != null) go(player, to, arrived);
        }, Math.max(1, seconds * 20L)));
    }

    private void go(Player player, Location to, Runnable arrived) {
        // Le chunk est chargé en arrière-plan, puis le lieu est revérifié juste avant le départ.
        to.getWorld().getChunkAtAsync(to).whenComplete((chunk, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "Chunk d'arrivée non chargé", error);
                player.sendMessage(hardcore.messages().get("tp-echec"));
                return;
            }
            if (!player.isOnline() || player.isDead() || blocked(player)) return;
            if (!SafeSpot.acceptable(to)) {
                player.sendMessage(hardcore.messages().get("tp-dangereux"));
                return;
            }
            player.leaveVehicle();
            if (player.teleport(to)) {
                player.setFallDistance(0);
                arrived.run();
            } else {
                player.sendMessage(hardcore.messages().get("tp-echec"));
            }
        });
    }

    private boolean stop(UUID id) {
        BukkitTask task = waiting.remove(id);
        if (task == null) return false;
        task.cancel();
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.hasChangedBlock() && stop(event.getPlayer().getUniqueId())) {
            event.getPlayer().sendMessage(hardcore.messages().get("tp-annule"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && stop(player.getUniqueId())) {
            player.sendMessage(hardcore.messages().get("tp-annule"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stop(event.getPlayer().getUniqueId());
    }
}

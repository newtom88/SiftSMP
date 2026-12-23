package fr.runehollow.smp.staff;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import fr.runehollow.smp.util.Hidden;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

/** Invisible pour tous sauf le staff : ni dans le Tab, ni dans la liste des serveurs, ni pour les monstres. */
final class Vanish implements Listener {

    private final StaffModule module;
    private final NamespacedKey key;

    Vanish(StaffModule module) {
        this.module = module;
        this.key = new NamespacedKey(module.plugin(), "invisible");
    }

    void toggle(Player player) {
        set(player, !Hidden.is(player));
        player.sendMessage(module.messages().get(Hidden.is(player) ? "vanish-actif" : "vanish-inactif"));
    }

    void set(Player player, boolean hidden) {
        if (hidden) player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        else player.getPersistentDataContainer().remove(key);
        show(player, hidden);
    }

    private void show(Player player, boolean hidden) {
        Hidden.set(player, hidden);
        player.setAffectsSpawning(!hidden);
        player.setSleepingIgnored(hidden);
        player.setCollidable(!hidden);
        for (Player viewer : module.plugin().getServer().getOnlinePlayers()) {
            if (viewer.equals(player)) continue;
            if (hidden && !viewer.hasPermission("smp.staff")) viewer.hidePlayer(module.plugin(), player);
            else viewer.showPlayer(module.plugin(), player);
        }
    }

    /** Un nouvel arrivant ne doit voir aucun invisible ; un invisible qui arrive ne s'annonce pas. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
            if (player.hasPermission("smp.staff.vanish")) {
                event.joinMessage(null);
                show(player, true);
                player.sendMessage(module.messages().get("vanish-actif"));
            } else set(player, false);
        }
        if (player.hasPermission("smp.staff")) return;
        for (Player other : module.plugin().getServer().getOnlinePlayers()) {
            if (Hidden.is(other) && !other.equals(player)) player.hidePlayer(module.plugin(), other);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        if (Hidden.is(event.getPlayer())) event.quitMessage(null);
        Hidden.set(event.getPlayer(), false);
    }

    @EventHandler
    public void onPing(PaperServerListPingEvent event) {
        for (Player player : module.plugin().getServer().getOnlinePlayers()) {
            if (!Hidden.is(player)) continue;
            event.setNumPlayers(Math.max(0, event.getNumPlayers() - 1));
            event.getListedPlayers().removeIf(listed -> listed.id().equals(player.getUniqueId()));
        }
    }

    /** /tpa puis Tab ne doit pas donner son nom. */
    @EventHandler
    public void onSuggest(TabCompleteEvent event) {
        if (!(event.getSender() instanceof Player viewer) || viewer.hasPermission("smp.staff")) return;
        List<String> hidden = module.plugin().getServer().getOnlinePlayers().stream().filter(Hidden::is).map(Player::getName).toList();
        if (!hidden.isEmpty()) event.setCompletions(event.getCompletions().stream().filter(c -> !hidden.contains(c)).toList());
    }

    private void stop(Object who, Cancellable event) {
        if (who instanceof Player player && Hidden.is(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        stop(event.getTarget(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVibration(BlockReceiveGameEvent event) {
        stop(event.getEntity(), event);
    }

    /** Une plaque de pression le trahirait. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onStep(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL) stop(event.getPlayer(), event);
    }

    /** Frapper sans être vu serait de la triche. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        stop(module.hardcore().combat().attacker(event.getDamager()), event);
    }
}

package fr.runehollow.smp.staff;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Un joueur gelé ne bouge plus, ne touche à rien et ne risque rien, le temps d'une vérification. */
public final class Freeze implements Listener {

    private static final Set<String> TALK = Set.of("msg", "tell", "w", "r", "reply");

    private final StaffModule module;
    private final Set<UUID> frozen = new HashSet<>();

    Freeze(StaffModule module) {
        this.module = module;
    }

    public boolean is(Player player) {
        return frozen.contains(player.getUniqueId());
    }

    void toggle(CommandSender sender, Player target) {
        if (!module.above(sender, target.getUniqueId())) return;
        boolean freeze = !frozen.remove(target.getUniqueId());
        if (freeze) {
            frozen.add(target.getUniqueId());
            target.closeInventory();
            target.leaveVehicle();
        }
        target.sendMessage(module.messages().get(freeze ? "gel-debut" : "gel-fin"));
        module.tell(module.messages().get(freeze ? "staff-gel" : "staff-degel", "auteur", sender.getName(), "joueur", target.getName()));
    }

    /** Le gel tient jusqu'au redémarrage : se reconnecter ne libère pas. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!is(event.getPlayer())) return;
        event.getPlayer().sendMessage(module.messages().get("gel-debut"));
        module.tell(module.messages().get("staff-gel-retour", "joueur", event.getPlayer().getName()));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (is(event.getPlayer())) module.tell(module.messages().get("staff-gel-depart", "joueur", event.getPlayer().getName()));
    }

    private void stop(Object who, Cancellable event) {
        if (who instanceof Player player && is(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedPosition() || !is(event.getPlayer())) return;
        // La chute reste permise : bloqué en l'air, le joueur serait éjecté pour "vol".
        Location to = event.getTo().clone();
        to.setX(event.getFrom().getX());
        to.setZ(event.getFrom().getZ());
        to.setY(Math.min(event.getFrom().getY(), event.getTo().getY()));
        event.setTo(to);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        stop(event.getWhoClicked(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.KILL) stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        stop(module.hardcore().combat().attacker(event.getDamager()), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!is(event.getPlayer()) || TALK.contains(StaffModule.commandName(event.getMessage()))) return;
        event.setCancelled(true);
        event.getPlayer().sendMessage(module.messages().get("gel-debut"));
    }
}

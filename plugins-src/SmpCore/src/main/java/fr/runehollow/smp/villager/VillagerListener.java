package fr.runehollow.smp.villager;

import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import io.papermc.paper.event.player.PlayerTradeEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

public final class VillagerListener implements Listener {

    private final VillagerModule module;
    private final VillagerItem item;
    private final VillagerMenu menu;

    public VillagerListener(VillagerModule module, VillagerItem item, VillagerMenu menu) {
        this.module = module;
        this.item = item;
        this.menu = menu;
    }

    /** Après les claims et la race Zombie, qui peuvent refuser l'échange. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        // Un oeuf cliqué sur un villageois ferait apparaître un bébé : jamais avec un villageois rangé.
        if (item.is(player.getInventory().getItem(event.getHand()))) event.setCancelled(true);
        if (!(event.getRightClicked() instanceof Villager villager)) return;
        if (!module.allowed(player, villager)) {
            event.setCancelled(true);
            if (event.getHand() == EquipmentSlot.HAND) refuse(player, villager);
            return;
        }
        if (player.isSneaking()) {
            event.setCancelled(true);
            if (event.getHand() != EquipmentSlot.HAND) return;
            module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> menu.open(player, villager));
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND || villager.getRecipes().isEmpty() || villager.isTrading()) return;
        long pause = module.pause(villager);
        if (pause > 0) {
            event.setCancelled(true);
            player.sendMessage(module.messages().get("villageois-pause", "temps", Travel.duration(pause)));
            return;
        }
        module.refill(villager);
        ActionBar.show(player, module.messages().get("villageois-astuce"));
    }

    private void refuse(Player player, Villager villager) {
        Clan owner = module.owner(villager);
        ActionBar.show(player, module.messages().get("villageois-verrou", "clan", owner == null ? "?" : owner.name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrade(PlayerTradeEvent event) {
        module.economy().boughtFromVillager(event.getPlayer(), event.getTrade().getResult());
        if (!(event.getVillager() instanceof Villager villager) || !module.traded(villager)) return;
        Player player = event.getPlayer();
        player.sendMessage(module.messages().get("villageois-pause", "temps", Travel.duration(module.pause(villager))));
        // Au tick suivant : fermer pendant l'échange perdrait l'objet reçu.
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (player.equals(villager.getTrader())) player.closeInventory();
        });
    }

    // ─── Poser ──────────────────────────────────────────────────────────

    // Pas de ignoreCancelled : l'oeuf ne doit jamais avoir son effet normal.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlace(PlayerInteractEvent event) {
        ItemStack held = event.getItem();
        if (!item.is(held) || !event.getAction().isRightClick()) return;
        boolean refused = event.useItemInHand() == org.bukkit.event.Event.Result.DENY;
        event.setCancelled(true);
        Block clicked = event.getClickedBlock();
        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || clicked == null || refused) return;
        Block feet = clicked.isPassable() ? clicked : clicked.getRelative(event.getBlockFace());
        Location at = feet.getLocation().add(0.5, 0, 0.5);
        if (SpotFinder.forbidden(player, at)) {
            player.sendMessage(module.messages().get("home-interdit"));
            return;
        }
        if (!feet.isPassable() || !feet.getRelative(0, 1, 0).isPassable() || feet.isLiquid()) {
            player.sendMessage(module.messages().get("villageois-place"));
            return;
        }
        at.setYaw(player.getLocation().getYaw() + 180);
        // Retiré de la main avant d'apparaître : jamais les deux à la fois.
        EquipmentSlot hand = event.getHand();
        ItemStack kept = held.clone();
        player.getInventory().setItem(hand, null);
        Villager villager = item.place(kept, at);
        if (villager == null) {
            player.getInventory().setItem(hand, kept);
            player.sendMessage(module.messages().get("erreur"));
            return;
        }
        player.saveData();
        Clan clan = module.clanOf(player);
        module.setOwner(villager, clan);
        player.sendMessage(clan == null ? module.messages().get("villageois-pose")
                : module.messages().get("villageois-pose-clan", "clan", clan.name()));
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (item.is(event.getItem())) event.setCancelled(true);
    }

    // ─── Protection des villageois verrouillés ──────────────────────────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Villager villager) || module.owner(villager) == null) return;
        Object source = event.getDamager() instanceof Projectile arrow ? arrow.getShooter() : event.getDamager();
        if (source instanceof Player player) {
            if (module.allowed(player, villager)) return;
            refuse(player, villager);
            event.setCancelled(true);
        } else if (source instanceof Enemy) {
            event.setCancelled(true);
        }
    }

    /** Le vol en bateau ou en wagonnet ; le clan, lui, peut le ramasser. */
    @EventHandler(ignoreCancelled = true)
    public void onVehicle(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Villager villager && module.owner(villager) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHook(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_ENTITY && event.getCaught() instanceof Villager villager
                && !module.allowed(event.getPlayer(), villager)) event.setCancelled(true);
    }

    // ─── Attirer ────────────────────────────────────────────────────────

    /** Deux fois par seconde : un bloc d'émeraude en main attire les villageois proches. */
    void lure() {
        for (Player player : module.plugin().getServer().getOnlinePlayers()) {
            if (player.getGameMode() == GameMode.SPECTATOR
                    || player.getInventory().getItemInMainHand().getType() != Material.EMERALD_BLOCK) continue;
            for (Villager villager : player.getWorld().getNearbyEntitiesByType(Villager.class, player.getLocation(), 10)) {
                if (villager.isSleeping() || villager.isTrading() || !module.allowed(player, villager)) continue;
                if (villager.getLocation().distanceSquared(player.getLocation()) > 4) {
                    villager.getPathfinder().moveTo(player, 0.7);
                }
            }
        }
    }
}

package fr.runehollow.smp.staff;

import com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Kit;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Places;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.Set;

/**
 * Mode staff : invisible, en vol, avec des outils à la place de ses affaires, et sans pouvoir toucher au jeu.
 * Les affaires sont enregistrées sur disque avant d'être retirées : une coupure ne les perd pas.
 */
final class Duty implements Listener {

    private enum Tool {
        TELEPORT(0, Material.COMPASS, "Rejoindre un joueur", "Clic droit"),
        FREEZE(1, Material.BLUE_ICE, "Geler", "Clic droit sur un joueur"),
        INSPECT(2, Material.SPYGLASS, "Inspecter", "Clic droit sur un joueur"),
        RECORD(3, Material.WRITABLE_BOOK, "Casier", "Clic droit sur un joueur"),
        REPORTS(5, Material.BELL, "Signalements", "Clic droit"),
        VANISH(7, Material.ENDER_EYE, "Invisible ou visible", "Clic droit"),
        LEAVE(8, Material.BARRIER, "Quitter le mode staff", "Clic droit");

        final int slot;
        final Material material;
        final String label;
        final String text;

        Tool(int slot, Material material, String label, String text) {
            this.slot = slot;
            this.material = material;
            this.label = label;
            this.text = text;
        }
    }

    /** Le reste du jeu attend : un objet acheté ici disparaîtrait en quittant le mode. */
    private static final Set<String> ALLOWED = Set.of("signaler", "cc", "money", "baltop", "regles", "guide", "classements",
            "memorial", "largage", "dimensions", "tableau", "profil", "lunedesang", "eco");

    private final StaffModule module;
    private final NamespacedKey key;

    Duty(StaffModule module) {
        this.module = module;
        this.key = new NamespacedKey(module.plugin(), "outil_staff");
    }

    void stop() {
        for (Player player : module.plugin().getServer().getOnlinePlayers()) if (Hidden.onDuty(player)) leave(player);
    }

    void toggle(Player player) {
        if (Hidden.onDuty(player)) {
            leave(player);
            player.sendMessage(module.messages().get("staff-mode-fin"));
        } else enter(player);
    }

    private void enter(Player player) {
        if (player.isDead() || module.hardcore().registry().dead(player.getUniqueId()).isPresent() || module.freeze().is(player)) {
            player.sendMessage(module.messages().get("staff-mode-mort"));
            return;
        }
        if (module.hardcore().combat().inCombat(player.getUniqueId())) {
            player.sendMessage(module.messages().get("tp-combat"));
            return;
        }
        player.closeInventory();
        player.leaveVehicle();
        Kit kit = Kit.of(player);
        Location at = player.getLocation();
        module.attempts().run(player, () -> {
            module.dutyStore().save(player.getUniqueId(), new DutyStore.Saved(kit.slots(), kit.items(), Places.write(at),
                    player.getLevel(), player.getExp(), player.getHealth(), player.getFoodLevel()));
            player.getInventory().clear();
            Hidden.duty(player, true);
            equip(player);
            // L'inventaire vidé est écrit tout de suite, comme la copie.
            player.saveData();
            player.sendMessage(module.messages().get("staff-mode-debut"));
        });
    }

    private void equip(Player player) {
        module.vanish().set(player, true);
        player.setGameMode(GameMode.ADVENTURE);
        player.setAllowFlight(true);
        player.setFlying(true);
        player.setInvulnerable(true);
        player.setFireTicks(0);
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        for (Tool tool : Tool.values()) {
            ItemStack item = Menu.item(tool.material, tool.label, tool.text);
            ItemMeta meta = item.getItemMeta();
            meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, tool.name());
            item.setItemMeta(meta);
            player.getInventory().setItem(tool.slot, item);
        }
    }

    /** Retour exact à l'endroit et à l'état d'avant : le mode staff ne sert pas à voyager. */
    private void leave(Player player) {
        module.attempts().run(player, () -> {
            DutyStore.Saved saved = module.dutyStore().saved(player.getUniqueId()).orElse(null);
            if (saved == null) return;
            player.closeInventory();
            player.getInventory().clear();
            player.removePotionEffect(PotionEffectType.NIGHT_VISION);
            player.setFlying(false);
            player.setAllowFlight(false);
            player.setInvulnerable(false);
            player.setGameMode(GameMode.SURVIVAL);
            player.setFallDistance(0);
            Location at = Places.read(saved.place());
            player.teleport(at == null ? module.plugin().getServer().getWorlds().getFirst().getSpawnLocation() : at);
            new Kit(saved.slots(), saved.items()).give(player);
            player.setLevel(saved.level());
            player.setExp(Math.clamp(saved.progress(), 0f, 1f));
            player.setFoodLevel(saved.food());
            var health = player.getAttribute(Attribute.MAX_HEALTH);
            player.setHealth(Math.clamp(saved.health(), 1, health == null ? 20 : health.getValue()));
            Hidden.duty(player, false);
            module.vanish().set(player, false);
            // D'abord le joueur, puis la copie : entre les deux, une coupure rend simplement les mêmes affaires.
            player.saveData();
            module.dutyStore().forget(player.getUniqueId());
        });
    }

    /** Le serveur s'est coupé pendant son service : il retrouve ses affaires. */
    @EventHandler(priority = EventPriority.LOW)
    public void onJoin(PlayerJoinEvent event) {
        leave(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        if (!Hidden.onDuty(event.getPlayer())) return;
        event.quitMessage(null);
        leave(event.getPlayer());
    }

    // ─── Outils ─────────────────────────────────────────────────────────

    private Tool tool(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        String name = item.hasItemMeta() ? item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING) : null;
        return name == null ? null : Tool.valueOf(name);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUse(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!Hidden.onDuty(player)) return;
        event.setCancelled(true);
        Tool tool = tool(player);
        if (tool == null || !event.getAction().isRightClick() || event.getHand() != EquipmentSlot.HAND) return;
        // Au tick suivant : on ne change pas d'inventaire pendant un clic.
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (!player.isOnline() || !Hidden.onDuty(player)) return;
            switch (tool) {
                case TELEPORT -> players(player);
                case REPORTS -> module.reports().open(player);
                case VANISH -> module.vanish().toggle(player);
                case LEAVE -> toggle(player);
                default -> { }
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseOn(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!Hidden.onDuty(player)) return;
        event.setCancelled(true);
        Tool tool = tool(player);
        if (tool == null || event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Player target)) return;
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (!player.isOnline() || !target.isOnline()) return;
            switch (tool) {
                case FREEZE -> {
                    if (player.hasPermission("smp.staff.freeze")) module.freeze().toggle(player, target);
                }
                case INSPECT -> {
                    if (player.hasPermission("smp.staff.invsee")) module.inspector().open(player, target, false);
                }
                case RECORD -> module.sanctions().record(player, new StaffModule.Target(target.getUniqueId(), target.getName()));
                default -> { }
            }
        });
    }

    private void players(Player player) {
        Menu menu = new Menu(54, "Rejoindre un joueur");
        int slot = 0;
        for (Player other : module.plugin().getServer().getOnlinePlayers()) {
            if (other.equals(player) || slot >= 45) continue;
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, other.getName(), "Monde : " + other.getWorld().getName(),
                    "Ping : " + other.getPing() + " ms", "Clique pour le rejoindre");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(other);
            head.setItemMeta(meta);
            menu.set(slot++, head, p -> {
                if (Hidden.onDuty(p) && other.isOnline()) go(p, other.getLocation());
            });
        }
        if (slot == 0) menu.set(22, Menu.icon(Material.BARRIER, "Personne d'autre en ligne"));
        menu.open(player);
    }

    static void go(Player player, Location to) {
        World world = to.getWorld();
        if (world == null) return;
        player.closeInventory();
        player.teleportAsync(to);
    }

    // ─── Ne rien toucher ────────────────────────────────────────────────

    private void stop(Object who, Cancellable event) {
        if (who instanceof Player player && Hidden.onDuty(player)) event.setCancelled(true);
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
    public void onSwap(PlayerSwapHandItemsEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOrb(PlayerPickupExperienceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFood(FoodLevelChangeEvent event) {
        stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        stop(module.hardcore().combat().attacker(event.getDamager()), event);
    }

    /** Les menus gèrent leurs propres clics ; ailleurs, rien ne sort et rien n'entre. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        stop(event.getWhoClicked(), event);
    }

    /** Le vide ne doit pas tuer pour de bon quelqu'un qui travaille. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!Hidden.onDuty(player)) return;
        event.setCancelled(true);
        event.setReviveHealth(20);
        module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
            if (player.isOnline()) player.teleport(module.plugin().getServer().getWorlds().getFirst().getSpawnLocation());
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!Hidden.onDuty(player) || StaffModule.working(player, event.getMessage())) return;
        var command = module.plugin().getServer().getPluginCommand(StaffModule.commandName(event.getMessage()));
        // Les commandes de Minecraft gardent leurs propres droits.
        if (command == null || !command.getPlugin().equals(module.plugin()) || ALLOWED.contains(command.getName())) return;
        event.setCancelled(true);
        player.sendMessage(module.messages().get("staff-mode-commande"));
    }
}

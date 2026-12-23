package fr.runehollow.smp.death;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.block.BlockCanBuildEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.hardcore.Soul;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.util.Menu;
import io.papermc.paper.event.player.PlayerPickItemEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBedEnterEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Un mort reste sur le serveur : il marche, traverse portes et vitres, rejoint son clan, mais ne touche à rien.
 * Seuls son clan et les autres fantômes le voient.
 */
public final class Ghosts implements Listener {

    private static final Set<String> COMMANDS = Set.of("fantome", "ames", "memorial", "prime", "primes", "cc",
            "msg", "tell", "w", "r", "reply", "baltop", "money", "tableau", "guerre", "signaler", "profil", "sc");

    private final DeathModule module;
    private final NamespacedKey key;
    private final Set<UUID> ghosts = new HashSet<>();
    private final Map<UUID, Long> crossed = new HashMap<>();

    Ghosts(DeathModule module) {
        this.module = module;
        this.key = new NamespacedKey(module.plugin(), "boussole_fantome");
    }

    void start() {
        var scheduler = module.plugin().getServer().getScheduler();
        scheduler.runTaskTimer(module.plugin(), this::cross, 20, 2);
        scheduler.runTaskTimer(module.plugin(), this::watch, 20, 40);
    }

    public boolean is(Player player) {
        return ghosts.contains(player.getUniqueId());
    }

    // ─── Devenir fantôme, redevenir vivant ──────────────────────────────

    void enter(Player player) {
        ghosts.add(player.getUniqueId());
        player.closeInventory();
        player.setGameMode(GameMode.ADVENTURE);
        player.setCollidable(false);
        player.setAffectsSpawning(false);
        player.setSleepingIgnored(true);
        player.setFireTicks(0);
        player.setFoodLevel(20);
        player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        if (SpotFinder.forbidden(player, player.getLocation())) player.teleport(spawn());
        player.getInventory().setItem(4, compass());
        player.getInventory().setHeldItemSlot(4);
        player.sendMessage(module.messages().get("fantome-debut"));
        watch();
    }

    /** Sans effet sur un vivant. */
    void leave(Player player) {
        if (!ghosts.remove(player.getUniqueId()) && !carriesCompass(player)) return;
        crossed.remove(player.getUniqueId());
        player.closeInventory();
        player.setGameMode(GameMode.SURVIVAL);
        player.setCollidable(true);
        player.setAffectsSpawning(true);
        player.setSleepingIgnored(false);
        player.removePotionEffect(PotionEffectType.INVISIBILITY);
        player.removePotionEffect(PotionEffectType.NIGHT_VISION);
        for (ItemStack item : player.getInventory().getContents()) {
            if (compass(item)) player.getInventory().remove(item);
        }
        for (Player viewer : module.plugin().getServer().getOnlinePlayers()) viewer.showPlayer(module.plugin(), player);
    }

    void forget(Player player) {
        ghosts.remove(player.getUniqueId());
        crossed.remove(player.getUniqueId());
    }

    private ItemStack compass() {
        ItemStack item = Menu.item(Material.COMPASS, "Rejoindre mon clan", "Clic droit, ou /fantome");
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean compass(ItemStack item) {
        return item != null && item.getType() == Material.COMPASS && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private boolean carriesCompass(Player player) {
        for (ItemStack item : player.getInventory().getContents()) if (compass(item)) return true;
        return false;
    }

    /** Qui voit qui. Recalculé souvent : les clans changent et des joueurs arrivent. */
    private void watch() {
        for (UUID id : ghosts) {
            Player ghost = module.plugin().getServer().getPlayer(id);
            if (ghost == null) continue;
            Clan clan = module.clans().registry().of(id).orElse(null);
            for (Player viewer : module.plugin().getServer().getOnlinePlayers()) {
                if (viewer.equals(ghost)) continue;
                boolean sees = is(viewer) || clan != null && clan.member(viewer.getUniqueId()).isPresent();
                if (sees) viewer.showPlayer(module.plugin(), ghost);
                else viewer.hidePlayer(module.plugin(), ghost);
            }
        }
    }

    // ─── Rejoindre ──────────────────────────────────────────────────────

    void menu(Player player) {
        if (!is(player)) {
            player.sendMessage(module.messages().get("fantome-vivant"));
            return;
        }
        Menu menu = new Menu(27, "Royaume des morts");
        int slot = 0;
        Clan clan = module.clans().registry().of(player.getUniqueId()).orElse(null);
        if (clan != null) {
            for (Clan.Member member : clan.ranked()) {
                Player friend = module.plugin().getServer().getPlayer(member.id());
                if (friend == null || is(friend) || slot >= 18) continue;
                ItemStack head = Menu.icon(Material.PLAYER_HEAD, friend.getName(), "Clique pour le rejoindre");
                SkullMeta meta = (SkullMeta) head.getItemMeta();
                meta.setOwningPlayer(friend);
                head.setItemMeta(meta);
                menu.set(slot++, head, p -> {
                    if (is(p) && friend.isOnline() && !friend.isDead()) travel(p, friend.getLocation());
                });
            }
        }
        if (slot == 0) menu.set(4, Menu.icon(Material.BARRIER, "Aucun vivant de ton clan n'est connecté"));
        menu.set(21, Menu.icon(Material.GRASS_BLOCK, "Aller au spawn"), p -> travel(p, spawn()));
        menu.set(23, Menu.icon(Material.SKELETON_SKULL, "Aller à ma tombe"), p -> {
            Location death = deathPlace(p);
            if (death != null) travel(p, death);
        });
        menu.open(player);
    }

    private void travel(Player player, Location to) {
        if (!is(player)) return;
        if (SpotFinder.forbidden(player, to)) {
            player.sendMessage(module.messages().get("fantome-territoire"));
            return;
        }
        player.closeInventory();
        player.setFallDistance(0);
        player.teleportAsync(to);
    }

    private Location spawn() {
        return module.plugin().getServer().getWorlds().getFirst().getSpawnLocation();
    }

    /** Le lieu est écrit "monde x y z" ; un nom de monde peut contenir des espaces. */
    private Location deathPlace(Player player) {
        Soul soul = module.hardcore().registry().dead(player.getUniqueId()).orElse(null);
        if (soul == null) return null;
        String[] parts = soul.place().split(" ");
        try {
            int n = parts.length;
            World world = module.plugin().getServer().getWorld(String.join(" ", java.util.Arrays.copyOf(parts, n - 3)));
            return world == null ? null : new Location(world, Integer.parseInt(parts[n - 3]) + 0.5,
                    Integer.parseInt(parts[n - 2]), Integer.parseInt(parts[n - 1]) + 0.5);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ─── Traverser portes et fenêtres ───────────────────────────────────

    static boolean ghostly(Material type) {
        String name = type.name();
        return Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type)
                || name.endsWith("GLASS") || name.endsWith("GLASS_PANE") || name.endsWith("_BARS");
    }

    private void cross() {
        long now = System.currentTimeMillis();
        for (UUID id : ghosts) {
            Player player = module.plugin().getServer().getPlayer(id);
            if (player == null || !player.getCurrentInput().isForward() || crossed.getOrDefault(id, 0L) > now) continue;
            Location at = player.getLocation();
            BlockFace face = player.getFacing();
            Block feet = at.getBlock();
            // Distance jusqu'au bloc suivant : il faut être collé à l'obstacle.
            double inside = switch (face) {
                case EAST -> 1 - (at.getX() - feet.getX());
                case WEST -> at.getX() - feet.getX();
                case SOUTH -> 1 - (at.getZ() - feet.getZ());
                default -> at.getZ() - feet.getZ();
            };
            int first = wall(feet) ? 0 : inside < 0.4 && wall(feet.getRelative(face)) ? 1 : -1;
            if (first < 0) continue;
            // Jusqu'à trois blocs d'épaisseur, pour une double vitre.
            for (int far = first + 1; far <= first + 3; far++) {
                Block target = feet.getRelative(face, far);
                if (wall(target)) continue;
                if (!open(target) || !open(target.getRelative(0, 1, 0))) break;
                Location to = target.getLocation().add(0.5, at.getY() - feet.getY(), 0.5);
                if (SpotFinder.forbidden(player, to)) break;
                to.setYaw(at.getYaw());
                to.setPitch(at.getPitch());
                crossed.put(id, now + 400);
                player.teleport(to);
                break;
            }
        }
    }

    private static boolean wall(Block feet) {
        return blocks(feet) || blocks(feet.getRelative(0, 1, 0));
    }

    private static boolean blocks(Block block) {
        return ghostly(block.getType()) && !block.isPassable();
    }

    private static boolean open(Block block) {
        return block.isPassable();
    }

    /** Un mort n'espionne pas les bases ennemies. Il peut toujours en sortir. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (ghosts.isEmpty() || !event.hasChangedBlock() || !is(event.getPlayer())) return;
        if (!SpotFinder.forbidden(event.getPlayer(), event.getTo()) || SpotFinder.forbidden(event.getPlayer(), event.getFrom())) return;
        event.setTo(event.getFrom());
        ActionBar.show(event.getPlayer(), module.messages().get("fantome-territoire"));
    }

    /** Invisible, il ne doit pas non plus empêcher les vivants de construire là où il se tient. */
    @EventHandler
    public void onBuild(BlockCanBuildEvent event) {
        if (ghosts.isEmpty() || event.isBuildable() || !event.getBlockData().isSupported(event.getBlock())) return;
        List<LivingEntity> inside = new ArrayList<>(event.getBlock().getWorld().getNearbyLivingEntities(event.getBlock().getLocation().add(0.5, 0.5, 0.5), 0.5));
        if (!inside.isEmpty() && inside.stream().allMatch(e -> e instanceof Player player && is(player))) event.setBuildable(true);
    }

    // ─── Ne rien toucher ────────────────────────────────────────────────

    private void stop(org.bukkit.entity.Entity entity, Cancellable event) {
        if (!ghosts.isEmpty() && entity instanceof Player player && is(player)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (!is(event.getPlayer())) return;
        event.setCancelled(true);
        if (event.getHand() == EquipmentSlot.HAND && compass(event.getItem()) && event.getAction() != Action.PHYSICAL
                && event.getAction().isRightClick()) {
            Player player = event.getPlayer();
            module.plugin().getServer().getScheduler().runTask(module.plugin(), () -> {
                if (player.isOnline()) menu(player);
            });
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntity(PlayerInteractEntityEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityAt(PlayerInteractAtEntityEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onStand(PlayerArmorStandManipulateEvent event) {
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
    public void onSwap(PlayerSwapHandItemsEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPick(PlayerPickItemEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onOrb(com.destroystokyo.paper.event.player.PlayerPickupExperienceEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArrow(org.bukkit.event.player.PlayerPickupArrowEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        stop(event.getWhoClicked(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBed(PlayerBedEnterEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicle(VehicleEnterEvent event) {
        stop(event.getEntered(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onVehicleHit(VehicleDamageEvent event) {
        stop(event.getAttacker(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onFood(FoodLevelChangeEvent event) {
        stop(event.getEntity(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        stop(event.getTarget(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onProjectile(ProjectileHitEvent event) {
        stop(event.getHitEntity(), event);
    }

    /** Un détecteur sculk ne doit pas trahir un fantôme. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onVibration(BlockReceiveGameEvent event) {
        stop(event.getEntity(), event);
    }

    /** Il change de dimension avec sa boussole, pas avec les portails. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPortal(PlayerPortalEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAttack(EntityDamageByEntityEvent event) {
        stop(module.hardcore().combat().attacker(event), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !is(player)) return;
        event.setCancelled(true);
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID) {
            player.setFallDistance(0);
            player.teleport(spawn());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!is(player) || player.hasPermission("smp.admin") || StaffModule.working(player, event.getMessage())) return;
        String name = event.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (COMMANDS.contains(name)) return;
        event.setCancelled(true);
        player.sendMessage(module.messages().get("fantome-commande"));
    }
}

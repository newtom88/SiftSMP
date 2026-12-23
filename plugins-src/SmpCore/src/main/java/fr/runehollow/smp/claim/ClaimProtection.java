package fr.runehollow.smp.claim;

import org.bukkit.block.TileState;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.claim.ClaimModule.Access;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.hardcore.CombatTracker;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Protège les claims. Un étranger ne peut rien casser, poser, ouvrir ou prendre. Un allié
 * peut utiliser portes et boutons, mais pas les coffres. Le JcJ reste possible.
 */
public final class ClaimProtection implements Listener {

    private final ClaimModule module;
    private final CombatTracker combat;

    public ClaimProtection(ClaimModule module, CombatTracker combat) {
        this.module = module;
        this.combat = combat;
    }

    private UUID owner(Block block) {
        return module.registry().isEmpty() ? null : module.registry().owner(ClaimModule.spot(block));
    }

    /** Annule si le joueur n'est pas membre du clan propriétaire. */
    private void membersOnly(Player player, Location at, Cancellable event) {
        if (module.access(player, at) == Access.MEMBER) return;
        event.setCancelled(true);
        warn(player);
    }

    private void warn(Player player) {
        ActionBar.show(player, module.messages().get("claim-protege"));
    }

    // ─── Joueurs et blocs ───────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEmpty(PlayerBucketEmptyEvent event) {
        membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFill(PlayerBucketFillEvent event) {
        membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getAction() == Action.LEFT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        Access access = module.access(player, block.getLocation());
        if (access == Access.MEMBER) return;
        if (event.getAction() == Action.PHYSICAL) {
            // Culture piétinée, œufs de tortue, plaques de pression.
            boolean fragile = block.getType() == Material.FARMLAND || block.getType() == Material.TURTLE_EGG;
            if (access == Access.NONE || fragile) event.setCancelled(true);
            return;
        }
        if (block.getType().isInteractable()
                && (access == Access.NONE || block.getState(false) instanceof InventoryHolder)) {
            event.setUseInteractedBlock(Event.Result.DENY);
            warn(player);
        }
        // Manger, boire, tirer ou se protéger reste permis : c'est du hardcore.
        if (altersWorld(event.getItem())) event.setUseItemInHand(Event.Result.DENY);
    }

    private static boolean altersWorld(ItemStack item) {
        if (item == null) return false;
        String name = item.getType().name();
        if (name.endsWith("_HOE") || name.endsWith("_SHOVEL") || name.endsWith("_AXE") || name.endsWith("_SPAWN_EGG")
                || name.endsWith("_BOAT") || name.endsWith("_RAFT") || name.endsWith("MINECART")) return true;
        return switch (item.getType()) {
            case FLINT_AND_STEEL, FIRE_CHARGE, BONE_MEAL, SHEARS, HONEYCOMB, BRUSH, ARMOR_STAND,
                 ITEM_FRAME, GLOW_ITEM_FRAME, PAINTING, END_CRYSTAL -> true;
            default -> false;
        };
    }

    // ─── Joueurs et entités ─────────────────────────────────────────────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent event) {
        useEntity(event);
    }

    /** Supports d'armure : événement séparé dans Bukkit. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityAt(PlayerInteractAtEntityEvent event) {
        useEntity(event);
    }

    private void useEntity(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        if (entity instanceof Player) return;
        // On peut toujours récupérer sa propre monture.
        if (entity instanceof Tameable pet && event.getPlayer().getUniqueId().equals(pet.getOwnerUniqueId())) return;
        membersOnly(event.getPlayer(), entity.getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        if (victim instanceof Player || victim instanceof Enemy) return;
        Player attacker = combat.attacker(event);
        if (attacker == null) return;
        // Un golem ou un loup qui t'attaque : tu peux te défendre.
        if (victim instanceof Mob mob && attacker.equals(mob.getTarget())) return;
        membersOnly(attacker, victim.getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicle(VehicleDamageEvent event) {
        Player attacker = event.getAttacker() == null ? null : combat.attacker(event.getAttacker());
        if (attacker != null) membersOnly(attacker, event.getVehicle().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (event.getPlayer() != null) membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (event.getPlayer() != null) membersOnly(event.getPlayer(), event.getEntity().getLocation(), event);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        Location at = event.getEntity().getLocation();
        if (event instanceof HangingBreakByEntityEvent by && by.getRemover() != null
                && combat.attacker(by.getRemover()) instanceof Player player) {
            membersOnly(player, at, event);
        } else if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION && owner(at.getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    // ─── Monde : ce qui vient de l'extérieur s'arrête à la frontière ────

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        Player author = combat.attacker(event.getEntity());
        event.blockList().removeIf(block -> {
            UUID owner = owner(block);
            // Même assiégés, coffres et machines tiennent : on ouvre un mur, on ne vole pas à distance.
            return owner != null && (!module.besieged(owner, author) || block.getState(false) instanceof TileState);
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> owner(block) != null);
    }

    /** true si "to" est dans le claim d'un autre propriétaire que "from". */
    private boolean intrusion(Block from, Block to) {
        UUID owner = owner(to);
        return owner != null && !owner.equals(owner(from));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        if (intrusion(event.getBlock(), event.getBlock().getRelative(event.getDirection()))
                || pushes(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        if (pushes(event.getBlock(), event.getBlocks(), event.getDirection())) event.setCancelled(true);
    }

    private boolean pushes(Block piston, List<Block> moved, BlockFace direction) {
        return moved.stream().anyMatch(b -> intrusion(piston, b) || intrusion(piston, b.getRelative(direction)));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        if (intrusion(event.getBlock(), event.getToBlock())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDispense(BlockDispenseEvent event) {
        if (event.getBlock().getBlockData() instanceof Directional facing
                && intrusion(event.getBlock(), event.getBlock().getRelative(facing.getFacing()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onGrow(StructureGrowEvent event) {
        Block root = event.getLocation().getBlock();
        event.getBlocks().removeIf(state -> intrusion(root, state.getBlock()));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        if (owner(event.getBlock()) != null) event.setCancelled(true);
    }

    /** Dans un claim, seul un membre peut allumer un feu. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        if (owner(event.getBlock()) == null) return;
        if (event.getPlayer() != null) membersOnly(event.getPlayer(), event.getBlock().getLocation(), event);
        else event.setCancelled(true);
    }

    /** Endermen, wither, zombies sur les portes, flèches. Les villageois peuvent récolter. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent event) {
        if (owner(event.getBlock()) == null) return;
        Entity entity = event.getEntity();
        if (entity instanceof Enemy) {
            event.setCancelled(true);
        } else if (entity instanceof Player || entity instanceof Projectile) {
            Player player = combat.attacker(entity);
            if (player != null) membersOnly(player, event.getBlock().getLocation(), event);
        }
    }

    // ─── Annonce du territoire ──────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock() || module.registry().isEmpty()) return;
        Claim.Spot from = ClaimModule.spot(event.getFrom());
        Claim.Spot to = ClaimModule.spot(event.getTo());
        if (from.equals(to)) return;
        UUID owner = module.registry().owner(to);
        if (Objects.equals(owner, module.registry().owner(from))) return;
        ActionBar.show(event.getPlayer(), owner == null ? module.messages().get("claim-sortie")
                : module.messages().get("claim-entree", "clan",
                        module.ownerName(owner)));
    }
}

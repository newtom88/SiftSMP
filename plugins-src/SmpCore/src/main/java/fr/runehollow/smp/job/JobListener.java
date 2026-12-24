package fr.runehollow.smp.job;

import fr.runehollow.smp.lag.MobStacks;
import fr.runehollow.smp.job.JobConfig.Source;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Traduit les actions du jeu en XP de métier. */
public final class JobListener implements Listener {

    /** Cultures à ne compter que mûres. */
    private static final Set<Material> CROPS = EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.NETHER_WART, Material.COCOA);

    private final JobModule module;
    private final PlacedBlocks placed;

    public JobListener(JobModule module, PlacedBlocks placed) {
        this.module = module;
        this.placed = placed;
    }

    private static boolean idle(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
    }

    // ─── Blocs ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Material type = event.getBlock().getType();
        // Une culture se plante : c'est sa maturité qui compte, pas qui l'a posée.
        if (module.config().hasBlock(type) && !CROPS.contains(type)) placed.mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Material type = block.getType();
        if (!module.config().hasBlock(type)) return;
        if (CROPS.contains(type)) {
            if (!(block.getBlockData() instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;
        } else if (placed.unmark(block)) {
            return;
        }
        if (!idle(event.getPlayer()) && event.isDropItems()) module.earn(event.getPlayer(), Source.BLOCS, type.name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(PlayerHarvestBlockEvent event) {
        if (!idle(event.getPlayer())) module.earn(event.getPlayer(), Source.BLOCS, event.getHarvestedBlock().getType().name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) {
        follow(event.getBlocks(), event.getDirection());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) {
        follow(event.getBlocks(), event.getDirection());
    }

    /** Un bloc posé reste un bloc posé, même poussé par un piston. */
    private void follow(List<Block> blocks, BlockFace direction) {
        List<Block> targets = new ArrayList<>();
        for (Block block : blocks) {
            if (module.config().hasBlock(block.getType()) && placed.unmark(block)) targets.add(block.getRelative(direction));
        }
        targets.forEach(placed::mark);
    }

    // ─── Créatures ──────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player player = entity.getKiller();
        if (player == null || entity instanceof Player || idle(player)) return;
        if (!farmed(entity)) module.earn(player, Source.MONSTRES, entity.getType().name(), MobStacks.deaths(module.plugin(), entity));
    }

    /** Sorti d'un spawner ou d'un oeuf : aucun gain. */
    public static boolean farmed(LivingEntity entity) {
        return switch (entity.getEntitySpawnReason()) {
            case SPAWNER, TRIAL_SPAWNER, SPAWNER_EGG, DISPENSE_EGG -> true;
            default -> false;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (event.getBreeder() instanceof Player player && !idle(player)) {
            module.earn(player, Source.ELEVAGE, event.getEntity().getType().name(), 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() instanceof Item item
                && !idle(event.getPlayer())) {
            module.earn(event.getPlayer(), Source.PECHE, item.getItemStack().getType().name(), 1);
        }
    }

    // ─── Fabrication ────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || idle(player)) return;
        ItemStack result = event.getRecipe().getResult();
        if (result.isEmpty() || event.getAction() == InventoryAction.NOTHING) return;
        int crafts = 1;
        if (event.isShiftClick()) {
            // Autant que les ingrédients et la place le permettent.
            int most = Integer.MAX_VALUE;
            for (ItemStack item : event.getInventory().getMatrix()) {
                if (item != null && !item.isEmpty()) most = Math.min(most, item.getAmount());
            }
            int room = 0;
            for (ItemStack item : player.getInventory().getStorageContents()) {
                if (item == null || item.isEmpty()) room += result.getMaxStackSize();
                else if (item.isSimilar(result)) room += Math.max(0, item.getMaxStackSize() - item.getAmount());
            }
            crafts = Math.min(most, room / result.getAmount());
        }
        if (crafts > 0) module.earn(player, Source.FABRICATION, module.workshop().name(result), crafts * result.getAmount());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        ItemStack result = event.getCurrentItem();
        if (!(event.getWhoClicked() instanceof Player player) || idle(player)) return;
        if (result == null || result.isEmpty() || event.getAction() == InventoryAction.NOTHING) return;
        ItemStack base = event.getInventory().getItem(1);
        if (base != null && base.getType() == result.getType()) return;
        module.earn(player, Source.FABRICATION, result.getType().name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCook(FurnaceExtractEvent event) {
        if (!idle(event.getPlayer())) {
            module.earn(event.getPlayer(), Source.CUISSON, event.getItemType().name(), event.getItemAmount());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (!idle(event.getEnchanter())) {
            module.earn(event.getEnchanter(), Source.ENCHANTEMENT, "NIVEAU", event.getExpLevelCost());
        }
    }
}

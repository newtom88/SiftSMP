package fr.runehollow.smp.job;

import fr.runehollow.smp.job.Rewards.Source;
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
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Traduit les actions du jeu en gains de métier. */
public final class JobListener implements Listener {

    /** Cultures à ne payer que mûres. */
    private static final Set<Material> CROPS = EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.NETHER_WART, Material.COCOA);
    /** Butin de base : seul celui-ci peut être augmenté, jamais l'équipement d'un monstre. */
    private static final Set<Material> LOOT = EnumSet.of(Material.ROTTEN_FLESH, Material.BONE, Material.STRING,
            Material.SPIDER_EYE, Material.GUNPOWDER, Material.SLIME_BALL, Material.MAGMA_CREAM, Material.ENDER_PEARL,
            Material.BLAZE_ROD, Material.BREEZE_ROD, Material.GHAST_TEAR, Material.PHANTOM_MEMBRANE,
            Material.PRISMARINE_SHARD, Material.ARROW);
    private static final Set<Material> FISH = EnumSet.of(Material.COD, Material.SALMON, Material.TROPICAL_FISH,
            Material.PUFFERFISH);

    private final JobModule module;
    private final PlacedBlocks placed;
    /** Bloc qui vient d'être cassé avec un bonus ; lu par l'événement de butin, dans le même tick. */
    private final Map<UUID, Block> doubled = new HashMap<>();

    public JobListener(JobModule module, PlacedBlocks placed) {
        this.module = module;
        this.placed = placed;
    }

    private static boolean idle(Player player) {
        return player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR;
    }

    private boolean lucky(Player player, Job job) {
        double chance = Levels.perk(module.book().activeLevel(player.getUniqueId(), job),
                module.plugin().getConfig().getDouble("metiers.bonus-max"));
        return ThreadLocalRandom.current().nextDouble(100) < chance;
    }

    // ─── Blocs ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Material type = event.getBlock().getType();
        // Une culture se plante : c'est sa maturité qui compte, pas qui l'a posée.
        if (module.rewards().hasBlock(type) && !CROPS.contains(type)) placed.mark(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();
        doubled.remove(player.getUniqueId());
        Material type = block.getType();
        if (!module.rewards().hasBlock(type)) return;
        if (CROPS.contains(type)) {
            if (!(block.getBlockData() instanceof Ageable crop) || crop.getAge() < crop.getMaximumAge()) return;
        } else if (placed.unmark(block)) {
            return;
        }
        if (idle(player) || !event.isDropItems()) return;
        for (Job job : module.earn(player, Source.BLOCS, type.name(), 1)) {
            if (lucky(player, job)) doubled.put(player.getUniqueId(), block);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        Block block = doubled.remove(event.getPlayer().getUniqueId());
        if (!event.getBlock().equals(block)) return;
        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            stack.setAmount(Math.min(stack.getMaxStackSize(), stack.getAmount() * 2));
            item.setItemStack(stack);
        }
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
            if (module.rewards().hasBlock(block.getType()) && placed.unmark(block)) targets.add(block.getRelative(direction));
        }
        targets.forEach(placed::mark);
    }

    // ─── Créatures ──────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player player = entity.getKiller();
        if (player == null || entity instanceof Player || idle(player)) return;
        switch (entity.getEntitySpawnReason()) {
            // Fermes à monstres : aucun gain.
            case SPAWNER, TRIAL_SPAWNER, SPAWNER_EGG, DISPENSE_EGG -> {
                return;
            }
            default -> { }
        }
        for (Job job : module.earn(player, Source.MONSTRES, entity.getType().name(), 1)) {
            if (lucky(player, job)) extraLoot(event);
        }
    }

    /** Un seul objet en plus, et jamais ce que la créature portait. */
    private void extraLoot(EntityDeathEvent event) {
        EntityEquipment worn = event.getEntity().getEquipment();
        for (ItemStack drop : event.getDrops()) {
            if (drop == null || !LOOT.contains(drop.getType())) continue;
            if (worn != null && (worn.getItemInMainHand().getType() == drop.getType()
                    || worn.getItemInOffHand().getType() == drop.getType())) continue;
            event.getDrops().add(new ItemStack(drop.getType()));
            return;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (event.getBreeder() instanceof Player player && !idle(player)) {
            module.earn(player, Source.ELEVAGE, event.getEntity().getType().name(), 1);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        Player player = event.getPlayer();
        if (idle(player)) return;
        ItemStack stack = item.getItemStack();
        for (Job job : module.earn(player, Source.PECHE, stack.getType().name(), 1)) {
            if (!FISH.contains(stack.getType()) || !lucky(player, job)) continue;
            stack.setAmount(2);
            item.setItemStack(stack);
        }
    }

    // ─── Forge ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || idle(player)) return;
        ItemStack result = event.getCurrentItem();
        if (result == null || result.isEmpty() || event.getAction() == InventoryAction.NOTHING) return;
        int crafts = 1;
        if (event.isShiftClick()) {
            // Autant que les ingrédients et la place le permettent (l'équipement ne s'empile pas).
            int most = Integer.MAX_VALUE;
            for (ItemStack item : event.getInventory().getMatrix()) {
                if (item != null && !item.isEmpty()) most = Math.min(most, item.getAmount());
            }
            int free = 0;
            for (ItemStack item : player.getInventory().getStorageContents()) if (item == null || item.isEmpty()) free++;
            crafts = Math.min(most, free);
        }
        if (crafts > 0) module.earn(player, Source.FABRICATION, result.getType().name(), crafts);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        ItemStack result = event.getCurrentItem();
        if (!(event.getWhoClicked() instanceof Player player) || idle(player)) return;
        if (result == null || result.isEmpty() || event.getAction() == InventoryAction.NOTHING) return;
        // Une simple décoration d'armure ne change pas le type d'objet : rien à gagner.
        ItemStack base = event.getInventory().getItem(1);
        if (base != null && base.getType() == result.getType()) return;
        module.earn(player, Source.FABRICATION, result.getType().name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmelt(FurnaceExtractEvent event) {
        if (!idle(event.getPlayer())) {
            module.earn(event.getPlayer(), Source.FONTE, event.getItemType().name(), event.getItemAmount());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        if (!idle(event.getEnchanter())) {
            module.earn(event.getEnchanter(), Source.ENCHANTEMENT, "NIVEAU", event.getExpLevelCost());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvil(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player) || event.getResult() == null) return;
        int level = module.book().activeLevel(player.getUniqueId(), Job.FORGERON);
        if (level == 0) return;
        event.getView().setRepairCost(Levels.anvilCost(event.getView().getRepairCost(), level,
                module.plugin().getConfig().getDouble("metiers.reduction-enclume-max")));
    }
}

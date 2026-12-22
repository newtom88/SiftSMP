package fr.runehollow.smp.job;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Effets des enchantements maison. */
public final class EnchantListener implements Listener {

    private static final Map<Material, Material> SAPLINGS = Map.of(
            Material.OAK_LOG, Material.OAK_SAPLING, Material.BIRCH_LOG, Material.BIRCH_SAPLING,
            Material.SPRUCE_LOG, Material.SPRUCE_SAPLING, Material.JUNGLE_LOG, Material.JUNGLE_SAPLING,
            Material.ACACIA_LOG, Material.ACACIA_SAPLING, Material.DARK_OAK_LOG, Material.DARK_OAK_SAPLING,
            Material.CHERRY_LOG, Material.CHERRY_SAPLING, Material.MANGROVE_LOG, Material.MANGROVE_PROPAGULE,
            Material.PALE_OAK_LOG, Material.PALE_OAK_SAPLING);
    /** Sans le crâne de wither squelette : l'armée de withers doit rester difficile. */
    private static final Map<String, Material> HEADS = Map.of("ZOMBIE", Material.ZOMBIE_HEAD,
            "SKELETON", Material.SKELETON_SKULL, "CREEPER", Material.CREEPER_HEAD, "PIGLIN", Material.PIGLIN_HEAD);
    private static final Set<Material> FISH = Set.of(Material.COD, Material.SALMON, Material.TROPICAL_FISH, Material.PUFFERFISH);
    private static final List<Material> TREASURES = List.of(Material.NAUTILUS_SHELL, Material.PRISMARINE_CRYSTALS,
            Material.NAME_TAG, Material.GOLD_INGOT, Material.LAPIS_LAZULI, Material.EXPERIENCE_BOTTLE);

    private final JobModule module;
    private final PlacedBlocks placed;
    private final FieldWork work;
    private final Enchanter enchanter;

    public EnchantListener(JobModule module, PlacedBlocks placed, FieldWork work) {
        this.module = module;
        this.placed = placed;
        this.work = work;
        this.enchanter = module.enchanter();
    }

    private static boolean chance(int percent) {
        return percent > 0 && ThreadLocalRandom.current().nextInt(100) < percent;
    }

    private static ItemStack held(Player player) {
        return player.getInventory().getItemInMainHand();
    }

    // ─── Blocs ──────────────────────────────────────────────────────────

    /** Après les protections de claim, avant que le bloc posé soit oublié. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        ItemStack tool = held(player);
        Block block = event.getBlock();
        Material type = block.getType();

        if (FieldWork.ripe(block.getBlockData()) && chance(enchanter.value(tool, JobEnchant.SEMEUR))) work.replant(player, block);
        if (Tag.LOGS.isTagged(type)) {
            if (chance(enchanter.value(tool, JobEnchant.REBOISEMENT))) regrow(player, block);
            int logs = enchanter.value(tool, JobEnchant.ABATTAGE);
            if (logs > 0 && !player.isSneaking() && !work.busy(player)) {
                work.breakAll(player, FieldWork.tree(block, logs - 1, placed),
                        () -> enchanter.level(held(player), JobEnchant.ABATTAGE) > 0);
            }
        }
        int vein = enchanter.value(tool, JobEnchant.FILON);
        if (vein > 0 && !player.isSneaking() && !work.busy(player) && ore(type) && !placed.isPlaced(block)) {
            work.breakAll(player, vein(block, vein - 1), () -> enchanter.level(held(player), JobEnchant.FILON) > 0);
        }
    }

    private void regrow(Player player, Block log) {
        Material sapling = SAPLINGS.get(log.getType());
        // Seulement le pied d'un vrai arbre.
        if (sapling == null || placed.isPlaced(log) || !Tag.DIRT.isTagged(log.getRelative(BlockFace.DOWN).getType())) return;
        module.plugin().getServer().getScheduler().runTaskLater(module.plugin(),
                () -> work.plant(player, log, sapling, sapling), 10);
    }

    private static boolean ore(Material type) {
        return type.name().endsWith("_ORE") || type == Material.ANCIENT_DEBRIS;
    }

    /** DEEPSLATE_IRON_ORE et IRON_ORE font partie du même filon. */
    static String family(String ore) {
        return ore.startsWith("DEEPSLATE_") ? ore.substring("DEEPSLATE_".length()) : ore;
    }

    private List<Block> vein(Block start, int max) {
        String family = family(start.getType().name());
        List<Block> found = new ArrayList<>();
        Set<Block> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Block> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            Block at = queue.poll();
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                if (found.size() >= max) return found;
                Block next = at.getRelative(x, y, z);
                if (!ore(next.getType()) || !family(next.getType().name()).equals(family)
                        || !seen.add(next) || placed.isPlaced(next)) continue;
                found.add(next);
                queue.add(next);
            }
        }
        return found;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onCropDrops(BlockDropItemEvent event) {
        if (!FieldWork.ripe(event.getBlockState().getBlockData())) return;
        if (!chance(enchanter.value(held(event.getPlayer()), JobEnchant.ABONDANCE))) return;
        for (Item item : event.getItems()) {
            ItemStack stack = item.getItemStack();
            if (stack.getType().name().endsWith("_SEEDS") || stack.getAmount() >= stack.getMaxStackSize()) continue;
            stack.setAmount(stack.getAmount() + 1);
            item.setItemStack(stack);
            return;
        }
    }

    /** En dernier : après la pioche-fournaise, qui change le butin. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMagnet(BlockDropItemEvent event) {
        Player player = event.getPlayer();
        if (!chance(enchanter.value(held(player), JobEnchant.AIMANT))) return;
        event.getItems().removeIf(item -> {
            Map<Integer, ItemStack> rest = player.getInventory().addItem(item.getItemStack());
            if (rest.isEmpty()) return true;
            // Inventaire plein : le reste tombe normalement.
            item.setItemStack(rest.values().iterator().next());
            return false;
        });
    }

    // ─── Combat ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        Player player = event.getEntity().getKiller();
        if (player == null || !(event.getEntity() instanceof Enemy) || player.isDead()) return;
        ItemStack sword = held(player);
        int heal = enchanter.value(sword, JobEnchant.SANGSUE);
        if (heal > 0) player.heal(heal);
        if (JobListener.farmed(event.getEntity())) return;
        Material head = HEADS.get(event.getEntityType().name());
        if (head != null && chance(enchanter.value(sword, JobEnchant.TROPHEE))) event.getDrops().add(new ItemStack(head));
    }

    // ─── Pêche ──────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(event.getCaught() instanceof Item item)) return;
        Player player = event.getPlayer();
        ItemStack rod = held(player);
        ItemStack caught = item.getItemStack();
        if (FISH.contains(caught.getType()) && chance(enchanter.value(rod, JobEnchant.DOUBLE_PRISE))) {
            caught.setAmount(2);
            item.setItemStack(caught);
        }
        if (chance(enchanter.value(rod, JobEnchant.TRESOR))) {
            Material treasure = TREASURES.get(ThreadLocalRandom.current().nextInt(TREASURES.size()));
            module.economy().give(player, new ItemStack(treasure));
            player.sendMessage(module.messages().get("enchant-tresor"));
        }
    }

    // ─── Armure ─────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWear(PlayerItemDamageEvent event) {
        if (chance(enchanter.value(event.getItem(), JobEnchant.TREMPE))) event.setCancelled(true);
    }

    /** Toutes les 10 secondes. */
    void mend(Player player) {
        ItemStack[] armor = player.getInventory().getArmorContents();
        boolean changed = false;
        for (ItemStack piece : armor) {
            int points = enchanter.value(piece, JobEnchant.REGENERATION);
            if (points == 0 || !(piece.getItemMeta() instanceof Damageable meta) || meta.getDamage() == 0) continue;
            meta.setDamage(Math.max(0, meta.getDamage() - points));
            piece.setItemMeta(meta);
            changed = true;
        }
        if (changed) player.getInventory().setArmorContents(armor);
    }
}

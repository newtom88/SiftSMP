package fr.runehollow.smp.job;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Effets des objets maison, et verrous de fabrication. */
public final class ToolListener implements Listener {

    private static final Map<Material, Material> SMELT = Map.of(Material.RAW_IRON, Material.IRON_INGOT,
            Material.RAW_GOLD, Material.GOLD_INGOT, Material.RAW_COPPER, Material.COPPER_INGOT);

    private final JobModule module;
    private final PlacedBlocks placed;
    private final FieldWork work;

    public ToolListener(JobModule module, PlacedBlocks placed, FieldWork work) {
        this.module = module;
        this.placed = placed;
        this.work = work;
    }

    // ─── Verrous ────────────────────────────────────────────────────────

    /** true, avec un message, si le joueur n'a pas le niveau. */
    private boolean locked(Player player, String name) {
        JobConfig.Lock lock = module.config().lock(name);
        if (lock == null || module.book().level(player.getUniqueId(), lock.job()) >= lock.level()) return false;
        player.sendActionBar(module.messages().get("metier-verrou", "metier", lock.job().label(), "niveau", lock.level()));
        return true;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player
                && locked(player, module.workshop().name(event.getRecipe().getResult()))) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        ItemStack result = event.getCurrentItem();
        ItemStack base = event.getInventory().getItem(1);
        // Une décoration d'armure ne change pas le type : elle reste libre.
        if (result == null || result.isEmpty() || base != null && base.getType() == result.getType()) return;
        if (event.getWhoClicked() instanceof Player player && locked(player, result.getType().name())) event.setCancelled(true);
    }

    /** Le fabricateur automatique n'a pas de métier : il ne fait pas les objets à débloquer. */
    @EventHandler(ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent event) {
        if (module.config().lock(module.workshop().name(event.getResult())) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDrink(PlayerItemConsumeEvent event) {
        CustomItem item = module.workshop().identify(event.getItem());
        if (item != null && locked(event.getPlayer(), item.name())) event.setCancelled(true);
    }

    /** Montre dans le livre de recettes ce que le joueur a débloqué. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        for (CustomItem item : CustomItem.values()) {
            JobConfig.Lock lock = module.config().lock(item.name());
            if (lock == null || module.book().level(event.getPlayer().getUniqueId(), lock.job()) >= lock.level()) {
                event.getPlayer().discoverRecipe(module.workshop().recipe(item));
            }
        }
    }

    // ─── Outils de zone ─────────────────────────────────────────────────

    /** Après les protections : si le premier bloc est protégé, rien ne se passe. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;
        CustomItem tool = module.workshop().identify(player.getInventory().getItemInMainHand());
        if (tool == null) return;
        Block block = event.getBlock();
        boolean crop = tool.harvestRadius() > 0 && FieldWork.ripe(block.getBlockData());
        boolean inArea = work.busy(player);
        if (crop && (inArea || module.unlocked(player, tool.name()))) work.replant(player, block);
        if (inArea || player.isSneaking() && !crop) return;

        List<Block> area = new ArrayList<>();
        if (tool.hammerRadius() > 0 && Tag.MINEABLE_PICKAXE.isTagged(block.getType())) area = slab(player, block);
        else if (crop) area = field(block, tool.harvestRadius());
        else if (tool.maxLogs() > 0 && Tag.LOGS.isTagged(block.getType())) area = tree(block, tool.maxLogs());
        if (area.isEmpty() || locked(player, tool.name())) return;

        // L'outil peut se briser en route : on s'arrête alors.
        work.breakAll(player, area, () -> module.workshop().identify(player.getInventory().getItemInMainHand()) == tool);
    }

    /** Les 8 blocs autour, dans le plan de la face visée. Jamais plus durs que le premier. */
    private static List<Block> slab(Player player, Block center) {
        RayTraceResult hit = player.rayTraceBlocks(7);
        BlockFace face = hit == null || hit.getHitBlockFace() == null ? player.getFacing() : hit.getHitBlockFace();
        float hardness = center.getType().getHardness();
        List<Block> blocks = new ArrayList<>();
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                if (a == 0 && b == 0) continue;
                Block each = face.getModY() != 0 ? center.getRelative(a, 0, b)
                        : face.getModX() != 0 ? center.getRelative(0, a, b) : center.getRelative(a, b, 0);
                float hard = each.getType().getHardness();
                if (Tag.MINEABLE_PICKAXE.isTagged(each.getType()) && hard >= 0 && hard <= Math.max(hardness, 4.5f)
                        && !(each.getState(false) instanceof org.bukkit.block.TileState)) blocks.add(each);
            }
        }
        return blocks;
    }

    private static List<Block> field(Block center, int radius) {
        List<Block> blocks = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Block each = center.getRelative(x, 0, z);
                if ((x != 0 || z != 0) && FieldWork.ripe(each.getBlockData())) blocks.add(each);
            }
        }
        return blocks;
    }

    /** Bûches naturelles reliées. Celles posées par un joueur sont épargnées : une maison n'est pas un arbre. */
    private List<Block> tree(Block start, int max) {
        if (placed.isPlaced(start)) return List.of();
        Material type = start.getType();
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Block> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty() && logs.size() < max) {
            Block at = queue.poll();
            for (int y = 0; y <= 1; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                Block next = at.getRelative(x, y, z);
                if (next.getType() != type || !seen.add(next) || placed.isPlaced(next)) continue;
                logs.add(next);
                queue.add(next);
            }
        }
        return logs;
    }

    // ─── Pêche et réparation ────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCast(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.FISHING) return;
        // Sur Bedrock comme sur Java, la canne est en main principale.
        CustomItem rod = module.workshop().identify(event.getPlayer().getInventory().getItemInMainHand());
        if (rod == null || rod.fishingSpeed() == 0 || locked(event.getPlayer(), rod.name())) return;
        FishHook hook = event.getHook();
        double keep = 1 - rod.fishingSpeed();
        // Le minimum d'abord : il doit toujours rester sous le maximum.
        hook.setMinWaitTime((int) (hook.getMinWaitTime() * keep));
        hook.setMaxWaitTime((int) (hook.getMaxWaitTime() * keep));
    }

    // Pas de ignoreCancelled : un clic dans le vide arrive toujours "annulé".
    @EventHandler
    public void onRepair(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !event.getAction().isRightClick()) return;
        Player player = event.getPlayer();
        CustomItem kit = module.workshop().identify(event.getItem());
        if (kit == null || kit.repair() == 0) return;
        event.setCancelled(true);
        if (locked(player, kit.name())) return;
        boolean repaired = false;
        ItemStack[] armor = player.getInventory().getArmorContents();
        for (ItemStack piece : armor) {
            if (piece == null || !(piece.getItemMeta() instanceof Damageable meta) || meta.getDamage() == 0) continue;
            int max = meta.hasMaxDamage() ? meta.getMaxDamage() : piece.getType().getMaxDurability();
            meta.setDamage(Math.max(0, meta.getDamage() - (int) Math.ceil(max * kit.repair())));
            piece.setItemMeta(meta);
            repaired = true;
        }
        if (!repaired) {
            player.sendActionBar(module.messages().get("metier-kit-inutile"));
            return;
        }
        player.getInventory().setArmorContents(armor);
        ItemStack held = player.getInventory().getItemInMainHand();
        held.setAmount(held.getAmount() - 1);
        player.getInventory().setItemInMainHand(held);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.2f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrops(BlockDropItemEvent event) {
        ItemStack tool = event.getPlayer().getInventory().getItemInMainHand();
        if (module.workshop().identify(tool) != CustomItem.PIOCHE_FOURNAISE || locked(event.getPlayer(), "PIOCHE_FOURNAISE")) return;
        for (Item item : event.getItems()) {
            Material cooked = SMELT.get(item.getItemStack().getType());
            if (cooked != null) item.setItemStack(new ItemStack(cooked, item.getItemStack().getAmount()));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !(event.getEntity() instanceof Enemy)
                || !(event.getDamager() instanceof Player player)) return;
        CustomItem blade = module.workshop().identify(player.getInventory().getItemInMainHand());
        if (blade == null || blade.monsterBonus() == 0 || locked(player, blade.name())) return;
        event.setDamage(event.getDamage() * (1 + blade.monsterBonus()));
    }
}

package fr.runehollow.smp.job;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Gestes partagés par les outils et les enchantements : casser une zone, replanter. */
public final class FieldWork {

    private static final Map<Material, Material> SEEDS = Map.of(Material.WHEAT, Material.WHEAT_SEEDS,
            Material.CARROTS, Material.CARROT, Material.POTATOES, Material.POTATO,
            Material.BEETROOTS, Material.BEETROOT_SEEDS, Material.NETHER_WART, Material.NETHER_WART);

    private final JavaPlugin plugin;
    /** Joueurs en train de casser une zone : évite qu'un effet se redéclenche sur chaque bloc. */
    private final Set<UUID> busy = new HashSet<>();

    public FieldWork(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean busy(Player player) {
        return busy.contains(player.getUniqueId());
    }

    /** breakBlock repasse par toutes les protections, l'usure et les gains d'XP. */
    public void breakAll(Player player, List<Block> blocks, BooleanSupplier toolStillThere) {
        if (!busy.add(player.getUniqueId())) return;
        try {
            for (Block block : blocks) {
                if (!toolStillThere.getAsBoolean()) break;
                player.breakBlock(block);
            }
        } finally {
            busy.remove(player.getUniqueId());
        }
    }

    /** Bûches naturelles reliées. Celles posées par un joueur sont épargnées : une maison n'est pas un arbre. */
    public static List<Block> tree(Block start, int max, PlacedBlocks placed) {
        if (placed.isPlaced(start)) return List.of();
        Material type = start.getType();
        List<Block> logs = new ArrayList<>();
        Set<Block> seen = new HashSet<>(Set.of(start));
        ArrayDeque<Block> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            Block at = queue.poll();
            for (int y = 0; y <= 1; y++) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                if (logs.size() >= max) return logs;
                Block next = at.getRelative(x, y, z);
                if (next.getType() != type || !seen.add(next) || placed.isPlaced(next)) continue;
                logs.add(next);
                queue.add(next);
            }
        }
        return logs;
    }

    public static boolean isCrop(Material type) {
        return SEEDS.containsKey(type);
    }

    public static boolean ripe(BlockData data) {
        return isCrop(data.getMaterial()) && data instanceof Ageable crop && crop.getAge() == crop.getMaximumAge();
    }

    /** Replante au tick suivant, avec une graine prise dans l'inventaire. */
    public void replant(Player player, Block block) {
        Material crop = block.getType();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            Material soil = block.getRelative(BlockFace.DOWN).getType();
            boolean fertile = crop == Material.NETHER_WART ? soil == Material.SOUL_SAND : soil == Material.FARMLAND;
            if (fertile) plant(player, block, SEEDS.get(crop), crop);
        }, 2);
    }

    /** Pose "result" si la case est vide et que le joueur a la graine. */
    public void plant(Player player, Block block, Material seed, Material result) {
        if (!player.isOnline() || !block.isEmpty()) return;
        if (player.getInventory().removeItem(new ItemStack(seed)).isEmpty()) block.setType(result);
    }
}

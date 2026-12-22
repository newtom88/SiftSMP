package fr.runehollow.smp.job;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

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

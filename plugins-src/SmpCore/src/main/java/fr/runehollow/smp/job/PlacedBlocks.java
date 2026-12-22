package fr.runehollow.smp.job;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;

/**
 * Retient les blocs posés par des joueurs, pour qu'on ne gagne rien à poser puis recasser.
 * La liste est enregistrée dans le chunk lui-même : elle suit le monde et ses sauvegardes.
 */
public final class PlacedBlocks {

    private final NamespacedKey key;

    public PlacedBlocks(JavaPlugin plugin) {
        this.key = new NamespacedKey(plugin, "blocs_poses");
    }

    /** Position dans le chunk sur 20 bits : x (4), z (4), hauteur (12). */
    static int pack(int x, int y, int z) {
        return (x & 15) | (z & 15) << 4 | (y + 2048 & 4095) << 8;
    }

    static int[] with(int[] list, int value) {
        for (int each : list) if (each == value) return list;
        int[] copy = Arrays.copyOf(list, list.length + 1);
        copy[list.length] = value;
        return copy;
    }

    /** Même tableau si la valeur est absente. */
    static int[] without(int[] list, int value) {
        for (int i = 0; i < list.length; i++) {
            if (list[i] != value) continue;
            int[] copy = Arrays.copyOf(list, list.length - 1);
            if (i < copy.length) copy[i] = list[list.length - 1];
            return copy;
        }
        return list;
    }

    private int[] read(Chunk chunk) {
        int[] list = chunk.getPersistentDataContainer().get(key, PersistentDataType.INTEGER_ARRAY);
        return list == null ? new int[0] : list;
    }

    public boolean isPlaced(Block block) {
        int[] list = read(block.getChunk());
        return without(list, pack(block.getX(), block.getY(), block.getZ())) != list;
    }

    public void mark(Block block) {
        Chunk chunk = block.getChunk();
        int[] list = read(chunk);
        int[] next = with(list, pack(block.getX(), block.getY(), block.getZ()));
        if (next != list) chunk.getPersistentDataContainer().set(key, PersistentDataType.INTEGER_ARRAY, next);
    }

    /** Retourne true si le bloc avait été posé par un joueur, et l'oublie. */
    public boolean unmark(Block block) {
        Chunk chunk = block.getChunk();
        int[] list = read(chunk);
        int[] next = without(list, pack(block.getX(), block.getY(), block.getZ()));
        if (next == list) return false;
        PersistentDataContainer data = chunk.getPersistentDataContainer();
        if (next.length == 0) data.remove(key);
        else data.set(key, PersistentDataType.INTEGER_ARRAY, next);
        return true;
    }
}

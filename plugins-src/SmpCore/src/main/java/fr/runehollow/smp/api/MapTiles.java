package fr.runehollow.smp.api;

import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Carte vue du ciel, un pixel par bloc, en carrés de 256. Seulement ce qui est déjà exploré : elle ne crée aucun terrain. */
final class MapTiles {

    static final int SIZE = 256;
    private static final int CHUNKS = SIZE / 16;
    /** Morceaux en attente au plus : au-delà, le site redemandera. */
    private static final int WAITING = 400;

    private record Tile(String world, int x, int z) {
    }

    /** Dessin en cours. */
    private static final class Drawing {
        final Tile tile;
        final int[] colors = new int[SIZE * SIZE];
        final int[] heights = new int[SIZE * SIZE];
        int asked;
        int received;

        Drawing(Tile tile) {
            this.tile = tile;
        }
    }

    private final JavaPlugin plugin;
    private final Map<String, World> worlds;
    private final Path folder;
    private final Set<Tile> queue = new LinkedHashSet<>();
    /** Déjà redessiné, ou vide : pas avant cette heure. */
    private final Map<Tile, Long> next = new ConcurrentHashMap<>();
    private Drawing current;

    MapTiles(JavaPlugin plugin, Map<String, World> worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.folder = plugin.getDataFolder().toPath().resolve("carte-web");
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::draw, 40, 2);
    }

    private Path file(Tile tile) {
        return folder.resolve(tile.world()).resolve(tile.x() + "_" + tile.z() + ".png");
    }

    /** Appelé par le serveur web, hors du thread du jeu. */
    byte[] read(String world, int x, int z) throws IOException {
        World found = worlds.get(world);
        // Hors de la carte : rien à dessiner, et rien à garder en mémoire.
        if (found == null || !inside(x, z, found.getWorldBorder().getSize())) return null;
        Tile tile = new Tile(world, x, z);
        Path file = file(tile);
        boolean exists = Files.exists(file);
        long due = next.getOrDefault(tile, exists ? Files.getLastModifiedTime(file).toMillis() + refresh() : 0);
        if (System.currentTimeMillis() >= due) {
            synchronized (queue) {
                if (queue.size() < WAITING) queue.add(tile);
            }
        }
        // L'ancienne image reste affichée pendant qu'on dessine la nouvelle.
        return exists ? Files.readAllBytes(file) : null;
    }

    static boolean inside(int x, int z, double border) {
        double half = border / 2;
        return x * (double) SIZE < half && (x + 1.0) * SIZE > -half && z * (double) SIZE < half && (z + 1.0) * SIZE > -half;
    }

    private long refresh() {
        return Math.max(1, plugin.getConfig().getLong("api.carte-actualisation")) * 60_000;
    }

    /** Quatre chunks tous les deux ticks au plus, et rien quand le serveur peine : le jeu passe avant la carte. */
    private void draw() {
        if (current == null) {
            synchronized (queue) {
                var first = queue.iterator();
                if (!first.hasNext()) return;
                current = new Drawing(first.next());
            }
        }
        if (plugin.getServer().getTPS()[0] < 17) return;
        Drawing drawing = current;
        World world = worlds.get(drawing.tile.world());
        for (int i = 0; i < 4 && drawing.asked < CHUNKS * CHUNKS && drawing.asked - drawing.received < 16; i++) {
            int dx = drawing.asked % CHUNKS;
            int dz = drawing.asked++ / CHUNKS;
            world.getChunkAtAsync(drawing.tile.x() * CHUNKS + dx, drawing.tile.z() * CHUNKS + dz, false).whenComplete((chunk, error) -> {
                if (!plugin.isEnabled()) return;
                plugin.getServer().getScheduler().runTask(plugin, () -> receive(drawing, world, chunk, dx, dz));
            });
        }
    }

    private void receive(Drawing drawing, World world, Chunk chunk, int dx, int dz) {
        ChunkSnapshot snapshot = chunk == null ? null : chunk.getChunkSnapshot(true, false, false);
        int bottom = world.getMinHeight();
        int top = world.getMaxHeight() - 1;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                if (snapshot != null) scan(drawing, snapshot, dx * 16, dz * 16, bottom, top);
            } catch (RuntimeException e) {
                // Un chunk illisible laisse un trou, il ne bloque pas toute la carte.
                plugin.getLogger().log(Level.WARNING, "Chunk non dessiné", e);
            }
            if (!plugin.isEnabled()) return;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (++drawing.received == CHUNKS * CHUNKS) finish(drawing);
            });
        });
    }

    private static void scan(Drawing drawing, ChunkSnapshot chunk, int left, int up, int bottom, int top) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int y = Math.min(top, chunk.getHighestBlockYAt(x, z) + 1);
                int color = 0;
                // Verre, torches et air n'ont pas de couleur sur une carte : on regarde dessous.
                while (y >= bottom && (color = rgb(chunk, x, y, z)) == 0) y--;
                if (color == 0) continue;
                int at = (up + z) * SIZE + left + x;
                if (chunk.getBlockType(x, y, z) == Material.WATER) {
                    int depth = 0;
                    while (depth < 12 && y - depth > bottom && chunk.getBlockType(x, y - depth, z) == Material.WATER) depth++;
                    color = shade(color, 1.1 - depth * 0.035);
                }
                drawing.colors[at] = 0xFF000000 | color;
                drawing.heights[at] = y;
            }
        }
    }

    private static int rgb(ChunkSnapshot chunk, int x, int y, int z) {
        Color color = chunk.getBlockData(x, y, z).getMapColor();
        return color.asRGB() & 0xFFFFFF;
    }

    static int shade(int rgb, double by) {
        int r = (int) Math.min(255, (rgb >> 16 & 255) * by);
        int g = (int) Math.min(255, (rgb >> 8 & 255) * by);
        int b = (int) Math.min(255, (rgb & 255) * by);
        return r << 16 | g << 8 | b;
    }

    private void finish(Drawing drawing) {
        current = null;
        synchronized (queue) {
            queue.remove(drawing.tile);
        }
        // Sur une très grande carte, un curieux pourrait tout parcourir : la mémoire reste bornée.
        if (next.size() > 20_000) next.clear();
        next.put(drawing.tile, System.currentTimeMillis() + refresh());
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> write(drawing));
    }

    private void write(Drawing drawing) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        boolean empty = true;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int at = z * SIZE + x;
                if (drawing.colors[at] == 0) continue;
                empty = false;
                int north = z == 0 || drawing.colors[at - SIZE] == 0 ? drawing.heights[at] : drawing.heights[at - SIZE];
                // Le relief : plus clair en montant, plus sombre en descendant.
                double light = drawing.heights[at] > north ? 1.12 : drawing.heights[at] < north ? 0.84 : 1;
                image.setRGB(x, z, 0xFF000000 | shade(drawing.colors[at] & 0xFFFFFF, light));
            }
        }
        // Rien d'exploré ici : on redemandera plus tard, sans remplir le disque.
        if (empty) return;
        try {
            Path file = file(drawing.tile);
            Files.createDirectories(file.getParent());
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            Path fresh = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(fresh, bytes.toByteArray());
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Morceau de carte non enregistré", e);
        }
    }
}

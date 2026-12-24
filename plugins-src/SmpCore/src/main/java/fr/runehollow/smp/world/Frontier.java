package fr.runehollow.smp.world;

import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.stream.Stream;

/** Taille de la carte, et sa création à l'avance : explorer un monde déjà créé ne fait plus ramer le serveur. */
final class Frontier implements TabExecutor {

    private static final Map<String, World.Environment> WORLDS = Map.of("overworld", World.Environment.NORMAL,
            "nether", World.Environment.NETHER, "end", World.Environment.THE_END);
    /** Avec des joueurs en ligne, on laisse presque toute la puissance au jeu. */
    private static final int ALONE = 48;
    private static final int SHARED = 6;

    private final HardcoreModule hardcore;
    private final File file;
    private final Map<String, Long> done = new HashMap<>();
    /** Dimension en cours, null si rien. */
    private String running;
    private long next;
    private int waiting;
    private long startedAt;
    private long startedFrom;
    private long lastTick;
    private double tps = 20;
    private long checkedAt;
    private boolean full;

    Frontier(HardcoreModule hardcore) {
        this.hardcore = hardcore;
        this.file = new File(hardcore.plugin().getDataFolder(), "carte.yml");
    }

    private int size(String name) {
        return Math.clamp(hardcore.plugin().getConfig().getInt("carte." + name), 0, 60_000_000);
    }

    /** Côté du carré créé à l'avance, jamais plus grand que la carte. */
    private int prepared(String name) {
        int limit = hardcore.plugin().getConfig().getInt("carte.generation");
        return limit <= 0 ? size(name) : Math.min(size(name), limit);
    }

    void start() {
        for (String name : WORLDS.keySet()) {
            World world = SpotFinder.world(WORLDS.get(name));
            if (world == null || size(name) == 0) continue;
            WorldBorder border = world.getWorldBorder();
            border.setCenter(0, 0);
            border.setSize(size(name));
            border.setWarningDistance(16);
        }
        YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
        for (String name : WORLDS.keySet()) done.put(name, saved.getLong("fait." + name));
        var scheduler = hardcore.plugin().getServer().getScheduler();
        scheduler.runTaskTimer(hardcore.plugin(), this::tick, 1, 1);
        scheduler.runTaskTimer(hardcore.plugin(), this::save, 600, 600);
        // Un redémarrage ne fait pas perdre des heures de travail.
        String before = saved.getString("en-cours", "");
        if (WORLDS.containsKey(before)) begin(before);
    }

    void stop() {
        save();
    }

    private void save() {
        if (running == null && !file.exists()) return;
        // Les chunks demandés mais pas encore reçus seront redemandés.
        if (running != null) done.put(running, Math.max(done.get(running), next - waiting));
        YamlConfiguration saved = new YamlConfiguration();
        done.forEach((name, count) -> saved.set("fait." + name, count));
        saved.set("en-cours", running == null ? "" : running);
        try {
            saved.save(file);
        } catch (IOException e) {
            hardcore.plugin().getLogger().log(Level.WARNING, "carte.yml non enregistré", e);
        }
    }

    private void begin(String name) {
        running = name;
        next = done.getOrDefault(name, 0L);
        startedAt = System.currentTimeMillis();
        startedFrom = next;
    }

    private void tick() {
        long now = System.nanoTime();
        if (lastTick > 0) tps = 0.95 * tps + 0.05 * Math.min(20, 1e9 / Math.max(1, now - lastTick));
        lastTick = now;
        if (running == null) return;
        World world = SpotFinder.world(WORLDS.get(running));
        long total = Spiral.total(prepared(running));
        if (world == null || size(running) == 0 || next >= total && waiting == 0) {
            finish(total);
            return;
        }
        if (tps < 15) return;
        // Le disque se remplit vite : mieux vaut s'arrêter que faire tomber le VPS.
        if (System.currentTimeMillis() - checkedAt > 10_000) {
            checkedAt = System.currentTimeMillis();
            full = file.getAbsoluteFile().getParentFile().getUsableSpace() < 5L << 30;
        }
        if (full) {
            full = false;
            hardcore.plugin().getLogger().warning("Création de la carte arrêtée : moins de 5 Go libres sur le disque.");
            save();
            running = null;
            save();
            return;
        }
        int limit = hardcore.plugin().getServer().getOnlinePlayers().isEmpty() ? ALONE : SHARED;
        while (waiting < limit && next < total) {
            int[] spot = Spiral.at(next++);
            waiting++;
            world.getChunkAtAsync(spot[0], spot[1], true).whenComplete((chunk, error) ->
                    hardcore.plugin().getServer().getScheduler().runTask(hardcore.plugin(), () -> waiting--));
        }
    }

    private void finish(long total) {
        String name = running;
        done.put(name, total);
        running = null;
        save();
        hardcore.plugin().getLogger().info("Carte prête : " + name + ", " + total + " chunks.");
    }

    // ─── /carte ─────────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "" -> { }
            case "generer" -> {
                String name = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "overworld";
                if (!WORLDS.containsKey(name)) return false;
                if (running != null && !running.equals(name)) save();
                if (!name.equals(running)) begin(name);
                save();
            }
            case "pause" -> {
                save();
                running = null;
                save();
            }
            default -> {
                return false;
            }
        }
        for (String name : List.of("overworld", "nether", "end")) status(sender, name);
        return true;
    }

    private void status(CommandSender sender, String name) {
        long total = Spiral.total(prepared(name));
        boolean active = name.equals(running);
        long count = Math.clamp(active ? next - waiting : done.getOrDefault(name, 0L), 0L, total);
        String text = name + " : " + size(name) + " x " + size(name) + ", centre de " + prepared(name) + " : " + String.format(Locale.FRANCE, "%.1f", total == 0 ? 0 : 100.0 * count / total) + " % créé";
        long made = count - startedFrom;
        if (active && made > 500) {
            text += ", encore " + Travel.duration((long) ((total - count) * (double) (System.currentTimeMillis() - startedAt) / made));
        } else if (active) text += ", en cours";
        sender.sendMessage(Component.text(text, active ? NamedTextColor.GREEN : NamedTextColor.GRAY));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = args.length == 1 ? Stream.of("generer", "pause")
                : args.length == 2 && args[0].equalsIgnoreCase("generer") ? Stream.of("overworld", "nether", "end") : Stream.empty();
        return options.filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}

package fr.runehollow.smp.world;

import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Durations;
import fr.runehollow.smp.util.SqliteStore;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Nether et End fermés jusqu'à une date. La fermeture survit aux redémarrages. */
final class WorldLocks implements Listener, TabExecutor {

    private static final class Store extends SqliteStore {
        Store(Path file) throws SQLException, ClassNotFoundException {
            super(file, "locks (world TEXT PRIMARY KEY, until INTEGER NOT NULL)");
        }

        synchronized long until(String world) throws SQLException {
            return number("SELECT until FROM locks WHERE world = ?", world);
        }

        synchronized void set(String world, long until) throws SQLException {
            update("INSERT OR REPLACE INTO locks (world, until) VALUES (?, ?)", world, until);
        }
    }

    private final HardcoreModule hardcore;
    private final Attempts attempts;
    private final Map<World.Environment, Long> until = new EnumMap<>(World.Environment.class);
    private final Store store;

    WorldLocks(HardcoreModule hardcore, Path file) throws Exception {
        this.hardcore = hardcore;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.store = new Store(file);
        for (World.Environment type : List.of(World.Environment.NETHER, World.Environment.THE_END)) {
            long end = store.until(id(type));
            if (end > 0) until.put(type, end);
        }
        SpotFinder.lock(world -> left(world.getEnvironment()));
    }

    void stop() {
        attempts.run(null, store::close);
    }

    private static String id(World.Environment type) {
        return type == World.Environment.NETHER ? "nether" : "end";
    }

    private static String label(World.Environment type) {
        return type == World.Environment.NETHER ? "Nether" : "End";
    }

    /** Millisecondes avant l'ouverture, 0 si la dimension est ouverte. */
    private long left(World.Environment type) {
        return Math.max(0, until.getOrDefault(type, 0L) - System.currentTimeMillis());
    }

    /** Appelé chaque seconde : annonce les ouvertures. */
    void tick() {
        for (World.Environment type : List.copyOf(until.keySet())) {
            if (left(type) > 0) continue;
            attempts.run(null, () -> {
                store.set(id(type), 0);
                until.remove(type);
                hardcore.plugin().getServer().broadcast(hardcore.messages().get("dimension-ouverte", "dimension", label(type)));
            });
        }
    }

    // ─── Barrage ────────────────────────────────────────────────────────

    private boolean blocked(Player player, World world) {
        // Un admin en créatif ou en spectateur peut toujours préparer la suite.
        return left(world.getEnvironment()) > 0 && player.getGameMode() != GameMode.CREATIVE
                && player.getGameMode() != GameMode.SPECTATOR;
    }

    /** Couvre aussi les portails : PlayerPortalEvent en est un cas particulier. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        refuse(event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        refuse(event);
    }

    private void refuse(PlayerTeleportEvent event) {
        if (event.getTo() == null || event.getTo().getWorld().equals(event.getFrom().getWorld())
                || !blocked(event.getPlayer(), event.getTo().getWorld())) return;
        event.setCancelled(true);
        World.Environment type = event.getTo().getWorld().getEnvironment();
        ActionBar.show(event.getPlayer(), hardcore.messages().get("dimension-fermee", "dimension", label(type),
                "temps", Travel.duration(left(type))));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        evict(event.getPlayer());
    }

    private void evict(Player player) {
        if (!blocked(player, player.getWorld())) return;
        player.setFallDistance(0);
        player.teleport(hardcore.plugin().getServer().getWorlds().getFirst().getSpawnLocation());
    }

    // ─── /dimensions ────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || !sender.hasPermission("smp.admin")) {
            for (World.Environment type : List.of(World.Environment.NETHER, World.Environment.THE_END)) {
                long left = left(type);
                sender.sendMessage(left > 0 ? hardcore.messages().get("dimension-fermee", "dimension", label(type), "temps", Travel.duration(left))
                        : hardcore.messages().get("dimension-libre", "dimension", label(type)));
            }
            return true;
        }
        if (args.length < 2) return false;
        World.Environment type = switch (args[1].toLowerCase()) {
            case "nether" -> World.Environment.NETHER;
            case "end" -> World.Environment.THE_END;
            default -> null;
        };
        if (type == null) return false;
        long time = args[0].equalsIgnoreCase("ouvrir") ? 0
                : args[0].equalsIgnoreCase("bloquer") && args.length == 3 ? Durations.parse(args[2]) : -1;
        if (time < 0) return false;
        attempts.run(sender, () -> {
            // Ouvrir : la date passée est annoncée par tick().
            long end = System.currentTimeMillis() + time;
            store.set(id(type), end);
            until.put(type, end);
            if (time == 0) return;
            hardcore.plugin().getServer().broadcast(hardcore.messages().get("dimension-fermee", "dimension", label(type),
                    "temps", Travel.duration(time)));
            hardcore.plugin().getServer().getOnlinePlayers().forEach(this::evict);
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = switch (args.length) {
            case 1 -> Stream.of("bloquer", "ouvrir");
            case 2 -> Stream.of("nether", "end");
            case 3 -> Stream.of("12h", "1j", "3j", "7j");
            default -> Stream.empty();
        };
        return options.filter(o -> o.startsWith(args[args.length - 1].toLowerCase())).toList();
    }
}

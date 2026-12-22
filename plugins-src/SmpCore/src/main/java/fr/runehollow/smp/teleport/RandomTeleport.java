package fr.runehollow.smp.teleport;

import fr.runehollow.smp.util.Keys;
import fr.runehollow.smp.util.Menu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.advancement.Advancement;
import org.bukkit.boss.DragonBattle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.logging.Level;

/** /rtp : une dimension au choix, un lieu sûr au hasard. */
public final class RandomTeleport implements Listener {

    private static final int TRIES = 30;
    /** Entre deux recherches : elles génèrent du terrain, on évite qu'un joueur les enchaîne. */
    private static final long SEARCH_PAUSE = 20_000;

    private record Dimension(String id, String name, Material icon, World world, int min, int max, long cooldown,
                             boolean needsVisit, boolean needsDragon) {
    }

    private final TeleportModule module;
    private final Map<UUID, Long> searches = new HashMap<>();

    public RandomTeleport(TeleportModule module) {
        this.module = module;
    }

    public void open(Player player) {
        module.attempts().run(player, () -> {
            Menu menu = new Menu(27, "Téléportation aléatoire");
            int slot = 10;
            for (String id : Keys.of(module.plugin().getConfig(), "rtp.dimensions")) {
                Dimension dimension = read(id);
                if (dimension.world() == null) {
                    menu.set(slot, Menu.icon(dimension.icon(), dimension.name(), "Bientôt disponible..."));
                } else if (lock(player, dimension) != null) {
                    menu.set(slot, Menu.icon(Material.BARRIER, dimension.name(), "Verrouillé", lock(player, dimension)));
                } else {
                    long left = module.store().remaining(player.getUniqueId(), "rtp-" + id, System.currentTimeMillis());
                    menu.set(slot, Menu.icon(dimension.icon(), dimension.name(),
                            "Rayon : " + dimension.max() + " blocs",
                            "Attente entre deux : " + Travel.duration(dimension.cooldown()),
                            left > 0 ? "Disponible dans " + Travel.duration(left) : "Clique pour partir !"), p -> {
                        p.closeInventory();
                        launch(p, id);
                    });
                }
                slot += 2;
                if (slot > 16) break;
            }
            menu.open(player);
        });
    }

    private Dimension read(String id) {
        var config = module.plugin().getConfig();
        String path = "rtp.dimensions." + id + ".";
        Material icon = Material.matchMaterial(String.valueOf(config.getString(path + "icone")));
        String name = config.getString(path + "nom");
        int max = Math.max(16, config.getInt(path + "rayon"));
        return new Dimension(id, name == null ? id : name, icon == null ? Material.ENDER_PEARL : icon,
                world(String.valueOf(config.getString(path + "monde"))),
                Math.clamp(config.getInt(path + "rayon-min"), 0, max - 1), max,
                Math.max(0, config.getLong(path + "attente")) * 60_000,
                config.getBoolean(path + "visite"), config.getBoolean(path + "dragon"));
    }

    /** overworld, nether, end, ou le nom exact d'un monde. null s'il n'existe pas (encore). */
    private World world(String name) {
        World.Environment type = switch (name) {
            case "overworld" -> World.Environment.NORMAL;
            case "nether" -> World.Environment.NETHER;
            case "end" -> World.Environment.THE_END;
            default -> null;
        };
        if (type == null) return module.plugin().getServer().getWorld(name);
        return module.plugin().getServer().getWorlds().stream()
                .filter(w -> w.getEnvironment() == type).findFirst().orElse(null);
    }

    /** Ce qui empêche encore d'y aller, ou null. */
    private String lock(Player player, Dimension dimension) throws SQLException {
        World world = dimension.world();
        if (dimension.needsDragon()) {
            DragonBattle battle = world.getEnderDragonBattle();
            if (battle == null || !battle.hasBeenPreviouslyKilled()) return "Le dragon doit d'abord être vaincu.";
        }
        if (dimension.needsVisit() && !visited(player, world)) return "Tu dois d'abord y être déjà allé.";
        return null;
    }

    private boolean visited(Player player, World world) throws SQLException {
        if (module.store().visited(player.getUniqueId(), world.getName())) return true;
        // Visites d'avant cette mise à jour : le progrès vanilla en garde la trace.
        String key = switch (world.getEnvironment()) {
            case NETHER -> "story/enter_the_nether";
            case THE_END -> "story/enter_the_end";
            default -> null;
        };
        Advancement advancement = key == null ? null
                : module.plugin().getServer().getAdvancement(NamespacedKey.minecraft(key));
        return advancement != null && player.getAdvancementProgress(advancement).isDone();
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        remember(event.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        remember(event.getPlayer());
    }

    private void remember(Player player) {
        module.attempts().run(null, () -> module.store().visit(player.getUniqueId(), player.getWorld().getName()));
    }

    private void launch(Player player, String id) {
        if (module.warmup().blocked(player)) return;
        module.attempts().run(player, () -> {
            Dimension dimension = read(id);
            if (dimension.world() == null) return;
            String lock = lock(player, dimension);
            if (lock != null) {
                player.sendMessage(module.messages().get("rtp-verrou", "raison", lock));
                return;
            }
            long now = System.currentTimeMillis();
            long left = Math.max(module.store().remaining(player.getUniqueId(), "rtp-" + id, now),
                    searches.getOrDefault(player.getUniqueId(), 0L) - now);
            if (left > 0) {
                player.sendMessage(module.messages().get("rtp-attente", "temps", Travel.duration(left)));
                return;
            }
            searches.values().removeIf(end -> end < now);
            searches.put(player.getUniqueId(), now + SEARCH_PAUSE);
            player.sendMessage(module.messages().get("rtp-recherche"));
            search(dimension, TRIES, spot -> {
                if (!player.isOnline()) return;
                if (spot == null) {
                    player.sendMessage(module.messages().get("rtp-introuvable"));
                    return;
                }
                module.warmup().start(player, () -> spot, () -> {
                    // L'attente ne démarre que si le joueur est vraiment parti.
                    module.attempts().run(player, () -> module.store().startCooldown(player.getUniqueId(),
                            "rtp-" + id, System.currentTimeMillis() + dimension.cooldown()));
                    player.sendMessage(module.messages().get("rtp-arrive", "dimension", dimension.name(),
                            "x", spot.getBlockX(), "y", spot.getBlockY(), "z", spot.getBlockZ()));
                });
            });
        });
    }

    /** Un chunk à la fois, généré en arrière-plan : le serveur ne se fige pas. */
    private void search(Dimension dimension, int tries, Consumer<Location> done) {
        if (tries == 0) {
            done.accept(null);
            return;
        }
        World world = dimension.world();
        // Overworld : autour du spawn. Ailleurs : autour de 0, 0.
        Location center = world.getEnvironment() == World.Environment.NORMAL ? world.getSpawnLocation()
                : new Location(world, 0, 0, 0);
        int[] point = Travel.randomPoint(ThreadLocalRandom.current(), center.getBlockX(), center.getBlockZ(),
                dimension.min(), dimension.max());
        if (!world.getWorldBorder().isInside(new Location(world, point[0], 64, point[1]))) {
            search(dimension, tries - 1, done);
            return;
        }
        world.getChunkAtAsync(point[0] >> 4, point[1] >> 4).whenComplete((chunk, error) -> {
            if (error != null) {
                module.plugin().getLogger().log(Level.WARNING, "RTP : chunk non généré", error);
                done.accept(null);
                return;
            }
            Location spot = SafeSpot.find(chunk);
            if (spot != null) done.accept(spot);
            else search(dimension, tries - 1, done);
        });
    }
}

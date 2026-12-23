package fr.runehollow.smp.staff;

import fr.runehollow.smp.job.PlacedBlocks;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.sql.SQLException;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Repère les joueurs qui trouvent trop de diamants ou de débris pour la roche qu'ils cassent. */
final class TopLuck implements Listener {

    private static final Set<Material> ROCK = EnumSet.of(Material.STONE, Material.DEEPSLATE, Material.TUFF, Material.GRANITE,
            Material.DIORITE, Material.ANDESITE, Material.GRAVEL, Material.DIRT, Material.CALCITE, Material.SMOOTH_BASALT);
    private static final Set<Material> NETHER = EnumSet.of(Material.NETHERRACK, Material.BLACKSTONE, Material.BASALT, Material.SOUL_SAND,
            Material.SOUL_SOIL, Material.GRAVEL, Material.MAGMA_BLOCK);
    /** Pas deux alertes d'affilée pour le même joueur. */
    private static final long PAUSE = 15 * 60_000;

    private final StaffModule module;
    private final Map<UUID, Long> alerted = new HashMap<>();
    private final Set<UUID> dirty = new HashSet<>();
    private Map<UUID, Luck> players = new HashMap<>();
    private PlacedBlocks placed;

    TopLuck(StaffModule module) {
        this.module = module;
    }

    void start(PlacedBlocks placed) throws SQLException {
        this.placed = placed;
        players = module.dutyStore().luck();
        module.plugin().getServer().getScheduler().runTaskTimer(module.plugin(), this::flush, 600, 600);
    }

    void flush() {
        if (dirty.isEmpty()) return;
        module.attempts().run(null, () -> {
            Map<UUID, Luck> changed = new HashMap<>();
            for (UUID id : dirty) changed.put(id, players.get(id));
            module.dutyStore().luck(changed);
            dirty.clear();
        });
    }

    private static Luck.Kind kind(Block block) {
        World.Environment world = block.getWorld().getEnvironment();
        Material type = block.getType();
        if (world == World.Environment.NORMAL) {
            if (type == Material.DIAMOND_ORE || type == Material.DEEPSLATE_DIAMOND_ORE) return Luck.Kind.DIAMOND;
            return block.getY() < 16 && ROCK.contains(type) ? Luck.Kind.DEEP : null;
        }
        if (world == World.Environment.NETHER) {
            if (type == Material.ANCIENT_DEBRIS) return Luck.Kind.DEBRIS;
            return block.getY() < 32 && NETHER.contains(type) ? Luck.Kind.NETHER : null;
        }
        return null;
    }

    /** Avant les métiers (MONITOR), qui oublient qu'un bloc avait été posé. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Luck.Kind kind = kind(event.getBlock());
        if (kind == null || player.getGameMode() != GameMode.SURVIVAL) return;
        boolean ore = kind == Luck.Kind.DIAMOND || kind == Luck.Kind.DEBRIS;
        if (ore && placed.isPlaced(event.getBlock())) return;
        long minute = System.currentTimeMillis() / 60_000;
        Luck luck = players.computeIfAbsent(player.getUniqueId(), id -> new Luck(player.getName(), 0, 0, 0, 0));
        luck.add(kind, minute);
        dirty.add(player.getUniqueId());
        if (ore) check(player, luck, kind, minute);
    }

    private void check(Player player, Luck luck, Luck.Kind ore, long minute) {
        boolean diamond = ore == Luck.Kind.DIAMOND;
        Luck.Kind rock = diamond ? Luck.Kind.DEEP : Luck.Kind.NETHER;
        String path = "alertes." + (diamond ? "diamants" : "debris") + ".";
        var config = module.plugin().getConfig();
        if (!luck.suspicious(ore, rock, minute, config.getInt(path + "minimum"), config.getDouble(path + "pour-cent"))) return;
        long now = System.currentTimeMillis();
        if (now - alerted.getOrDefault(player.getUniqueId(), 0L) < PAUSE) return;
        alerted.put(player.getUniqueId(), now);
        long found = luck.recent(ore, minute);
        module.alert("smp.staff.topluck", module.messages().get("staff-alerte", "joueur", player.getName(), "nombre", found,
                "minerai", diamond ? "diamants" : "débris antiques", "pourcent", percent(Luck.percent(found, luck.recent(rock, minute)))));
    }

    private static String percent(double value) {
        return String.format(Locale.FRANCE, "%.1f", value);
    }

    private static double worst(Luck luck) {
        // Les débris sont environ trois fois plus rares que les diamants.
        return Math.max(luck.percent(Luck.Kind.DIAMOND, Luck.Kind.DEEP), 3 * luck.percent(Luck.Kind.DEBRIS, Luck.Kind.NETHER));
    }

    void open(CommandSender sender) {
        // En dessous de 200 blocs, un pourcentage ne veut rien dire.
        List<Map.Entry<UUID, Luck>> sorted = players.entrySet().stream()
                .filter(e -> e.getValue().total(Luck.Kind.DEEP) + e.getValue().total(Luck.Kind.NETHER) >= 200)
                .sorted(Comparator.comparingDouble((Map.Entry<UUID, Luck> e) -> worst(e.getValue())).reversed()).limit(45).toList();
        if (!(sender instanceof Player staff)) {
            sender.sendMessage(Component.text("Topluck : " + sorted.size() + " joueur(s)"));
            for (var each : sorted) {
                sender.sendMessage(Component.text(each.getValue().name() + " : diamants " + percent(each.getValue().percent(Luck.Kind.DIAMOND, Luck.Kind.DEEP))
                        + " %, débris " + percent(each.getValue().percent(Luck.Kind.DEBRIS, Luck.Kind.NETHER)) + " %"));
            }
            return;
        }
        long minute = System.currentTimeMillis() / 60_000;
        Menu menu = new Menu(54, "Topluck");
        int slot = 0;
        for (Map.Entry<UUID, Luck> each : sorted) {
            Luck luck = each.getValue();
            Player online = module.plugin().getServer().getPlayer(each.getKey());
            ItemStack head = Menu.icon(Material.PLAYER_HEAD, luck.name() + (online == null ? "" : " (en ligne)"),
                    "Diamants : " + luck.total(Luck.Kind.DIAMOND) + " (" + percent(luck.percent(Luck.Kind.DIAMOND, Luck.Kind.DEEP)) + " %)",
                    "Débris : " + luck.total(Luck.Kind.DEBRIS) + " (" + percent(luck.percent(Luck.Kind.DEBRIS, Luck.Kind.NETHER)) + " %)",
                    "Roche profonde : " + luck.total(Luck.Kind.DEEP), "Roche du Nether : " + luck.total(Luck.Kind.NETHER),
                    "Dernière heure : " + luck.recent(Luck.Kind.DIAMOND, minute) + " diamants, " + luck.recent(Luck.Kind.DEBRIS, minute) + " débris",
                    online == null ? "Hors ligne" : "Clique pour aller l'observer");
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            meta.setOwningPlayer(module.plugin().getServer().getOfflinePlayer(each.getKey()));
            head.setItemMeta(meta);
            menu.set(slot++, head, online == null ? null : p -> {
                if (!Hidden.onDuty(p)) p.sendMessage(module.messages().get("staff-mode-requis"));
                else if (online.isOnline()) Duty.go(p, online.getLocation());
            });
        }
        if (slot == 0) menu.set(22, Menu.icon(Material.BARRIER, "Pas encore assez de blocs minés"));
        menu.open(staff);
    }
}

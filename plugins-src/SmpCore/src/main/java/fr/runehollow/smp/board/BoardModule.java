package fr.runehollow.smp.board;

import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.look.Glyph;
import fr.runehollow.smp.look.PackFont;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.staff.StaffModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.war.WarModule;
import fr.runehollow.smp.war.WarStore;
import fr.runehollow.smp.welcome.WelcomeModule;
import fr.runehollow.smp.world.WorldModule;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Tableau à droite de l'écran, propre à chaque joueur. /tableau le cache. */
public final class BoardModule implements Listener, TabExecutor {

    private static final String NAME = "siftsmp";

    /** "shown" : lignes déjà affichées, pour n'envoyer que ce qui change. */
    private record View(Scoreboard board, Objective side, List<Component> shown, boolean pack) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final ClanModule clans;
    private final DeathModule deaths;
    private final WorldModule world;
    private final WarModule wars;
    private final WelcomeModule welcome;
    private final Names names;
    private final Arrival arrival;
    private final NamespacedKey hidden;
    private final Map<UUID, View> views = new HashMap<>();

    public BoardModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races, ClanModule clans,
                       DeathModule deaths, WorldModule world, WarModule wars, WelcomeModule welcome, StaffModule staff) {
        this.names = new Names(races, clans, deaths, staff);
        this.arrival = new Arrival(hardcore, races);
        this.welcome = welcome;
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.clans = clans;
        this.deaths = deaths;
        this.world = world;
        this.wars = wars;
        this.hidden = new NamespacedKey(hardcore.plugin(), "tableau_cache");
    }

    public void start() {
        JavaPlugin plugin = hardcore.plugin();
        for (Listener listener : new Listener[]{this, names, arrival}) plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::refresh, 40, 20);
        Commands.register(plugin, this, "tableau");
    }

    /** Un tableau par joueur : les pseudos doivent donc être habillés sur chacun. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Scoreboard board = hardcore.plugin().getServer().getScoreboardManager().getNewScoreboard();
        Objective side = board.registerNewObjective(NAME, Criteria.DUMMY, hardcore.messages().get("tableau-titre"));
        side.numberFormat(NumberFormat.blank());
        views.put(player.getUniqueId(), new View(board, side, new ArrayList<>(), PackFont.has(player.getUniqueId())));
        names.refresh(player);
        for (Player other : hardcore.plugin().getServer().getOnlinePlayers()) {
            names.paint(board, player, other);
            View view = views.get(other.getUniqueId());
            if (view != null) names.paint(view.board(), other, player);
        }
        player.setScoreboard(board);
        show(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        views.remove(event.getPlayer().getUniqueId());
        views.values().forEach(view -> Names.erase(view.board(), event.getPlayer()));
    }

    private boolean hides(Player player) {
        return player.getPersistentDataContainer().has(hidden, PersistentDataType.BYTE);
    }

    private void show(Player player) {
        View view = views.get(player.getUniqueId());
        if (view != null) view.side().setDisplaySlot(hides(player) ? null : DisplaySlot.SIDEBAR);
    }

    /** Repeint un pseudo seulement quand son grade, sa race ou son clan change. */
    private void dress() {
        var players = hardcore.plugin().getServer().getOnlinePlayers();
        for (Player player : players) {
            if (names.refresh(player)) {
                for (Player viewer : players) {
                    View view = views.get(viewer.getUniqueId());
                    if (view != null) names.paint(view.board(), viewer, player);
                }
            }
            View own = views.get(player.getUniqueId());
            // Textures arrivées après la connexion : tout ce qu'il voit change.
            if (own != null && own.pack() != PackFont.has(player.getUniqueId())) {
                own.shown().clear();
                views.put(player.getUniqueId(), new View(own.board(), own.side(), own.shown(), !own.pack()));
                for (Player other : players) names.paint(own.board(), player, other);
            }
            arrival.dress(player);
        }
    }

    private void refresh() {
        dress();
        if (!hardcore.plugin().getConfig().getBoolean("tableau.actif")) {
            views.values().forEach(view -> view.side().setDisplaySlot(null));
            return;
        }
        for (Player player : hardcore.plugin().getServer().getOnlinePlayers()) {
            View view = views.get(player.getUniqueId());
            if (view == null || hides(player)) continue;
            if (view.side().getDisplaySlot() == null) show(player);
            draw(view, lines(player));
        }
    }

    private static void draw(View view, List<Component> lines) {
        // L'ordre dépend du nombre de lignes : s'il change, tout est redessiné.
        boolean all = view.shown().size() != lines.size();
        if (all) for (int i = 0; i < view.shown().size(); i++) view.board().resetScores(entry(i));
        for (int i = 0; i < lines.size(); i++) {
            if (!all && lines.get(i).equals(view.shown().get(i))) continue;
            Score score = view.side().getScore(entry(i));
            score.setScore(lines.size() - i);
            score.customName(lines.get(i));
        }
        view.shown().clear();
        view.shown().addAll(lines);
    }

    private static String entry(int line) {
        return "ligne" + line;
    }

    private Component line(Player viewer, Glyph icon, String key, Object... values) {
        return PackFont.icon(viewer.getUniqueId(), icon, NamedTextColor.GRAY).append(Component.space())
                .append(hardcore.messages().get("tableau-" + key, values));
    }

    private List<Component> lines(Player player) {
        UUID id = player.getUniqueId();
        List<Component> lines = new ArrayList<>();
        Clan clan = clans.registry().of(id).orElse(null);
        if (deaths.ghosts().is(player)) {
            lines.add(hardcore.messages().get("tableau-fantome"));
        } else {
            try {
                lines.add(line(player, Glyph.ARGENT, "argent", "valeur", economy.format(economy.store().balance(id))));
            } catch (SQLException e) {
                lines.add(line(player, Glyph.ARGENT, "argent", "valeur", "?"));
            }
            Race race = races.race(player);
            if (race != null) lines.add(line(player, Objects.requireNonNullElse(Glyph.find(race.name()), Glyph.HUMAIN), "race", "valeur", race.label()));
        }
        lines.add(line(player, Glyph.CLAN, "clan", "valeur", clan == null ? "aucun" : clan.name()));
        long alive = hardcore.plugin().getServer().getOnlinePlayers().stream()
                .filter(p -> !Hidden.from(player, p) && hardcore.registry().dead(p.getUniqueId()).isEmpty()).count();
        lines.add(line(player, Glyph.COEUR, "vivants", "valeur", alive));
        lines.add(line(player, Glyph.CRANE, "morts", "valeur", hardcore.registry().allDead().size()));

        List<Component> events = new ArrayList<>();
        if (races.race(player) != null && welcome.newcomers().is(player)) {
            events.add(line(player, Glyph.BOUCLIER, "protege", "valeur", Travel.duration(welcome.newcomers().left(player) * 1000)));
        }
        long bounty = deaths.bounties().on(id);
        if (bounty > 0) events.add(line(player, Glyph.PRIME, "prime", "valeur", economy.format(bounty)));
        if (world.bloodMoon()) events.add(line(player, Glyph.LUNE, "nuit"));
        if (world.airdrop() != null) events.add(line(player, Glyph.LARGAGE, "largage", "valeur", world.airdrop()));
        WarStore.War war = clan == null ? null : wars.of(clan.id());
        if (war != null) {
            long now = System.currentTimeMillis();
            UUID enemy = war.enemy(clan.id());
            events.add(war.running(now)
                    ? line(player, Glyph.EPEE, "bataille", "clan", wars.name(enemy), "nous", war.kills(clan.id()),
                            "eux", war.kills(enemy), "temps", Travel.duration(Math.max(0, war.end() - now)))
                    : line(player, Glyph.EPEE, "bataille-prevue", "clan", wars.name(enemy),
                            "temps", Travel.duration(Math.max(0, war.start() - now))));
        }
        org.bukkit.Location zone = war == null ? null : wars.zone(war);
        if (zone != null) events.add(line(player, Glyph.PRIME, "zone", "x", zone.getBlockX(), "z", zone.getBlockZ()));
        if (!events.isEmpty()) {
            lines.add(Component.space());
            lines.addAll(events);
        }
        lines.add(hardcore.messages().get("tableau-menu"));
        return lines;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        if (hides(player)) player.getPersistentDataContainer().remove(hidden);
        else player.getPersistentDataContainer().set(hidden, PersistentDataType.BYTE, (byte) 1);
        show(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return List.of();
    }
}

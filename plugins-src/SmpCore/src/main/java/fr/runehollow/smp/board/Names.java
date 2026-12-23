package fr.runehollow.smp.board;

import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.look.Glyph;
import fr.runehollow.smp.look.PackFont;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.staff.Rank;
import fr.runehollow.smp.staff.StaffModule;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Ce qui précède un pseudo dans le chat, dans le Tab et au-dessus de la tête : grade, race et clan. */
final class Names implements Listener {

    private static final String TEAM = "smp_";

    /** Un élément null n'est pas affiché. */
    record Style(Rank rank, Race race, String tag, boolean ghost) {
    }

    private final RaceModule races;
    private final ClanModule clans;
    private final DeathModule deaths;
    private final StaffModule staff;
    /** Lu aussi depuis le thread du chat. */
    private final Map<UUID, Style> styles = new ConcurrentHashMap<>();

    Names(RaceModule races, ClanModule clans, DeathModule deaths, StaffModule staff) {
        this.races = races;
        this.clans = clans;
        this.deaths = deaths;
        this.staff = staff;
    }

    /** Retourne true si quelque chose a changé depuis la dernière fois. */
    boolean refresh(Player player) {
        Style now = new Style(staff.ranks().of(player.getUniqueId()), races.race(player), clans.tag(player.getUniqueId()), deaths.ghosts().is(player));
        if (now.equals(styles.put(player.getUniqueId(), now))) return false;
        player.setPlayerListOrder(now.rank() == null ? 0 : now.rank().weight());
        return true;
    }

    private static Glyph glyph(Race race) {
        return Glyph.find(race.name());
    }

    private Component prefix(UUID viewer, UUID player) {
        Style style = styles.get(player);
        TextComponent.Builder text = Component.text();
        if (style == null) return text.build();
        if (style.rank() != null) {
            Glyph icon = style.rank().icon();
            if (icon != null) text.append(PackFont.icon(viewer, icon, style.rank().color())).append(Component.space());
            else text.append(Component.text("[" + style.rank().name() + "] ", style.rank().color()));
        }
        if (style.ghost()) text.append(PackFont.icon(viewer, Glyph.CRANE, NamedTextColor.GRAY)).append(Component.space());
        // Sans le pack, un symbole ne dirait pas quelle race : autant ne rien mettre.
        else if (style.race() != null && viewer != null && PackFont.has(viewer) && glyph(style.race()) != null) {
            text.append(PackFont.icon(viewer, glyph(style.race()), NamedTextColor.WHITE)).append(Component.space());
        }
        if (style.tag() != null) text.append(Component.text("[" + style.tag() + "] ", NamedTextColor.GOLD));
        return text.build();
    }

    /** Une équipe par joueur sur le tableau de chacun : les images dépendent de celui qui regarde. */
    void paint(Scoreboard board, Player viewer, Player player) {
        String name = TEAM + player.getUniqueId();
        Team team = board.getTeam(name);
        if (team == null) team = board.registerNewTeam(name);
        team.prefix(prefix(viewer.getUniqueId(), player.getUniqueId()));
        Style style = styles.get(player.getUniqueId());
        team.color(style != null && style.ghost() ? NamedTextColor.GRAY : NamedTextColor.WHITE);
        if (!team.hasEntry(player.getName())) team.addEntry(player.getName());
    }

    static void erase(Scoreboard board, Player player) {
        Team team = board.getTeam(TEAM + player.getUniqueId());
        if (team != null) team.unregister();
    }

    private static UUID id(Audience viewer) {
        return viewer instanceof Player player ? player.getUniqueId() : null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        event.renderer((source, name, message, viewer) -> {
            Style style = styles.get(source.getUniqueId());
            Rank rank = style == null ? null : style.rank();
            return Component.text().append(prefix(id(viewer), source.getUniqueId()))
                    .append(name.color(rank == null ? NamedTextColor.WHITE : rank.color()))
                    .append(Component.text(" » ", NamedTextColor.DARK_GRAY))
                    .append(message.colorIfAbsent(NamedTextColor.WHITE)).build();
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        styles.remove(event.getPlayer().getUniqueId());
    }
}

package fr.runehollow.smp.board;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.look.PackFont;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.util.Hidden;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.time.Duration;
import java.util.UUID;

/** Première impression : texte dans la liste des serveurs, logo à la connexion, liste des joueurs habillée. */
final class Arrival implements Listener {

    private final HardcoreModule hardcore;
    private final RaceModule races;

    Arrival(HardcoreModule hardcore, RaceModule races) {
        this.hardcore = hardcore;
        this.races = races;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPing(PaperServerListPingEvent event) {
        event.motd(hardcore.messages().get("accueil-liste-1", "vivants", living()).appendNewline()
                .append(hardcore.messages().get("accueil-liste-2", "morts", hardcore.registry().allDead().size())));
    }

    private long living() {
        return hardcore.plugin().getServer().getOnlinePlayers().stream()
                .filter(p -> !Hidden.is(p) && hardcore.registry().dead(p.getUniqueId()).isEmpty()).count();
    }

    /** Après le chargement du monde. Un nouveau voit d'abord les règles et le choix de sa race. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        hardcore.plugin().getServer().getScheduler().runTaskLater(hardcore.plugin(), () -> {
            if (!player.isOnline() || races.race(player) == null) return;
            Component logo = PackFont.logo(player.getUniqueId(), false);
            player.showTitle(Title.title(logo == null ? hardcore.messages().get("tableau-titre") : logo,
                    hardcore.messages().get("accueil-sous-titre", "joueur", player.getName()),
                    Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(2), Duration.ofMillis(800))));
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1, 0.8f);
        }, 30);
    }

    /** En-tête et pied de la liste des joueurs. Bedrock ne les affiche pas. */
    void dress(Player player) {
        UUID id = player.getUniqueId();
        Component logo = PackFont.logo(id, true);
        // Le logo descend sur trois lignes : on lui laisse la place.
        Component header = logo == null ? hardcore.messages().get("tableau-titre")
                : Component.newline().append(logo).appendNewline().appendNewline().appendNewline();
        long online = hardcore.plugin().getServer().getOnlinePlayers().stream().filter(p -> !Hidden.from(player, p)).count();
        player.sendPlayerListHeaderAndFooter(header, hardcore.messages().get("accueil-tab", "connectes", online, "vivants", living(),
                "morts", hardcore.registry().allDead().size(), "ping", player.getPing()));
    }
}

package fr.runehollow.smp.teleport;

import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.util.Menu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class TeleportCommands implements TabExecutor, Listener {

    private static final String DEFAULT_HOME = "maison";

    private final TeleportModule module;
    private final RandomTeleport rtp;
    private final Requests requests = new Requests();

    public TeleportCommands(TeleportModule module, RandomTeleport rtp) {
        this.module = module;
        this.rtp = rtp;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player) || args.length > 1) return false;
        String name = args.length == 0 ? "" : args[0];
        switch (command.getName()) {
            case "home" -> home(player, name.toLowerCase(Locale.ROOT), label.equalsIgnoreCase("homes"));
            case "sethome" -> setHome(player, name.isEmpty() ? DEFAULT_HOME : name.toLowerCase(Locale.ROOT));
            case "delhome" -> {
                if (name.isEmpty()) return false;
                deleteHome(player, name.toLowerCase(Locale.ROOT));
            }
            case "rtp" -> rtp.open(player);
            case "tpa" -> {
                if (name.isEmpty()) return false;
                ask(player, name, false);
            }
            case "tpahere" -> {
                if (name.isEmpty()) return false;
                ask(player, name, true);
            }
            case "tpaccept" -> answer(player, name, true);
            case "tpdeny" -> answer(player, name, false);
            default -> {
                return false;
            }
        }
        return true;
    }

    // ─── Homes ──────────────────────────────────────────────────────────

    private int maxHomes() {
        return Math.clamp(module.plugin().getConfig().getInt("teleportation.homes-max"), 0, 27);
    }

    /** "all" : montre le menu même avec un seul home, ou aucun. */
    private void home(Player player, String name, boolean all) {
        module.attempts().run(player, () -> {
            List<Place> homes = module.store().homes(player.getUniqueId());
            if (homes.isEmpty() && !all) {
                player.sendMessage(module.messages().get("home-aucun"));
            } else if (!name.isEmpty()) {
                homes.stream().filter(h -> h.name().equals(name)).findFirst().ifPresentOrElse(
                        h -> travel(player, h),
                        () -> player.sendMessage(module.messages().get("home-inconnu", "nom", name)));
            } else if (homes.size() == 1 && !all) {
                travel(player, homes.getFirst());
            } else {
                Menu menu = new Menu(27, "Mes homes (" + homes.size() + "/" + maxHomes() + ")");
                int slot = homes.size() <= 5 ? 11 : 0;
                for (Place home : homes) {
                    menu.set(slot++, Menu.icon(icon(home), home.name(), home.world(),
                            (int) Math.floor(home.x()) + " " + (int) Math.floor(home.y()) + " " + (int) Math.floor(home.z()),
                            "Clique pour y aller"), p -> {
                        p.closeInventory();
                        travel(p, home);
                    });
                }
                if (homes.size() < maxHomes()) {
                    menu.set(22, Menu.icon(Material.RED_BED, "Créer un home ici", "Ou /sethome [nom]", "Clique pour l'enregistrer"), p -> {
                        setHome(p, freeName(homes));
                        home(p, "", true);
                    });
                }
                if (!homes.isEmpty()) menu.set(26, Menu.icon(Material.LAVA_BUCKET, "Supprimer un home"), p -> deleteMenu(p));
                menu.open(player);
            }
        });
    }

    private static String freeName(List<Place> homes) {
        List<String> taken = homes.stream().map(Place::name).toList();
        if (!taken.contains(DEFAULT_HOME)) return DEFAULT_HOME;
        int number = 2;
        while (taken.contains(DEFAULT_HOME + number)) number++;
        return DEFAULT_HOME + number;
    }

    private void deleteMenu(Player player) {
        module.attempts().run(player, () -> {
            Menu menu = new Menu(27, "Supprimer quel home ?");
            List<Place> homes = module.store().homes(player.getUniqueId());
            int slot = homes.size() <= 5 ? 11 : 0;
            for (Place home : homes) {
                menu.set(slot++, Menu.icon(Material.BARRIER, home.name(), home.world(), "Clique pour supprimer"), p -> {
                    deleteHome(p, home.name());
                    home(p, "", true);
                });
            }
            menu.set(22, Menu.icon(Material.ARROW, "Retour"), p -> home(p, "", true));
            menu.open(player);
        });
    }

    private static Material icon(Place home) {
        Location at = home.location();
        if (at == null) return Material.BARRIER;
        return switch (at.getWorld().getEnvironment()) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.GRASS_BLOCK;
        };
    }

    private void travel(Player player, Place home) {
        module.warmup().start(player, () -> {
            Location at = home.location();
            if (at == null) player.sendMessage(module.messages().get("tp-echec"));
            return at;
        }, () -> player.sendMessage(module.messages().get("home-arrive", "nom", home.name())));
    }

    private void setHome(Player player, String name) {
        if (!Travel.validHome(name)) {
            player.sendMessage(module.messages().get("home-nom-invalide"));
            return;
        }
        if (module.warmup().blocked(player)) return;
        if (SpotFinder.forbidden(player, player.getLocation())) {
            player.sendMessage(module.messages().get("home-interdit"));
            return;
        }
        if (!SafeSpot.acceptable(player.getLocation())) {
            player.sendMessage(module.messages().get("home-dangereux"));
            return;
        }
        module.attempts().run(player, () -> {
            int max = maxHomes();
            boolean done = module.store().setHome(player.getUniqueId(), Place.of(name, player.getLocation()), max);
            player.sendMessage(done ? module.messages().get("home-cree", "nom", name)
                    : module.messages().get("home-limite", "max", max));
        });
    }

    private void deleteHome(Player player, String name) {
        module.attempts().run(player, () -> player.sendMessage(module.messages().get(
                module.store().deleteHome(player.getUniqueId(), name) ? "home-supprime" : "home-inconnu", "nom", name)));
    }

    // ─── Demandes entre joueurs ─────────────────────────────────────────

    private void ask(Player player, String name, boolean here) {
        Player target = module.plugin().getServer().getPlayerExact(name);
        if (target == null || target.equals(player) || Hidden.from(player, target)) {
            player.sendMessage(module.messages().get("joueur-introuvable"));
            return;
        }
        if (module.warmup().blocked(player)) return;
        int seconds = Math.max(5, module.plugin().getConfig().getInt("teleportation.tpa-expiration"));
        long now = System.currentTimeMillis();
        if (!requests.send(player.getUniqueId(), target.getUniqueId(), here, now, now + seconds * 1000L)) {
            player.sendMessage(module.messages().get("tpa-deja"));
            return;
        }
        player.sendMessage(module.messages().get("tpa-envoyee", "joueur", target.getName(), "secondes", seconds));
        // Cliquable sur Java ; les commandes restent écrites pour Bedrock.
        Component accept = module.messages().get("tpa-bouton-accepter")
                .clickEvent(ClickEvent.runCommand("/tpaccept " + player.getName()));
        Component deny = module.messages().get("tpa-bouton-refuser")
                .clickEvent(ClickEvent.runCommand("/tpdeny " + player.getName()));
        target.sendMessage(module.messages().get(here ? "tpahere-recue" : "tpa-recue", "joueur", player.getName(),
                "accepter", accept, "refuser", deny));
    }

    private void answer(Player player, String name, boolean accepted) {
        Player wanted = name.isEmpty() ? null : module.plugin().getServer().getPlayerExact(name);
        if (accepted && module.warmup().blocked(player)) return;
        Optional<Requests.Request> request = !name.isEmpty() && wanted == null ? Optional.empty()
                : requests.take(player.getUniqueId(), wanted == null ? null : wanted.getUniqueId(), System.currentTimeMillis());
        Player from = request.map(r -> module.plugin().getServer().getPlayer(r.from())).orElse(null);
        if (from == null) {
            player.sendMessage(module.messages().get("tpa-aucune"));
            return;
        }
        if (!accepted) {
            player.sendMessage(module.messages().get("tpa-refus-fait", "joueur", from.getName()));
            from.sendMessage(module.messages().get("tpa-refusee", "joueur", player.getName()));
            return;
        }
        player.sendMessage(module.messages().get("tpa-accord-fait", "joueur", from.getName()));
        from.sendMessage(module.messages().get("tpa-acceptee", "joueur", player.getName()));
        // /tpa : le demandeur voyage. /tpahere : c'est celui qui accepte.
        boolean here = request.get().here();
        Player traveler = here ? player : from;
        Player host = here ? from : player;
        module.warmup().start(traveler, () -> {
            // L'hôte a pu partir, mourir ou entrer en combat pendant l'attente.
            if (!host.isOnline() || host.isDead() || module.warmup().inCombat(host)) {
                traveler.sendMessage(module.messages().get("tp-echec"));
                return null;
            }
            return host.getLocation();
        }, () -> { });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        requests.forget(event.getPlayer().getUniqueId());
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1 || !(sender instanceof Player player)) return List.of();
        List<String> options = new ArrayList<>();
        switch (command.getName()) {
            case "home", "sethome", "delhome" -> module.attempts().run(null, () ->
                    module.store().homes(player.getUniqueId()).forEach(h -> options.add(h.name())));
            case "tpa", "tpahere", "tpaccept", "tpdeny" -> module.plugin().getServer().getOnlinePlayers().stream()
                    .filter(p -> !p.equals(player)).forEach(p -> options.add(p.getName()));
            default -> { }
        }
        String typed = args[0].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

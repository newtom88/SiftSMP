package fr.runehollow.smp.death;

import fr.runehollow.smp.util.Commands;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** /tombes : compter et retirer des tombes. Rien n'est détruit avec du stuff dedans sans le mot « confirmer ». */
final class GraveCommand implements TabExecutor {

    private static final int SHOWN = 10;

    private final DeathModule module;
    private final Graves graves;

    GraveCommand(DeathModule module, Graves graves) {
        this.module = module;
        this.graves = graves;
        Commands.register(module.plugin(), this, "tombes");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            list(sender);
            return true;
        }
        List<String> words = new ArrayList<>(List.of(args));
        boolean sure = words.size() > 1 && words.getLast().equalsIgnoreCase("confirmer");
        if (sure) words.removeLast();
        Predicate<DeathStore.Grave> wanted = switch (words.getFirst().toLowerCase(Locale.ROOT)) {
            case "vides" -> words.size() == 1 ? g -> g.items().length == 0 : null;
            case "tout" -> words.size() == 1 ? g -> true : null;
            // Un pseudo Bedrock peut contenir des espaces.
            case "joueur" -> words.size() < 2 ? null : named(String.join(" ", words.subList(1, words.size())));
            case "autour" -> words.size() == 2 && words.get(1).matches("[0-9]{1,4}") && sender instanceof Player player
                    ? around(player, Integer.parseInt(words.get(1))) : null;
            default -> null;
        };
        if (wanted == null) return false;
        clear(sender, wanted, sure, String.join(" ", words));
        return true;
    }

    private static Predicate<DeathStore.Grave> named(String name) {
        return g -> g.name().equalsIgnoreCase(name);
    }

    private static Predicate<DeathStore.Grave> around(Player player, int radius) {
        int x = player.getLocation().getBlockX();
        int z = player.getLocation().getBlockZ();
        String world = player.getWorld().getName();
        return g -> g.world().equals(world) && Math.abs(g.x() - x) <= radius && Math.abs(g.z() - z) <= radius;
    }

    private void clear(CommandSender sender, Predicate<DeathStore.Grave> wanted, boolean sure, String typed) {
        List<DeathStore.Grave> found = graves.all().stream().filter(wanted).toList();
        long full = found.stream().filter(g -> g.items().length > 0).count();
        if (full > 0 && !sure) {
            sender.sendMessage(module.messages().get("tombes-confirmer", "nombre", found.size(), "pleines", full, "commande", "/tombes " + typed + " confirmer"));
            return;
        }
        // Une masse est unique sur le serveur : elle ne doit pas partir avec la tombe.
        List<DeathStore.Grave> gone = found.stream().filter(g -> !graves.unique(g)).toList();
        int kept = found.size() - gone.size();
        // Restes d'un monde gardé après une remise à zéro : une tête et un texte que plus rien ne connaît.
        int lost = typed.equals("tout") || typed.equals("vides") ? graves.sweep() : 0;
        if (kept > 0) sender.sendMessage(module.messages().get("tombes-masse", "nombre", kept));
        if (gone.isEmpty()) {
            sender.sendMessage(module.messages().get(lost > 0 ? "tombes-restes" : "tombes-aucune", "nombre", lost));
            return;
        }
        module.plugin().getLogger().info(sender.getName() + " retire " + gone.size() + " tombe(s) : /tombes " + typed);
        sender.sendMessage(module.messages().get("tombes-debut", "nombre", gone.size()));
        graves.removeAll(gone, count -> sender.sendMessage(module.messages().get("tombes-fin", "nombre", count + lost)));
    }

    private void list(CommandSender sender) {
        List<DeathStore.Grave> all = graves.all();
        List<DeathStore.Grave> full = all.stream().filter(g -> g.items().length > 0)
                .sorted(Comparator.comparingLong(DeathStore.Grave::at).reversed()).toList();
        sender.sendMessage(module.messages().get("tombes-liste", "nombre", all.size(), "pleines", full.size()));
        for (DeathStore.Grave grave : full.subList(0, Math.min(SHOWN, full.size()))) {
            sender.sendMessage(module.messages().get("tombes-ligne", "joueur", grave.name(), "monde", grave.world(),
                    "x", grave.x(), "y", grave.y(), "z", grave.z()));
        }
        sender.sendMessage(module.messages().get("tombes-aide"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = args.length == 1 ? Stream.of("vides", "autour", "joueur", "tout")
                : args.length == 2 && args[0].equalsIgnoreCase("joueur") ? graves.all().stream().map(DeathStore.Grave::name).distinct()
                : args.length == 2 && args[0].equalsIgnoreCase("autour") ? Stream.of("20", "50", "100") : Stream.empty();
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}

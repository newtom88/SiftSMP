package fr.runehollow.smp.race;

import fr.runehollow.smp.util.Hidden;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class RaceCommands implements TabExecutor {

    private final RaceModule module;
    private final RaceMenu menu;
    private final RacePowers powers;

    public RaceCommands(RaceModule module, RaceMenu menu, RacePowers powers) {
        this.module = module;
        this.menu = menu;
        this.powers = powers;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("pouvoir")) {
            if (!(sender instanceof Player player)) return false;
            powers.command(player);
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("set") && sender.hasPermission("smp.admin")) {
            return set(sender, args[1], args[2]);
        }
        if (!(sender instanceof Player viewer) || args.length > 1) return false;
        if (args.length == 1 && args[0].equalsIgnoreCase("effets")) {
            module.aura().toggle(viewer);
            return true;
        }
        Player target = args.length == 0 ? viewer : module.plugin().getServer().getPlayerExact(args[0]);
        Race race = target == null || Hidden.from(viewer, target) ? null : module.race(target);
        if (race == null) viewer.sendMessage(module.messages().get("joueur-introuvable"));
        else menu.show(viewer, target.getName(), race);
        return true;
    }

    private boolean set(CommandSender sender, String name, String text) {
        Player target = module.plugin().getServer().getPlayerExact(name);
        if (target == null) {
            sender.sendMessage(module.messages().get("joueur-introuvable"));
            return true;
        }
        Race race = Race.parse(text).orElse(null);
        if (race == null && !text.equalsIgnoreCase("aucune")) return false;
        module.attempts().run(sender, () -> {
            module.assign(target, race);
            sender.sendMessage(module.messages().get("race-definie", "joueur", target.getName(),
                    "race", race == null ? "aucune" : race.label()));
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equals("race")) return List.of();
        boolean admin = sender.hasPermission("smp.admin");
        Stream<String> players = module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
        boolean set = admin && args[0].equalsIgnoreCase("set");
        Stream<String> options = Stream.empty();
        if (args.length == 1) options = Stream.concat(admin ? Stream.of("set", "effets") : Stream.of("effets"), players);
        else if (args.length == 2 && set) options = players;
        else if (args.length == 3 && set) {
            options = Stream.concat(Arrays.stream(Race.values()).map(Race::key), Stream.of("aucune"));
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

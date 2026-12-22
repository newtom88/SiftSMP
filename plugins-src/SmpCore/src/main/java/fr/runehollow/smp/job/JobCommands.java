package fr.runehollow.smp.job;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class JobCommands implements TabExecutor {

    private final JobModule module;
    private final JobMenu menu;

    public JobCommands(JobModule module, JobMenu menu) {
        this.module = module;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("enchants")) {
            if (!(sender instanceof Player player)) return false;
            module.enchantMenu().open(player);
            return true;
        }
        boolean admin = sender.hasPermission("smp.admin");
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("top") && args.length == 2) return top(sender, args[1]);
        if (admin && action.equals("reload")) {
            module.reload();
            sender.sendMessage("metiers/*.yml rechargés.");
            return true;
        }
        if (admin && action.equals("set")) return set(sender, args);
        if (admin && action.equals("objet")) return item(sender, args);
        if (!(sender instanceof Player player) || args.length > 1) return false;
        if (action.isEmpty()) menu.open(player);
        else if (action.equals("quetes")) menu.quests(player);
        else return false;
        return true;
    }

    private boolean top(CommandSender sender, String name) {
        Job job = Job.parse(name).orElse(null);
        if (job == null) return false;
        sender.sendMessage(module.messages().get("metier-top-titre", "metier", job.label()));
        int rank = 1;
        for (JobStore.Row row : module.book().top(job, 10)) {
            String player = module.plugin().getServer().getOfflinePlayer(row.player()).getName();
            sender.sendMessage(module.messages().get("metier-top", "rang", rank++,
                    "joueur", player == null ? "?" : player, "niveau", Levels.level(row.xp())));
        }
        return true;
    }

    private Player online(CommandSender sender, String name) {
        Player player = module.plugin().getServer().getPlayerExact(name);
        if (player == null) sender.sendMessage(module.messages().get("joueur-introuvable"));
        return player;
    }

    /** Pour tester : change le niveau sans donner les récompenses. */
    private boolean set(CommandSender sender, String[] args) {
        if (args.length != 4 || !args[3].matches("[0-9]{1,3}")) return false;
        Job job = Job.parse(args[2]).orElse(null);
        if (job == null) return false;
        Player target = online(sender, args[1]);
        if (target == null) return true;
        int level = Math.clamp(Integer.parseInt(args[3]), 1, Levels.MAX);
        module.book().setLevel(target.getUniqueId(), job, level);
        sender.sendMessage(module.messages().get("metier-defini", "joueur", target.getName(),
                "metier", job.label(), "niveau", level));
        return true;
    }

    private boolean item(CommandSender sender, String[] args) {
        if (args.length != 3) return false;
        CustomItem item = CustomItem.parse(args[2]).orElse(null);
        if (item == null) return false;
        Player target = online(sender, args[1]);
        if (target != null) module.economy().deliver(target, module.workshop().create(item));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equals("metier")) return List.of();
        boolean admin = sender.hasPermission("smp.admin");
        Stream<String> jobs = Arrays.stream(Job.values()).map(Job::key);
        Stream<String> options = Stream.empty();
        if (args.length == 1) {
            options = Stream.concat(Stream.of("quetes", "top"), admin ? Stream.of("set", "objet", "reload") : Stream.empty());
        } else if (args[0].equalsIgnoreCase("top")) {
            if (args.length == 2) options = jobs;
        } else if (admin && args.length == 2) {
            options = module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
        } else if (admin && args.length == 3) {
            options = args[0].equalsIgnoreCase("objet") ? Arrays.stream(CustomItem.values()).map(CustomItem::key) : jobs;
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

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

    public JobCommands(JobModule module) {
        this.module = module;
        this.menu = new JobMenu(module);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("smp.admin");
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload") && admin) {
            module.reload();
            sender.sendMessage("metiers.yml rechargé.");
            return true;
        }
        if (action.equals("set") && admin) return set(sender, args);
        if (action.equals("top") && args.length == 2) return top(sender, args[1]);
        if (!(sender instanceof Player player)) return false;
        if (args.length == 0) {
            menu.open(player);
            return true;
        }
        Job job = args.length == 2 ? Job.parse(args[1]).orElse(null) : null;
        if (job == null) return false;
        switch (action) {
            case "rejoindre" -> menu.join(player, job);
            case "quitter" -> menu.leave(player, job);
            default -> {
                return false;
            }
        }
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

    private boolean set(CommandSender sender, String[] args) {
        if (args.length != 4 || !args[3].matches("[0-9]{1,3}")) return false;
        Player target = module.plugin().getServer().getPlayerExact(args[1]);
        Job job = Job.parse(args[2]).orElse(null);
        if (target == null) {
            sender.sendMessage(module.messages().get("joueur-introuvable"));
            return true;
        }
        if (job == null) return false;
        int level = Math.clamp(Integer.parseInt(args[3]), 1, Levels.MAX);
        module.book().setLevel(target.getUniqueId(), job, level);
        sender.sendMessage(module.messages().get("metier-defini", "joueur", target.getName(),
                "metier", job.label(), "niveau", level));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        boolean admin = sender.hasPermission("smp.admin");
        Stream<String> jobs = Arrays.stream(Job.values()).map(Job::key);
        Stream<String> options = Stream.empty();
        if (args.length == 1) {
            options = Stream.concat(Stream.of("rejoindre", "quitter", "top"), admin ? Stream.of("set", "reload") : Stream.empty());
        } else if (admin && args[0].equalsIgnoreCase("set")) {
            if (args.length == 2) options = module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
            else if (args.length == 3) options = jobs;
        } else if (args.length == 2) {
            options = jobs;
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

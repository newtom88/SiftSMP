package fr.runehollow.smp.quest;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class QuestCommands implements TabExecutor {

    private final QuestModule module;
    private final QuestMenu menu;

    public QuestCommands(QuestModule module) {
        this.module = module;
        this.menu = new QuestMenu(module);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) return false;
            menu.open(player);
            return true;
        }
        if (!sender.hasPermission("smp.admin")) return false;
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            module.reload();
            sender.sendMessage("quetes.yml rechargé.");
            return true;
        }
        if (args.length != 2 || !args[0].equalsIgnoreCase("passer")) return false;
        Player target = module.plugin().getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(module.messages().get("joueur-introuvable"));
            return true;
        }
        // Pour tester : termine les quêtes en cours, récompenses comprises.
        for (QuestConfig.Quest quest : module.book().active(target.getUniqueId(), module.config())) {
            if (module.book().set(target.getUniqueId(), quest, quest.goal())) module.finish(target, quest);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.of("passer", "reload")
                : args.length == 2 && args[0].equalsIgnoreCase("passer")
                ? module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName) : Stream.empty();
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

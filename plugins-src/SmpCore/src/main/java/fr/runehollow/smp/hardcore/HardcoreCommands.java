package fr.runehollow.smp.hardcore;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

public final class HardcoreCommands implements TabExecutor {

    private final HardcoreModule module;
    private final SoulMenu menu;

    public HardcoreCommands(HardcoreModule module, SoulMenu menu) {
        this.module = module;
        this.menu = menu;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return switch (command.getName()) {
            case "ames" -> souls(sender);
            case "rez" -> rez(sender, args);
            default -> admin(sender, args);
        };
    }

    private boolean souls(CommandSender sender) {
        if (sender instanceof Player player) {
            menu.open(player, 0);
        } else {
            for (Soul s : module.registry().allDead()) {
                sender.sendMessage(Component.text(s.name() + " - " + s.cause() + " - " + s.place()));
            }
        }
        return true;
    }

    private boolean rez(CommandSender sender, String[] args) {
        // Un pseudo Bedrock peut contenir des espaces.
        if (args.length == 0) return false;
        Soul soul = module.registry().deadByName(String.join(" ", args)).orElse(null);
        if (soul == null) {
            sender.sendMessage(module.messages().get("plus-mort"));
        } else if (!module.revive(soul, sender.getName(), false)) {
            sender.sendMessage(module.messages().get("erreur"));
        }
        return true;
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length == 0) return false;
        if (args[0].equalsIgnoreCase("reload")) {
            module.plugin().reloadConfig();
            sender.sendMessage(Component.text("Configuration rechargée.", NamedTextColor.GREEN));
            return true;
        }
        if (!args[0].equalsIgnoreCase("totem")) return false;
        Player target = args.length > 1 ? module.plugin().getServer().getPlayerExact(args[1])
                : sender instanceof Player player ? player : null;
        if (target == null) {
            sender.sendMessage(Component.text("Joueur introuvable.", NamedTextColor.RED));
            return true;
        }
        int amount = 1;
        if (args.length > 2) {
            try {
                amount = Math.clamp(Integer.parseInt(args[2]), 1, 64);
            } catch (NumberFormatException e) {
                return false;
            }
        }
        for (ItemStack rest : target.getInventory().addItem(module.totem().create(amount)).values()) {
            target.getWorld().dropItem(target.getLocation(), rest);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = Stream.empty();
        if (command.getName().equals("rez") && args.length == 1) {
            options = module.registry().allDead().stream().map(Soul::name);
        } else if (command.getName().equals("smp") && args.length == 1) {
            options = Stream.of("reload", "totem");
        } else if (command.getName().equals("smp") && args.length == 2 && args[0].equalsIgnoreCase("totem")) {
            options = module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

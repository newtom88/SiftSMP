package fr.runehollow.smp.economy;

import fr.runehollow.smp.util.Hidden;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.stream.Stream;

public final class EconomyCommands implements TabExecutor {

    private final EconomyModule module;
    private final ShopMenu shop;
    private final AuctionMenu auction;

    public EconomyCommands(EconomyModule module, ShopMenu shop, AuctionMenu auction) {
        this.module = module;
        this.shop = shop;
        this.auction = auction;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return switch (command.getName()) {
            case "money" -> money(sender, args);
            case "baltop" -> top(sender);
            case "eco" -> admin(sender, args);
            case "pay" -> sender instanceof Player player && pay(player, args);
            case "shop" -> {
                if (!(sender instanceof Player player)) yield false;
                if (args.length > 1) yield false;
                if (args.length == 0) shop.open(player);
                else shop.search(player, args[0]);
                yield true;
            }
            case "hdv" -> sender instanceof Player player && hdv(player, args);
            default -> false;
        };
    }

    private boolean money(CommandSender sender, String[] args) {
        if (args.length == 0 && !(sender instanceof Player)) return false;
        Player target = args.length == 0 ? (Player) sender : online(sender, args[0]);
        if (target == null) return true;
        module.attempt(sender, () -> {
            String amount = module.format(module.store().balance(target.getUniqueId()));
            sender.sendMessage(target.equals(sender)
                    ? module.messages().get("solde", "montant", amount)
                    : module.messages().get("solde-autre", "joueur", target.getName(), "montant", amount));
        });
        return true;
    }

    private boolean pay(Player player, String[] args) {
        if (args.length != 2) return false;
        Player target = online(player, args[0]);
        if (target == null || module.fighting(player)) return true;
        if (target.equals(player)) return false;
        // Son compte est effacé : l'argent serait perdu.
        if (module.dead(target)) {
            player.sendMessage(module.messages().get("pay-mort", "joueur", target.getName()));
            return true;
        }
        OptionalLong amount = amount(player, args[1]);
        if (amount.isEmpty()) return true;
        String text = module.format(amount.getAsLong());
        module.attempt(player, () -> {
            if (!module.store().transfer(player.getUniqueId(), target.getUniqueId(), amount.getAsLong())) {
                player.sendMessage(module.messages().get("pas-assez", "montant", text));
                return;
            }
            player.sendMessage(module.messages().get("paiement-envoye", "joueur", target.getName(), "montant", text));
            target.sendMessage(module.messages().get("paiement-recu", "joueur", player.getName(), "montant", text));
        });
        return true;
    }

    private boolean top(CommandSender sender) {
        module.attempt(sender, () -> {
            sender.sendMessage(module.messages().get("classement-titre"));
            int rank = 1;
            for (EconomyStore.Account account : module.store().top(10)) {
                sender.sendMessage(module.messages().get("classement-ligne", "rang", rank++,
                        "joueur", account.name(), "montant", module.format(account.balance())));
            }
        });
        return true;
    }

    private boolean hdv(Player player, String[] args) {
        if (args.length == 0) {
            auction.open(player, 0);
            return true;
        }
        if (args.length != 2 || !args[0].equalsIgnoreCase("vendre")) return false;
        OptionalLong price = amount(player, args[1]);
        if (price.isPresent()) auction.sellHand(player, price.getAsLong());
        return true;
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            module.reloadShop();
            sender.sendMessage("shop.yml rechargé.");
            return true;
        }
        if (args.length != 3) return false;
        String mode = args[0].toLowerCase(Locale.ROOT);
        if (!List.of("give", "take", "set").contains(mode)) return false;
        Player target = online(sender, args[1]);
        if (target == null) return true;
        boolean zero = mode.equals("set") && args[2].equals("0");
        OptionalLong amount = zero ? OptionalLong.of(0) : amount(sender, args[2]);
        if (amount.isEmpty()) return true;
        module.attempt(sender, () -> {
            long before = module.store().balance(target.getUniqueId());
            long delta = switch (mode) {
                case "give" -> amount.getAsLong();
                // On ne peut pas retirer plus que ce qu'il a.
                case "take" -> -Math.min(before, amount.getAsLong());
                default -> amount.getAsLong() - before;
            };
            module.store().change(target.getUniqueId(), delta, "eco " + mode + " par " + sender.getName());
            sender.sendMessage(module.messages().get("eco-fait", "joueur", target.getName(),
                    "montant", module.format(module.store().balance(target.getUniqueId()))));
        });
        return true;
    }

    private Player online(CommandSender sender, String name) {
        Player player = module.plugin().getServer().getPlayerExact(name);
        if (player != null && !(sender instanceof Player viewer && Hidden.from(viewer, player))) return player;
        sender.sendMessage(module.messages().get("joueur-introuvable"));
        return null;
    }

    private OptionalLong amount(CommandSender sender, String text) {
        OptionalLong amount = Money.parse(text);
        if (amount.isEmpty()) sender.sendMessage(module.messages().get("montant-invalide"));
        return amount;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName();
        Stream<String> options = Stream.empty();
        if (args.length == 1 && name.equals("hdv")) {
            options = Stream.of("vendre");
        } else if (args.length == 1 && name.equals("shop")) {
            options = shop.words();
        } else if (args.length == 1 && name.equals("eco")) {
            options = Stream.of("give", "take", "set", "reload");
        } else if (args.length == 1 && (name.equals("money") || name.equals("pay"))
                || args.length == 2 && name.equals("eco")) {
            options = module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

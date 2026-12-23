package fr.runehollow.smp.clan;

import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.economy.Money;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.stream.Stream;

public final class ClanCommands implements TabExecutor {

    private static final List<String> ACTIONS = List.of("creer", "inviter", "accepter", "refuser", "quitter", "exclure",
            "promouvoir", "retrograder", "chef", "dissoudre", "info", "liste", "depot", "retrait", "allier", "rompre",
            "niveau", "home", "sethome", "coffre", "historique", "aide");

    private final ClanModule module;
    private final ClanMenu menu;
    private final Pending invites = new Pending();
    private final Pending alliances = new Pending();

    public ClanCommands(ClanModule module) {
        this.module = module;
        this.menu = new ClanMenu(module);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        Clan clan = module.registry().of(player.getUniqueId()).orElse(null);
        if (command.getName().equals("cc")) {
            if (clan == null) say(player, "clan-aucun");
            else if (args.length == 0) return false;
            else module.tell(clan, module.messages().get("clan-chat", "joueur", player.getName(), "message", String.join(" ", args)));
            return true;
        }
        if (args.length == 0) {
            if (clan == null) say(player, "clan-aide");
            else menu.open(player, clan);
            return true;
        }
        String arg = args.length > 1 ? args[1] : "";
        switch (args[0].toLowerCase(Locale.ROOT)) {
            // Ouvert à tous
            case "aide" -> say(player, "clan-aide");
            case "liste" -> list(player);
            case "info" -> (arg.isEmpty() ? java.util.Optional.ofNullable(clan) : module.registry().find(arg))
                    .ifPresentOrElse(c -> menu.open(player, c), () -> say(player, "clan-inconnu"));
            // Sans clan
            case "creer" -> create(player, clan, args);
            case "accepter" -> accept(player, clan, arg);
            case "refuser" -> refuse(player, arg);
            // Avec un clan
            default -> {
                if (!ACTIONS.contains(args[0].toLowerCase(Locale.ROOT))) say(player, "clan-aide");
                else if (clan == null) say(player, "clan-aucun");
                else member(player, clan, args[0].toLowerCase(Locale.ROOT), arg);
            }
        }
        return true;
    }

    private void say(Player player, String key, Object... pairs) {
        player.sendMessage(module.messages().get(key, pairs));
    }

    private int limit(String key) {
        return Math.max(1, module.plugin().getConfig().getInt("clans." + key));
    }

    private long expiry() {
        return System.currentTimeMillis() + 5 * 60_000;
    }

    // ─── Sans clan ──────────────────────────────────────────────────────

    private void create(Player player, Clan current, String[] args) {
        if (current != null) say(player, "clan-deja");
        else if (args.length != 3) say(player, "clan-aide");
        else if (!ClanRegistry.validName(args[1]) || !ClanRegistry.validTag(args[2])) say(player, "clan-nom-invalide");
        else if (module.registry().taken(args[1], args[2])) say(player, "clan-pris");
        else module.create(player, args[1], args[2].toUpperCase(Locale.ROOT));
    }

    /** Le clan nommé, ou le seul qui a invité ce joueur. */
    private Clan inviter(Player player, String name) {
        List<UUID> senders = invites.sendersTo(player.getUniqueId(), System.currentTimeMillis());
        List<Clan> clans = senders.stream().flatMap(id -> module.registry().get(id).stream())
                .filter(c -> name.isEmpty() || c.name().equalsIgnoreCase(name) || c.tag().equalsIgnoreCase(name)).toList();
        if (clans.size() == 1) return clans.getFirst();
        say(player, clans.isEmpty() ? "clan-pas-invite" : "clan-plusieurs");
        return null;
    }

    private void accept(Player player, Clan current, String name) {
        if (current != null) {
            say(player, "clan-deja");
            return;
        }
        Clan clan = inviter(player, name);
        if (clan == null || frozen(player, clan)) return;
        if (clan.living(module::alive) >= limit("membres-max") + ClanLevel.members(module.levels().level(clan.id()))) {
            say(player, "clan-plein");
            return;
        }
        if (!invites.take(clan.id(), player.getUniqueId(), System.currentTimeMillis())) return;
        module.attempts().run(player, () -> {
            module.registry().join(clan, player.getUniqueId(), player.getName(), System.currentTimeMillis());
            module.refreshTags();
            module.tell(clan, module.messages().get("clan-rejoint", "joueur", player.getName(), "clan", clan.name()));
        });
    }

    private void refuse(Player player, String name) {
        Clan clan = inviter(player, name);
        if (clan == null) return;
        invites.take(clan.id(), player.getUniqueId(), System.currentTimeMillis());
        say(player, "clan-refus", "clan", clan.name());
    }

    private void list(Player player) {
        if (module.registry().all().isEmpty()) {
            say(player, "clan-liste-vide");
            return;
        }
        module.registry().all().stream()
                .sorted(Comparator.comparingLong((Clan c) -> c.living(module::alive)).reversed().thenComparing(Clan::name))
                .limit(20).forEach(c -> say(player, "clan-liste", "clan", c.name(), "tag", c.tag(),
                        "vivants", c.living(module::alive)));
    }

    // ─── Avec un clan ───────────────────────────────────────────────────

    private void member(Player player, Clan clan, String action, String arg) {
        Clan.Member self = clan.member(player.getUniqueId()).orElseThrow();
        Role required = switch (action) {
            case "quitter", "depot", "niveau", "home", "coffre", "historique" -> Role.MEMBRE;
            case "inviter", "exclure", "retrait", "sethome" -> Role.OFFICIER;
            default -> Role.CHEF;
        };
        if (!self.role().atLeast(required)) {
            say(player, "clan-grade");
            return;
        }
        switch (action) {
            case "quitter" -> leave(player, clan, self);
            case "dissoudre" -> menu.confirmDissolve(player, clan.id());
            case "inviter" -> invite(player, clan, arg);
            case "niveau" -> module.levels().menu(player, clan);
            case "home" -> module.levels().home(player, clan);
            case "sethome" -> module.levels().setHome(player, clan);
            case "coffre" -> module.levels().chest(player, clan);
            case "historique" -> module.levels().history(player, clan);
            case "depot", "retrait" -> {
                OptionalLong amount = Money.parse(arg);
                if (amount.isEmpty()) say(player, "montant-invalide");
                else menu.move(player, clan.id(), amount.getAsLong(), action.equals("depot"));
            }
            case "allier", "rompre" -> alliance(player, clan, arg, action.equals("allier"));
            default -> {
                Clan.Member target = clan.memberByName(arg).orElse(null);
                if (target == null || target.id().equals(self.id())) say(player, "clan-membre-inconnu");
                else manage(player, clan, self, target, action);
            }
        }
    }

    private void leave(Player player, Clan clan, Clan.Member self) {
        if (self.role() == Role.CHEF) {
            say(player, "clan-chef-quitte");
            return;
        }
        if (frozen(player, clan) || module.fighting(player)) return;
        module.attempts().run(player, () -> {
            module.registry().leave(clan, player.getUniqueId());
            module.refreshTags();
            say(player, "clan-quitte", "clan", clan.name());
            module.tell(clan, module.messages().get("clan-depart", "joueur", player.getName()));
        });
    }

    private void invite(Player player, Clan clan, String name) {
        Player target = module.plugin().getServer().getPlayerExact(name);
        if (target == null || target.equals(player) || Hidden.from(player, target)) say(player, "joueur-introuvable");
        else if (module.registry().of(target.getUniqueId()).isPresent()) say(player, "clan-deja-pris", "joueur", target.getName());
        else if (clan.living(module::alive) >= limit("membres-max") + ClanLevel.members(module.levels().level(clan.id()))) say(player, "clan-plein");
        else {
            invites.add(clan.id(), target.getUniqueId(), expiry());
            say(player, "clan-invitation-envoyee", "joueur", target.getName());
            say(target, "clan-invitation", "joueur", player.getName(), "clan", clan.name());
        }
    }

    /** Pendant une guerre, les équipes ne changent pas : partir juste avant de mourir ne sauve pas les points. */
    private boolean frozen(Player player, Clan clan) {
        if (!module.atWar(clan.id())) return false;
        say(player, "guerre-clan-fige");
        return true;
    }

    private void manage(Player player, Clan clan, Clan.Member self, Clan.Member target, String action) {
        if (action.equals("exclure") && frozen(player, clan)) return;
        module.attempts().run(player, () -> {
            switch (action) {
                case "exclure" -> {
                    // On n'exclut que moins gradé que soi.
                    if (target.role().atLeast(self.role())) {
                        say(player, "clan-grade");
                        return;
                    }
                    module.tell(clan, module.messages().get("clan-exclu", "joueur", target.name()));
                    module.registry().leave(clan, target.id());
                    module.refreshTags();
                }
                case "promouvoir" -> role(clan, target, Role.OFFICIER);
                case "retrograder" -> role(clan, target, Role.MEMBRE);
                case "chef" -> {
                    if (!module.alive(target.id())) {
                        say(player, "clan-mort");
                        return;
                    }
                    module.registry().transfer(clan, target);
                    module.tell(clan, module.messages().get("clan-nouveau-chef", "joueur", target.name()));
                }
                default -> say(player, "clan-aide");
            }
        });
    }

    private void role(Clan clan, Clan.Member target, Role role) throws java.sql.SQLException {
        module.registry().setRole(clan, target, role);
        module.tell(clan, module.messages().get("clan-role", "joueur", target.name(), "role", role.label()));
    }

    private void alliance(Player player, Clan clan, String name, boolean ally) {
        Clan other = module.registry().find(name).orElse(null);
        if (other == null || other == clan) {
            say(player, "clan-inconnu");
            return;
        }
        if (ally && (frozen(player, clan) || frozen(player, other))) return;
        boolean allied = clan.allies().contains(other.id());
        if (allied == ally) {
            say(player, ally ? "clan-deja-allies" : "clan-pas-allies", "clan", other.name());
            return;
        }
        module.attempts().run(player, () -> {
            if (!ally) {
                module.registry().ally(clan, other, false);
                module.tell(clan, module.messages().get("clan-rupture", "clan", other.name()));
                module.tell(other, module.messages().get("clan-rupture", "clan", clan.name()));
                return;
            }
            int max = limit("allies-max");
            if (clan.allies().size() >= max || other.allies().size() >= max) {
                say(player, "clan-trop-allies", "max", max);
            } else if (alliances.take(other.id(), clan.id(), System.currentTimeMillis())) {
                // L'autre chef avait déjà demandé : c'est conclu.
                module.registry().ally(clan, other, true);
                module.tell(clan, module.messages().get("clan-alliance", "clan", other.name()));
                module.tell(other, module.messages().get("clan-alliance", "clan", clan.name()));
            } else {
                alliances.add(clan.id(), other.id(), expiry());
                say(player, "clan-alliance-envoyee", "clan", other.name());
                module.tell(other, module.messages().get("clan-alliance-recue", "clan", clan.name()));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equals("clan") || !(sender instanceof Player player)) return List.of();
        Clan clan = module.registry().of(player.getUniqueId()).orElse(null);
        Stream<String> options = Stream.empty();
        if (args.length == 1) {
            options = ACTIONS.stream();
        } else if (args.length == 2) {
            options = switch (args[0].toLowerCase(Locale.ROOT)) {
                case "inviter" -> module.plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
                case "exclure", "promouvoir", "retrograder", "chef" ->
                        clan == null ? Stream.empty() : clan.members().stream().map(Clan.Member::name);
                case "info", "allier", "rompre", "accepter", "refuser" -> module.registry().all().stream().map(Clan::name);
                default -> Stream.empty();
            };
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}

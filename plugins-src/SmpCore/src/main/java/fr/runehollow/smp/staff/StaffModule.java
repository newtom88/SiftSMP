package fr.runehollow.smp.staff;

import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.death.DeathModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.PlacedBlocks;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Outils du staff : grades, sanctions, gel, inspection, invisibilité, signalements et minerais suspects. */
public final class StaffModule implements TabExecutor {

    public record Target(UUID id, String name) {
    }

    /** Utilisables même mort, avant le choix de sa race, ou en mode staff. */
    private static final Set<String> COMMANDS = Set.of("warn", "mute", "unmute", "expulser", "bannir", "debannir", "casier", "freeze",
            "invsee", "vanish", "staff", "sc", "signalements", "topluck", "clearlag", "rez", "grade", "smp", "suivi", "anticheat");

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final DeathModule deaths;
    private final Attempts attempts;
    private final Ranks ranks;
    private final Sanctions sanctions;
    private final Freeze freeze;
    private final Inspector inspector;
    private final Vanish vanish;
    private final Duty duty;
    private final Reports reports;
    private final TopLuck luck;
    private final MoneyWatch money;
    private StaffStore store;
    private DutyStore dutyStore;

    public StaffModule(HardcoreModule hardcore, EconomyModule economy, DeathModule deaths) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.deaths = deaths;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        // Après hardcore : certains s'en servent dès leur création.
        this.ranks = new Ranks(this);
        this.sanctions = new Sanctions(this);
        this.freeze = new Freeze(this);
        this.inspector = new Inspector(this);
        this.vanish = new Vanish(this);
        this.duty = new Duty(this);
        this.reports = new Reports(this);
        this.luck = new TopLuck(this);
        this.money = new MoneyWatch(this);
    }

    public void start() throws Exception {
        var folder = plugin().getDataFolder().toPath();
        store = new StaffStore(folder.resolve("staff.db"));
        dutyStore = new DutyStore(folder.resolve("service.db"));
        ranks.start();
        sanctions.start();
        inspector.start();
        money.start();
        luck.start(new PlacedBlocks(plugin()));
        for (Listener listener : new Listener[]{ranks, sanctions, freeze, vanish, duty, luck}) {
            plugin().getServer().getPluginManager().registerEvents(listener, plugin());
        }
        hardcore.combat().truce((attacker, victim) -> freeze.is(attacker) || Hidden.is(attacker));
        economy.onSuspicion((player, material, count) -> alert("smp.staff.topluck", messages().get("staff-villageois",
                "joueur", player.getName(), "nombre", count, "objet", Items.readable(material))));
        Commands.register(plugin(), this, "warn", "mute", "unmute", "expulser", "bannir", "debannir", "casier", "freeze", "invsee",
                "vanish", "staff", "sc", "signaler", "signalements", "topluck", "grade", "suivi");
    }

    public void stop() {
        if (dutyStore != null) {
            // Les plugins s'arrêtent avant le départ des joueurs : c'est maintenant qu'il faut rendre les affaires.
            duty.stop();
            luck.flush();
            attempts.run(null, dutyStore::close);
        }
        if (store != null) attempts.run(null, store::close);
    }

    // ─── Outils communs ─────────────────────────────────────────────────

    /** "/minecraft:msg Tom salut" -> "msg" */
    public static String commandName(String message) {
        String name = message.substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        return name.substring(name.indexOf(':') + 1);
    }

    /** Une commande de travail, tapée par quelqu'un qui en a le droit. */
    public static boolean working(Player player, String message) {
        return player.hasPermission("smp.staff") && COMMANDS.contains(commandName(message));
    }

    /** Connecté, ou déjà venu sur le serveur. Prévient et retourne null sinon. */
    Target target(CommandSender sender, String name) {
        Player online = plugin().getServer().getPlayerExact(name);
        if (online != null) return new Target(online.getUniqueId(), online.getName());
        OfflinePlayer known = plugin().getServer().getOfflinePlayerIfCached(name);
        if (known != null && known.getName() != null) return new Target(known.getUniqueId(), known.getName());
        sender.sendMessage(messages().get("staff-inconnu", "joueur", name));
        return null;
    }

    /** On n'agit que sur quelqu'un de moins haut que soi. */
    boolean above(CommandSender sender, UUID target) {
        if (ranks.weight(sender) > ranks.weight(target)) return true;
        sender.sendMessage(messages().get("staff-grade"));
        return false;
    }

    /** À tout le staff connecté, et à la console. */
    public void tell(Component message) {
        plugin().getServer().getConsoleSender().sendMessage(message);
        for (Player player : plugin().getServer().getOnlinePlayers()) if (player.hasPermission("smp.staff")) player.sendMessage(message);
    }

    public void alert(String permission, Component message) {
        plugin().getServer().getConsoleSender().sendMessage(message);
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            if (!player.hasPermission(permission)) continue;
            player.sendMessage(message);
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.8f, 1.4f);
        }
    }

    // ─── Commandes ──────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "warn" -> {
                return sanctions.punish(sender, Sanction.Type.WARN, args);
            }
            case "mute" -> {
                return sanctions.punish(sender, Sanction.Type.MUTE, args);
            }
            case "expulser" -> {
                return sanctions.punish(sender, Sanction.Type.KICK, args);
            }
            case "bannir" -> {
                return sanctions.punish(sender, Sanction.Type.BAN, args);
            }
            case "unmute" -> {
                return sanctions.lift(sender, Sanction.Type.MUTE, args);
            }
            case "debannir" -> {
                return sanctions.lift(sender, Sanction.Type.BAN, args);
            }
            case "casier" -> {
                if (args.length != 1) return false;
                Target target = target(sender, args[0]);
                if (target != null) sanctions.record(sender, target);
                return true;
            }
            case "freeze" -> {
                Player target = online(sender, args);
                if (args.length != 1) return false;
                if (target != null) freeze.toggle(sender, target);
                return true;
            }
            case "grade" -> {
                return grade(sender, args);
            }
            case "topluck" -> {
                luck.open(sender);
                return true;
            }
            case "suivi" -> {
                return money.command(sender, args);
            }
            case "sc" -> {
                if (args.length == 0) return false;
                tell(messages().get("staff-chat", "joueur", sender.getName(), "message", String.join(" ", args)));
                return true;
            }
            default -> { }
        }
        if (!(sender instanceof Player player)) return false;
        switch (command.getName()) {
            case "invsee" -> {
                if (args.length != 1) return false;
                Player target = online(sender, args);
                if (target != null) inspector.open(player, target, false);
            }
            case "vanish" -> vanish.toggle(player);
            case "staff" -> duty.toggle(player);
            case "signaler" -> reports.command(player, args);
            default -> reports.open(player);
        }
        return true;
    }

    private Player online(CommandSender sender, String[] args) {
        if (args.length != 1) return null;
        Player target = plugin().getServer().getPlayerExact(args[0]);
        if (target == null) sender.sendMessage(messages().get("joueur-introuvable"));
        return target;
    }

    private boolean grade(CommandSender sender, String[] args) {
        if (args.length == 0) {
            for (Rank rank : ranks.all()) sender.sendMessage(Component.text(rank.key() + " : " + rank.name(), rank.color()));
            return true;
        }
        if (args.length != 2) return false;
        Rank rank = ranks.find(args[1]);
        if (rank == null && !args[1].equalsIgnoreCase("aucun")) return false;
        Target target = target(sender, args[0]);
        if (target == null || !above(sender, target.id())) return true;
        // Personne ne peut donner un grade égal ou supérieur au sien.
        if (rank != null && rank.weight() >= ranks.weight(sender)) {
            sender.sendMessage(messages().get("staff-grade"));
            return true;
        }
        attempts.run(sender, () -> {
            ranks.set(target.id(), rank);
            tell(messages().get("staff-grade-donne", "auteur", sender.getName(), "joueur", target.name(),
                    "grade", rank == null ? "aucun" : rank.name()));
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = switch (args.length) {
            case 1 -> Set.of("vanish", "staff", "sc", "signalements", "topluck").contains(command.getName()) ? Stream.empty()
                    : plugin().getServer().getOnlinePlayers().stream()
                    .filter(p -> !(sender instanceof Player viewer) || !Hidden.from(viewer, p)).map(Player::getName);
            case 2 -> switch (command.getName()) {
                case "grade" -> Stream.concat(ranks.all().stream().map(Rank::key), Stream.of("aucun"));
                case "mute", "bannir" -> Stream.of("30m", "2h", "1j", "7j", "30j", "perm");
                default -> Stream.empty();
            };
            default -> Stream.empty();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    public Ranks ranks() {
        return ranks;
    }

    public Freeze freeze() {
        return freeze;
    }

    Sanctions sanctions() {
        return sanctions;
    }

    Inspector inspector() {
        return inspector;
    }

    Vanish vanish() {
        return vanish;
    }

    Reports reports() {
        return reports;
    }

    HardcoreModule hardcore() {
        return hardcore;
    }

    EconomyModule economy() {
        return economy;
    }

    DeathModule deaths() {
        return deaths;
    }

    StaffStore store() {
        return store;
    }

    DutyStore dutyStore() {
        return dutyStore;
    }

    Attempts attempts() {
        return attempts;
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}

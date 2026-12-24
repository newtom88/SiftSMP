package fr.runehollow.smp.death;

import fr.runehollow.smp.util.Hidden;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.economy.Money;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Statistic;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.stream.Stream;

/** Ce qui suit une mort : tombe, fantôme, mémorial et prime. */
public final class DeathModule implements Listener, TabExecutor {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClanModule clans;
    private final Attempts attempts;
    private final Ghosts ghosts;
    private final Memorial memorial;
    private final Snapshots snapshots;
    private Graves graves;
    private final Bodies bodies = new Bodies(this);
    private Bounties bounties;
    private DeathStore store;

    public DeathModule(HardcoreModule hardcore, EconomyModule economy, ClanModule clans) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.clans = clans;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.ghosts = new Ghosts(this);
        this.memorial = new Memorial(this);
        this.snapshots = new Snapshots(this);
        snapshots.keep(Snapshots.Part.ARGENT, new Snapshots.Keeper() {
            @Override
            public String save(Player player) throws java.sql.SQLException {
                long balance = economy.store().balance(player.getUniqueId());
                return balance == 0 ? null : String.valueOf(balance);
            }

            @Override
            public void restore(Player player, String saved) throws java.sql.SQLException {
                economy.store().change(player.getUniqueId(), Long.parseLong(saved), "rez");
            }
        });
        snapshots.keep(Snapshots.Part.VENTES, new Snapshots.Keeper() {
            @Override
            public String save(Player player) throws java.sql.SQLException {
                List<byte[]> items = economy.store().belongings(player.getUniqueId());
                return items.isEmpty() ? null : items.stream().map(java.util.Base64.getEncoder()::encodeToString)
                        .collect(java.util.stream.Collectors.joining(";"));
            }

            @Override
            public void restore(Player player, String saved) throws java.sql.SQLException {
                for (String item : saved.split(";")) economy.store().sendMail(player.getUniqueId(), java.util.Base64.getDecoder().decode(item));
            }
        });
    }

    public void start() throws Exception {
        store = new DeathStore(plugin().getDataFolder().toPath().resolve("mort.db"));
        bounties = new Bounties(this);
        graves = new Graves(this);
        hardcore.onReturn(snapshots::restore);
        hardcore.rez(snapshots::rez);
        var events = plugin().getServer().getPluginManager();
        new GraveCommand(this, graves);
        for (Listener listener : new Listener[]{this, ghosts, graves, snapshots, bodies}) events.registerEvents(listener, plugin());
        hardcore.combat().onFlee(bodies::leave);
        ghosts.start();
        memorial.start();
        hardcore.ghosts(ghosts::enter, ghosts::leave);
        Commands.register(plugin(), this, "fantome", "memorial", "prime");
    }

    public void stop() {
        bodies.stop();
        if (store != null) attempts.run(null, store::close);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        Component message = event.deathMessage();
        String cause = message == null ? "Cause inconnue" : PlainTextComponentSerializer.plainText().serialize(message);
        attempts.run(null, () -> store.record(new DeathStore.Death(player.getUniqueId(), player.getName(), cause,
                System.currentTimeMillis(), player.getStatistic(Statistic.TIME_SINCE_DEATH))));
        bounties.claim(player, player.getKiller());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        ghosts.forget(event.getPlayer());
    }

    // ─── Commandes ──────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        switch (command.getName()) {
            case "fantome" -> ghosts.menu(player);
            case "memorial" -> {
                boolean admin = args.length == 1 && player.hasPermission("smp.admin");
                if (admin && args[0].equalsIgnoreCase("poser")) memorial.place(player);
                else if (admin && args[0].equalsIgnoreCase("retirer")) memorial.remove(player);
                else memorial.open(player);
            }
            default -> {
                if (args.length == 0) bounties.open(player);
                else if (args.length == 2) bounty(player, args);
                else return false;
            }
        }
        return true;
    }

    private void bounty(Player player, String[] args) {
        Player target = plugin().getServer().getPlayerExact(args[0]);
        OptionalLong amount = Money.parse(args[1]);
        if (target == null || Hidden.from(player, target) || hardcore.registry().dead(target.getUniqueId()).isPresent()) {
            player.sendMessage(messages().get("joueur-introuvable"));
        } else if (ghosts.is(player)) {
            player.sendMessage(messages().get("fantome-commande"));
        } else if (amount.isEmpty()) {
            player.sendMessage(messages().get("montant-invalide"));
        } else {
            bounties.add(player, target, amount.getAsLong());
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        Stream<String> options = switch (command.getName()) {
            case "prime" -> plugin().getServer().getOnlinePlayers().stream().map(Player::getName);
            case "memorial" -> sender.hasPermission("smp.admin") ? Stream.of("poser", "retirer") : Stream.empty();
            default -> Stream.empty();
        };
        String typed = args[0].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    public Snapshots snapshots() {
        return snapshots;
    }

    Graves graves() {
        return graves;
    }

    public Ghosts ghosts() {
        return ghosts;
    }

    public List<DeathStore.Death> longestLives(int limit) throws java.sql.SQLException {
        return store.longestLives(limit);
    }

    public Bounties bounties() {
        return bounties;
    }

    DeathStore store() {
        return store;
    }

    HardcoreModule hardcore() {
        return hardcore;
    }

    EconomyModule economy() {
        return economy;
    }

    ClanModule clans() {
        return clans;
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

package fr.runehollow.smp.war;

import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.teleport.SafeSpot;
import fr.runehollow.smp.teleport.SpotFinder;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.Location;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.clan.Role;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.economy.Money;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Durations;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** Guerres de clans : mise des deux côtés, heure fixée, le plus de morts infligées l'emporte. */
public final class WarModule implements Listener, TabExecutor {

    /** Proposition en attente : rien n'est encore prélevé. */
    private record Offer(UUID from, UUID to, long stake, long delay, long expires) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final ClanModule clans;
    private final Attempts attempts;
    private final List<WarStore.War> wars = new ArrayList<>();
    private final Set<Long> announced = new HashSet<>();
    /** Une proposition par clan visé. */
    private final Map<UUID, Offer> offers = new HashMap<>();
    /** Zone à tenir de chaque guerre en cours. Choisie au début, et de nouveau après un redémarrage. */
    private final Map<Long, Location> zones = new HashMap<>();
    private final Set<Long> searching = new HashSet<>();
    private final Map<Long, Integer> held = new HashMap<>();
    private WarStore store;

    public WarModule(HardcoreModule hardcore, EconomyModule economy, ClanModule clans) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.clans = clans;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        store = new WarStore(plugin().getDataFolder().toPath().resolve("guerres.db"));
        wars.addAll(store.all());
        long now = System.currentTimeMillis();
        for (WarStore.War war : wars) if (war.start() <= now) announced.add(war.id());
        clans.onGone(this::forfeit);
        plugin().getServer().getPluginManager().registerEvents(this, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 20, 20);
        Commands.register(plugin(), this, "guerre");
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    /** Guerre de ce clan, à venir ou en cours. null s'il est en paix. */
    public WarStore.War of(UUID clan) {
        return wars.stream().filter(w -> w.involves(clan)).findFirst().orElse(null);
    }

    public boolean fighting(UUID clan) {
        WarStore.War war = of(clan);
        return war != null && war.running(System.currentTimeMillis());
    }

    /** Le TNT de "attacker" peut-il casser chez "owner" ? */
    public boolean siege(UUID owner, UUID attacker) {
        WarStore.War war = of(owner);
        return war != null && plugin().getConfig().getBoolean("guerres.siege") && war.running(System.currentTimeMillis())
                && war.enemy(owner).equals(attacker);
    }

    public String name(UUID clan) {
        return clans.registry().get(clan).map(Clan::name).orElse("?");
    }

    /** Centre de la zone à tenir, null s'il n'y en a pas encore. */
    public Location zone(WarStore.War war) {
        return zones.get(war.id());
    }

    // ─── Zone à tenir ───────────────────────────────────────────────────

    private void hold(WarStore.War war) {
        Location zone = zones.get(war.id());
        if (zone == null) {
            choose(war);
            return;
        }
        int radius = Math.max(4, plugin().getConfig().getInt("guerres.zone-rayon"));
        Presence.draw(zone, radius, Particle.FLAME);
        Set<UUID> present = Presence.clans(hardcore, clans, zone, radius);
        // Les autres clans ne comptent pas : ni pour tenir la zone, ni pour la bloquer.
        present.removeIf(clan -> !war.involves(clan));
        UUID alone = Presence.alone(present);
        if (alone == null) return;
        int needed = Math.max(5, plugin().getConfig().getInt("guerres.zone-secondes"));
        // Positif pour le premier clan, négatif pour le second : reprendre la zone efface l'avance de l'autre.
        int side = alone.equals(war.first()) ? 1 : -1;
        int now = held.getOrDefault(war.id(), 0);
        now = now * side < 0 ? side : now + side;
        if (Math.abs(now) >= needed) {
            now = 0;
            score(war, alone, 1, "guerre-zone-point", name(alone));
        }
        held.put(war.id(), now);
        for (Player player : zone.getNearbyPlayers(radius)) {
            ActionBar.show(player, messages().get("guerre-zone-tenue", "clan", name(alone), "secondes", needed - Math.abs(now)));
        }
    }

    private void choose(WarStore.War war) {
        World world = SpotFinder.world(World.Environment.NORMAL);
        if (world == null || !searching.add(war.id())) return;
        int max = Math.max(301, plugin().getConfig().getInt("guerres.zone-distance"));
        SpotFinder.search(world, 300, max, 40, SafeSpot::find, at -> {
            searching.remove(war.id());
            if (at == null || of(war.first()) == null) return;
            zones.put(war.id(), at);
            for (UUID clan : List.of(war.first(), war.second())) {
                clans.registry().get(clan).ifPresent(c -> clans.tell(c, messages().get("guerre-zone", "x", at.getBlockX(), "y", at.getBlockY(), "z", at.getBlockZ())));
            }
        });
    }

    /** who : le tueur, ou le clan qui tient la zone. */
    private void score(WarStore.War war, UUID clan, int points, String message, String who) {
        attempts.run(null, () -> {
            WarStore.War scored = war.scored(clan, points);
            store.score(scored);
            wars.replaceAll(w -> w.id() == war.id() ? scored : w);
            plugin().getServer().broadcast(messages().get(message, "joueur", who, "clan1", name(scored.first()),
                    "clan2", name(scored.second()), "points1", scored.firstKills(), "points2", scored.secondKills()));
        });
    }

    // ─── Déroulement ────────────────────────────────────────────────────

    private void tick() {
        long now = System.currentTimeMillis();
        for (WarStore.War war : List.copyOf(wars)) {
            if (now >= war.end()) finish(war, war.winner());
            else if (now >= war.start() && announced.add(war.id())) {
                plugin().getServer().broadcast(messages().get("guerre-debut", "clan1", name(war.first()),
                        "clan2", name(war.second()), "temps", Travel.duration(war.end() - now)));
                for (UUID clan : List.of(war.first(), war.second())) {
                    clans.registry().get(clan).ifPresent(c -> c.members().forEach(m -> {
                        Player player = plugin().getServer().getPlayer(m.id());
                        if (player != null) player.playSound(player.getLocation(), Sound.EVENT_RAID_HORN, 10, 1);
                    }));
                }
            }
            if (war.running(now)) hold(war);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player killer = event.getPlayer().getKiller();
        if (killer == null || wars.isEmpty()) return;
        Clan attacker = clans.registry().of(killer.getUniqueId()).orElse(null);
        Clan victim = clans.registry().of(event.getPlayer().getUniqueId()).orElse(null);
        if (attacker == null || victim == null) return;
        WarStore.War war = of(attacker.id());
        if (war == null || !war.running(System.currentTimeMillis()) || !war.enemy(attacker.id()).equals(victim.id())) return;
        score(war, attacker.id(), Math.max(1, plugin().getConfig().getInt("guerres.points-mort")), "guerre-point", killer.getName());
    }

    /** Un clan dissous ou éteint perd, même avant le début. */
    private void forfeit(UUID clan) {
        offers.values().removeIf(o -> o.from().equals(clan) || o.to().equals(clan));
        WarStore.War war = of(clan);
        if (war != null) finish(war, war.enemy(clan));
    }

    /** "winner" null : égalité, chacun reprend sa mise. */
    private void finish(WarStore.War war, UUID winner) {
        attempts.run(null, () -> {
            store.close(war);
            wars.removeIf(w -> w.id() == war.id());
            announced.remove(war.id());
            zones.remove(war.id());
            held.remove(war.id());
            if (winner == null) {
                pay(war.first(), war.stake(), "guerre nulle");
                pay(war.second(), war.stake(), "guerre nulle");
                plugin().getServer().broadcast(messages().get("guerre-nulle", "clan1", name(war.first()), "clan2", name(war.second())));
                return;
            }
            pay(winner, 2 * war.stake(), "guerre gagnee");
            plugin().getServer().broadcast(messages().get("guerre-fin", "clan", name(winner), "points", war.kills(winner),
                    "contre", war.kills(war.enemy(winner)), "montant", economy.format(2 * war.stake())));
        });
    }

    private void pay(UUID clan, long amount, String reason) throws SQLException {
        if (amount > 0 && clans.registry().get(clan).isPresent()) economy.store().change(clan, amount, reason);
    }

    // ─── /guerre ────────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return false;
        Clan clan = clans.registry().of(player.getUniqueId()).orElse(null);
        if (args.length == 0) {
            list(player);
            return true;
        }
        if (clan == null) {
            say(player, "clan-aucun");
            return true;
        }
        if (clan.member(player.getUniqueId()).orElseThrow().role() != Role.CHEF
                || hardcore.registry().dead(player.getUniqueId()).isPresent()) {
            say(player, "clan-grade");
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "declarer" -> {
                if (args.length != 4) return false;
                declare(player, clan, args);
            }
            case "accepter" -> accept(player, clan);
            case "refuser" -> refuse(player, clan);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void say(Player player, String key, Object... pairs) {
        player.sendMessage(messages().get(key, pairs));
    }

    private void list(Player player) {
        if (wars.isEmpty()) say(player, "guerre-aucune");
        long now = System.currentTimeMillis();
        for (WarStore.War war : wars) {
            if (war.running(now)) {
                say(player, "guerre-en-cours", "clan1", name(war.first()), "clan2", name(war.second()), "points1", war.firstKills(),
                        "points2", war.secondKills(), "temps", Travel.duration(war.end() - now));
            } else {
                say(player, "guerre-prevue", "clan1", name(war.first()), "clan2", name(war.second()),
                        "temps", Travel.duration(Math.max(0, war.start() - now)), "montant", economy.format(war.stake()));
            }
        }
        say(player, "guerre-aide");
    }

    private void declare(Player player, Clan clan, String[] args) {
        Clan enemy = clans.registry().find(args[1]).orElse(null);
        OptionalLong stake = Money.parse(args[2]);
        long delay = Durations.parse(args[3]);
        if (enemy == null || enemy.equals(clan)) say(player, "clan-inconnu");
        else if (clan.allies().contains(enemy.id())) say(player, "guerre-allies");
        else if (of(clan.id()) != null || of(enemy.id()) != null) say(player, "guerre-deja");
        else if (stake.isEmpty()) say(player, "montant-invalide");
        else if (delay < 5 * 60_000 || delay > 7 * 86_400_000L) say(player, "guerre-delai");
        else {
            offers.put(enemy.id(), new Offer(clan.id(), enemy.id(), stake.getAsLong(), delay, System.currentTimeMillis() + 10 * 60_000));
            String text = economy.format(stake.getAsLong());
            clans.tell(enemy, messages().get("guerre-recue", "clan", clan.name(), "montant", text, "temps", Travel.duration(delay)));
            clans.tell(clan, messages().get("guerre-envoyee", "clan", enemy.name(), "montant", text));
        }
    }

    private Offer offer(Player player, Clan clan) {
        Offer offer = offers.remove(clan.id());
        if (offer != null && offer.expires() > System.currentTimeMillis() && clans.registry().get(offer.from()).isPresent()) return offer;
        say(player, "guerre-sans-offre");
        return null;
    }

    private void refuse(Player player, Clan clan) {
        Offer offer = offer(player, clan);
        if (offer != null) plugin().getServer().broadcast(messages().get("guerre-refusee", "clan", clan.name(), "ennemi", name(offer.from())));
    }

    private void accept(Player player, Clan clan) {
        Offer offer = offer(player, clan);
        if (offer == null) return;
        if (of(clan.id()) != null || of(offer.from()) != null) {
            say(player, "guerre-deja");
            return;
        }
        attempts.run(player, () -> {
            Stakes lock = new Stakes(offer.stake());
            if (!lock.take(offer.from())) {
                say(player, "guerre-banque", "clan", name(offer.from()), "montant", economy.format(offer.stake()));
                return;
            }
            if (!lock.take(clan.id())) {
                lock.giveBack();
                say(player, "guerre-banque", "clan", clan.name(), "montant", economy.format(offer.stake()));
                return;
            }
            long start = System.currentTimeMillis() + offer.delay();
            long minutes = Math.max(5, plugin().getConfig().getLong("guerres.duree"));
            try {
                wars.add(store.open(offer.from(), clan.id(), offer.stake(), start, start + minutes * 60_000));
            } catch (SQLException e) {
                lock.giveBack();
                throw e;
            }
            plugin().getServer().broadcast(messages().get("guerre-acceptee", "clan1", name(offer.from()), "clan2", clan.name(),
                    "temps", Travel.duration(offer.delay()), "montant", economy.format(2 * offer.stake())));
        });
    }

    /** Mises prélevées, à rendre si la suite échoue. */
    private final class Stakes {
        private final long stake;
        private final List<UUID> taken = new ArrayList<>();

        Stakes(long stake) {
            this.stake = stake;
        }

        boolean take(UUID clan) throws SQLException {
            if (!economy.store().change(clan, -stake, "mise de guerre")) return false;
            taken.add(clan);
            return true;
        }

        void giveBack() throws SQLException {
            for (UUID clan : taken) economy.store().change(clan, stake, "mise de guerre rendue");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        Stream<String> options = switch (args.length) {
            case 1 -> Stream.of("declarer", "accepter", "refuser");
            case 2 -> args[0].equalsIgnoreCase("declarer") ? clans.registry().all().stream().map(Clan::name) : Stream.empty();
            case 4 -> Stream.of("30m", "2h", "1j");
            default -> Stream.empty();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}

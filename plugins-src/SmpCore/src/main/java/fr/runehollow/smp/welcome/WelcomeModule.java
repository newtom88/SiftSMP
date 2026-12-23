package fr.runehollow.smp.welcome;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.CombatTracker;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Items;
import fr.runehollow.smp.util.Keys;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Arrivée d'un joueur : règles, kit, guide, protection des débutants, spawn et récompense quotidienne. */
public final class WelcomeModule implements Listener, TabExecutor {

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final TeleportModule teleport;
    private final RaceModule races;
    private final ClaimModule claims;
    private final Attempts attempts;
    private final SpawnZone zone;
    private final Newcomers newcomers;
    private final NamespacedKey rules;
    private final NamespacedKey kit;
    private Map<UUID, WelcomeStore.Streak> streaks = new HashMap<>();
    private WelcomeStore store;

    public WelcomeModule(HardcoreModule hardcore, EconomyModule economy, TeleportModule teleport, RaceModule races, ClaimModule claims) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.teleport = teleport;
        this.races = races;
        this.claims = claims;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.zone = new SpawnZone(this);
        this.newcomers = new Newcomers(this);
        this.rules = new NamespacedKey(hardcore.plugin(), "regles");
        this.kit = new NamespacedKey(hardcore.plugin(), "kit");
    }

    public void start() throws Exception {
        store = new WelcomeStore(plugin().getDataFolder().toPath().resolve("accueil.db"));
        streaks = store.streaks();
        int chosen = store.radius();
        zone.radius(chosen >= 0 ? chosen : plugin().getConfig().getInt("spawn.rayon"));
        claims.zone(zone::covers);
        races.before(this::askRules);
        var events = plugin().getServer().getPluginManager();
        combat().truce((attacker, victim) -> newcomers.is(attacker) || newcomers.is(victim) || zone.shelters(attacker));
        for (Listener listener : new Listener[]{this, zone, newcomers}) events.registerEvents(listener, plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::tick, 20, 20);
        Commands.register(plugin(), this, "spawn", "regles", "guide", "recompense");
    }

    public void stop() {
        if (store != null) attempts.run(null, store::close);
    }

    private void tick() {
        if (plugin().getServer().getCurrentTick() / 20 % 3 == 0) zone.sweep();
        for (Player player : plugin().getServer().getOnlinePlayers()) {
            if (player.isDead() || !alive(player) || races.race(player) == null) continue;
            newcomers.tick(player);
            if (!has(player, kit)) welcome(player);
        }
    }

    private boolean alive(Player player) {
        return hardcore.registry().dead(player.getUniqueId()).isEmpty();
    }

    private static boolean has(Player player, NamespacedKey key) {
        return player.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private static void mark(Player player, NamespacedKey key) {
        player.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
    }

    // ─── Règles et kit ──────────────────────────────────────────────────

    /** Avant le choix de la race. Retourne true si le menu des règles vient de s'ouvrir. */
    private boolean askRules(Player player) {
        if (has(player, rules) || plugin().getConfig().getStringList("accueil.regles").isEmpty()) return false;
        rules(player, true);
        return true;
    }

    private void rules(Player player, boolean asking) {
        Menu menu = new Menu(27, asking ? "Bienvenue sur SiftSMP" : "Règles");
        int slot = 10;
        int number = 1;
        for (String rule : plugin().getConfig().getStringList("accueil.regles")) {
            if (slot > 16) break;
            menu.set(slot++, Menu.icon(Material.PAPER, "Règle " + number++, Items.wrap(rule, 38).toArray(String[]::new)));
        }
        if (asking) {
            menu.set(21, Menu.icon(Material.LIME_WOOL, "J'accepte les règles", "Puis tu choisiras ta race"), p -> {
                mark(p, rules);
                p.closeInventory();
            });
            menu.set(23, Menu.icon(Material.RED_WOOL, "Je refuse", "Tu quitteras le serveur"),
                    p -> p.kick(messages().get("accueil-refus")));
        }
        menu.open(player);
    }

    /** Une seule fois par joueur, après le choix de sa race. */
    private void welcome(Player player) {
        mark(player, kit);
        for (ItemStack item : items("accueil.kit")) economy.deliver(player, item);
        plugin().getServer().broadcast(messages().get("accueil-arrivee", "joueur", player.getName()));
        long minutes = (newcomers.left(player) + 59) / 60;
        if (minutes > 0) player.sendMessage(messages().get("debutant-debut", "minutes", minutes));
        player.sendMessage(messages().get("accueil-guide"));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1);
    }

    private List<ItemStack> items(String path) {
        return Items.read(plugin().getConfig().getStringList(path), w -> plugin().getLogger().warning("config.yml, " + path + " : " + w));
    }

    private void guide(Player player) {
        Menu menu = new Menu(45, "Guide de SiftSMP");
        var config = plugin().getConfig();
        int index = 0;
        for (String key : Keys.of(config, "accueil.guide")) {
            if (index >= 21) break;
            String path = "accueil.guide." + key + ".";
            Material icon = Material.matchMaterial(String.valueOf(config.getString(path + "icone")));
            List<String> lore = new ArrayList<>();
            for (String line : config.getStringList(path + "texte")) lore.addAll(Items.wrap(line, 42));
            menu.set(10 + index % 7 + index / 7 * 9, Menu.icon(icon == null || !icon.isItem() ? Material.PAPER : icon,
                    String.valueOf(config.getString(path + "titre")), lore.toArray(String[]::new)));
            index++;
        }
        menu.open(player);
    }

    // ─── Récompense quotidienne ─────────────────────────────────────────

    private static long today() {
        return LocalDate.now(ZONE).toEpochDay();
    }

    private boolean waiting(Player player) {
        WelcomeStore.Streak last = streaks.get(player.getUniqueId());
        return last == null || last.day() < today();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (waiting(event.getPlayer()) && alive(event.getPlayer())) event.getPlayer().sendMessage(messages().get("recompense-attend"));
    }

    private void rewards(Player player) {
        var config = plugin().getConfig();
        WelcomeStore.Streak last = streaks.get(player.getUniqueId());
        boolean waiting = waiting(player);
        int streak = waiting ? WelcomeStore.Streak.next(last, today()) : last.streak();
        int position = (streak - 1) % 7 + 1;
        Menu menu = new Menu(27, "Récompense quotidienne");
        menu.set(4, Menu.icon(Material.CLOCK, "Jours d'affilée : " + (waiting ? streak - 1 : streak),
                "Un jour manqué : retour au jour 1", "Au bout de 7 jours, le cycle recommence"));
        for (int day = 1; day <= 7; day++) {
            String path = "recompenses.jour-" + day + ".";
            List<String> lore = new ArrayList<>();
            if (config.getLong(path + "argent") > 0) lore.add("+ " + economy.format(config.getLong(path + "argent")));
            for (ItemStack item : items(path + "objets")) lore.add("+ " + item.getAmount() + " x " + Items.readable(item.getType()));
            boolean now = day == position && waiting;
            boolean done = day < position || day == position && !waiting;
            if (now) lore.add("Clique pour récupérer");
            menu.set(9 + day, Menu.icon(now ? Material.CHEST : done ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE,
                    "Jour " + day + (done ? " (récupéré)" : ""), lore.toArray(String[]::new)), now ? this::claim : null);
        }
        menu.open(player);
    }

    private void claim(Player player) {
        if (!waiting(player) || !alive(player)) return;
        attempts.run(player, () -> {
            WelcomeStore.Streak next = new WelcomeStore.Streak(player.getUniqueId(), today(),
                    WelcomeStore.Streak.next(streaks.get(player.getUniqueId()), today()));
            // Noté d'abord : une panne ne permet pas de récupérer deux fois.
            store.claim(next);
            streaks.put(player.getUniqueId(), next);
            String path = "recompenses.jour-" + ((next.streak() - 1) % 7 + 1) + ".";
            long money = Math.max(0, plugin().getConfig().getLong(path + "argent"));
            if (money > 0) economy.store().change(player.getUniqueId(), money, "recompense jour " + next.streak());
            for (ItemStack item : items(path + "objets")) economy.deliver(player, item);
            player.sendMessage(messages().get("recompense-prise", "jours", next.streak(), "montant", economy.format(money)));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.2f);
        });
        rewards(player);
    }

    /** Meilleures séries en cours. */
    public List<WelcomeStore.Streak> bestStreaks(int limit) {
        return streaks.values().stream().filter(s -> s.day() >= today() - 1)
                .sorted(Comparator.comparingInt(WelcomeStore.Streak::streak).reversed()).limit(limit).toList();
    }

    // ─── Commandes ──────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("spawn") && args.length == 2 && args[0].equalsIgnoreCase("rayon") && sender.hasPermission("smp.admin")) {
            return radius(sender, args[1]);
        }
        if (!(sender instanceof Player player)) return false;
        switch (command.getName()) {
            case "regles" -> rules(player, false);
            case "guide" -> guide(player);
            case "recompense" -> rewards(player);
            default -> {
                if (args.length == 1 && args[0].equalsIgnoreCase("definir") && player.hasPermission("smp.admin")) {
                    if (!player.getWorld().equals(spawn().getWorld())) return false;
                    player.getWorld().setSpawnLocation(player.getLocation());
                    player.sendMessage(messages().get("spawn-defini", "rayon", zone.radius()));
                } else if (alive(player)) {
                    teleport.warmup().start(player, this::spawn, () -> player.sendMessage(messages().get("spawn-arrive")));
                }
            }
        }
        return true;
    }

    private boolean radius(CommandSender sender, String text) {
        int blocks;
        try {
            blocks = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            return false;
        }
        if (blocks < 0 || blocks > 500) return false;
        attempts.run(sender, () -> {
            store.radius(blocks);
            zone.radius(blocks);
            sender.sendMessage(messages().get("spawn-rayon", "rayon", blocks));
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return command.getName().equals("spawn") && args.length == 1 && sender.hasPermission("smp.admin")
                ? List.of("definir", "rayon") : List.of();
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    public Newcomers newcomers() {
        return newcomers;
    }

    Location spawn() {
        Location at = plugin().getServer().getWorlds().getFirst().getSpawnLocation();
        return new Location(at.getWorld(), at.getBlockX() + 0.5, at.getY(), at.getBlockZ() + 0.5, at.getYaw(), at.getPitch());
    }

    CombatTracker combat() {
        return hardcore.combat();
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}

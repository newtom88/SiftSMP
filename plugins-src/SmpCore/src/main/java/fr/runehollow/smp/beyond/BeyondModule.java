package fr.runehollow.smp.beyond;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.quest.QuestConfig;
import fr.runehollow.smp.quest.QuestConfig.Quest;
import fr.runehollow.smp.quest.QuestConfig.Type;
import fr.runehollow.smp.teleport.SpotFinder;
import fr.runehollow.smp.teleport.Travel;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Commands;
import fr.runehollow.smp.util.Menu;
import fr.runehollow.smp.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.ObjIntConsumer;
import java.util.stream.Stream;

/** Après le dragon : contrats de la semaine, Héraut du Vide, et de quoi dépenser ses Éclats. */
public final class BeyondModule implements TabExecutor {

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");
    private static final int CONTRACTS = 3;
    private static final String TOTEM = "TOTEM_AME";

    /** Objet de la boutique du Vide. material null : le Totem d'âme. */
    private record Ware(Material material, int amount, int price) {
    }

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final JobModule jobs;
    private final Attempts attempts;
    private final Herald herald;
    private final Map<BeyondStore.Contract, Integer> dirty = new HashMap<>();
    private final List<Ware> wares = new ArrayList<>();
    private Map<BeyondStore.Contract, Integer> progress = new HashMap<>();
    private Map<String, Quest> pool = Map.of();
    private ObjIntConsumer<Player> souls = (player, amount) -> { };
    private BeyondStore store;
    private Shards shards;
    private long week;
    private long heraldDay;
    private long warnedDay;

    public BeyondModule(HardcoreModule hardcore, EconomyModule economy, JobModule jobs) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.jobs = jobs;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.herald = new Herald(hardcore, this::reward);
    }

    public void start() throws Exception {
        store = new BeyondStore(plugin().getDataFolder().toPath().resolve("vide.db"));
        shards = new Shards(store, attempts);
        heraldDay = store.herald();
        load();
        turn();
        jobs.onAction((player, source, name, count) -> count(player, Type.valueOf(source.name()), name, count));
        economy.onSale((player, place, count) -> count(player, Type.VENTE, place, count));
        hardcore.onRevive(player -> count(player, Type.RESURRECTION, "JOUEUR", 1));
        plugin().getServer().getPluginManager().registerEvents(herald, plugin());
        var scheduler = plugin().getServer().getScheduler();
        scheduler.runTaskTimer(plugin(), this::tick, 100, 20);
        scheduler.runTaskTimer(plugin(), this::flush, 200, 200);
        Commands.register(plugin(), this, "vide");
    }

    public void stop() {
        herald.clear();
        if (store == null) return;
        flush();
        attempts.run(null, store::close);
    }

    public Shards shards() {
        return shards;
    }

    /** Modules démarrés après celui-ci : la barre d'âme. */
    public void souls(ObjIntConsumer<Player> gain) {
        souls = gain;
    }

    private void load() {
        File file = new File(plugin().getDataFolder(), "vide.yml");
        if (!file.exists()) plugin().saveResource("vide.yml", false);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        pool = QuestConfig.contracts(yaml.getConfigurationSection("contrats"), name -> {
            Material material = Material.getMaterial(name);
            return material != null && jobs.config().hasBlock(material);
        }, text -> plugin().getLogger().warning("vide.yml : " + text));
        for (String line : yaml.getStringList("boutique")) {
            String[] parts = line.trim().split("\\s+");
            Material material = parts.length == 3 ? Material.getMaterial(parts[0]) : null;
            try {
                if (material == null && !parts[0].equals(TOTEM)) throw new IllegalArgumentException();
                wares.add(new Ware(material, Math.clamp(Integer.parseInt(parts[1]), 1, 64), Math.max(1, Integer.parseInt(parts[2]))));
            } catch (RuntimeException e) {
                plugin().getLogger().warning("vide.yml : objet invalide " + line);
            }
        }
    }

    private static World end() {
        return SpotFinder.world(World.Environment.THE_END);
    }

    private static boolean open() {
        return SpotFinder.dragonKilled(end());
    }

    // ─── Contrats ───────────────────────────────────────────────────────

    /** Lundi à minuit, heure de Paris : nouveaux contrats pour tout le monde. */
    private void turn() {
        long now = Weekly.monday(LocalDate.now(ZONE));
        if (now == week) return;
        flush();
        attempts.run(null, () -> {
            progress = store.contracts(now);
            week = now;
        });
    }

    private List<Quest> contracts(UUID player) {
        return Weekly.draw(List.copyOf(pool.keySet()), player, week, CONTRACTS).stream().map(pool::get).toList();
    }

    private int done(UUID player, Quest quest) {
        return progress.getOrDefault(new BeyondStore.Contract(player, week, quest.id()), 0);
    }

    private void count(Player player, Type type, String name, int count) {
        if (!open()) return;
        for (Quest quest : contracts(player.getUniqueId())) {
            if (quest.type() != type || !quest.targets().contains(name)) continue;
            int before = done(player.getUniqueId(), quest);
            if (before >= quest.goal()) continue;
            int after = Math.min(quest.goal(), before + count);
            BeyondStore.Contract key = new BeyondStore.Contract(player.getUniqueId(), week, quest.id());
            progress.put(key, after);
            dirty.put(key, after);
            if (after == quest.goal()) finish(player, quest);
        }
    }

    private void finish(Player player, Quest quest) {
        // Écrit avant de payer : un crash ne doit pas permettre de recommencer.
        if (!flush()) return;
        int gain = Math.max(0, plugin().getConfig().getInt("vide.eclats-contrat"));
        shards.add(player.getUniqueId(), gain);
        attempts.run(player, () -> economy.store().change(player.getUniqueId(), quest.money(), "contrat " + quest.id()));
        player.sendMessage(messages().get("contrat-fini", "contrat", quest.name(), "montant", economy.format(quest.money()), "eclats", gain));
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1);
    }

    private boolean flush() {
        if (dirty.isEmpty()) return true;
        return attempts.run(null, () -> {
            store.contracts(Map.copyOf(dirty));
            dirty.clear();
        });
    }

    // ─── Héraut ─────────────────────────────────────────────────────────

    private DayOfWeek day() {
        return DayOfWeek.of(Math.clamp(plugin().getConfig().getInt("vide.boss.jour"), 1, 7));
    }

    private int hour() {
        return Math.clamp(plugin().getConfig().getInt("vide.boss.heure"), 0, 23);
    }

    private void tick() {
        turn();
        if (!herald.tick()) settle();
        if (herald.present() || !open() || !plugin().getConfig().getBoolean("vide.boss.actif")) return;
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        ZonedDateTime next = Weekly.next(now, day(), hour());
        if (Duration.between(now, next).toMinutes() < 10 && warnedDay != next.toLocalDate().toEpochDay()) {
            warnedDay = next.toLocalDate().toEpochDay();
            plugin().getServer().broadcast(messages().get("heraut-bientot"));
        }
        ZonedDateTime last = Weekly.last(now, day(), hour());
        // La fenêtre permet de le faire revenir si le serveur a redémarré pendant le combat.
        if (Duration.between(last, now).toMinutes() >= Math.max(5, plugin().getConfig().getLong("vide.boss.duree"))
                || heraldDay >= last.toLocalDate().toEpochDay()) return;
        if (SpotFinder.locked(end()) == 0 && !plugin().getServer().getOnlinePlayers().isEmpty() && calm()) herald.appear(end());
    }

    /** Quelqu'un a fait revenir le dragon : un boss à la fois sur cette île. */
    private static boolean calm() {
        var battle = end().getEnderDragonBattle();
        return battle == null || battle.getEnderDragon() == null || battle.getEnderDragon().isDead();
    }

    /** Vaincu ou reparti : il ne reviendra pas avant la semaine prochaine. */
    private void settle() {
        heraldDay = LocalDate.now(ZONE).toEpochDay();
        attempts.run(null, () -> store.herald(heraldDay));
    }

    private void reward(Map<UUID, Double> shares) {
        settle();
        List<String> best = new ArrayList<>();
        for (Map.Entry<UUID, Double> each : shares.entrySet()) {
            // Un seul coup ne donne pas droit au butin.
            if (each.getValue() < 0.03) continue;
            UUID id = each.getKey();
            String name = String.valueOf(Bukkit.getOfflinePlayer(id).getName());
            int gain = 2 + (int) Math.round(6 * each.getValue());
            long money = 1500 + Math.round(4000 * each.getValue());
            shards.add(id, gain);
            // Mort pendant le combat : son compte est vide, mais il touche quand même sa part.
            attempts.run(null, () -> economy.store().change(id, money, "heraut du vide"));
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.sendMessage(messages().get("heraut-butin", "pourcent", Math.round(100 * each.getValue()), "eclats", gain, "montant", economy.format(money)));
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 0.8f);
                if (hardcore.registry().dead(id).isEmpty()) {
                    souls.accept(player, 200);
                    if (best.isEmpty()) economy.deliver(player, new ItemStack(Material.NETHER_STAR));
                }
            }
            if (best.size() < 3) best.add(name + " (" + Math.round(100 * each.getValue()) + " %)");
        }
        plugin().getServer().broadcast(messages().get("heraut-vaincu", "joueurs", best.isEmpty() ? "personne" : String.join(", ", best)));
    }

    // ─── /vide ──────────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && sender.hasPermission("smp.admin")) return admin(sender, args);
        if (!(sender instanceof Player player)) return false;
        menu(player);
        return true;
    }

    private boolean admin(CommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("boss")) {
            if (end() == null || herald.present()) sender.sendMessage(messages().get("heraut-deja"));
            else herald.appear(end());
            return true;
        }
        if (args.length != 3 || !args[0].equalsIgnoreCase("donner")) return false;
        Player target = plugin().getServer().getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(messages().get("joueur-introuvable"));
            return true;
        }
        try {
            shards.add(target.getUniqueId(), Math.clamp(Integer.parseInt(args[2]), -10_000, 10_000));
        } catch (NumberFormatException e) {
            return false;
        }
        sender.sendMessage(messages().get("vide-donne", "joueur", target.getName(), "nombre", shards.of(target.getUniqueId())));
        return true;
    }

    private void menu(Player player) {
        Menu menu = new Menu(45, "Après le dragon");
        if (!open()) {
            menu.set(22, Menu.icon(Material.DRAGON_HEAD, "Le dragon vit encore", "Il faut le vaincre une première fois", "pour ouvrir la suite, pour tout le serveur"));
            menu.open(player);
            return;
        }
        UUID id = player.getUniqueId();
        menu.set(4, Menu.icon(Material.ECHO_SHARD, "Éclats du Vide : " + shards.of(id), "Gagnés avec les contrats et le Héraut", "Gardés après ta mort",
                "Troisième niveau de tes sorts : /esprit"));
        int slot = 11;
        int gain = plugin().getConfig().getInt("vide.eclats-contrat");
        for (Quest quest : contracts(id)) {
            int done = done(id, quest);
            boolean over = done >= quest.goal();
            menu.set(slot, Menu.icon(over ? Material.LIME_DYE : Material.FILLED_MAP, quest.name(), quest.text(), Menu.bar(done, quest.goal()),
                    done + " / " + quest.goal(), "Récompense : " + economy.format(quest.money()) + " et " + gain + " Éclats",
                    over ? "Terminé !" : "Nouveaux contrats chaque lundi"));
            slot += 2;
        }
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        menu.set(30, Menu.icon(Material.WITHER_SKELETON_SKULL, "Héraut du Vide", herald.present() ? "Il est là, sur l'île du dragon !"
                : "Prochaine venue : dans " + Travel.duration(Duration.between(now, Weekly.next(now, day(), hour())).toMillis()),
                "Butin selon les dégâts infligés", "Mourir face à lui est définitif"));
        menu.set(32, Menu.icon(Material.ENDER_CHEST, "Boutique du Vide", "Dépenser tes Éclats", "Clique pour ouvrir"), this::shop);
        menu.open(player);
    }

    private void shop(Player player) {
        if (!open()) return;
        Menu menu = new Menu(36, "Boutique du Vide");
        int slot = 10;
        for (Ware ware : wares) {
            if (slot > 25) break;
            if (slot == 17) slot = 19;
            ItemStack shown = Menu.icon(ware.material() == null ? Material.OMINOUS_TRIAL_KEY : ware.material(), ware.material() == null ? "Totem d'âme" : null,
                    "Prix : " + ware.price() + " Éclats", "Clique pour acheter");
            shown.setAmount(Math.min(ware.amount(), shown.getMaxStackSize()));
            menu.set(slot++, shown, p -> buy(p, ware));
        }
        menu.set(4, Menu.icon(Material.ECHO_SHARD, "Éclats du Vide : " + shards.of(player.getUniqueId())));
        menu.set(31, Menu.icon(Material.ARROW, "Retour"), this::menu);
        menu.open(player);
    }

    private void buy(Player player, Ware ware) {
        if (hardcore.registry().dead(player.getUniqueId()).isPresent()) return;
        if (!shards.spend(player.getUniqueId(), ware.price())) {
            player.sendMessage(messages().get("vide-manque"));
            return;
        }
        if (ware.material() == null) {
            for (int i = 0; i < ware.amount(); i++) economy.deliver(player, hardcore.totem().create(1));
        } else {
            int stack = ware.material().getMaxStackSize();
            for (int left = ware.amount(); left > 0; left -= stack) economy.deliver(player, new ItemStack(ware.material(), Math.min(left, stack)));
        }
        player.playSound(player.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.8f, 1.2f);
        shop(player);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smp.admin")) return List.of();
        Stream<String> options = args.length == 1 ? Stream.of("boss", "donner")
                : args.length == 2 ? plugin().getServer().getOnlinePlayers().stream().map(Player::getName) : Stream.empty();
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }

    private JavaPlugin plugin() {
        return hardcore.plugin();
    }

    private Messages messages() {
        return hardcore.messages();
    }
}

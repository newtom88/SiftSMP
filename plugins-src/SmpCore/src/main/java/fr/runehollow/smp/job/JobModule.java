package fr.runehollow.smp.job;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import fr.runehollow.smp.util.ActionBar;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Métiers à la Paladium : XP par action, paliers à récompenses et déblocages, quêtes du jour. */
public final class JobModule implements Listener {

    /** Prévenu de chaque action suivie, même sans rapport avec un métier. */
    @FunctionalInterface
    public interface ActionHook {
        void done(Player player, JobConfig.Source source, String name, int count);
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");
    private static final int QUESTS = 3;
    /** À augmenter quand un nouveau metiers/*.yml doit remplacer celui du serveur. */
    private static final int FILE_VERSION = 2;

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final Attempts attempts;
    private final Workshop workshop;
    private final Enchanter enchanter;
    private final EnchantMenu enchantMenu = new EnchantMenu(this);
    private final JobMenu menu = new JobMenu(this);
    private final List<ActionHook> hooks = new ArrayList<>();
    private JobStore store;
    /** XP gagnée pendant ce tick, en centièmes, pas encore affichée. */
    private final Map<UUID, Map<Job, Long>> gains = new HashMap<>();
    private JobBook book;
    private JobConfig config;

    public JobModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
        this.workshop = new Workshop(hardcore.plugin());
        this.enchanter = new Enchanter(hardcore.plugin());
    }

    public void start() throws Exception {
        store = new JobStore(plugin().getDataFolder().toPath().resolve("progression.db"));
        book = new JobBook(store);
        reload();
        workshop.registerRecipes();

        PlacedBlocks placed = new PlacedBlocks(plugin());
        FieldWork work = new FieldWork(plugin());
        EnchantListener enchants = new EnchantListener(this, placed, work);
        for (Listener listener : new Listener[]{this, new JobListener(this, placed), new ToolListener(this, placed, work), enchants}) {
            plugin().getServer().getPluginManager().registerEvents(listener, plugin());
        }
        // Une écriture toutes les 10 secondes au lieu d'une par bloc cassé.
        plugin().getServer().getScheduler().runTaskTimer(plugin(), () -> attempts.run(null, book::flush), 200, 200);
        plugin().getServer().getScheduler().runTaskTimer(plugin(),
                () -> plugin().getServer().getOnlinePlayers().forEach(enchants::mend), 200, 200);
        JobCommands commands = new JobCommands(this, menu);
        for (String name : new String[]{"metier", "enchants"}) {
            var command = plugin().getCommand(name);
            if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : " + name);
            command.setExecutor(commands);
            command.setTabCompleter(commands);
        }
    }

    public void stop() {
        if (store == null) return;
        if (book != null) attempts.run(null, book::flush);
        attempts.run(null, store::close);
    }

    void reload() {
        config = JobConfig.read(job -> {
            String path = "metiers/" + job.key() + ".yml";
            File file = new File(plugin().getDataFolder(), path);
            if (!file.exists()) plugin().saveResource(path, false);
            YamlConfiguration current = YamlConfiguration.loadConfiguration(file);
            if (current.getInt("version", 1) >= FILE_VERSION) return current;
            // Fichier d'un ancien système : mis de côté, jamais effacé.
            File old = new File(file.getPath() + ".ancien");
            if ((old.exists() && !old.delete()) || !file.renameTo(old)) {
                plugin().getLogger().warning(path + " est trop ancien et n'a pas pu être remplacé.");
                return current;
            }
            plugin().getLogger().info(path + " remplacé par la nouvelle version (ancien : " + old.getName() + ").");
            plugin().saveResource(path, false);
            return YamlConfiguration.loadConfiguration(file);
        }, plugin().getLogger()::warning);
    }

    public void onAction(ActionHook hook) {
        hooks.add(hook);
    }

    public void openQuests(Player player) {
        menu.quests(player);
    }

    // ─── XP ─────────────────────────────────────────────────────────────

    /** Compte une action : XP si elle est débloquée, et avancement des quêtes. */
    void earn(Player player, JobConfig.Source source, String name, int count) {
        if (count < 1) return;
        hooks.forEach(hook -> hook.done(player, source, name, count));
        for (Job job : Job.values()) {
            JobConfig.Action action = config.action(job, source, name);
            if (action == null || book.level(player.getUniqueId(), job) < action.level()) continue;
            addXp(player, job, (long) action.xp() * count);
            advanceQuests(player, job, source, name, count);
        }
    }

    /** Bonus en % : assiduité aux quêtes, plus 10 pour un Humain. */
    int bonus(Player player) {
        return today(player).bonus() + (races.race(player) == Race.HUMAIN ? 10 : 0) + races.skills().jobBonus(player);
    }

    private void addXp(Player player, Job job, long points) {
        UUID id = player.getUniqueId();
        long before = book.xp(id, job);
        long after = book.addXp(id, job, points * (100 + bonus(player)));
        if (after == before) return;
        int from = Levels.level(before);
        int to = Levels.level(after);
        announce(player, job, after - before);
        for (int level = from + 1; level <= to; level++) reward(player, job, level);
    }

    /** Un marteau casse plusieurs blocs d'un coup : un seul message, avec le total, au lieu de celui du dernier bloc. */
    private void announce(Player player, Job job, long gained) {
        Map<Job, Long> sums = gains.computeIfAbsent(player.getUniqueId(), id -> new EnumMap<>(Job.class));
        if (sums.isEmpty()) plugin().getServer().getScheduler().runTask(plugin(), () -> {
            gains.remove(player.getUniqueId());
            sums.forEach((each, total) -> {
                long xp = book.xp(player.getUniqueId(), each);
                ActionBar.show(player, messages().get("metier-gain", "metier", each.label(), "xp", total / 100,
                        "niveau", Levels.level(xp), "pourcent", Levels.percent(xp)));
            });
        });
        sums.merge(job, gained, Long::sum);
    }

    private void reward(Player player, Job job, int level) {
        JobConfig.Tier tier = config.tiers(job).get(level);
        long money = tier == null ? 0 : tier.money();
        player.sendMessage(messages().get("metier-niveau", "metier", job.label(), "niveau", level, "montant", economy.format(money)));
        if (level % 5 == 0) {
            plugin().getServer().broadcast(messages().get("metier-palier", "joueur", player.getName(),
                    "metier", job.label(), "niveau", level));
        }
        if (tier == null) return;
        if (money > 0) {
            attempts.run(player, () -> economy.store().change(player.getUniqueId(), money, "metier " + job.key() + " " + level));
        }
        tier.items().forEach((material, amount) -> {
            for (int left = amount; left > 0; left -= material.getMaxStackSize()) {
                economy.deliver(player, new ItemStack(material, Math.min(left, material.getMaxStackSize())));
            }
        });
        for (String unlock : tier.unlocks()) {
            CustomItem item = CustomItem.parse(unlock).orElse(null);
            if (item != null) player.discoverRecipe(workshop.recipe(item));
            player.sendMessage(messages().get("metier-debloque", "objet", item == null
                    ? net.kyori.adventure.text.Component.translatable(org.bukkit.Material.valueOf(unlock).translationKey())
                    : item.label()));
        }
    }

    boolean unlocked(Player player, String name) {
        JobConfig.Lock lock = config.lock(name);
        return lock == null || book.level(player.getUniqueId(), lock.job()) >= lock.level();
    }

    // ─── Quêtes du jour ─────────────────────────────────────────────────

    /** Quêtes d'aujourd'hui, tirées si besoin. Les jours changent à minuit, heure de Paris. */
    DailyQuests today(Player player) {
        UUID id = player.getUniqueId();
        long day = LocalDate.now(ZONE).toEpochDay();
        DailyQuests current = book.day(id);
        if (current != null && current.day() == day) return current;
        DailyQuests next = new DailyQuests(day, current == null ? 0 : current.bonusOn(day), draw(id));
        book.setDay(id, next);
        return next;
    }

    /** Une quête dans trois métiers différents tant que c'est possible, toutes à la portée du joueur. */
    private List<DailyQuests.Entry> draw(UUID id) {
        List<DailyQuests.Entry> first = new ArrayList<>();
        List<DailyQuests.Entry> spare = new ArrayList<>();
        List<Job> jobs = new ArrayList<>(List.of(Job.values()));
        Collections.shuffle(jobs);
        for (Job job : jobs) {
            List<JobConfig.Quest> pool = new ArrayList<>(config.quests(job).values().stream()
                    .filter(q -> q.level() <= book.level(id, job)).toList());
            Collections.shuffle(pool);
            for (int i = 0; i < pool.size(); i++) {
                (i == 0 ? first : spare).add(new DailyQuests.Entry(job, pool.get(i).id(), 0, pool.get(i).goal()));
            }
        }
        Collections.shuffle(spare);
        first.addAll(spare);
        return first.subList(0, Math.min(QUESTS, first.size()));
    }

    private void advanceQuests(Player player, Job job, JobConfig.Source source, String name, int count) {
        DailyQuests day = today(player);
        for (int slot = 0; slot < day.entries().size(); slot++) {
            DailyQuests.Entry entry = day.entries().get(slot);
            JobConfig.Quest quest = config.quests(entry.job()).get(entry.quest());
            if (entry.done() || entry.job() != job || quest == null || quest.source() != source
                    || !quest.targets().contains(name)) continue;
            DailyQuests next = day.advance(slot, count, Math.max(0, plugin().getConfig().getInt("metiers.assiduite-max")));
            book.setDay(player.getUniqueId(), next);
            day = next;
            if (next.entries().get(slot).done()) finish(player, job, quest, next);
        }
    }

    private void finish(Player player, Job job, JobConfig.Quest quest, DailyQuests day) {
        long money = questMoney(player, job);
        attempts.run(player, () -> economy.store().change(player.getUniqueId(), money, "quete " + quest.id()));
        player.sendMessage(messages().get("metier-quete-finie", "quete", quest.name(),
                "xp", questXp(player, job), "montant", economy.format(money)));
        if (day.complete()) player.sendMessage(messages().get("metier-quetes-toutes", "bonus", day.bonus()));
        addXp(player, job, questXp(player, job));
    }

    long questXp(Player player, Job job) {
        int percent = Math.clamp(plugin().getConfig().getInt("metiers.quete-xp"), 0, 100);
        return Levels.need(book.level(player.getUniqueId(), job)) * percent / 100;
    }

    long questMoney(Player player, Job job) {
        return Math.max(0, plugin().getConfig().getLong("metiers.quete-argent")) * book.level(player.getUniqueId(), job);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        DailyQuests day = today(event.getPlayer());
        long left = day.entries().stream().filter(e -> !e.done()).count();
        if (left > 0) event.getPlayer().sendMessage(messages().get("metier-quetes-reste", "nombre", left));
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    public JobBook book() {
        return book;
    }

    public JobConfig config() {
        return config;
    }

    Enchanter enchanter() {
        return enchanter;
    }

    EnchantMenu enchantMenu() {
        return enchantMenu;
    }

    Attempts attempts() {
        return attempts;
    }

    /** L'objet maison correspondant, ou null. */
    public CustomItem identify(ItemStack item) {
        return workshop.identify(item);
    }

    Workshop workshop() {
        return workshop;
    }

    EconomyModule economy() {
        return economy;
    }

    public JavaPlugin plugin() {
        return hardcore.plugin();
    }

    public Messages messages() {
        return hardcore.messages();
    }
}

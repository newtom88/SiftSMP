package fr.runehollow.smp.quest;

import fr.runehollow.smp.claim.ClaimModule;
import fr.runehollow.smp.clan.Clan;
import fr.runehollow.smp.clan.ClanModule;
import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.job.Job;
import fr.runehollow.smp.job.JobModule;
import fr.runehollow.smp.quest.QuestConfig.Quest;
import fr.runehollow.smp.quest.QuestConfig.Type;
import fr.runehollow.smp.teleport.TeleportModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Histoire en chapitres et objectif de clan de la semaine. */
public final class QuestModule {

    private static final ZoneId ZONE = ZoneId.of("Europe/Paris");

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final TeleportModule teleport;
    private final ClanModule clans;
    private final ClaimModule claims;
    private final JobModule jobs;
    private final Attempts attempts;
    private QuestStore store;
    private QuestBook book;
    private QuestConfig config;

    public QuestModule(HardcoreModule hardcore, EconomyModule economy, TeleportModule teleport,
                       ClanModule clans, ClaimModule claims, JobModule jobs) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.teleport = teleport;
        this.clans = clans;
        this.claims = claims;
        this.jobs = jobs;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        store = new QuestStore(plugin().getDataFolder().toPath().resolve("quetes.db"));
        book = new QuestBook(store);
        reload();

        jobs.onAction((player, source, name, count) -> count(player, Type.valueOf(source.name()), name, count));
        economy.onSale((player, place, count) -> count(player, Type.VENTE, place, count));
        hardcore.onRevive(player -> count(player, Type.RESURRECTION, "JOUEUR", 1));
        clans.onGone(clan -> attempts.run(null, () -> book.forgetClan(clan)));

        var scheduler = plugin().getServer().getScheduler();
        scheduler.runTaskTimer(plugin(), () -> attempts.run(null, book::flush), 210, 200);
        scheduler.runTaskTimer(plugin(), () -> plugin().getServer().getOnlinePlayers().forEach(this::watch), 60, 40);
        QuestCommands commands = new QuestCommands(this);
        var command = plugin().getCommand("quetes");
        if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : quetes");
        command.setExecutor(commands);
        command.setTabCompleter(commands);
    }

    public void stop() {
        if (store == null) return;
        if (book != null) attempts.run(null, book::flush);
        attempts.run(null, store::close);
    }

    void reload() {
        File file = new File(plugin().getDataFolder(), "quetes.yml");
        if (!file.exists()) plugin().saveResource("quetes.yml", false);
        config = QuestConfig.read(YamlConfiguration.loadConfiguration(file), name -> {
            Material material = Material.getMaterial(name);
            return material != null && jobs.config().hasBlock(material);
        }, plugin().getLogger()::warning);
        for (QuestConfig.Chapter chapter : config.chapters().values()) {
            for (Quest quest : chapter.quests()) {
                if (quest.type() == Type.PROGRES && advancement(quest.targets().getFirst()) == null) {
                    plugin().getLogger().warning("quetes.yml : progrès inconnu " + quest.targets().getFirst());
                }
            }
        }
    }

    private Advancement advancement(String name) {
        NamespacedKey key = NamespacedKey.fromString(name.contains(":") ? name : "minecraft:" + name);
        return key == null ? null : plugin().getServer().getAdvancement(key);
    }

    // ─── Avancement ─────────────────────────────────────────────────────

    /** Une action vient d'avoir lieu. */
    private void count(Player player, Type type, String name, int count) {
        for (Quest quest : book.active(player.getUniqueId(), config)) {
            if (quest.type() == type && quest.targets().contains(name)
                    && book.add(player.getUniqueId(), quest, count)) finish(player, quest);
        }
        Clan clan = clans.registry().of(player.getUniqueId()).orElse(null);
        if (clan == null) return;
        QuestStore.Week week = week(clan);
        Quest goal = week == null ? null : config.clan().get(week.quest());
        if (goal == null || week.done() || goal.type() != type || !goal.targets().contains(name)) return;
        QuestStore.Week next = week.add(count);
        book.setWeek(clan.id(), next);
        if (next.done()) finishWeek(clan, goal, next);
    }

    /** Quêtes qui dépendent d'une situation : elles valident aussi ce qui a été fait avant. */
    private void watch(Player player) {
        if (player.isDead()) return;
        for (Quest quest : book.active(player.getUniqueId(), config)) {
            if (!quest.type().watched()) continue;
            attempts.run(null, () -> {
                long value = 0;
                for (String target : quest.targets()) value = Math.max(value, value(player, quest.type(), target));
                if (book.set(player.getUniqueId(), quest, (int) Math.min(Integer.MAX_VALUE, value))) finish(player, quest);
            });
        }
    }

    private long value(Player player, Type type, String target) throws SQLException {
        UUID id = player.getUniqueId();
        if (type == Type.PROGRES) {
            Advancement advancement = advancement(target);
            return advancement != null && player.getAdvancementProgress(advancement).isDone() ? 1 : 0;
        }
        return switch (target) {
            case "CLAN" -> clans.registry().of(id).isPresent() ? 1 : 0;
            case "CLAIM" -> clans.registry().of(id).map(clan -> claims.count(clan.id())).orElse(0);
            case "HOME" -> teleport.store().homes(id).size();
            case "ARGENT" -> economy.store().balance(id);
            case "NIVEAU" -> {
                int best = 0;
                for (Job job : Job.values()) best = Math.max(best, jobs.book().level(id, job));
                yield best;
            }
            default -> 0;
        };
    }

    /** Prend dans l'inventaire ce que demande la quête. Un don partiel est gardé. */
    void deliver(Player player, Quest quest) {
        UUID id = player.getUniqueId();
        if (!book.active(id, config).contains(quest) || quest.type() != Type.LIVRAISON) return;
        int missing = quest.goal() - book.progress(id, quest);
        int given = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int slot = 0; slot < contents.length && given < missing; slot++) {
            ItemStack item = contents[slot];
            // Objets neufs seulement : jamais un objet nommé ou enchanté par erreur.
            if (item == null || !quest.targets().contains(item.getType().name())
                    || !item.isSimilar(new ItemStack(item.getType()))) continue;
            int taken = Math.min(missing - given, item.getAmount());
            given += taken;
            item.setAmount(item.getAmount() - taken);
            contents[slot] = item.getAmount() == 0 ? null : item;
        }
        if (given == 0) {
            player.sendMessage(messages().get("quete-rien-a-donner"));
            return;
        }
        player.getInventory().setStorageContents(contents);
        player.sendMessage(messages().get("quete-don", "nombre", given));
        if (book.add(id, quest, given)) finish(player, quest);
        attempts.run(null, book::flush);
        player.saveData();
    }

    /** La quête est déjà marquée finie : la récompense ne peut pas être donnée deux fois. */
    void finish(Player player, Quest quest) {
        // Écrit tout de suite, avant de payer : un crash ne doit pas permettre de recommencer.
        if (!attempts.run(player, book::flush)) return;
        if (quest.money() > 0) {
            attempts.run(player, () -> economy.store().change(player.getUniqueId(), quest.money(), "histoire " + quest.id()));
        }
        quest.items().forEach((material, amount) -> {
            for (int left = amount; left > 0; left -= material.getMaxStackSize()) {
                economy.deliver(player, new ItemStack(material, Math.min(left, material.getMaxStackSize())));
            }
        });
        player.sendMessage(messages().get("quete-finie", "quete", quest.name(), "montant", economy.format(quest.money())));
        player.playSound(Sound.sound(Key.key("entity.player.levelup"), Sound.Source.MASTER, 0.7f, 1.2f));
        for (QuestConfig.Chapter chapter : config.chapters().values()) {
            if (!chapter.quests().contains(quest)) continue;
            Quest next = book.current(player.getUniqueId(), config, chapter);
            if (next != null) {
                player.sendMessage(messages().get("quete-suivante", "quete", next.name(), "texte", next.text()));
            } else {
                plugin().getServer().broadcast(messages().get("quete-chapitre", "joueur", player.getName(), "chapitre", chapter.name()));
            }
        }
    }

    // ─── Clan ───────────────────────────────────────────────────────────

    /** Objectif de la semaine, tiré si besoin. Change le lundi à minuit, heure de Paris. */
    QuestStore.Week week(Clan clan) {
        long monday = LocalDate.now(ZONE).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay();
        QuestStore.Week current = book.week(clan.id());
        if (current != null && current.week() == monday) return current;
        List<Quest> pool = new ArrayList<>(config.clan().values());
        // Pas deux fois de suite le même, quand il y a le choix.
        if (current != null && pool.size() > 1) pool.removeIf(q -> q.id().equals(current.quest()));
        if (pool.isEmpty()) return null;
        Quest quest = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        int members = (int) Math.max(1, clan.living(id -> hardcore.registry().dead(id).isEmpty()));
        QuestStore.Week next = new QuestStore.Week(monday, quest.id(), 0, quest.goal() * members, quest.money() * members);
        book.setWeek(clan.id(), next);
        return next;
    }

    private void finishWeek(Clan clan, Quest quest, QuestStore.Week week) {
        if (!attempts.run(null, book::flush)) return;
        attempts.run(null, () -> economy.store().change(clan.id(), week.money(), "objectif clan " + quest.id()));
        clans.tell(clan, messages().get("quete-clan-finie", "quete", quest.name(), "montant", economy.format(week.money())));
    }

    // ─── Accès ──────────────────────────────────────────────────────────

    QuestConfig config() {
        return config;
    }

    QuestBook book() {
        return book;
    }

    EconomyModule economy() {
        return economy;
    }

    ClanModule clans() {
        return clans;
    }

    JobModule jobs() {
        return jobs;
    }

    JavaPlugin plugin() {
        return hardcore.plugin();
    }

    Messages messages() {
        return hardcore.messages();
    }
}

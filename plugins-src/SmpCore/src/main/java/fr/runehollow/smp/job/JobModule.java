package fr.runehollow.smp.job;

import fr.runehollow.smp.economy.EconomyModule;
import fr.runehollow.smp.hardcore.HardcoreModule;
import fr.runehollow.smp.race.Race;
import fr.runehollow.smp.race.RaceModule;
import fr.runehollow.smp.util.Attempts;
import fr.runehollow.smp.util.Messages;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Métiers : XP, niveaux, salaire et bonus. */
public final class JobModule {

    private final HardcoreModule hardcore;
    private final EconomyModule economy;
    private final RaceModule races;
    private final Attempts attempts;
    /** Salaire pas encore versé, en millièmes. */
    private final Map<UUID, Long> wages = new HashMap<>();
    private JobStore store;
    private JobBook book;
    private Rewards rewards;

    public JobModule(HardcoreModule hardcore, EconomyModule economy, RaceModule races) {
        this.hardcore = hardcore;
        this.economy = economy;
        this.races = races;
        this.attempts = new Attempts(hardcore.plugin(), hardcore.messages());
    }

    public void start() throws Exception {
        store = new JobStore(plugin().getDataFolder().toPath().resolve("metiers.db"));
        book = new JobBook(store);
        reload();
        // L'argent disparaît à la mort, y compris le salaire en attente.
        hardcore.onDeath(wages::remove);

        plugin().getServer().getPluginManager().registerEvents(new JobListener(this, new PlacedBlocks(plugin())), plugin());
        plugin().getServer().getScheduler().runTaskTimer(plugin(), this::flush, 200, 200);
        JobCommands commands = new JobCommands(this);
        var command = plugin().getCommand("metier");
        if (command == null) throw new IllegalStateException("Commande absente de plugin.yml : metier");
        command.setExecutor(commands);
        command.setTabCompleter(commands);
    }

    /** À appeler avant l'arrêt de l'économie, pour verser les derniers salaires. */
    public void stop() {
        if (store == null) return;
        flush();
        attempts.run(null, store::close);
    }

    void reload() {
        File file = new File(plugin().getDataFolder(), "metiers.yml");
        if (!file.exists()) plugin().saveResource("metiers.yml", false);
        rewards = Rewards.read(YamlConfiguration.loadConfiguration(file), plugin().getLogger()::warning);
    }

    /** Toutes les 10 secondes : une seule écriture au lieu d'une par bloc cassé. */
    private void flush() {
        attempts.run(null, book::flush);
        for (UUID id : new ArrayList<>(wages.keySet())) {
            long whole = wages.get(id) / 1000;
            if (whole == 0) continue;
            attempts.run(null, () -> {
                if (economy.store().change(id, whole, "metiers")) wages.merge(id, -whole * 1000, Long::sum);
            });
        }
    }

    /** Verse XP et salaire pour chaque métier actif concerné. Retourne ces métiers. */
    List<Job> earn(Player player, Rewards.Source source, String name, int count) {
        List<Job> paid = new ArrayList<>();
        UUID id = player.getUniqueId();
        for (Job job : book.active(id)) {
            Rewards.Reward reward = rewards.get(job, source, name);
            if (reward == null || count < 1) continue;
            paid.add(job);
            long before = book.get(id, job).xp();
            int level = Levels.level(before);
            // 10 dixièmes par point d'XP, 11 pour un Humain (+10 %).
            long after = book.addXp(id, job, (long) reward.xp() * count * (races.race(player) == Race.HUMAIN ? 11 : 10));
            long money = Levels.pay(reward.money() * count, level);
            if (money > 0) wages.merge(id, money, Long::sum);
            player.sendActionBar(messages().get("metier-gain", "metier", job.label(),
                    "xp", (after - before) / 10, "niveau", Levels.level(after), "pourcent", Levels.percent(after),
                    "montant", economy.formatUnit(money)));
            if (Levels.level(after) > level) levelUp(player, job, level, Levels.level(after));
        }
        return paid;
    }

    private void levelUp(Player player, Job job, int from, int to) {
        long bonus = 0;
        for (int level = from + 1; level <= to; level++) {
            bonus += level * Math.max(0, plugin().getConfig().getLong("metiers.prime-par-niveau"));
        }
        long total = bonus;
        attempts.run(player, () -> economy.store().change(player.getUniqueId(), total, "niveau " + job.key() + " " + to));
        player.sendMessage(messages().get("metier-niveau", "metier", job.label(), "niveau", to, "montant", economy.format(total)));
        // Les paliers de 10 sont annoncés à tous.
        if (to / 10 > from / 10) {
            plugin().getServer().broadcast(messages().get("metier-palier", "joueur", player.getName(),
                    "metier", job.label(), "niveau", to));
        }
    }

    public JobBook book() {
        return book;
    }

    Rewards rewards() {
        return rewards;
    }

    EconomyModule economy() {
        return economy;
    }

    Attempts attempts() {
        return attempts;
    }

    public JavaPlugin plugin() {
        return hardcore.plugin();
    }

    public Messages messages() {
        return hardcore.messages();
    }
}

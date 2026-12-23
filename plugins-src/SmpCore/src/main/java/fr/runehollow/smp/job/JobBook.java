package fr.runehollow.smp.job;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Niveaux et quêtes de tous les joueurs. L'XP arrive plusieurs fois par seconde : tout reste
 * en mémoire et s'écrit par lots avec flush().
 */
public final class JobBook {

    private record Key(UUID player, Job job) {
    }

    private final JobStore store;
    private final Map<UUID, Map<Job, Long>> xp = new HashMap<>();
    private final Map<UUID, DailyQuests> days;
    private final Set<Key> dirty = new HashSet<>();
    private final Set<UUID> dirtyDays = new HashSet<>();

    public JobBook(JobStore store) throws SQLException {
        this.store = store;
        for (JobStore.Row row : store.levels()) set(row.player(), row.job(), row.xp());
        this.days = store.days();
        dirty.clear();
    }

    private void set(UUID player, Job job, long value) {
        xp.computeIfAbsent(player, id -> new EnumMap<>(Job.class)).put(job, value);
        dirty.add(new Key(player, job));
    }

    public long xp(UUID player, Job job) {
        return xp.getOrDefault(player, Map.of()).getOrDefault(job, 0L);
    }

    public int level(UUID player, Job job) {
        return Levels.level(xp(player, job));
    }

    /** Ajoute de l'XP en centièmes, sans dépasser le niveau maximum. Retourne le nouveau total. */
    public long addXp(UUID player, Job job, long hundredths) {
        long value = Math.min(Levels.total(Levels.MAX), xp(player, job) + Math.max(0, hundredths));
        set(player, job, value);
        return value;
    }

    public void setLevel(UUID player, Job job, int level) {
        set(player, job, Levels.total(level));
    }

    /** null si le joueur n'a jamais eu de quêtes. */
    public DailyQuests day(UUID player) {
        return days.get(player);
    }

    public void setDay(UUID player, DailyQuests day) {
        days.put(player, day);
        dirtyDays.add(player);
    }

    public List<JobStore.Row> top(Job job, int limit) {
        return xp.entrySet().stream().map(e -> new JobStore.Row(e.getKey(), job, e.getValue().getOrDefault(job, 0L)))
                .filter(r -> r.xp() > 0).sorted((a, b) -> Long.compare(b.xp(), a.xp())).limit(limit).toList();
    }

    /** Joueur -> somme de ses niveaux de métier, du plus haut au plus bas. */
    public List<Map.Entry<UUID, Integer>> totals(int limit) {
        Map<UUID, Integer> totals = new HashMap<>();
        xp.forEach((id, jobs) -> totals.put(id, jobs.values().stream().mapToInt(Levels::level).sum()));
        return totals.entrySet().stream().sorted(Map.Entry.<UUID, Integer>comparingByValue().reversed()).limit(limit).toList();
    }

    public void flush() throws SQLException {
        if (dirty.isEmpty() && dirtyDays.isEmpty()) return;
        List<JobStore.Row> rows = new ArrayList<>();
        for (Key key : dirty) rows.add(new JobStore.Row(key.player(), key.job(), xp(key.player(), key.job())));
        Map<UUID, DailyQuests> changed = new HashMap<>();
        for (UUID id : dirtyDays) changed.put(id, days.get(id));
        store.save(rows, changed);
        dirty.clear();
        dirtyDays.clear();
    }
}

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
 * Métiers de tous les joueurs. Les gains arrivent plusieurs fois par seconde : ils restent
 * en mémoire et sont écrits par lots avec flush(). Les choix sont écrits tout de suite.
 */
public final class JobBook {

    private record Key(UUID player, Job job) {
    }

    private final JobStore store;
    private final Map<UUID, Map<Job, JobStore.Row>> rows = new HashMap<>();
    private final Set<Key> dirty = new HashSet<>();

    public JobBook(JobStore store) throws SQLException {
        this.store = store;
        for (JobStore.Row row : store.all()) put(row);
    }

    private void put(JobStore.Row row) {
        rows.computeIfAbsent(row.player(), id -> new EnumMap<>(Job.class)).put(row.job(), row);
    }

    public JobStore.Row get(UUID player, Job job) {
        JobStore.Row row = rows.getOrDefault(player, Map.of()).get(job);
        return row != null ? row : new JobStore.Row(player, job, 0, false, 0);
    }

    public List<Job> active(UUID player) {
        return rows.getOrDefault(player, Map.of()).values().stream().filter(JobStore.Row::active)
                .map(JobStore.Row::job).toList();
    }

    /** Niveau, ou 0 si le joueur n'exerce pas ce métier. */
    public int activeLevel(UUID player, Job job) {
        JobStore.Row row = get(player, job);
        return row.active() ? Levels.level(row.xp()) : 0;
    }

    public void setActive(UUID player, Job job, boolean active, long now) throws SQLException {
        JobStore.Row old = get(player, job);
        JobStore.Row row = new JobStore.Row(player, job, old.xp(), active, active ? now : old.joinedAt());
        store.save(List.of(row));
        put(row);
        dirty.remove(new Key(player, job));
    }

    /** Ajoute de l'XP en dixièmes, sans dépasser le niveau maximum. Retourne le nouveau total. */
    public long addXp(UUID player, Job job, long tenths) {
        JobStore.Row old = get(player, job);
        long xp = Math.min(Levels.total(Levels.MAX), old.xp() + Math.max(0, tenths));
        put(new JobStore.Row(player, job, xp, old.active(), old.joinedAt()));
        dirty.add(new Key(player, job));
        return xp;
    }

    public void setLevel(UUID player, Job job, int level) {
        JobStore.Row old = get(player, job);
        put(new JobStore.Row(player, job, Levels.total(level), old.active(), old.joinedAt()));
        dirty.add(new Key(player, job));
    }

    public List<JobStore.Row> top(Job job, int limit) {
        return rows.values().stream().map(jobs -> jobs.get(job)).filter(r -> r != null && r.xp() > 0)
                .sorted((a, b) -> Long.compare(b.xp(), a.xp())).limit(limit).toList();
    }

    public void flush() throws SQLException {
        if (dirty.isEmpty()) return;
        List<JobStore.Row> changed = new ArrayList<>();
        for (Key key : dirty) changed.add(get(key.player(), key.job()));
        store.save(changed);
        dirty.clear();
    }
}

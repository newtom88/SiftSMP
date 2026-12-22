package fr.runehollow.smp.job;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class JobStore extends SqliteStore {

    public record Row(UUID player, Job job, long xp) {
    }

    public JobStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "levels (uuid TEXT NOT NULL, job TEXT NOT NULL, xp INTEGER NOT NULL, PRIMARY KEY (uuid, job))",
                "days (uuid TEXT PRIMARY KEY, day INTEGER NOT NULL, bonus INTEGER NOT NULL)",
                "quests (uuid TEXT NOT NULL, slot INTEGER NOT NULL, job TEXT NOT NULL, quest TEXT NOT NULL,"
                        + " progress INTEGER NOT NULL, goal INTEGER NOT NULL, PRIMARY KEY (uuid, slot))");
    }

    public synchronized List<Row> levels() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM levels"); ResultSet rs = ps.executeQuery()) {
            List<Row> rows = new ArrayList<>();
            while (rs.next()) {
                Job job = Job.parse(rs.getString("job")).orElse(null);
                if (job != null) rows.add(new Row(UUID.fromString(rs.getString("uuid")), job, rs.getLong("xp")));
            }
            return rows;
        }
    }

    public synchronized Map<UUID, DailyQuests> days() throws SQLException {
        Map<UUID, List<DailyQuests.Entry>> entries = new HashMap<>();
        try (PreparedStatement ps = prepare("SELECT * FROM quests ORDER BY uuid, slot"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Job job = Job.parse(rs.getString("job")).orElse(null);
                if (job == null) continue;
                entries.computeIfAbsent(UUID.fromString(rs.getString("uuid")), id -> new ArrayList<>())
                        .add(new DailyQuests.Entry(job, rs.getString("quest"), rs.getInt("progress"), rs.getInt("goal")));
            }
        }
        Map<UUID, DailyQuests> days = new HashMap<>();
        try (PreparedStatement ps = prepare("SELECT * FROM days"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString("uuid"));
                days.put(id, new DailyQuests(rs.getLong("day"), rs.getInt("bonus"), entries.getOrDefault(id, List.of())));
            }
        }
        return days;
    }

    public synchronized void save(Collection<Row> rows, Map<UUID, DailyQuests> days) throws SQLException {
        transaction(() -> {
            for (Row row : rows) {
                update("INSERT OR REPLACE INTO levels (uuid, job, xp) VALUES (?, ?, ?)", row.player(), row.job().name(), row.xp());
            }
            for (Map.Entry<UUID, DailyQuests> each : days.entrySet()) {
                DailyQuests day = each.getValue();
                update("INSERT OR REPLACE INTO days (uuid, day, bonus) VALUES (?, ?, ?)", each.getKey(), day.day(), day.bonus());
                update("DELETE FROM quests WHERE uuid = ?", each.getKey());
                for (int slot = 0; slot < day.entries().size(); slot++) {
                    DailyQuests.Entry quest = day.entries().get(slot);
                    update("INSERT INTO quests (uuid, slot, job, quest, progress, goal) VALUES (?, ?, ?, ?, ?, ?)",
                            each.getKey(), slot, quest.job().name(), quest.quest(), quest.progress(), quest.goal());
                }
            }
            return null;
        });
    }
}

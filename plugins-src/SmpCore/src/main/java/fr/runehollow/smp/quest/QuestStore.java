package fr.runehollow.smp.quest;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class QuestStore extends SqliteStore {

    public record Row(UUID player, String quest, int progress, boolean done) {
    }

    /** Objectif d'un clan pour une semaine. "money" est fixé au tirage. */
    public record Week(long week, String quest, int progress, int goal, long money) {
        public boolean done() {
            return progress >= goal;
        }

        public Week add(int amount) {
            return new Week(week, quest, (int) Math.min(goal, (long) progress + Math.max(0, amount)), goal, money);
        }
    }

    public QuestStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "progress (uuid TEXT NOT NULL, quest TEXT NOT NULL, progress INTEGER NOT NULL, done INTEGER NOT NULL,"
                        + " PRIMARY KEY (uuid, quest))",
                "weeks (clan TEXT PRIMARY KEY, week INTEGER NOT NULL, quest TEXT NOT NULL, progress INTEGER NOT NULL,"
                        + " goal INTEGER NOT NULL, money INTEGER NOT NULL)");
    }

    public synchronized Map<UUID, Map<String, Row>> progress() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM progress"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Map<String, Row>> all = new HashMap<>();
            while (rs.next()) {
                Row row = new Row(UUID.fromString(rs.getString("uuid")), rs.getString("quest"),
                        rs.getInt("progress"), rs.getInt("done") == 1);
                all.computeIfAbsent(row.player(), id -> new HashMap<>()).put(row.quest(), row);
            }
            return all;
        }
    }

    public synchronized Map<UUID, Week> weeks() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM weeks"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Week> all = new HashMap<>();
            while (rs.next()) {
                all.put(UUID.fromString(rs.getString("clan")), new Week(rs.getLong("week"), rs.getString("quest"),
                        rs.getInt("progress"), rs.getInt("goal"), rs.getLong("money")));
            }
            return all;
        }
    }

    public synchronized void save(Collection<Row> rows, Map<UUID, Week> weeks) throws SQLException {
        transaction(() -> {
            for (Row row : rows) {
                update("INSERT OR REPLACE INTO progress (uuid, quest, progress, done) VALUES (?, ?, ?, ?)",
                        row.player(), row.quest(), row.progress(), row.done() ? 1 : 0);
            }
            for (Map.Entry<UUID, Week> each : weeks.entrySet()) {
                Week week = each.getValue();
                update("INSERT OR REPLACE INTO weeks (clan, week, quest, progress, goal, money) VALUES (?, ?, ?, ?, ?, ?)",
                        each.getKey(), week.week(), week.quest(), week.progress(), week.goal(), week.money());
            }
            return null;
        });
    }

    public synchronized void forgetClan(UUID clan) throws SQLException {
        update("DELETE FROM weeks WHERE clan = ?", clan);
    }
}

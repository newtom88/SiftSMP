package fr.runehollow.smp.beyond;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Éclats du Vide, contrats de la semaine et dernier passage du Héraut. */
public final class BeyondStore extends SqliteStore {

    /** Avancement d'un contrat. week : jour du lundi. */
    public record Contract(UUID player, long week, String quest) {
    }

    public BeyondStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "shards (uuid TEXT PRIMARY KEY, amount INTEGER NOT NULL)",
                "contracts (uuid TEXT NOT NULL, week INTEGER NOT NULL, quest TEXT NOT NULL, progress INTEGER NOT NULL, PRIMARY KEY (uuid, week, quest))",
                "herald (id INTEGER PRIMARY KEY CHECK (id = 1), day INTEGER NOT NULL)");
    }

    public synchronized Map<UUID, Integer> shards() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT uuid, amount FROM shards"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Integer> found = new HashMap<>();
            while (rs.next()) found.put(UUID.fromString(rs.getString(1)), rs.getInt(2));
            return found;
        }
    }

    public synchronized void shards(UUID player, int amount) throws SQLException {
        update("INSERT OR REPLACE INTO shards (uuid, amount) VALUES (?, ?)", player, amount);
    }

    public synchronized Map<Contract, Integer> contracts(long week) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM contracts WHERE week = ?", week); ResultSet rs = ps.executeQuery()) {
            Map<Contract, Integer> found = new HashMap<>();
            while (rs.next()) {
                found.put(new Contract(UUID.fromString(rs.getString("uuid")), week, rs.getString("quest")), rs.getInt("progress"));
            }
            return found;
        }
    }

    public synchronized void contracts(Map<Contract, Integer> changed) throws SQLException {
        transaction(() -> {
            for (Map.Entry<Contract, Integer> each : changed.entrySet()) {
                update("INSERT OR REPLACE INTO contracts (uuid, week, quest, progress) VALUES (?, ?, ?, ?)",
                        each.getKey().player(), each.getKey().week(), each.getKey().quest(), each.getValue());
            }
            return null;
        });
    }

    /** Jour du dernier Héraut vaincu ou reparti, 0 si aucun. */
    public synchronized long herald() throws SQLException {
        return number("SELECT COALESCE(MAX(day), 0) FROM herald");
    }

    public synchronized void herald(long day) throws SQLException {
        update("INSERT OR REPLACE INTO herald (id, day) VALUES (1, ?)", day);
    }
}

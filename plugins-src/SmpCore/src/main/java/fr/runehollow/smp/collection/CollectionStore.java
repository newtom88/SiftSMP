package fr.runehollow.smp.collection;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Objets livrés par chaque joueur. Gardé après la mort. */
public final class CollectionStore extends SqliteStore {

    public CollectionStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "given (uuid TEXT NOT NULL, item TEXT NOT NULL, amount INTEGER NOT NULL, PRIMARY KEY (uuid, item))");
    }

    public synchronized Map<UUID, Map<String, Integer>> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM given"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Map<String, Integer>> found = new HashMap<>();
            while (rs.next()) {
                found.computeIfAbsent(UUID.fromString(rs.getString("uuid")), id -> new HashMap<>())
                        .put(rs.getString("item"), rs.getInt("amount"));
            }
            return found;
        }
    }

    public synchronized void save(UUID player, String item, int amount) throws SQLException {
        update("INSERT OR REPLACE INTO given (uuid, item, amount) VALUES (?, ?, ?)", player, item, amount);
    }
}

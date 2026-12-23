package fr.runehollow.smp.clan;

import java.util.ArrayList;
import java.util.List;
import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Niveau, home et coffre commun des clans. Un clan absent est au niveau 1. */
public final class ClanLevelStore extends SqliteStore {

    /** "home" vide tant qu'il n'est pas défini : "monde;x;y;z;yaw;pitch". */
    public record Row(int level, String home, byte[] chest) {
        static final Row NEW = new Row(1, "", new byte[0]);
    }

    public ClanLevelStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "levels (clan TEXT PRIMARY KEY, level INTEGER NOT NULL, home TEXT NOT NULL, chest BLOB NOT NULL)",
                "chest_rules (clan TEXT PRIMARY KEY, officers INTEGER NOT NULL)",
                "chest_log (id INTEGER PRIMARY KEY AUTOINCREMENT, clan TEXT NOT NULL, at INTEGER NOT NULL, name TEXT NOT NULL, item TEXT NOT NULL, delta INTEGER NOT NULL)");
    }

    public synchronized Map<UUID, Row> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM levels"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Row> found = new HashMap<>();
            while (rs.next()) {
                found.put(UUID.fromString(rs.getString("clan")), new Row(rs.getInt("level"), rs.getString("home"), rs.getBytes("chest")));
            }
            return found;
        }
    }

    public synchronized void save(UUID clan, Row row) throws SQLException {
        update("INSERT OR REPLACE INTO levels (clan, level, home, chest) VALUES (?, ?, ?, ?)", clan, row.level(), row.home(), row.chest());
    }

    public synchronized void delete(UUID clan) throws SQLException {
        transaction(() -> {
            update("DELETE FROM chest_rules WHERE clan = ?", clan);
            update("DELETE FROM chest_log WHERE clan = ?", clan);
            return update("DELETE FROM levels WHERE clan = ?", clan);
        });
    }

    // ─── Coffre : droits et historique ──────────────────────────────────

    /** Un mouvement du coffre. delta négatif : objets pris. */
    public record Move(long at, String name, String item, int delta) {
    }

    public synchronized boolean officersOnly(UUID clan) throws SQLException {
        return number("SELECT officers FROM chest_rules WHERE clan = ?", clan) == 1;
    }

    public synchronized void officersOnly(UUID clan, boolean only) throws SQLException {
        update("INSERT OR REPLACE INTO chest_rules (clan, officers) VALUES (?, ?)", clan, only ? 1 : 0);
    }

    /** Garde les 200 derniers mouvements de chaque clan. */
    public synchronized void log(UUID clan, long at, String name, Map<String, Integer> changes) throws SQLException {
        transaction(() -> {
            for (Map.Entry<String, Integer> each : changes.entrySet()) {
                update("INSERT INTO chest_log (clan, at, name, item, delta) VALUES (?, ?, ?, ?, ?)", clan, at, name, each.getKey(), each.getValue());
            }
            return update("DELETE FROM chest_log WHERE clan = ? AND id NOT IN (SELECT id FROM chest_log WHERE clan = ? ORDER BY id DESC LIMIT 200)", clan, clan);
        });
    }

    public synchronized List<Move> log(UUID clan, int limit) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT at, name, item, delta FROM chest_log WHERE clan = ? ORDER BY id DESC LIMIT ?", clan, limit);
             ResultSet rs = ps.executeQuery()) {
            List<Move> found = new ArrayList<>();
            while (rs.next()) found.add(new Move(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)));
            return found;
        }
    }
}

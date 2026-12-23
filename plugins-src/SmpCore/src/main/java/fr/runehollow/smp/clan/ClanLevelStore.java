package fr.runehollow.smp.clan;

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
        super(file, "levels (clan TEXT PRIMARY KEY, level INTEGER NOT NULL, home TEXT NOT NULL, chest BLOB NOT NULL)");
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
        update("DELETE FROM levels WHERE clan = ?", clan);
    }
}

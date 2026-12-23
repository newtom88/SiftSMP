package fr.runehollow.smp.staff;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Affaires des membres en mode staff et minerais trouvés. À part de staff.db : « reset » l'efface. */
public final class DutyStore extends SqliteStore {

    /** Ce qu'un membre du staff retrouvera en quittant le mode staff. */
    public record Saved(String slots, byte[] items, String place, int level, float progress, double health, int food) {
    }

    public DutyStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "modes (uuid TEXT PRIMARY KEY, slots TEXT NOT NULL, items BLOB NOT NULL, place TEXT NOT NULL, level INTEGER NOT NULL,"
                        + " progress REAL NOT NULL, health REAL NOT NULL, food INTEGER NOT NULL)",
                "luck (uuid TEXT PRIMARY KEY, name TEXT NOT NULL, deep INTEGER NOT NULL, diamonds INTEGER NOT NULL, nether INTEGER NOT NULL, debris INTEGER NOT NULL)");
    }

    // ─── Mode staff ─────────────────────────────────────────────────────

    public synchronized void save(UUID player, Saved s) throws SQLException {
        update("INSERT INTO modes (uuid, slots, items, place, level, progress, health, food) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                player, s.slots(), s.items(), s.place(), s.level(), s.progress(), s.health(), s.food());
    }

    public synchronized Optional<Saved> saved(UUID player) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM modes WHERE uuid = ?", player); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(new Saved(rs.getString("slots"), rs.getBytes("items"), rs.getString("place"), rs.getInt("level"),
                    rs.getFloat("progress"), rs.getDouble("health"), rs.getInt("food"))) : Optional.empty();
        }
    }

    public synchronized void forget(UUID player) throws SQLException {
        update("DELETE FROM modes WHERE uuid = ?", player);
    }

    // ─── Minerais ───────────────────────────────────────────────────────

    public synchronized Map<UUID, Luck> luck() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM luck"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Luck> found = new HashMap<>();
            while (rs.next()) {
                found.put(UUID.fromString(rs.getString("uuid")), new Luck(rs.getString("name"), rs.getLong("deep"),
                        rs.getLong("diamonds"), rs.getLong("nether"), rs.getLong("debris")));
            }
            return found;
        }
    }

    public synchronized void luck(Map<UUID, Luck> changed) throws SQLException {
        transaction(() -> {
            for (Map.Entry<UUID, Luck> each : changed.entrySet()) {
                Luck l = each.getValue();
                update("INSERT OR REPLACE INTO luck (uuid, name, deep, diamonds, nether, debris) VALUES (?, ?, ?, ?, ?, ?)", each.getKey(),
                        l.name(), l.total(Luck.Kind.DEEP), l.total(Luck.Kind.DIAMOND), l.total(Luck.Kind.NETHER), l.total(Luck.Kind.DEBRIS));
            }
            return null;
        });
    }
}

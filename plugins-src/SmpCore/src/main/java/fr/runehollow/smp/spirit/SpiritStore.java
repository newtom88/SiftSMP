package fr.runehollow.smp.spirit;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class SpiritStore extends SqliteStore {

    public SpiritStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "spirits (uuid TEXT PRIMARY KEY, souls INTEGER NOT NULL, chance TEXT NOT NULL, passives TEXT NOT NULL, "
                + "spells TEXT NOT NULL, slots TEXT NOT NULL)");
    }

    public synchronized Map<UUID, Spirit> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM spirits"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Spirit> found = new HashMap<>();
            while (rs.next()) {
                found.put(UUID.fromString(rs.getString("uuid")), Spirit.read(rs.getInt("souls"), rs.getString("chance"),
                        rs.getString("passives"), rs.getString("spells"), rs.getString("slots")));
            }
            return found;
        }
    }

    public synchronized void save(Map<UUID, Spirit> spirits) throws SQLException {
        transaction(() -> {
            for (Map.Entry<UUID, Spirit> each : spirits.entrySet()) {
                Spirit s = each.getValue();
                update("INSERT OR REPLACE INTO spirits (uuid, souls, chance, passives, spells, slots) VALUES (?, ?, ?, ?, ?, ?)",
                        each.getKey(), s.souls(), s.chance(), s.passivesText(), s.spellsText(), s.slotsText());
            }
            return null;
        });
    }
}

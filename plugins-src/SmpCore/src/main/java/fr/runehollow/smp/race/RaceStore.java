package fr.runehollow.smp.race;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class RaceStore extends SqliteStore {

    public RaceStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "races (uuid TEXT PRIMARY KEY, race TEXT NOT NULL)");
    }

    public synchronized Map<UUID, Race> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT uuid, race FROM races"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Race> races = new HashMap<>();
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString(1));
                // Une race retirée du plugin : le joueur choisira de nouveau.
                Race.parse(rs.getString(2)).ifPresent(race -> races.put(id, race));
            }
            return races;
        }
    }

    public synchronized void set(UUID id, Race race) throws SQLException {
        if (race == null) update("DELETE FROM races WHERE uuid = ?", id);
        else update("INSERT OR REPLACE INTO races (uuid, race) VALUES (?, ?)", id, race.name());
    }
}

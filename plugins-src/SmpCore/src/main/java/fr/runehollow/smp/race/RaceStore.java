package fr.runehollow.smp.race;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RaceStore extends SqliteStore {

    public RaceStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "races (uuid TEXT PRIMARY KEY, race TEXT NOT NULL)",
                // Partis d'une autre dimension, et pas encore arrivés dans l'Overworld.
                "exiles (uuid TEXT PRIMARY KEY)",
                "skills (uuid TEXT PRIMARY KEY, xp INTEGER NOT NULL, power INTEGER NOT NULL, body INTEGER NOT NULL, will INTEGER NOT NULL)",
                "masteries (uuid TEXT PRIMARY KEY, choice INTEGER NOT NULL)");
    }

    public synchronized Map<UUID, RaceTree.Skills> skills() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT s.*, COALESCE(m.choice, 0) AS mastery FROM skills s LEFT JOIN masteries m ON m.uuid = s.uuid"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, RaceTree.Skills> skills = new HashMap<>();
            while (rs.next()) {
                skills.put(UUID.fromString(rs.getString("uuid")),
                        new RaceTree.Skills(rs.getLong("xp"), rs.getInt("power"), rs.getInt("body"), rs.getInt("will"), rs.getInt("mastery")));
            }
            return skills;
        }
    }

    /** Une valeur null efface la ligne. */
    public synchronized void saveSkills(Map<UUID, RaceTree.Skills> changed) throws SQLException {
        transaction(() -> {
            for (Map.Entry<UUID, RaceTree.Skills> each : changed.entrySet()) {
                RaceTree.Skills s = each.getValue();
                if (s == null) update("DELETE FROM skills WHERE uuid = ?", each.getKey());
                else update("INSERT OR REPLACE INTO skills (uuid, xp, power, body, will) VALUES (?, ?, ?, ?, ?)",
                        each.getKey(), s.xp(), s.power(), s.body(), s.will());
                if (s == null || s.mastery() == 0) update("DELETE FROM masteries WHERE uuid = ?", each.getKey());
                else update("INSERT OR REPLACE INTO masteries (uuid, choice) VALUES (?, ?)", each.getKey(), s.mastery());
            }
            return null;
        });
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

    public synchronized Set<UUID> exiles() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT uuid FROM exiles"); ResultSet rs = ps.executeQuery()) {
            Set<UUID> exiles = new HashSet<>();
            while (rs.next()) exiles.add(UUID.fromString(rs.getString(1)));
            return exiles;
        }
    }

    public synchronized void exile(UUID id, boolean exiled) throws SQLException {
        update(exiled ? "INSERT OR IGNORE INTO exiles (uuid) VALUES (?)" : "DELETE FROM exiles WHERE uuid = ?", id);
    }

    public synchronized void set(UUID id, Race race) throws SQLException {
        if (race == null) update("DELETE FROM races WHERE uuid = ?", id);
        else update("INSERT OR REPLACE INTO races (uuid, race) VALUES (?, ?)", id, race.name());
    }
}

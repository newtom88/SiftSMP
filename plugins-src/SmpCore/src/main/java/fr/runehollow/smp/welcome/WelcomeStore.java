package fr.runehollow.smp.welcome;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Rayon du spawn et récompenses quotidiennes. */
public final class WelcomeStore extends SqliteStore {

    /** "day" : dernier jour récupéré. "streak" : jours d'affilée, ce jour compris. */
    public record Streak(UUID id, long day, int streak) {

        /** Série après une récupération ce jour-là. */
        public static int next(Streak last, long today) {
            return last != null && last.day() == today - 1 ? last.streak() + 1 : 1;
        }
    }

    public WelcomeStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "settings (name TEXT PRIMARY KEY, value INTEGER NOT NULL)",
                "streaks (uuid TEXT PRIMARY KEY, day INTEGER NOT NULL, streak INTEGER NOT NULL)");
    }

    /** -1 si aucun rayon n'a été choisi en jeu. */
    public synchronized int radius() throws SQLException {
        return (int) number("SELECT COALESCE((SELECT value FROM settings WHERE name = 'rayon'), -1)");
    }

    public synchronized void radius(int blocks) throws SQLException {
        update("INSERT OR REPLACE INTO settings (name, value) VALUES ('rayon', ?)", blocks);
    }

    public synchronized Map<UUID, Streak> streaks() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM streaks"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Streak> found = new HashMap<>();
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString("uuid"));
                found.put(id, new Streak(id, rs.getLong("day"), rs.getInt("streak")));
            }
            return found;
        }
    }

    public synchronized void claim(Streak streak) throws SQLException {
        update("INSERT OR REPLACE INTO streaks (uuid, day, streak) VALUES (?, ?, ?)", streak.id(), streak.day(), streak.streak());
    }
}

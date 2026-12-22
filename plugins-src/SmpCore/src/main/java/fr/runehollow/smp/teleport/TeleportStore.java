package fr.runehollow.smp.teleport;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Homes et temps d'attente. Les attentes survivent à une reconnexion et à un redémarrage. */
public final class TeleportStore extends SqliteStore {

    public TeleportStore(Path file) throws SQLException, ClassNotFoundException {
        super(file,
                "homes (uuid TEXT NOT NULL, name TEXT NOT NULL, world TEXT NOT NULL, x REAL NOT NULL, y REAL NOT NULL,"
                        + " z REAL NOT NULL, yaw REAL NOT NULL, pitch REAL NOT NULL, PRIMARY KEY (uuid, name))",
                "cooldowns (uuid TEXT NOT NULL, kind TEXT NOT NULL, until INTEGER NOT NULL, PRIMARY KEY (uuid, kind))",
                "visits (uuid TEXT NOT NULL, world TEXT NOT NULL, PRIMARY KEY (uuid, world))");
    }

    public synchronized List<Place> homes(UUID player) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM homes WHERE uuid = ? ORDER BY name", player);
             ResultSet rs = ps.executeQuery()) {
            List<Place> homes = new ArrayList<>();
            while (rs.next()) {
                homes.add(new Place(rs.getString("name"), rs.getString("world"), rs.getDouble("x"), rs.getDouble("y"),
                        rs.getDouble("z"), rs.getFloat("yaw"), rs.getFloat("pitch")));
            }
            return homes;
        }
    }

    /** Déplacer un home existant est toujours permis. Retourne false si la limite est atteinte. */
    public synchronized boolean setHome(UUID player, Place home, int max) throws SQLException {
        return transaction(() -> {
            long others = number("SELECT COUNT(*) FROM homes WHERE uuid = ? AND name <> ?", player, home.name());
            boolean exists = number("SELECT COUNT(*) FROM homes WHERE uuid = ? AND name = ?", player, home.name()) > 0;
            if (!exists && others >= max) return false;
            update("INSERT OR REPLACE INTO homes (uuid, name, world, x, y, z, yaw, pitch) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    player, home.name(), home.world(), home.x(), home.y(), home.z(), home.yaw(), home.pitch());
            return true;
        });
    }

    public synchronized boolean deleteHome(UUID player, String name) throws SQLException {
        return update("DELETE FROM homes WHERE uuid = ? AND name = ?", player, name) == 1;
    }

    public synchronized void visit(UUID player, String world) throws SQLException {
        update("INSERT OR IGNORE INTO visits (uuid, world) VALUES (?, ?)", player, world);
    }

    public synchronized boolean visited(UUID player, String world) throws SQLException {
        return number("SELECT COUNT(*) FROM visits WHERE uuid = ? AND world = ?", player, world) > 0;
    }

    /** Millisecondes restantes, 0 si c'est disponible. */
    public synchronized long remaining(UUID player, String kind, long now) throws SQLException {
        return Math.max(0, number("SELECT until FROM cooldowns WHERE uuid = ? AND kind = ?", player, kind) - now);
    }

    public synchronized void startCooldown(UUID player, String kind, long until) throws SQLException {
        update("INSERT OR REPLACE INTO cooldowns (uuid, kind, until) VALUES (?, ?, ?)", player, kind, until);
    }
}

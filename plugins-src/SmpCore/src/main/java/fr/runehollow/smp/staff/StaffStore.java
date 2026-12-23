package fr.runehollow.smp.staff;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Grades, sanctions et signalements. Gardé par « reset » : un joueur banni le reste. */
public final class StaffStore extends SqliteStore {

    public StaffStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "ranks (uuid TEXT PRIMARY KEY, rank TEXT NOT NULL)",
                "sanctions (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL, reason TEXT NOT NULL,"
                        + " author TEXT NOT NULL, at INTEGER NOT NULL, until INTEGER NOT NULL, lifted TEXT NOT NULL DEFAULT '')",
                "reports (id INTEGER PRIMARY KEY AUTOINCREMENT, author TEXT NOT NULL, author_name TEXT NOT NULL, target TEXT NOT NULL, target_name TEXT NOT NULL,"
                        + " text TEXT NOT NULL, at INTEGER NOT NULL, place TEXT NOT NULL, handler TEXT NOT NULL DEFAULT '', closed TEXT NOT NULL DEFAULT '')");
    }

    // ─── Grades ─────────────────────────────────────────────────────────

    public synchronized Map<UUID, String> ranks() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT uuid, rank FROM ranks"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, String> ranks = new HashMap<>();
            while (rs.next()) ranks.put(UUID.fromString(rs.getString(1)), rs.getString(2));
            return ranks;
        }
    }

    /** null retire le grade. */
    public synchronized void rank(UUID player, String rank) throws SQLException {
        if (rank == null) update("DELETE FROM ranks WHERE uuid = ?", player);
        else update("INSERT OR REPLACE INTO ranks (uuid, rank) VALUES (?, ?)", player, rank);
    }

    // ─── Sanctions ──────────────────────────────────────────────────────

    public synchronized Sanction punish(UUID player, String name, Sanction.Type type, String reason, String author, long at, long until)
            throws SQLException {
        return transaction(() -> {
            update("INSERT INTO sanctions (uuid, name, type, reason, author, at, until) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    player, name, type.name(), reason, author, at, until);
            return new Sanction(number("SELECT last_insert_rowid()"), player, name, type, reason, author, at, until, "");
        });
    }

    public synchronized void lift(long id, String by) throws SQLException {
        update("UPDATE sanctions SET lifted = ? WHERE id = ? AND lifted = ''", by, id);
    }

    /** Du plus récent au plus ancien. */
    public synchronized List<Sanction> record(UUID player) throws SQLException {
        return sanctions("SELECT * FROM sanctions WHERE uuid = ? ORDER BY id DESC", player);
    }

    public synchronized List<Sanction> active(long now) throws SQLException {
        return sanctions("SELECT * FROM sanctions WHERE type IN ('MUTE', 'BAN') ORDER BY id").stream().filter(s -> s.active(now)).toList();
    }

    private List<Sanction> sanctions(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values); ResultSet rs = ps.executeQuery()) {
            List<Sanction> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Sanction(rs.getLong("id"), UUID.fromString(rs.getString("uuid")), rs.getString("name"),
                        Sanction.Type.valueOf(rs.getString("type")), rs.getString("reason"), rs.getString("author"),
                        rs.getLong("at"), rs.getLong("until"), rs.getString("lifted")));
            }
            return found;
        }
    }

    // ─── Signalements ───────────────────────────────────────────────────

    public synchronized void report(UUID author, String authorName, UUID target, String targetName, String text, long at, String place)
            throws SQLException {
        update("INSERT INTO reports (author, author_name, target, target_name, text, at, place) VALUES (?, ?, ?, ?, ?, ?, ?)",
                author, authorName, target == null ? "" : target, targetName, text, at, place);
    }

    /** Ceux qui attendent une décision, du plus ancien au plus récent. */
    public synchronized List<Report> reports() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM reports WHERE closed = '' ORDER BY id"); ResultSet rs = ps.executeQuery()) {
            List<Report> found = new ArrayList<>();
            while (rs.next()) {
                String target = rs.getString("target");
                found.add(new Report(rs.getLong("id"), UUID.fromString(rs.getString("author")), rs.getString("author_name"),
                        target.isEmpty() ? null : UUID.fromString(target), rs.getString("target_name"), rs.getString("text"),
                        rs.getLong("at"), rs.getString("place"), rs.getString("handler")));
            }
            return found;
        }
    }

    public synchronized void handle(long id, String by) throws SQLException {
        update("UPDATE reports SET handler = ? WHERE id = ?", by, id);
    }

    /** false si quelqu'un d'autre l'a déjà fermé. */
    public synchronized boolean close(long id, String result) throws SQLException {
        return update("UPDATE reports SET closed = ? WHERE id = ? AND closed = ''", result, id) == 1;
    }
}

package fr.runehollow.smp.death;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Tombes, historique des morts et primes. */
public final class DeathStore extends SqliteStore {

    /** "items" vide : la tombe a été vidée, il ne reste que le monument. "clan" et "killer" peuvent être null. */
    public record Grave(long id, String world, int x, int y, int z, UUID owner, String name,
                        UUID clan, UUID killer, long at, byte[] items) {
    }

    /** "lived" : ticks vécus depuis la mort précédente. */
    public record Death(UUID id, String name, String cause, long at, long lived) {
    }

    public record Bounty(UUID target, String name, long amount) {
    }

    public DeathStore(Path file) throws SQLException, ClassNotFoundException {
        super(file,
                "graves (id INTEGER PRIMARY KEY AUTOINCREMENT, world TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, "
                        + "owner TEXT NOT NULL, name TEXT NOT NULL, clan TEXT NOT NULL, killer TEXT NOT NULL, at INTEGER NOT NULL, items BLOB NOT NULL, UNIQUE (world, x, y, z))",
                "deaths (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid TEXT NOT NULL, name TEXT NOT NULL, cause TEXT NOT NULL, at INTEGER NOT NULL, lived INTEGER NOT NULL)",
                "bounties (target TEXT PRIMARY KEY, name TEXT NOT NULL, amount INTEGER NOT NULL CHECK (amount > 0))");
    }

    // ─── Tombes ─────────────────────────────────────────────────────────

    public synchronized Grave bury(String world, int x, int y, int z, UUID owner, String name, UUID clan, UUID killer,
                                   long at, byte[] items) throws SQLException {
        return transaction(() -> {
            update("INSERT INTO graves (world, x, y, z, owner, name, clan, killer, at, items) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    world, x, y, z, owner, name, clan == null ? "" : clan, killer == null ? "" : killer, at, items);
            return new Grave(number("SELECT last_insert_rowid()"), world, x, y, z, owner, name, clan, killer, at, items);
        });
    }

    public synchronized List<Grave> graves() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM graves"); ResultSet rs = ps.executeQuery()) {
            List<Grave> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Grave(rs.getLong("id"), rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"),
                        UUID.fromString(rs.getString("owner")), rs.getString("name"), uuid(rs.getString("clan")),
                        uuid(rs.getString("killer")), rs.getLong("at"), rs.getBytes("items")));
            }
            return found;
        }
    }

    private static UUID uuid(String text) {
        return text.isEmpty() ? null : UUID.fromString(text);
    }

    public synchronized void content(long grave, byte[] items) throws SQLException {
        update("UPDATE graves SET items = ? WHERE id = ?", items, grave);
    }

    public synchronized void unbury(long grave) throws SQLException {
        update("DELETE FROM graves WHERE id = ?", grave);
    }

    // ─── Mémorial ───────────────────────────────────────────────────────

    public synchronized void record(Death death) throws SQLException {
        update("INSERT INTO deaths (uuid, name, cause, at, lived) VALUES (?, ?, ?, ?, ?)",
                death.id(), death.name(), death.cause(), death.at(), death.lived());
    }

    public synchronized List<Death> lastDeaths(int limit) throws SQLException {
        return deaths("SELECT * FROM deaths ORDER BY id DESC LIMIT ?", limit);
    }

    public synchronized Optional<Death> longestLife() throws SQLException {
        return deaths("SELECT * FROM deaths ORDER BY lived DESC LIMIT ?", 1).stream().findFirst();
    }

    /** La meilleure vie de chaque joueur. */
    public synchronized List<Death> longestLives(int limit) throws SQLException {
        return deaths("SELECT id, uuid, name, cause, at, MAX(lived) AS lived FROM deaths GROUP BY uuid ORDER BY 6 DESC LIMIT ?", limit);
    }

    public synchronized long deathCount() throws SQLException {
        return number("SELECT COUNT(*) FROM deaths");
    }

    private List<Death> deaths(String sql, int limit) throws SQLException {
        try (PreparedStatement ps = prepare(sql, limit); ResultSet rs = ps.executeQuery()) {
            List<Death> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Death(UUID.fromString(rs.getString("uuid")), rs.getString("name"), rs.getString("cause"),
                        rs.getLong("at"), rs.getLong("lived")));
            }
            return found;
        }
    }

    // ─── Primes ─────────────────────────────────────────────────────────

    public synchronized Map<UUID, Bounty> bounties() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM bounties"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Bounty> found = new HashMap<>();
            while (rs.next()) {
                UUID target = UUID.fromString(rs.getString("target"));
                found.put(target, new Bounty(target, rs.getString("name"), rs.getLong("amount")));
            }
            return found;
        }
    }

    public synchronized void setBounty(Bounty bounty) throws SQLException {
        update("INSERT OR REPLACE INTO bounties (target, name, amount) VALUES (?, ?, ?)",
                bounty.target(), bounty.name(), bounty.amount());
    }

    public synchronized void clearBounty(UUID target) throws SQLException {
        update("DELETE FROM bounties WHERE target = ?", target);
    }
}

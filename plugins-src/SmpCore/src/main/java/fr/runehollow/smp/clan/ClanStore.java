package fr.runehollow.smp.clan;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Clans, membres et alliances. L'argent est dans la base économie, sur le compte du clan. */
public final class ClanStore extends SqliteStore {

    public ClanStore(Path file) throws SQLException, ClassNotFoundException {
        super(file,
                "clans (id TEXT PRIMARY KEY, name TEXT NOT NULL UNIQUE COLLATE NOCASE, tag TEXT NOT NULL UNIQUE COLLATE NOCASE)",
                "members (uuid TEXT PRIMARY KEY, clan TEXT NOT NULL, name TEXT NOT NULL, role TEXT NOT NULL, joined_at INTEGER NOT NULL)",
                "allies (a TEXT NOT NULL, b TEXT NOT NULL, PRIMARY KEY (a, b))");
    }

    synchronized Map<UUID, Clan> load() throws SQLException {
        Map<UUID, Clan> clans = new HashMap<>();
        try (PreparedStatement ps = prepare("SELECT * FROM clans"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                UUID id = UUID.fromString(rs.getString("id"));
                clans.put(id, new Clan(id, rs.getString("name"), rs.getString("tag")));
            }
        }
        try (PreparedStatement ps = prepare("SELECT * FROM members ORDER BY joined_at"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Clan clan = clans.get(UUID.fromString(rs.getString("clan")));
                UUID id = UUID.fromString(rs.getString("uuid"));
                if (clan != null) clan.members.put(id, new Clan.Member(id, rs.getString("name"),
                        Role.valueOf(rs.getString("role")), rs.getLong("joined_at")));
            }
        }
        try (PreparedStatement ps = prepare("SELECT a, b FROM allies"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Clan a = clans.get(UUID.fromString(rs.getString("a")));
                Clan b = clans.get(UUID.fromString(rs.getString("b")));
                if (a == null || b == null) continue;
                a.allies.add(b.id());
                b.allies.add(a.id());
            }
        }
        return clans;
    }

    synchronized void create(Clan clan, Clan.Member leader) throws SQLException {
        transaction(() -> {
            update("INSERT INTO clans (id, name, tag) VALUES (?, ?, ?)", clan.id(), clan.name(), clan.tag());
            put(clan.id(), leader);
            return null;
        });
    }

    synchronized void delete(UUID clan) throws SQLException {
        transaction(() -> {
            update("DELETE FROM allies WHERE a = ? OR b = ?", clan, clan);
            update("DELETE FROM members WHERE clan = ?", clan);
            return update("DELETE FROM clans WHERE id = ?", clan);
        });
    }

    synchronized void save(UUID clan, Clan.Member... members) throws SQLException {
        transaction(() -> {
            for (Clan.Member member : members) put(clan, member);
            return null;
        });
    }

    synchronized void remove(UUID player) throws SQLException {
        update("DELETE FROM members WHERE uuid = ?", player);
    }

    synchronized void ally(UUID a, UUID b, boolean allied) throws SQLException {
        transaction(() -> {
            update("DELETE FROM allies WHERE (a = ? AND b = ?) OR (a = ? AND b = ?)", a, b, b, a);
            if (allied) update("INSERT INTO allies (a, b) VALUES (?, ?)", a, b);
            return null;
        });
    }

    private void put(UUID clan, Clan.Member m) throws SQLException {
        update("INSERT OR REPLACE INTO members (uuid, clan, name, role, joined_at) VALUES (?, ?, ?, ?, ?)",
                m.id(), clan, m.name(), m.role().name(), m.joinedAt());
    }
}

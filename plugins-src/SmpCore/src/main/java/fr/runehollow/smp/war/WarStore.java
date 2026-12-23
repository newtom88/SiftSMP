package fr.runehollow.smp.war;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Guerres acceptées, à venir ou en cours. Une guerre finie est effacée. */
public final class WarStore extends SqliteStore {

    /** "stake" est la mise de chaque clan, déjà prélevée. Les "kills" sont des points : morts infligées et zone tenue. */
    public record War(long id, UUID first, UUID second, long stake, long start, long end, int firstKills, int secondKills) {

        public boolean involves(UUID clan) {
            return first.equals(clan) || second.equals(clan);
        }

        public UUID enemy(UUID clan) {
            return first.equals(clan) ? second : first;
        }

        public int kills(UUID clan) {
            return first.equals(clan) ? firstKills : secondKills;
        }

        public boolean running(long now) {
            return now >= start && now < end;
        }

        public War scored(UUID clan, int points) {
            return new War(id, first, second, stake, start, end,
                    firstKills + (first.equals(clan) ? points : 0), secondKills + (second.equals(clan) ? points : 0));
        }

        /** Le clan en tête, ou null à égalité. */
        public UUID winner() {
            return firstKills == secondKills ? null : firstKills > secondKills ? first : second;
        }
    }

    public WarStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "wars (id INTEGER PRIMARY KEY AUTOINCREMENT, first TEXT NOT NULL, second TEXT NOT NULL, stake INTEGER NOT NULL, "
                + "start INTEGER NOT NULL, finish INTEGER NOT NULL, first_kills INTEGER NOT NULL, second_kills INTEGER NOT NULL)");
    }

    public synchronized War open(UUID first, UUID second, long stake, long start, long end) throws SQLException {
        return transaction(() -> {
            update("INSERT INTO wars (first, second, stake, start, finish, first_kills, second_kills) VALUES (?, ?, ?, ?, ?, 0, 0)",
                    first, second, stake, start, end);
            return new War(number("SELECT last_insert_rowid()"), first, second, stake, start, end, 0, 0);
        });
    }

    public synchronized void score(War war) throws SQLException {
        update("UPDATE wars SET first_kills = ?, second_kills = ? WHERE id = ?", war.firstKills(), war.secondKills(), war.id());
    }

    public synchronized void close(War war) throws SQLException {
        update("DELETE FROM wars WHERE id = ?", war.id());
    }

    public synchronized List<War> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM wars"); ResultSet rs = ps.executeQuery()) {
            List<War> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new War(rs.getLong("id"), UUID.fromString(rs.getString("first")), UUID.fromString(rs.getString("second")),
                        rs.getLong("stake"), rs.getLong("start"), rs.getLong("finish"), rs.getInt("first_kills"), rs.getInt("second_kills")));
            }
            return found;
        }
    }
}

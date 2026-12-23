package fr.runehollow.smp.mace;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;

/** Les masses qui existent, une ligne au plus par sorte. */
public final class MaceStore extends SqliteStore {

    public enum Kind { DENSITE, BRECHE }

    /** id : marque de l'objet. seen : dernière fois qu'on l'a vue sur un joueur connecté. */
    public record Mace(Kind kind, String id, String holder, long seen) {
    }

    public MaceStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "maces (kind TEXT PRIMARY KEY, id TEXT NOT NULL, holder TEXT NOT NULL, seen INTEGER NOT NULL)");
    }

    public synchronized Map<Kind, Mace> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM maces"); ResultSet rs = ps.executeQuery()) {
            Map<Kind, Mace> found = new EnumMap<>(Kind.class);
            while (rs.next()) {
                Kind kind = Kind.valueOf(rs.getString("kind"));
                found.put(kind, new Mace(kind, rs.getString("id"), rs.getString("holder"), rs.getLong("seen")));
            }
            return found;
        }
    }

    public synchronized void save(Mace mace) throws SQLException {
        update("INSERT OR REPLACE INTO maces (kind, id, holder, seen) VALUES (?, ?, ?, ?)", mace.kind(), mace.id(), mace.holder(), mace.seen());
    }

    public synchronized void free(Kind kind) throws SQLException {
        update("DELETE FROM maces WHERE kind = ?", kind);
    }
}

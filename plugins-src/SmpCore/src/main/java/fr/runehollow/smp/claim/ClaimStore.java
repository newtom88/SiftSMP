package fr.runehollow.smp.claim;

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

public final class ClaimStore extends SqliteStore {

    public ClaimStore(Path file) throws SQLException, ClassNotFoundException {
        super(file,
                "claims (world TEXT NOT NULL, x INTEGER NOT NULL, z INTEGER NOT NULL, clan TEXT NOT NULL,"
                        + " at INTEGER NOT NULL, PRIMARY KEY (world, x, z))",
                // Clans qui ont trop de claims, et depuis quand.
                "excess (clan TEXT PRIMARY KEY, since INTEGER NOT NULL)");
    }

    synchronized List<Claim> claims() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM claims"); ResultSet rs = ps.executeQuery()) {
            List<Claim> claims = new ArrayList<>();
            while (rs.next()) {
                claims.add(new Claim(new Claim.Spot(rs.getString("world"), rs.getInt("x"), rs.getInt("z")),
                        UUID.fromString(rs.getString("clan")), rs.getLong("at")));
            }
            return claims;
        }
    }

    synchronized Map<UUID, Long> excess() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT clan, since FROM excess"); ResultSet rs = ps.executeQuery()) {
            Map<UUID, Long> excess = new HashMap<>();
            while (rs.next()) excess.put(UUID.fromString(rs.getString(1)), rs.getLong(2));
            return excess;
        }
    }

    synchronized void add(Claim claim) throws SQLException {
        update("INSERT INTO claims (world, x, z, clan, at) VALUES (?, ?, ?, ?, ?)",
                claim.spot().world(), claim.spot().x(), claim.spot().z(), claim.clan(), claim.at());
    }

    synchronized void remove(Claim.Spot spot) throws SQLException {
        update("DELETE FROM claims WHERE world = ? AND x = ? AND z = ?", spot.world(), spot.x(), spot.z());
    }

    synchronized void removeAll(UUID clan) throws SQLException {
        transaction(() -> {
            update("DELETE FROM excess WHERE clan = ?", clan);
            return update("DELETE FROM claims WHERE clan = ?", clan);
        });
    }

    /** since = 0 : le clan est revenu dans sa limite. */
    synchronized void setExcess(UUID clan, long since) throws SQLException {
        if (since == 0) update("DELETE FROM excess WHERE clan = ?", clan);
        else update("INSERT OR REPLACE INTO excess (clan, since) VALUES (?, ?)", clan, since);
    }
}

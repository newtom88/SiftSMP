package fr.runehollow.smp.stall;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Boutiques de joueurs. Le stock est dans le vrai coffre, pas ici. */
public final class StallStore extends SqliteStore {

    /** "item" : l'objet vendu, en un exemplaire. "price" paie "amount" objets. */
    public record Stall(long id, String world, int x, int y, int z, UUID owner, String name, byte[] item, int amount, long price) {
    }

    public StallStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "stalls (id INTEGER PRIMARY KEY AUTOINCREMENT, world TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, "
                + "owner TEXT NOT NULL, name TEXT NOT NULL, item BLOB NOT NULL, amount INTEGER NOT NULL, price INTEGER NOT NULL, UNIQUE (world, x, y, z))");
    }

    public synchronized Stall create(String world, int x, int y, int z, UUID owner, String name, byte[] item,
                                     int amount, long price) throws SQLException {
        return transaction(() -> {
            update("INSERT INTO stalls (world, x, y, z, owner, name, item, amount, price) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    world, x, y, z, owner, name, item, amount, price);
            return new Stall(number("SELECT last_insert_rowid()"), world, x, y, z, owner, name, item, amount, price);
        });
    }

    public synchronized void delete(long id) throws SQLException {
        update("DELETE FROM stalls WHERE id = ?", id);
    }

    public synchronized List<Stall> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM stalls ORDER BY id"); ResultSet rs = ps.executeQuery()) {
            List<Stall> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Stall(rs.getLong("id"), rs.getString("world"), rs.getInt("x"), rs.getInt("y"), rs.getInt("z"),
                        UUID.fromString(rs.getString("owner")), rs.getString("name"), rs.getBytes("item"),
                        rs.getInt("amount"), rs.getLong("price")));
            }
            return found;
        }
    }
}

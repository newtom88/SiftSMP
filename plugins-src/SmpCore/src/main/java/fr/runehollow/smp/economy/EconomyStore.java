package fr.runehollow.smp.economy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Comptes et hôtel de vente. Chaque opération est une transaction : elle se fait en
 * entier ou pas du tout. Tout mouvement d'argent laisse une ligne dans "journal".
 */
public final class EconomyStore implements AutoCloseable {

    public record Account(UUID id, String name, long balance) {
    }

    public record Listing(long id, UUID seller, String sellerName, byte[] item, long price, long expiresAt) {
    }

    public record Mail(long id, byte[] item) {
    }

    public enum Purchase { DONE, GONE, TOO_POOR, OWN }

    @FunctionalInterface
    private interface Work<T> {
        T run() throws SQLException;
    }

    private final Connection db;

    public EconomyStore(Path file) throws SQLException, ClassNotFoundException {
        Class.forName("org.sqlite.JDBC");
        db = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement st = db.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS accounts (
                      uuid TEXT PRIMARY KEY, name TEXT NOT NULL,
                      balance INTEGER NOT NULL CHECK (balance >= 0))""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS listings (
                      id INTEGER PRIMARY KEY AUTOINCREMENT, seller TEXT NOT NULL, seller_name TEXT NOT NULL,
                      item BLOB NOT NULL, price INTEGER NOT NULL CHECK (price > 0), expires_at INTEGER NOT NULL)""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS mailbox (
                      id INTEGER PRIMARY KEY AUTOINCREMENT, owner TEXT NOT NULL, item BLOB NOT NULL)""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS journal (
                      id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, uuid TEXT NOT NULL,
                      delta INTEGER NOT NULL, reason TEXT NOT NULL)""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS market (
                      item TEXT PRIMARY KEY, rate INTEGER NOT NULL DEFAULT 1000, sold INTEGER NOT NULL DEFAULT 0)""");
            st.execute("CREATE TABLE IF NOT EXISTS market_hour (id INTEGER PRIMARY KEY CHECK (id = 1), hour INTEGER NOT NULL)");
        }
    }

    // ─── Comptes ────────────────────────────────────────────────────────

    /** Crée le compte à la première connexion, sinon met seulement le pseudo à jour. */
    public synchronized void open(UUID id, String name, long start) throws SQLException {
        transaction(() -> {
            if (update("INSERT OR IGNORE INTO accounts (uuid, name, balance) VALUES (?, ?, ?)", id, name, start) == 1) {
                log(id, start, "depart");
            } else {
                update("UPDATE accounts SET name = ? WHERE uuid = ?", name, id);
            }
            return null;
        });
    }

    public synchronized long balance(UUID id) throws SQLException {
        return number("SELECT balance FROM accounts WHERE uuid = ?", id);
    }

    /** Ajoute ou retire. Retourne false, sans rien changer, si le compte manque ou serait négatif. */
    public synchronized boolean change(UUID id, long delta, String reason) throws SQLException {
        return transaction(() -> apply(id, delta, reason));
    }

    public synchronized boolean transfer(UUID from, UUID to, long amount) throws SQLException {
        if (amount <= 0 || from.equals(to)) return false;
        return transaction(() -> {
            if (!apply(from, -amount, "pay vers " + to)) return false;
            if (!apply(to, amount, "pay de " + from)) throw new SQLException("Compte absent : " + to);
            return true;
        });
    }

    public synchronized List<Account> top(int limit) throws SQLException {
        try (PreparedStatement ps = prepare(
                "SELECT uuid, name, balance FROM accounts WHERE balance > 0 ORDER BY balance DESC, name LIMIT ?", limit);
             ResultSet rs = ps.executeQuery()) {
            List<Account> accounts = new ArrayList<>();
            while (rs.next()) {
                accounts.add(new Account(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getLong(3)));
            }
            return accounts;
        }
    }

    /** Mort définitive : argent, annonces et objets à récupérer disparaissent. */
    public synchronized void wipe(UUID id) throws SQLException {
        transaction(() -> {
            long lost = number("SELECT balance FROM accounts WHERE uuid = ?", id);
            if (lost > 0) apply(id, -lost, "mort");
            update("DELETE FROM listings WHERE seller = ?", id);
            update("DELETE FROM mailbox WHERE owner = ?", id);
            return null;
        });
    }

    // ─── Cours de la boutique ───────────────────────────────────────────

    /** Crédite le vendeur et compte les objets vendus, dans la même transaction. */
    public synchronized boolean sellToShop(UUID id, String item, int amount, long total) throws SQLException {
        return transaction(() -> {
            if (!apply(id, total, "shop vente " + amount + " " + item)) return false;
            update("INSERT OR IGNORE INTO market (item) VALUES (?)", item);
            update("UPDATE market SET sold = sold + ? WHERE item = ?", amount, item);
            return true;
        });
    }

    public synchronized Map<String, Integer> rates() throws SQLException {
        Map<String, Integer> rates = new HashMap<>();
        pairs("SELECT item, rate FROM market").forEach((item, rate) -> rates.put(item, rate.intValue()));
        return rates;
    }

    public synchronized Map<String, Long> soldThisHour() throws SQLException {
        return pairs("SELECT item, sold FROM market WHERE sold > 0");
    }

    /** Dernière heure traitée, 0 si le marché n'a jamais tourné. */
    public synchronized long marketHour() throws SQLException {
        return number("SELECT hour FROM market_hour WHERE id = 1");
    }

    /** Enregistre les nouveaux cours et remet les compteurs de vente à zéro. */
    public synchronized void saveMarket(Map<String, Integer> rates, long hour) throws SQLException {
        transaction(() -> {
            for (Map.Entry<String, Integer> entry : rates.entrySet()) {
                update("INSERT OR IGNORE INTO market (item) VALUES (?)", entry.getKey());
                update("UPDATE market SET rate = ? WHERE item = ?", entry.getValue(), entry.getKey());
            }
            update("UPDATE market SET sold = 0");
            return update("INSERT OR REPLACE INTO market_hour (id, hour) VALUES (1, ?)", hour);
        });
    }

    // ─── Hôtel de vente ─────────────────────────────────────────────────

    /** Retourne false si le vendeur a atteint sa limite (annonces + objets à récupérer). */
    public synchronized boolean publish(UUID seller, String name, byte[] item, long price,
                                        long expiresAt, int limit) throws SQLException {
        return transaction(() -> {
            long used = number("SELECT COUNT(*) FROM listings WHERE seller = ?", seller)
                    + number("SELECT COUNT(*) FROM mailbox WHERE owner = ?", seller);
            if (used >= limit) return false;
            update("INSERT INTO listings (seller, seller_name, item, price, expires_at) VALUES (?, ?, ?, ?, ?)",
                    seller, name, item, price, expiresAt);
            return true;
        });
    }

    public synchronized long countListings(long now) throws SQLException {
        return number("SELECT COUNT(*) FROM listings WHERE expires_at > ?", now);
    }

    public synchronized List<Listing> listings(long now, int limit, int offset) throws SQLException {
        return listings("SELECT * FROM listings WHERE expires_at > ? ORDER BY id DESC LIMIT ? OFFSET ?", now, limit, offset);
    }

    public synchronized List<Listing> listingsOf(UUID seller) throws SQLException {
        return listings("SELECT * FROM listings WHERE seller = ? ORDER BY id DESC", seller);
    }

    /**
     * Débite l'acheteur, crédite le vendeur (moins la taxe) et retire l'annonce.
     * Si le résultat est DONE, l'appelant doit remettre l'objet à l'acheteur.
     */
    public synchronized Purchase buy(long listing, UUID buyer, long now, int taxPercent) throws SQLException {
        return transaction(() -> {
            List<Listing> found = listings("SELECT * FROM listings WHERE id = ? AND expires_at > ?", listing, now);
            if (found.isEmpty()) return Purchase.GONE;
            Listing sale = found.getFirst();
            if (sale.seller().equals(buyer)) return Purchase.OWN;
            if (!apply(buyer, -sale.price(), "hdv achat " + listing)) return Purchase.TOO_POOR;
            long income = sale.price() - Money.tax(sale.price(), taxPercent);
            if (!apply(sale.seller(), income, "hdv vente " + listing)) {
                throw new SQLException("Compte vendeur absent : " + sale.seller());
            }
            update("DELETE FROM listings WHERE id = ?", listing);
            return Purchase.DONE;
        });
    }

    /** L'annonce retirée passe dans les objets à récupérer. */
    public synchronized boolean withdraw(long listing, UUID seller) throws SQLException {
        return transaction(() -> {
            int moved = update("INSERT INTO mailbox (owner, item) SELECT seller, item FROM listings WHERE id = ? AND seller = ?",
                    listing, seller);
            update("DELETE FROM listings WHERE id = ? AND seller = ?", listing, seller);
            return moved == 1;
        });
    }

    public synchronized void expire(long now) throws SQLException {
        transaction(() -> {
            update("INSERT INTO mailbox (owner, item) SELECT seller, item FROM listings WHERE expires_at <= ?", now);
            return update("DELETE FROM listings WHERE expires_at <= ?", now);
        });
    }

    public synchronized List<Mail> mail(UUID owner) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT id, item FROM mailbox WHERE owner = ? ORDER BY id", owner);
             ResultSet rs = ps.executeQuery()) {
            List<Mail> mails = new ArrayList<>();
            while (rs.next()) mails.add(new Mail(rs.getLong(1), rs.getBytes(2)));
            return mails;
        }
    }

    /** Retire l'objet de la boîte. Un deuxième appel retourne vide : pas de duplication. */
    public synchronized Optional<byte[]> takeMail(long id, UUID owner) throws SQLException {
        return transaction(() -> {
            Optional<byte[]> item = mail(owner).stream().filter(m -> m.id() == id).map(Mail::item).findFirst();
            if (item.isPresent()) update("DELETE FROM mailbox WHERE id = ?", id);
            return item;
        });
    }

    @Override
    public synchronized void close() throws SQLException {
        db.close();
    }

    // ─── Outils SQL ─────────────────────────────────────────────────────

    private boolean apply(UUID id, long delta, String reason) throws SQLException {
        if (update("UPDATE accounts SET balance = balance + ? WHERE uuid = ? AND balance + ? >= 0", delta, id, delta) != 1) {
            return false;
        }
        if (delta != 0) log(id, delta, reason);
        return true;
    }

    private void log(UUID id, long delta, String reason) throws SQLException {
        update("INSERT INTO journal (at, uuid, delta, reason) VALUES (?, ?, ?, ?)",
                System.currentTimeMillis(), id, delta, reason);
    }

    private <T> T transaction(Work<T> work) throws SQLException {
        db.setAutoCommit(false);
        try {
            T result = work.run();
            db.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            db.rollback();
            throw e;
        } finally {
            db.setAutoCommit(true);
        }
    }

    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        PreparedStatement ps = db.prepareStatement(sql);
        for (int i = 0; i < values.length; i++) {
            Object value = values[i];
            if (value instanceof byte[] bytes) ps.setBytes(i + 1, bytes);
            else if (value instanceof Number number) ps.setLong(i + 1, number.longValue());
            else ps.setString(i + 1, String.valueOf(value));
        }
        return ps;
    }

    private int update(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values)) {
            return ps.executeUpdate();
        }
    }

    private long number(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    private Map<String, Long> pairs(String sql) throws SQLException {
        try (PreparedStatement ps = prepare(sql); ResultSet rs = ps.executeQuery()) {
            Map<String, Long> found = new HashMap<>();
            while (rs.next()) found.put(rs.getString(1), rs.getLong(2));
            return found;
        }
    }

    private List<Listing> listings(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values); ResultSet rs = ps.executeQuery()) {
            List<Listing> found = new ArrayList<>();
            while (rs.next()) {
                found.add(new Listing(rs.getLong("id"), UUID.fromString(rs.getString("seller")),
                        rs.getString("seller_name"), rs.getBytes("item"), rs.getLong("price"), rs.getLong("expires_at")));
            }
            return found;
        }
    }
}

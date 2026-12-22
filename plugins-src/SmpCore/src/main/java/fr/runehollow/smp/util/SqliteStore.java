package fr.runehollow.smp.util;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Base commune des modules : connexion, transactions et requêtes courtes. */
public abstract class SqliteStore implements AutoCloseable {

    @FunctionalInterface
    protected interface Work<T> {
        T run() throws SQLException;
    }

    private final Connection db;

    protected SqliteStore(Path file, String... tables) throws SQLException, ClassNotFoundException {
        Class.forName("org.sqlite.JDBC");
        db = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement st = db.createStatement()) {
            for (String table : tables) st.execute("CREATE TABLE IF NOT EXISTS " + table);
        }
    }

    /** Tout est enregistré, ou rien. */
    protected <T> T transaction(Work<T> work) throws SQLException {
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

    protected PreparedStatement prepare(String sql, Object... values) throws SQLException {
        PreparedStatement ps = db.prepareStatement(sql);
        for (int i = 0; i < values.length; i++) {
            Object value = values[i];
            if (value instanceof byte[] bytes) ps.setBytes(i + 1, bytes);
            else if (value instanceof Double || value instanceof Float) ps.setDouble(i + 1, ((Number) value).doubleValue());
            else if (value instanceof Number number) ps.setLong(i + 1, number.longValue());
            else ps.setString(i + 1, String.valueOf(value));
        }
        return ps;
    }

    protected int update(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values)) {
            return ps.executeUpdate();
        }
    }

    protected long number(String sql, Object... values) throws SQLException {
        try (PreparedStatement ps = prepare(sql, values); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        db.close();
    }
}

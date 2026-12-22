package fr.runehollow.smp.hardcore;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class SqliteSoulStore implements SoulStore {

    private final Connection connection;

    public SqliteSoulStore(Path file) throws SQLException, ClassNotFoundException {
        Class.forName("org.sqlite.JDBC");
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS souls (
                      uuid TEXT PRIMARY KEY, name TEXT NOT NULL, state TEXT NOT NULL,
                      deaths INTEGER NOT NULL, revivals INTEGER NOT NULL, cause TEXT NOT NULL,
                      died_at INTEGER NOT NULL, place TEXT NOT NULL, revived_by TEXT NOT NULL)""");
        }
    }

    @Override
    public synchronized List<Soul> loadAll() throws SQLException {
        List<Soul> souls = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM souls")) {
            while (rs.next()) {
                souls.add(new Soul(UUID.fromString(rs.getString("uuid")), rs.getString("name"),
                        Soul.State.valueOf(rs.getString("state")), rs.getInt("deaths"),
                        rs.getInt("revivals"), rs.getString("cause"), rs.getLong("died_at"),
                        rs.getString("place"), rs.getString("revived_by")));
            }
        }
        return souls;
    }

    @Override
    public synchronized void save(Soul s) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO souls (uuid, name, state, deaths, revivals, cause, died_at, place, revived_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, s.id().toString());
            ps.setString(2, s.name());
            ps.setString(3, s.state().name());
            ps.setInt(4, s.deaths());
            ps.setInt(5, s.revivals());
            ps.setString(6, s.cause());
            ps.setLong(7, s.diedAt());
            ps.setString(8, s.place());
            ps.setString(9, s.revivedBy());
            ps.executeUpdate();
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}

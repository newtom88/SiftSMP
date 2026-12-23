package fr.runehollow.smp.util;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.List;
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

    private static final List<SqliteStore> OPEN = new CopyOnWriteArrayList<>();

    private final Path file;
    private final Connection db;

    protected SqliteStore(Path file, String... tables) throws SQLException, ClassNotFoundException {
        this.file = file;
        Class.forName("org.sqlite.JDBC");
        db = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement st = db.createStatement()) {
            // Un journal à part : chaque écriture n'attend plus le disque plusieurs fois.
            st.execute("PRAGMA journal_mode = WAL");
            st.execute("PRAGMA synchronous = NORMAL");
            for (String table : tables) st.execute("CREATE TABLE IF NOT EXISTS " + table);
        }
        OPEN.add(this);
    }

    /**
     * Copie saine des bases ouvertes du dossier parent, pour la sauvegarde : copier un fichier pendant qu'on y écrit l'abîme.
     * "folder" n'apparaît qu'une fois complet.
     */
    public static int copyAll(Path folder) throws SQLException, IOException {
        Path work = folder.resolveSibling(folder.getFileName() + ".en-cours");
        empty(work);
        empty(folder);
        Files.createDirectories(work);
        int count = 0;
        for (SqliteStore store : OPEN) {
            if (!folder.toAbsolutePath().getParent().equals(store.file.toAbsolutePath().getParent())) continue;
            count++;
            synchronized (store) {
                store.update("VACUUM INTO ?", work.resolve(store.file.getFileName() + ".copie").toAbsolutePath());
            }
        }
        Files.move(work, folder);
        return count;
    }

    private static void empty(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path each : files) Files.delete(each);
        }
        Files.delete(folder);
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
        OPEN.remove(this);
        db.close();
    }
}

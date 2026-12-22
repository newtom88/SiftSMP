package fr.runehollow.smp.job;

import fr.runehollow.smp.util.SqliteStore;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class JobStore extends SqliteStore {

    /** L'XP est gardée même si le métier n'est plus actif. */
    public record Row(UUID player, Job job, long xp, boolean active, long joinedAt) {
    }

    public JobStore(Path file) throws SQLException, ClassNotFoundException {
        super(file, "jobs (uuid TEXT NOT NULL, job TEXT NOT NULL, xp INTEGER NOT NULL, active INTEGER NOT NULL,"
                + " joined_at INTEGER NOT NULL, PRIMARY KEY (uuid, job))");
    }

    public synchronized List<Row> all() throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM jobs"); ResultSet rs = ps.executeQuery()) {
            List<Row> rows = new ArrayList<>();
            while (rs.next()) {
                Job job = Job.parse(rs.getString("job")).orElse(null);
                if (job != null) rows.add(new Row(UUID.fromString(rs.getString("uuid")), job, rs.getLong("xp"),
                        rs.getInt("active") == 1, rs.getLong("joined_at")));
            }
            return rows;
        }
    }

    public synchronized void save(Collection<Row> rows) throws SQLException {
        transaction(() -> {
            for (Row row : rows) {
                update("INSERT OR REPLACE INTO jobs (uuid, job, xp, active, joined_at) VALUES (?, ?, ?, ?, ?)",
                        row.player(), row.job().name(), row.xp(), row.active() ? 1 : 0, row.joinedAt());
            }
            return null;
        });
    }
}

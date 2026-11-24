package com.vaultdupe.db;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.ScanState;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

public final class ScanSessionDao {
    private final DatabaseManager database;
    public ScanSessionDao(DatabaseManager database) { this.database = database; }

    public long begin(String rootPath) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement(
                    "INSERT INTO scan_sessions(root_path,state,started_at) VALUES(?,?,?)")) {
                statement.setString(1, rootPath);
                statement.setString(2, ScanState.SCANNING.name());
                statement.setString(3, Instant.now().toString());
                statement.executeUpdate();
                try (var id = database.connection().createStatement().executeQuery("SELECT last_insert_rowid()")) {
                    if (!id.next()) throw new SQLException("SQLite did not return a scan session ID");
                    return id.getLong(1);
                }
            } catch (SQLException ex) { throw new IOException("Could not create scan history record", ex); }
        }
    }

    public void finish(long id, ScanState state, long filesScanned, long bytesHashed, long filesSkipped,
                       List<DuplicateCluster> clusters, String failureMessage) throws IOException {
        long wasted = 0;
        for (DuplicateCluster cluster : clusters) wasted = Math.addExact(wasted, cluster.wastedBytes());
        synchronized (database.lock()) {
            var connection = database.connection();
            boolean priorAutoCommit;
            try { priorAutoCommit = connection.getAutoCommit(); connection.setAutoCommit(false); }
            catch (SQLException ex) { throw new IOException("Could not begin scan-result transaction", ex); }
            try {
                try (var update = connection.prepareStatement("""
                            UPDATE scan_sessions SET state=?, finished_at=?, files_scanned=?, bytes_hashed=?,
                              files_skipped=?, duplicate_groups=?, estimated_wasted_bytes=?, failure_message=?
                            WHERE session_id=?
                            """);
                     var deleteGroups = connection.prepareStatement("DELETE FROM duplicate_groups WHERE session_id=?");
                     var insertGroup = connection.prepareStatement("""
                            INSERT INTO duplicate_groups(group_id,session_id,match_type,similarity_score,wasted_bytes)
                            VALUES(?,?,?,?,?)
                            """);
                     var insertItem = connection.prepareStatement("""
                            INSERT INTO duplicate_items(group_id,file_path,file_size,last_modified,file_category)
                            VALUES(?,?,?,?,?)
                            """)) {
                    update.setString(1, state.name());
                    update.setString(2, Instant.now().toString());
                    update.setLong(3, filesScanned);
                    update.setLong(4, bytesHashed);
                    update.setLong(5, filesSkipped);
                    update.setLong(6, clusters.size());
                    update.setLong(7, wasted);
                    update.setString(8, failureMessage);
                    update.setLong(9, id);
                    if (update.executeUpdate() != 1) throw new SQLException("Scan session not found: " + id);

                    deleteGroups.setLong(1, id);
                    deleteGroups.executeUpdate();
                    for (DuplicateCluster cluster : clusters) {
                        insertGroup.setString(1, cluster.id());
                        insertGroup.setLong(2, id);
                        insertGroup.setString(3, cluster.matchType().name());
                        insertGroup.setDouble(4, cluster.similarityScore());
                        insertGroup.setLong(5, cluster.wastedBytes());
                        insertGroup.executeUpdate();
                        for (var file : cluster.files()) {
                            insertItem.setString(1, cluster.id());
                            insertItem.setString(2, file.path().toString());
                            insertItem.setLong(3, file.sizeBytes());
                            insertItem.setLong(4, file.lastModifiedMillis());
                            insertItem.setString(5, file.category().name());
                            insertItem.executeUpdate();
                        }
                    }
                }
                connection.commit();
            } catch (SQLException ex) {
                try { connection.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw new IOException("Could not persist scan result and duplicate groups", ex);
            } finally {
                try { connection.setAutoCommit(priorAutoCommit); }
                catch (SQLException ex) { throw new IOException("Could not restore SQLite transaction mode", ex); }
            }
        }
    }

    public List<ScanSessionSummary> recent(int limit) throws IOException {
        if (limit < 1 || limit > 500) throw new IllegalArgumentException("limit must be between 1 and 500");
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement("""
                    SELECT session_id,root_path,state,started_at,finished_at,files_scanned,
                      duplicate_groups,estimated_wasted_bytes,files_skipped
                    FROM scan_sessions ORDER BY session_id DESC LIMIT ?
                    """)) {
                statement.setInt(1, limit);
                try (var result = statement.executeQuery()) {
                    var rows = new java.util.ArrayList<ScanSessionSummary>();
                    while (result.next()) rows.add(new ScanSessionSummary(result.getLong(1), result.getString(2),
                            result.getString(3), result.getString(4), result.getString(5), result.getLong(6),
                            result.getLong(7), result.getLong(8), result.getLong(9)));
                    return List.copyOf(rows);
                }
            } catch (SQLException ex) { throw new IOException("Could not read scan history", ex); }
        }
    }
}

package com.vaultdupe.db;

import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ReclaimAction;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Instant;

/** Records an action as pending before file changes, then stores its outcome. */
public final class AuditLogDao {
    private final DatabaseManager database;
    public AuditLogDao(DatabaseManager database) { this.database = database; }

    public void validateSelection(long sessionId, FileRecord target, FileRecord keeper, ReclaimAction action) throws IOException {
        String sql = action == ReclaimAction.HARDLINK ? """
                SELECT 1 FROM scan_sessions s
                JOIN duplicate_groups g ON g.session_id=s.session_id AND g.match_type='EXACT_BINARY'
                JOIN duplicate_items target ON target.group_id=g.group_id
                JOIN duplicate_items keeper ON keeper.group_id=g.group_id
                WHERE s.session_id=? AND s.state='COMPLETED'
                  AND target.file_path=? AND target.file_size=? AND target.last_modified=?
                  AND keeper.file_path=? AND keeper.file_size=? AND keeper.last_modified=? LIMIT 1
                """ : """
                SELECT 1 FROM scan_sessions s
                JOIN duplicate_groups g ON g.session_id=s.session_id
                JOIN duplicate_items target ON target.group_id=g.group_id
                WHERE s.session_id=? AND s.state='COMPLETED'
                  AND target.file_path=? AND target.file_size=? AND target.last_modified=? LIMIT 1
                """;
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement(sql)) {
                statement.setLong(1, sessionId);
                statement.setString(2, target.path().toString());
                statement.setLong(3, target.sizeBytes());
                statement.setLong(4, target.lastModifiedMillis());
                if (action == ReclaimAction.HARDLINK) {
                    if (keeper == null) throw new IOException("An exact-match keeper must be selected for a hard link");
                    statement.setString(5, keeper.path().toString());
                    statement.setLong(6, keeper.sizeBytes());
                    statement.setLong(7, keeper.lastModifiedMillis());
                }
                try (var result = statement.executeQuery()) {
                    if (!result.next()) throw new IOException("The selected files are not eligible duplicates from this completed scan");
                }
            } catch (SQLException ex) { throw new IOException("Could not verify the selected duplicate group", ex); }
        }
    }

    public long begin(long sessionId, FileRecord target, FileRecord keeper, ReclaimAction action) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement("""
                    INSERT INTO deletion_audit_log(session_id,file_path,keeper_path,action_type,reclaimed_bytes,status)
                    VALUES(?,?,?,?,?,'PENDING')
                    """)) {
                statement.setLong(1, sessionId);
                statement.setString(2, target.path().toString());
                statement.setString(3, keeper == null ? null : keeper.path().toString());
                statement.setString(4, action.name());
                statement.setLong(5, target.sizeBytes());
                statement.executeUpdate();
                try (var id = database.connection().createStatement().executeQuery("SELECT last_insert_rowid()")) {
                    if (!id.next()) throw new SQLException("SQLite did not return an audit record ID");
                    return id.getLong(1);
                }
            } catch (SQLException ex) { throw new IOException("Could not create audit record", ex); }
        }
    }

    public void complete(long id) throws IOException { update(id, "SUCCEEDED", null); }
    public void fail(long id, String message) throws IOException { update(id, "FAILED", message); }

    private void update(long id, String status, String message) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement(
                    "UPDATE deletion_audit_log SET status=?,failure_message=?,completed_at=? WHERE log_id=?")) {
                statement.setString(1, status);
                statement.setString(2, message);
                statement.setString(3, Instant.now().toString());
                statement.setLong(4, id);
                if (statement.executeUpdate() != 1) throw new SQLException("Audit row not found: " + id);
            } catch (SQLException ex) { throw new IOException("Could not update audit record", ex); }
        }
    }
}

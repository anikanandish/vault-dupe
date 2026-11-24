package com.vaultdupe.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Owns the embedded SQLite connection and initializes the local schema. */
public final class DatabaseManager implements AutoCloseable {
    private final Connection connection;
    private final Object lock = new Object();

    public DatabaseManager(Path databasePath) throws IOException, SQLException {
        Path absolute = databasePath.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        connection = DriverManager.getConnection("jdbc:sqlite:" + absolute);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS scan_sessions (
                      session_id INTEGER PRIMARY KEY AUTOINCREMENT,
                      root_path TEXT NOT NULL,
                      state TEXT NOT NULL,
                      started_at TEXT NOT NULL,
                      finished_at TEXT,
                      files_scanned INTEGER NOT NULL DEFAULT 0,
                      bytes_hashed INTEGER NOT NULL DEFAULT 0,
                      files_skipped INTEGER NOT NULL DEFAULT 0,
                      duplicate_groups INTEGER NOT NULL DEFAULT 0,
                      estimated_wasted_bytes INTEGER NOT NULL DEFAULT 0,
                      failure_message TEXT
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS hash_cache (
                      file_path TEXT PRIMARY KEY,
                      file_size INTEGER NOT NULL,
                      last_modified INTEGER NOT NULL,
                      sha256 TEXT NOT NULL,
                      cached_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS image_hash_cache (
                      file_path TEXT PRIMARY KEY,
                      file_size INTEGER NOT NULL,
                      last_modified INTEGER NOT NULL,
                      dhash INTEGER NOT NULL,
                      cached_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS duplicate_groups (
                      group_id TEXT PRIMARY KEY,
                      session_id INTEGER NOT NULL REFERENCES scan_sessions(session_id) ON DELETE CASCADE,
                      match_type TEXT NOT NULL,
                      similarity_score REAL NOT NULL,
                      wasted_bytes INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS duplicate_items (
                      group_id TEXT NOT NULL REFERENCES duplicate_groups(group_id) ON DELETE CASCADE,
                      file_path TEXT NOT NULL,
                      file_size INTEGER NOT NULL,
                      last_modified INTEGER NOT NULL,
                      file_category TEXT NOT NULL,
                      PRIMARY KEY(group_id,file_path)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS deletion_audit_log (
                      log_id INTEGER PRIMARY KEY AUTOINCREMENT,
                      session_id INTEGER NOT NULL REFERENCES scan_sessions(session_id),
                      file_path TEXT NOT NULL,
                      keeper_path TEXT,
                      action_type TEXT NOT NULL,
                      reclaimed_bytes INTEGER NOT NULL,
                      status TEXT NOT NULL,
                      failure_message TEXT,
                      created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      completed_at TEXT
                    )
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_scan_sessions_started ON scan_sessions(started_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_duplicate_items_path ON duplicate_items(file_path)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_audit_session ON deletion_audit_log(session_id)");
        } catch (SQLException ex) {
            connection.close();
            throw ex;
        }
    }

    Connection connection() { return connection; }
    Object lock() { return lock; }

    @Override public void close() throws SQLException {
        synchronized (lock) { connection.close(); }
    }
}

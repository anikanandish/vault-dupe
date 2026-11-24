package com.vaultdupe.db;

import com.vaultdupe.core.model.FileRecord;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Optional;

public final class HashCacheDao {
    private final DatabaseManager database;
    public HashCacheDao(DatabaseManager database) { this.database = database; }

    public Optional<String> getValidHash(FileRecord file) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement(
                    "SELECT sha256 FROM hash_cache WHERE file_path=? AND file_size=? AND last_modified=?")) {
                statement.setString(1, file.path().toString());
                statement.setLong(2, file.sizeBytes());
                statement.setLong(3, file.lastModifiedMillis());
                try (var result = statement.executeQuery()) { return result.next() ? Optional.of(result.getString(1)) : Optional.empty(); }
            } catch (SQLException ex) { throw new IOException("Could not read SHA-256 cache", ex); }
        }
    }

    public void upsertHash(FileRecord file, String hash) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement("""
                    INSERT INTO hash_cache(file_path,file_size,last_modified,sha256) VALUES(?,?,?,?)
                    ON CONFLICT(file_path) DO UPDATE SET file_size=excluded.file_size,
                      last_modified=excluded.last_modified, sha256=excluded.sha256, cached_at=CURRENT_TIMESTAMP
                    """)) {
                statement.setString(1, file.path().toString());
                statement.setLong(2, file.sizeBytes());
                statement.setLong(3, file.lastModifiedMillis());
                statement.setString(4, hash);
                statement.executeUpdate();
            } catch (SQLException ex) { throw new IOException("Could not update SHA-256 cache", ex); }
        }
    }
}

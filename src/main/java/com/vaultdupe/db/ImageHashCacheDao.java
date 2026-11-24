package com.vaultdupe.db;

import com.vaultdupe.core.model.FileRecord;
import java.io.IOException;
import java.sql.SQLException;
import java.util.OptionalLong;

public final class ImageHashCacheDao {
    private final DatabaseManager database;
    public ImageHashCacheDao(DatabaseManager database) { this.database = database; }

    public OptionalLong getValidHash(FileRecord file) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement(
                    "SELECT dhash FROM image_hash_cache WHERE file_path=? AND file_size=? AND last_modified=?")) {
                statement.setString(1, file.path().toString());
                statement.setLong(2, file.sizeBytes());
                statement.setLong(3, file.lastModifiedMillis());
                try (var result = statement.executeQuery()) { return result.next() ? OptionalLong.of(result.getLong(1)) : OptionalLong.empty(); }
            } catch (SQLException ex) { throw new IOException("Could not read image hash cache", ex); }
        }
    }

    public void upsertHash(FileRecord file, long hash) throws IOException {
        synchronized (database.lock()) {
            try (var statement = database.connection().prepareStatement("""
                    INSERT INTO image_hash_cache(file_path,file_size,last_modified,dhash) VALUES(?,?,?,?)
                    ON CONFLICT(file_path) DO UPDATE SET file_size=excluded.file_size,
                      last_modified=excluded.last_modified, dhash=excluded.dhash, cached_at=CURRENT_TIMESTAMP
                    """)) {
                statement.setString(1, file.path().toString());
                statement.setLong(2, file.sizeBytes());
                statement.setLong(3, file.lastModifiedMillis());
                statement.setLong(4, hash);
                statement.executeUpdate();
            } catch (SQLException ex) { throw new IOException("Could not update image hash cache", ex); }
        }
    }
}

package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.ScanState;
import com.vaultdupe.db.DatabaseManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class StorageEngineServiceTest {
    @TempDir Path temp;

    @Test
    void scanFindsExactCopiesPersistsHistoryAndReusesTheHashCache() throws Exception {
        Path folder = Files.createDirectory(temp.resolve("scan"));
        byte[] contents = "same bytes across two files".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(folder.resolve("original.txt"), contents);
        Files.write(folder.resolve("copy.txt"), contents);
        Files.writeString(folder.resolve("unique.txt"), "a unique file with another length");

        try (DatabaseManager database = new DatabaseManager(temp.resolve("db/vaultdupe.db"));
             StorageEngineService engine = new StorageEngineService(database)) {
            ScanResult first = engine.startScan(folder, ignored -> { }).get(15, TimeUnit.SECONDS);
            ScanResult second = engine.startScan(folder, ignored -> { }).get(15, TimeUnit.SECONDS);

            assertEquals(ScanState.COMPLETED, first.state());
            assertEquals(3, first.filesScanned());
            assertEquals(1, first.clusters().size());
            assertEquals(ScanState.COMPLETED, second.state());
            assertEquals(0, second.bytesHashed(), "unchanged duplicate contents should reuse the SHA-256 cache");

            var history = engine.recentScans(10);
            assertEquals(2, history.size());
            assertEquals(1, history.get(0).duplicateGroups());
            assertEquals(contents.length, history.get(0).estimatedWastedBytes());
        }
    }

    @Test
    void invalidScanRootReturnsAUsefulFailureAndRecordsIt() throws Exception {
        try (DatabaseManager database = new DatabaseManager(temp.resolve("invalid-db/vaultdupe.db"));
             StorageEngineService engine = new StorageEngineService(database)) {
            ScanResult result = engine.startScan(temp.resolve("missing-folder"), ignored -> { })
                    .get(15, TimeUnit.SECONDS);

            assertEquals(ScanState.FAILED, result.state());
            assertTrue(result.warnings().stream().anyMatch(w -> w.contains("Scan path is not a directory")));
            assertEquals("FAILED", engine.recentScans(1).get(0).state());
        }
    }
}

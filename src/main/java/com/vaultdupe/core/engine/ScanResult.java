package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ScanState;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

public record ScanResult(long sessionId, Path root, ScanState state, Instant startedAt, Instant finishedAt,
                         long filesScanned, long bytesHashed, long filesSkipped,
                         List<FileRecord> scannedFiles, List<DuplicateCluster> clusters, List<String> warnings) {
    public ScanResult {
        root = root.toAbsolutePath().normalize();
        scannedFiles = List.copyOf(scannedFiles);
        clusters = List.copyOf(clusters);
        warnings = List.copyOf(warnings);
    }
    public long estimatedWastedBytes() {
        return clusters.stream().mapToLong(DuplicateCluster::wastedBytes).sum();
    }
}

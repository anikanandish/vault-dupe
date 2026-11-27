package com.vaultdupe.core.model;

import java.util.List;
import java.util.UUID;

/** A set of files considered duplicates; perceptual clusters are suggestions for review. */
public record DuplicateCluster(String id, MatchType matchType, double similarityScore,
                               List<FileRecord> files, long wastedBytes) {
    public DuplicateCluster(List<FileRecord> files) {
        this(UUID.randomUUID().toString(), MatchType.EXACT_BINARY, 100.0, List.copyOf(files), exactWasted(files));
    }

    public static DuplicateCluster perceptual(List<FileRecord> files, double similarityScore) {
        return new DuplicateCluster(UUID.randomUUID().toString(), MatchType.PERCEPTUAL_IMAGE,
                similarityScore, List.copyOf(files), estimatedWasted(files));
    }

    public static DuplicateCluster similarPresentation(List<FileRecord> files, double similarityScore) {
        return new DuplicateCluster(UUID.randomUUID().toString(), MatchType.SIMILAR_PRESENTATION,
                similarityScore, List.copyOf(files), estimatedWasted(files));
    }

    public static DuplicateCluster similarDocument(List<FileRecord> files, double similarityScore) {
        return new DuplicateCluster(UUID.randomUUID().toString(), MatchType.SIMILAR_DOCUMENT,
                similarityScore, List.copyOf(files), estimatedWasted(files));
    }

    public DuplicateCluster {
        files = List.copyOf(files);
        if (files.size() < 2) throw new IllegalArgumentException("A duplicate cluster requires at least two files");
        if (matchType == null) throw new IllegalArgumentException("matchType is required");
        if (similarityScore < 0 || similarityScore > 100) throw new IllegalArgumentException("similarityScore must be 0..100");
        if (wastedBytes < 0) throw new IllegalArgumentException("wastedBytes cannot be negative");
    }

    private static long exactWasted(List<FileRecord> files) {
        return files.isEmpty() ? 0 : Math.multiplyExact(files.get(0).sizeBytes(), files.size() - 1L);
    }

    private static long estimatedWasted(List<FileRecord> files) {
        long total = 0;
        long keeperSize = 0;
        for (FileRecord file : files) {
            total = Math.addExact(total, file.sizeBytes());
            keeperSize = Math.max(keeperSize, file.sizeBytes());
        }
        return total - keeperSize;
    }

    public String formattedWastedBytes() {
        return String.format(java.util.Locale.ROOT, "%.2f MiB", wastedBytes / (1024.0 * 1024.0));
    }
}

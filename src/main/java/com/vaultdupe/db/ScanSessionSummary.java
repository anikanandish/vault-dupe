package com.vaultdupe.db;

public record ScanSessionSummary(long sessionId, String rootPath, String state, String startedAt,
                                 String finishedAt, long filesScanned, long duplicateGroups,
                                 long estimatedWastedBytes, long filesSkipped) {}

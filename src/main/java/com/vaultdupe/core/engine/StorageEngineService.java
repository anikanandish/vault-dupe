package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ReclaimAction;
import com.vaultdupe.core.model.ScanState;
import com.vaultdupe.core.strategy.ReclaimResult;
import com.vaultdupe.core.strategy.ReclaimService;
import com.vaultdupe.db.AuditLogDao;
import com.vaultdupe.db.DatabaseManager;
import com.vaultdupe.db.HashCacheDao;
import com.vaultdupe.db.ImageHashCacheDao;
import com.vaultdupe.db.ScanSessionSummary;
import com.vaultdupe.db.ScanSessionDao;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Asynchronous facade for discovery, exact matching, perceptual matching, and scan history. */
public final class StorageEngineService implements AutoCloseable {
    private final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "vaultdupe-scan");
        thread.setDaemon(true);
        return thread;
    });
    private final DatabaseManager database;
    private final ScanSessionDao sessions;
    private final ReclaimService reclaim;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicBoolean running = new AtomicBoolean();

    public StorageEngineService(DatabaseManager database) {
        this.database = database;
        this.sessions = new ScanSessionDao(database);
        this.reclaim = new ReclaimService(new AuditLogDao(database));
    }

    public CompletableFuture<ScanResult> startScan(Path root, Consumer<ScanProgress> progress) {
        return startScan(root, ScanOptions.defaults(), progress);
    }

    public CompletableFuture<ScanResult> startScan(Path root, ScanOptions options, Consumer<ScanProgress> progress) {
        if (!running.compareAndSet(false, true))
            return CompletableFuture.failedFuture(new IllegalStateException("A scan is already running"));
        cancelled.set(false);
        Consumer<ScanProgress> listener = progress == null ? ignored -> { } : progress;
        return CompletableFuture.supplyAsync(() -> runScan(root, options, listener), executor)
                .whenComplete((result, error) -> running.set(false));
    }

    public void cancelScan() { cancelled.set(true); }
    public boolean isScanning() { return running.get(); }

    public List<ScanSessionSummary> recentScans(int limit) throws IOException { return sessions.recent(limit); }

    /** Run this file action on a worker thread; it changes files and writes an audit record. */
    public ReclaimResult reclaim(long sessionId, FileRecord target, FileRecord keeper, ReclaimAction action) throws IOException {
        return reclaim.reclaim(sessionId, target, keeper, action);
    }

    private ScanResult runScan(Path root, ScanOptions options, Consumer<ScanProgress> progress) {
        Path normalized = root.toAbsolutePath().normalize();
        Instant startedAt = Instant.now();
        long sessionId = -1;
        long filesScanned = 0;
        long bytesHashed = 0;
        long filesSkipped = 0;
        List<com.vaultdupe.core.model.FileRecord> scannedFiles = List.of();
        List<DuplicateCluster> clusters = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        ScanState state = ScanState.FAILED;
        String failure = null;
        try {
            sessionId = sessions.begin(normalized.toString());
            FileWalker walker = new FileWalker();
            ScanSnapshot snapshot = walker.walk(normalized, cancelled::get, progress);
            scannedFiles = snapshot.files();
            filesScanned = snapshot.files().size();
            filesSkipped += snapshot.skippedFiles();
            warnings.addAll(snapshot.warnings());

            ExactDuplicateScanner.StageResult exact = new ExactDuplicateScanner(new HashCacheDao(database))
                    .scan(options.exactMatching() ? snapshot.files() : List.of(), cancelled::get, progress);
            clusters.addAll(exact.clusters());
            bytesHashed += exact.bytesHashed();
            filesSkipped += exact.skipped();
            mergeWarnings(warnings, exact.warnings());

            if (options.perceptualImageMatching() && !cancelled.get()) {
                PerceptualDuplicateScanner.StageResult perceptual = new PerceptualDuplicateScanner(new ImageHashCacheDao(database))
                        .scan(snapshot.files(), exact.hashesByPath(), options.maxImageHammingDistance(), cancelled::get, progress);
                clusters.addAll(perceptual.clusters());
                filesSkipped += perceptual.skipped();
                mergeWarnings(warnings, perceptual.warnings());
            }
            if (options.similarPresentationMatching() && !cancelled.get()) {
                PresentationSimilarityScanner.StageResult presentation = new PresentationSimilarityScanner()
                        .scan(snapshot.files(), exact.hashesByPath(), cancelled::get, progress);
                clusters.addAll(presentation.clusters());
                filesSkipped += presentation.skipped();
                mergeWarnings(warnings, presentation.warnings());
            }
            state = cancelled.get() ? ScanState.CANCELLED : ScanState.COMPLETED;
        } catch (Exception ex) {
            failure = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            warnings.add("Scan failed: " + failure);
        }

        Instant finishedAt = Instant.now();
        if (sessionId >= 0) {
            try { sessions.finish(sessionId, state, filesScanned, bytesHashed, filesSkipped, clusters, failure); }
            catch (IOException ex) {
                if (failure == null) failure = "Could not save scan result: " + ex.getMessage();
                warnings.add(failure);
                state = ScanState.FAILED;
            }
        }
        progress.accept(new ScanProgress(ScanProgress.Stage.COMPLETE, filesScanned, filesScanned, null));
        return new ScanResult(sessionId, normalized, state, startedAt, finishedAt,
                filesScanned, bytesHashed, filesSkipped, scannedFiles, clusters, warnings);
    }

    private static void mergeWarnings(List<String> destination, List<String> incoming) {
        for (String warning : incoming) ExactDuplicateScanner.addWarning(destination, warning);
    }

    @Override public void close() {
        cancelScan();
        executor.shutdownNow();
    }
}

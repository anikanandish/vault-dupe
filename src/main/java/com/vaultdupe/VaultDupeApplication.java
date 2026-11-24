package com.vaultdupe;

import com.vaultdupe.core.engine.ScanProgress;
import com.vaultdupe.core.engine.ScanResult;
import com.vaultdupe.core.engine.StorageEngineService;
import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.ScanState;
import com.vaultdupe.db.DatabaseManager;
import com.vaultdupe.db.ScanSessionDao;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;

/** Command-line entry point for the same backend used by the JavaFX desktop interface. */
public final class VaultDupeApplication {
    private VaultDupeApplication() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && (args[0].equals("--help") || args[0].equals("-h"))) {
            printUsage();
            return;
        }
        Path databasePath = Path.of("data", "vaultdupe.db");
        try (DatabaseManager database = new DatabaseManager(databasePath)) {
            if (args.length == 1 && args[0].equals("--history")) {
                var history = new ScanSessionDao(database).recent(20);
                if (history.isEmpty()) System.out.println("No scans recorded yet.");
                for (var session : history) System.out.printf("#%d  %-9s  %s files  %d groups  %.2f MiB estimated  %s%n",
                        session.sessionId(), session.state(), session.filesScanned(), session.duplicateGroups(),
                        session.estimatedWastedBytes() / (1024.0 * 1024.0), session.rootPath());
                return;
            }
            if (args.length != 1) {
                printUsage();
                return;
            }

            Path root = Path.of(args[0]).toAbsolutePath().normalize();
            if (!Files.isDirectory(root, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                throw new IllegalArgumentException("Scan path is not a directory: " + root);

            try (StorageEngineService service = new StorageEngineService(database)) {
                Thread shutdownHook = new Thread(service::cancelScan, "vaultdupe-cancel-scan");
                Runtime.getRuntime().addShutdownHook(shutdownHook);
                try {
                    ScanResult result = service.startScan(root, progressPrinter()).join();
                    printResult(result);
                    if (result.state() == ScanState.FAILED)
                        throw new IllegalStateException("Scan failed; see the warnings above");
                } finally {
                    try { Runtime.getRuntime().removeShutdownHook(shutdownHook); }
                    catch (IllegalStateException ignored) { /* JVM shutdown already started. */ }
                }
            }
        }
    }

    private static java.util.function.Consumer<ScanProgress> progressPrinter() {
        AtomicLong lastPrint = new AtomicLong();
        return progress -> {
            long now = System.currentTimeMillis();
            if (progress.stage() == ScanProgress.Stage.COMPLETE || now - lastPrint.get() >= 300) {
                lastPrint.set(now);
                String current = progress.currentPath() == null ? "" : "  " + progress.currentPath();
                System.out.printf("\r%-20s %d%s", progress.stage(), progress.completed(), current);
            }
        };
    }

    private static void printResult(ScanResult result) {
        System.out.println("\nScan " + result.state() + " | session #" + result.sessionId());
        System.out.printf("Files: %d  |  SHA-256 bytes read: %s  |  skipped: %d%n",
                result.filesScanned(), humanBytes(result.bytesHashed()), result.filesSkipped());
        System.out.printf("Duplicate groups: %d  |  estimated recoverable: %s%n",
                result.clusters().size(), humanBytes(result.estimatedWastedBytes()));
        for (DuplicateCluster cluster : result.clusters()) {
            System.out.printf("\n%s — %s — %.1f%% match — estimated %s%n", cluster.matchType(), cluster.id(),
                    cluster.similarityScore(), humanBytes(cluster.wastedBytes()));
            for (var file : cluster.files()) System.out.printf("  %s  (%s)%n", file.path(), file.formattedSize());
        }
        if (!result.warnings().isEmpty()) {
            System.out.println("\nWarnings (first " + result.warnings().size() + "): ");
            result.warnings().forEach(warning -> System.out.println("  " + warning));
        }
    }

    private static String humanBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024.0; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(java.util.Locale.ROOT, "%.2f %s", value, units[unit]);
    }

    private static void printUsage() {
        System.out.println("VaultDupe backend usage:");
        System.out.println("  mvn exec:java \"-Dexec.args=C:\\path\\to\\folder\"");
        System.out.println("  mvn exec:java \"-Dexec.args=--history\"");
        System.out.println("  mvn exec:java \"-Dexec.args=--help\"");
        System.out.println("Scans only report matches. They do not modify or remove scanned files.");
    }
}

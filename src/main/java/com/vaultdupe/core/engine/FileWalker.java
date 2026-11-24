package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.FileRecord;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Traverses a root without following symbolic links and records inaccessible entries as warnings. */
final class FileWalker {
    ScanSnapshot walk(Path root, BooleanSupplier cancelled, Consumer<ScanProgress> progress) throws IOException {
        Path normalized = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Scan path is not a directory: " + normalized);
        List<FileRecord> files = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        long[] skipped = {0};
        Files.walkFileTree(normalized, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (cancelled.getAsBoolean()) return FileVisitResult.TERMINATE;
                return attrs.isSymbolicLink() ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (cancelled.getAsBoolean()) return FileVisitResult.TERMINATE;
                if (attrs.isRegularFile() && !attrs.isSymbolicLink()) {
                    files.add(new FileRecord(file, attrs.size(), attrs.lastModifiedTime().toMillis()));
                    progress.accept(new ScanProgress(ScanProgress.Stage.DISCOVERY, files.size(), -1, file));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult visitFileFailed(Path file, IOException error) {
                skipped[0]++;
                if (warnings.size() < 100) warnings.add("Skipped " + file + ": " + error.getMessage());
                return FileVisitResult.CONTINUE;
            }

            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) {
                if (error != null) {
                    skipped[0]++;
                    if (warnings.size() < 100) warnings.add("Could not finish directory " + dir + ": " + error.getMessage());
                }
                return cancelled.getAsBoolean() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }
        });
        return new ScanSnapshot(files, skipped[0], warnings);
    }
}

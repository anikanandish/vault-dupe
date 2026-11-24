package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.MatchType;
import com.vaultdupe.db.HashCacheDao;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Exact byte matcher: size bucket, prefix digest, then cached or streamed SHA-256. */
public final class ExactDuplicateScanner {
    private static final int PREFIX_BYTES = 4096;
    private static final int BUFFER_BYTES = 64 * 1024;
    private final HashCacheDao cache;

    ExactDuplicateScanner(HashCacheDao cache) { this.cache = cache; }

    StageResult scan(List<FileRecord> files, BooleanSupplier cancelled, Consumer<ScanProgress> progress) throws IOException {
        Map<Long, List<FileRecord>> bySize = new HashMap<>();
        for (FileRecord file : files) bySize.computeIfAbsent(file.sizeBytes(), ignored -> new ArrayList<>()).add(file);
        Map<String, List<FileRecord>> byPrefix = new HashMap<>();
        List<String> warnings = new ArrayList<>();
        long skipped = 0;

        for (List<FileRecord> bucket : bySize.values()) {
            if (cancelled.getAsBoolean()) break;
            if (bucket.size() < 2) continue;
            for (FileRecord file : bucket) {
                if (cancelled.getAsBoolean()) break;
                try {
                    assertUnchanged(file);
                    String prefix = prefix(file.path());
                    assertUnchanged(file);
                    byPrefix.computeIfAbsent(file.sizeBytes() + ":" + prefix, ignored -> new ArrayList<>()).add(file);
                } catch (IOException ex) {
                    skipped++;
                    addWarning(warnings, "Skipped changing or unreadable file " + file.path() + ": " + ex.getMessage());
                }
            }
        }

        Map<String, List<FileRecord>> byHash = new HashMap<>();
        Map<Path, String> hashesByPath = new HashMap<>();
        long bytesHashed = 0;
        long completed = 0;
        long candidateCount = byPrefix.values().stream().filter(group -> group.size() > 1).mapToLong(List::size).sum();
        for (List<FileRecord> bucket : byPrefix.values()) {
            if (cancelled.getAsBoolean()) break;
            if (bucket.size() < 2) continue;
            for (FileRecord file : bucket) {
                if (cancelled.getAsBoolean()) break;
                try { assertUnchanged(file); }
                catch (IOException ex) {
                    skipped++;
                    addWarning(warnings, "Skipped changing or unreadable file " + file.path() + ": " + ex.getMessage());
                    continue;
                }
                String hash = cache.getValidHash(file).orElse(null);
                try { assertUnchanged(file); }
                catch (IOException ex) {
                    skipped++;
                    addWarning(warnings, "Skipped changing or unreadable file " + file.path() + ": " + ex.getMessage());
                    continue;
                }
                if (hash == null) {
                    try {
                        hash = sha256(file.path(), cancelled);
                        assertUnchanged(file);
                    } catch (IOException ex) {
                        if (cancelled.getAsBoolean()) break;
                        skipped++;
                        addWarning(warnings, "Skipped changing or unreadable file " + file.path() + ": " + ex.getMessage());
                        continue;
                    }
                    bytesHashed = Math.addExact(bytesHashed, file.sizeBytes());
                    cache.upsertHash(file, hash);
                }
                byHash.computeIfAbsent(hash, ignored -> new ArrayList<>()).add(file);
                hashesByPath.put(file.path(), hash);
                progress.accept(new ScanProgress(ScanProgress.Stage.EXACT_MATCH, ++completed, candidateCount, file.path()));
            }
        }

        List<DuplicateCluster> clusters = byHash.values().stream().filter(group -> group.size() > 1)
                .map(group -> group.stream().sorted(Comparator.comparing(f -> f.path().toString())).toList())
                .map(group -> new DuplicateCluster(java.util.UUID.randomUUID().toString(), MatchType.EXACT_BINARY,
                        100, group, Math.multiplyExact(group.get(0).sizeBytes(), group.size() - 1L)))
                .toList();
        return new StageResult(clusters, bytesHashed, skipped, warnings, hashesByPath);
    }

    public static String sha256(Path path) throws IOException {
        return sha256(path, () -> false);
    }

    private static String sha256(Path path, BooleanSupplier cancelled) throws IOException {
        MessageDigest digest = newDigest();
        ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_BYTES);
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            while (true) {
                if (cancelled.getAsBoolean()) throw new InterruptedIOException("Scan cancelled");
                int read = channel.read(buffer);
                if (read < 0) break;
                if (read == 0) continue;
                buffer.flip();
                digest.update(buffer);
                buffer.clear();
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String prefix(Path path) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(PREFIX_BYTES);
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            while (buffer.hasRemaining()) {
                int read = channel.read(buffer);
                if (read < 0) break;
                if (read == 0) continue;
            }
        }
        buffer.flip();
        MessageDigest digest = newDigest();
        digest.update(buffer);
        return HexFormat.of().formatHex(digest.digest());
    }

    static boolean unchanged(FileRecord record) {
        try { assertUnchanged(record); return true; }
        catch (IOException ex) { return false; }
    }

    private static void assertUnchanged(FileRecord record) throws IOException {
        BasicFileAttributes now = Files.readAttributes(record.path(), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!now.isRegularFile() || now.isSymbolicLink() || now.size() != record.sizeBytes()
                || now.lastModifiedTime().toMillis() != record.lastModifiedMillis())
            throw new IOException("File metadata changed during scan");
    }

    private static MessageDigest newDigest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is unavailable", ex); }
    }

    static void addWarning(List<String> warnings, String message) {
        if (warnings.size() < 100) warnings.add(message);
    }

    record StageResult(List<DuplicateCluster> clusters, long bytesHashed, long skipped, List<String> warnings,
                       Map<Path, String> hashesByPath) {
        StageResult {
            clusters = List.copyOf(clusters);
            warnings = List.copyOf(warnings);
            hashesByPath = Map.copyOf(hashesByPath);
        }
    }
}

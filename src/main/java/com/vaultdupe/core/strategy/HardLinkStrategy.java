package com.vaultdupe.core.strategy;

import com.vaultdupe.core.engine.ExactDuplicateScanner;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ReclaimAction;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.UUID;

/** Replaces an exact duplicate with a hard link, retaining the duplicate path and its contents. */
public final class HardLinkStrategy implements ReclaimStrategy {
    @Override public ReclaimResult reclaim(FileRecord target, FileRecord keeper) throws IOException {
        if (keeper == null) throw new IOException("A keeper file is required for hard-link reclaim");
        requireRegularFile(target.path(), "duplicate");
        requireRegularFile(keeper.path(), "keeper");
        if (target.path().equals(keeper.path())) throw new IOException("Duplicate and keeper paths must differ");
        if (target.sizeBytes() != keeper.sizeBytes()) throw new IOException("Hard-link reclaim requires an exact-size match");
        if (Files.isSameFile(target.path(), keeper.path()))
            return new ReclaimResult(ReclaimAction.HARDLINK, target.path(), keeper.path(), 0, Instant.now());

        String targetHash = ExactDuplicateScanner.sha256(target.path());
        String keeperHash = ExactDuplicateScanner.sha256(keeper.path());
        if (!targetHash.equals(keeperHash)) throw new IOException("Files are not byte-for-byte identical; refusing hard-link replacement");
        assertUnchanged(target);
        assertUnchanged(keeper);
        Path parent = target.path().getParent();
        if (parent == null) throw new IOException("Duplicate has no parent directory");
        Path temporaryLink = parent.resolve(".vaultdupe-" + UUID.randomUUID() + ".link");
        try {
            Files.createLink(temporaryLink, keeper.path());
            if (!Files.isSameFile(temporaryLink, keeper.path())) throw new IOException("Could not verify temporary hard link");
            if (!targetHash.equals(ExactDuplicateScanner.sha256(temporaryLink)))
                throw new IOException("Keeper contents changed while preparing the hard link");
            assertUnchanged(target);
            try {
                Files.move(temporaryLink, target.path(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporaryLink, target.path(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                if (!Files.exists(target.path(), LinkOption.NOFOLLOW_LINKS) && Files.exists(temporaryLink, LinkOption.NOFOLLOW_LINKS)) {
                    try { Files.move(temporaryLink, target.path(), StandardCopyOption.REPLACE_EXISTING); }
                    catch (IOException restoreFailure) { ex.addSuppressed(restoreFailure); }
                }
                throw ex;
            }
            return new ReclaimResult(ReclaimAction.HARDLINK, target.path(), keeper.path(), target.sizeBytes(), Instant.now());
        } finally {
            Files.deleteIfExists(temporaryLink);
        }
    }

    private static void requireRegularFile(Path path, String label) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path))
            throw new IOException("The " + label + " is missing, not a regular file, or is a symbolic link: " + path);
    }

    private static void assertUnchanged(FileRecord record) throws IOException {
        var attributes = Files.readAttributes(record.path(), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile() || attributes.isSymbolicLink() || attributes.size() != record.sizeBytes()
                || attributes.lastModifiedTime().toMillis() != record.lastModifiedMillis())
            throw new IOException("The selected file changed since the scan; scan again before reclaiming it");
    }
}

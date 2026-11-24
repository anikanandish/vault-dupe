package com.vaultdupe.core.strategy;

import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.ReclaimAction;
import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Instant;

/** Moves the selected file to the operating system trash; never falls back to permanent deletion. */
public final class TrashBinStrategy implements ReclaimStrategy {
    @Override public ReclaimResult reclaim(FileRecord target, FileRecord keeper) throws IOException {
        if (!Files.isRegularFile(target.path(), LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(target.path()))
            throw new IOException("Trash target is missing, not a regular file, or is a symbolic link: " + target.path());
        var current = Files.readAttributes(target.path(), java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (current.size() != target.sizeBytes() || current.lastModifiedTime().toMillis() != target.lastModifiedMillis())
            throw new IOException("The selected file changed since the scan; scan again before moving it to trash");
        if (!Desktop.isDesktopSupported()) throw new IOException("This environment does not provide desktop trash support");
        Desktop desktop = Desktop.getDesktop();
        if (!desktop.isSupported(Desktop.Action.MOVE_TO_TRASH))
            throw new IOException("The operating system does not expose a trash/recycle-bin action");
        if (!desktop.moveToTrash(target.path().toFile())) throw new IOException("The operating system could not move the file to trash");
        return new ReclaimResult(ReclaimAction.TRASH, target.path(), null, target.sizeBytes(), Instant.now());
    }
}

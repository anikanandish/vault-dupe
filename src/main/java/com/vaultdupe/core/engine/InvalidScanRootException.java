package com.vaultdupe.core.engine;

import java.io.IOException;
import java.nio.file.Path;

/** Raised when a requested scan root is not an existing, traversable directory. */
public final class InvalidScanRootException extends IOException {
    private final Path root;

    public InvalidScanRootException(Path root) {
        super("Scan path is not a directory: " + root.toAbsolutePath().normalize());
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() { return root; }
}

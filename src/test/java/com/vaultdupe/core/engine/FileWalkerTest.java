package com.vaultdupe.core.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FileWalkerTest {
    @TempDir Path temp;

    @Test
    void invalidRootUsesSpecificExceptionType() {
        Path missing = temp.resolve("not-a-folder");
        InvalidScanRootException error = assertThrows(InvalidScanRootException.class,
                () -> new FileWalker().walk(missing, () -> false, ignored -> { }));
        assertEquals(missing.toAbsolutePath().normalize(), error.root());
        assertTrue(error.getMessage().contains("not a directory"));
    }

    @Test
    void discoversOnlyRegularFilesRecursively() throws Exception {
        Path root = Files.createDirectory(temp.resolve("scan"));
        Path nested = Files.createDirectory(root.resolve("nested"));
        Files.writeString(root.resolve("top.txt"), "top");
        Files.writeString(nested.resolve("inside.txt"), "inside");
        Files.createDirectory(root.resolve("empty"));

        var result = new FileWalker().walk(root, () -> false, ignored -> { });
        assertEquals(2, result.files().size());
        assertTrue(result.warnings().isEmpty());
    }
}

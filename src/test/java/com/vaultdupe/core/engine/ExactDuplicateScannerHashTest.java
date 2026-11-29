package com.vaultdupe.core.engine;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ExactDuplicateScannerHashTest {
    @TempDir Path temp;

    @Test
    void recomputedSha256ChangesWhenFileContentChanges() throws Exception {
        Path file = temp.resolve("sample.bin");
        Files.write(file, new byte[]{1, 2, 3, 4});
        String trustedEarlierHash = ExactDuplicateScanner.sha256(file);

        Files.write(file, new byte[]{1, 2, 3, 5});
        String currentHash = ExactDuplicateScanner.sha256(file);

        assertNotEquals(trustedEarlierHash, currentHash,
                "a recomputed digest can reveal content changes when compared with a trusted earlier digest");
    }
}

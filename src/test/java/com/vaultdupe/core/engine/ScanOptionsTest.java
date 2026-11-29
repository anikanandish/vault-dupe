package com.vaultdupe.core.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScanOptionsTest {
    @Test
    void defaultsEnableExactImageAndDocumentModesWithSafeImageThreshold() {
        ScanOptions options = ScanOptions.defaults();

        assertTrue(options.exactMatching());
        assertTrue(options.perceptualImageMatching());
        assertTrue(options.similarDocumentMatching());
        assertEquals(5, options.maxImageHammingDistance());
    }

    @Test
    void rejectsDisabledModesAndUnsupportedHammingThresholds() {
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(false, false, 5, false));
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(true, true, -1, true));
        assertThrows(IllegalArgumentException.class, () -> new ScanOptions(true, true, 17, true));
    }
}

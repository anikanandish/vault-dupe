package com.vaultdupe.core.engine;

import java.nio.file.Path;

public record ScanProgress(Stage stage, long completed, long total, Path currentPath) {
    public enum Stage { DISCOVERY, EXACT_MATCH, PERCEPTUAL_MATCH, PRESENTATION_MATCH, DOCUMENT_MATCH, COMPLETE }
}

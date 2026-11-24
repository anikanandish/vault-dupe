package com.vaultdupe.core.engine;

public record ScanOptions(boolean exactMatching, boolean perceptualImageMatching, int maxImageHammingDistance) {
    public ScanOptions {
        if (!exactMatching && !perceptualImageMatching) throw new IllegalArgumentException("At least one matching mode must be enabled");
        if (maxImageHammingDistance < 0 || maxImageHammingDistance > 16)
            throw new IllegalArgumentException("Hamming distance must be between 0 and 16");
    }
    public static ScanOptions defaults() { return new ScanOptions(true, true, 5); }
}

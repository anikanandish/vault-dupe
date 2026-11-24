package com.vaultdupe.core.model;

import java.nio.file.Path;
import java.util.Locale;

/** Immutable metadata captured while walking a scan root. */
public record FileRecord(Path path, long sizeBytes, long lastModifiedMillis, FileCategory category) {
    public FileRecord(Path path, long sizeBytes, long lastModifiedMillis) {
        this(path, sizeBytes, lastModifiedMillis, FileCategory.fromPath(path));
    }

    public FileRecord {
        path = path.toAbsolutePath().normalize();
        if (sizeBytes < 0) throw new IllegalArgumentException("sizeBytes cannot be negative");
        if (category == null) category = FileCategory.fromPath(path);
    }

    public String formattedSize() {
        if (sizeBytes < 1024) return sizeBytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = sizeBytes;
        int unit = -1;
        do { value /= 1024.0; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }
}

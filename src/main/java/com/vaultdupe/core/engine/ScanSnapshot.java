package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.FileRecord;
import java.util.List;

record ScanSnapshot(List<FileRecord> files, long skippedFiles, List<String> warnings) {
    ScanSnapshot { files = List.copyOf(files); warnings = List.copyOf(warnings); }
}

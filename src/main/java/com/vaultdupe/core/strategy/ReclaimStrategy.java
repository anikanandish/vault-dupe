package com.vaultdupe.core.strategy;

import com.vaultdupe.core.model.FileRecord;
import java.io.IOException;

public interface ReclaimStrategy {
    ReclaimResult reclaim(FileRecord target, FileRecord keeper) throws IOException;
}

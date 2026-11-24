package com.vaultdupe.core.strategy;

import com.vaultdupe.core.model.ReclaimAction;
import java.nio.file.Path;
import java.time.Instant;

public record ReclaimResult(ReclaimAction action, Path target, Path keeper, long reclaimedBytes, Instant completedAt) {}

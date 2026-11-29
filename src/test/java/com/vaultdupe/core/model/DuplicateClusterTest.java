package com.vaultdupe.core.model;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DuplicateClusterTest {
    @Test
    void exactGroupCountsOnlyCopiesBeyondTheKeeperAsPossibleSpace() {
        var files = List.of(
                new FileRecord(Path.of("keeper.bin"), 100, 1),
                new FileRecord(Path.of("copy-a.bin"), 100, 1),
                new FileRecord(Path.of("copy-b.bin"), 100, 1));

        DuplicateCluster cluster = new DuplicateCluster(files);

        assertEquals(MatchType.EXACT_BINARY, cluster.matchType());
        assertEquals(200, cluster.wastedBytes());
        assertEquals(100.0, cluster.similarityScore());
    }

    @Test
    void approximateGroupEstimatesSpaceAfterKeepingTheLargestCopy() {
        DuplicateCluster cluster = DuplicateCluster.perceptual(List.of(
                new FileRecord(Path.of("small.png"), 60, 1),
                new FileRecord(Path.of("large.png"), 100, 1)), 93.75);

        assertEquals(MatchType.PERCEPTUAL_IMAGE, cluster.matchType());
        assertEquals(60, cluster.wastedBytes());
    }

    @Test
    void clusterCopiesItsInputAndRejectsSingleFileGroups() {
        var files = new ArrayList<>(List.of(
                new FileRecord(Path.of("a.bin"), 4, 1),
                new FileRecord(Path.of("b.bin"), 4, 1)));
        DuplicateCluster cluster = new DuplicateCluster(files);
        files.clear();

        assertEquals(2, cluster.files().size());
        assertThrows(UnsupportedOperationException.class, () -> cluster.files().clear());
        assertThrows(IllegalArgumentException.class, () -> new DuplicateCluster(List.of(
                new FileRecord(Path.of("only.bin"), 4, 1))));
    }
}

package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.MatchType;
import com.vaultdupe.core.hash.DifferenceHashCalculator;
import com.vaultdupe.db.DatabaseManager;
import com.vaultdupe.db.ImageHashCacheDao;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PerceptualDuplicateScannerTest {
    @TempDir Path temp;

    @Test
    void visuallySameImagesAreSuggestedEvenWhenTheirBytesDiffer() throws Exception {
        Path first = temp.resolve("first.png");
        Path second = temp.resolve("second.png");
        BufferedImage plain = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        BufferedImage edited = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            plain.setRGB(x, y, new Color(120, 120, 120).getRGB());
            edited.setRGB(x, y, new Color(120, 120, 120).getRGB());
        }
        edited.setRGB(1, 1, Color.RED.getRGB());
        ImageIO.write(plain, "png", first.toFile());
        ImageIO.write(edited, "png", second.toFile());

        assertNotEquals(ExactDuplicateScanner.sha256(first), ExactDuplicateScanner.sha256(second));
        assertEquals(new DifferenceHashCalculator().hash(first), new DifferenceHashCalculator().hash(second));

        var records = List.of(record(first), record(second));
        try (DatabaseManager db = new DatabaseManager(temp.resolve("image-db/vaultdupe.db"))) {
            var result = new PerceptualDuplicateScanner(new ImageHashCacheDao(db))
                    .scan(records, Map.of(first.toAbsolutePath().normalize(), "a", second.toAbsolutePath().normalize(), "b"),
                            5, () -> false, ignored -> { });
            assertEquals(1, result.clusters().size());
            assertEquals(MatchType.PERCEPTUAL_IMAGE, result.clusters().get(0).matchType());
            assertEquals(2, result.clusters().get(0).files().size());
        }
    }

    private static FileRecord record(Path path) throws Exception {
        return new FileRecord(path, Files.size(path), Files.getLastModifiedTime(path).toMillis());
    }
}

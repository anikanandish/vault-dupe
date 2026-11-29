package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.MatchType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class SimilarDocumentScannerTest {
    @TempDir Path temp;

    @Test
    void revisedDocxTextIsReportedAsSimilarityRatherThanExactIdentity() throws Exception {
        String common = "VaultDupe scans a selected folder and compares file contents carefully. "
                + "Exact matches use a cryptographic digest while image and document matches remain "
                + "suggestions. The user reviews paths sizes and previews before choosing a recovery action. "
                + "Scan history is stored locally and scanning never changes the source files.";
        Path firstPath = writeDocx("review.docx", common);
        Path revisedPath = writeDocx("review-revised.docx", common.replace("carefully", "safely"));
        var first = record(firstPath);
        var revised = record(revisedPath);

        SimilarDocumentScanner.StageResult result = new SimilarDocumentScanner().scan(
                List.of(first, revised), Map.of(), () -> false, ignored -> { });

        assertEquals(1, result.clusters().size());
        assertEquals(MatchType.SIMILAR_DOCUMENT, result.clusters().get(0).matchType());
        assertTrue(result.clusters().get(0).similarityScore() >= 76.0);
    }

    @Test
    void ignoresUnsupportedAndTooShortDocumentsWithoutReportingMatches() throws Exception {
        Path shortDoc = writeDocx("short.docx", "only a few words");
        Path textFile = Files.writeString(temp.resolve("notes.txt"), "VaultDupe storage analysis notes with enough words to be readable.");

        SimilarDocumentScanner.StageResult result = new SimilarDocumentScanner().scan(
                List.of(record(shortDoc), record(textFile)), Map.of(), () -> false, ConsumerUtils.noop());

        assertTrue(result.clusters().isEmpty());
        assertEquals(0, result.skipped());
    }

    private Path writeDocx(String name, String text) throws Exception {
        Path path = temp.resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(("<document><body><p><t>" + text + "</t></p></body></document>")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return path;
    }

    private static FileRecord record(Path path) throws Exception {
        return new FileRecord(path, Files.size(path), Files.getLastModifiedTime(path).toMillis());
    }

    private static final class ConsumerUtils {
        private static Consumer<ScanProgress> noop() { return ignored -> { }; }
    }
}

package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileCategory;
import com.vaultdupe.core.model.FileRecord;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Suggests similar PPTX decks by comparing normalized text extracted from their slides. */
final class PresentationSimilarityScanner {
    private static final double MIN_SIMILARITY = 0.76;
    private static final int MIN_TEXT_CHARACTERS = 80;

    StageResult scan(List<FileRecord> files, Map<Path, String> exactHashes,
                     BooleanSupplier cancelled, java.util.function.Consumer<ScanProgress> progress) {
        List<FileRecord> presentations = files.stream()
                .filter(file -> file.category() == FileCategory.DOCUMENT && isPowerPoint(file.path()))
                .filter(file -> exactHashes.get(file.path()) == null)
                .toList();
        List<DeckText> decks = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        long skipped = 0;
        long completed = 0;
        for (FileRecord file : presentations) {
            if (cancelled.getAsBoolean()) break;
            try {
                if (!ExactDuplicateScanner.unchanged(file)) throw new IOException("File changed before inspection");
                String text = extractSlideText(file.path());
                if (!ExactDuplicateScanner.unchanged(file)) throw new IOException("File changed during inspection");
                if (text.length() >= MIN_TEXT_CHARACTERS) decks.add(new DeckText(file, shingles(text)));
            } catch (IOException | XMLStreamException ex) {
                skipped++;
                ExactDuplicateScanner.addWarning(warnings, "Could not inspect presentation text in " + file.path() + ": " + ex.getMessage());
            }
            progress.accept(new ScanProgress(ScanProgress.Stage.PRESENTATION_MATCH, ++completed,
                    presentations.size(), file.path()));
        }

        List<DuplicateCluster> clusters = new ArrayList<>();
        for (int i = 0; i < decks.size() && !cancelled.getAsBoolean(); i++) {
            DeckText left = decks.get(i);
            for (int j = i + 1; j < decks.size(); j++) {
                if (cancelled.getAsBoolean()) break;
                DeckText right = decks.get(j);
                if (!similarLength(left, right)) continue;
                double score = jaccard(left.shingles(), right.shingles());
                if (score >= MIN_SIMILARITY) {
                    clusters.add(DuplicateCluster.similarPresentation(List.of(left.file(), right.file()), score * 100.0));
                }
            }
        }
        return new StageResult(clusters, skipped, warnings);
    }

    private static boolean isPowerPoint(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".pptx");
    }

    private static String extractSlideText(Path path) throws IOException, XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        setIfSupported(factory, XMLInputFactory.SUPPORT_DTD, false);
        setIfSupported(factory, "javax.xml.stream.isSupportingExternalEntities", false);
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().matches("ppt/slides/slide[0-9]+\\.xml")) continue;
                try (InputStream input = zip.getInputStream(entry)) {
                    var reader = factory.createXMLStreamReader(input);
                    try {
                        while (reader.hasNext()) {
                            if (reader.next() == XMLStreamConstants.START_ELEMENT && "t".equals(reader.getLocalName())) {
                                String word = reader.getElementText();
                                if (!word.isBlank()) text.append(word).append(' ');
                            }
                        }
                    } finally { reader.close(); }
                }
            }
        }
        return normalize(text.toString());
    }

    private static void setIfSupported(XMLInputFactory factory, String name, Object value) {
        try { factory.setProperty(name, value); }
        catch (IllegalArgumentException ignored) { /* Parser implementation does not expose this optional setting. */ }
    }

    private static String normalize(String input) {
        return Normalizer.normalize(input, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private static Set<String> shingles(String text) {
        String[] words = text.split(" ");
        Set<String> result = new HashSet<>();
        if (words.length < 3) {
            for (int i = 0; i < words.length; i++) result.add(words[i]);
        } else {
            for (int i = 0; i <= words.length - 3; i++) result.add(words[i] + " " + words[i + 1] + " " + words[i + 2]);
        }
        return result;
    }

    private static boolean similarLength(DeckText left, DeckText right) {
        int a = left.shingles().size(), b = right.shingles().size();
        return Math.min(a, b) >= Math.ceil(Math.max(a, b) * 0.55);
    }

    private static double jaccard(Set<String> left, Set<String> right) {
        Set<String> intersection = new HashSet<>(left);
        intersection.retainAll(right);
        if (intersection.isEmpty()) return 0;
        Set<String> union = new HashSet<>(left);
        union.addAll(right);
        return intersection.size() / (double) union.size();
    }

    private record DeckText(FileRecord file, Set<String> shingles) { }
    record StageResult(List<DuplicateCluster> clusters, long skipped, List<String> warnings) {
        StageResult { clusters = List.copyOf(clusters); warnings = List.copyOf(warnings); }
    }
}

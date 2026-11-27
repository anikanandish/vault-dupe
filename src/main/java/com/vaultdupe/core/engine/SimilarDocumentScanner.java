package com.vaultdupe.core.engine;

import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileCategory;
import com.vaultdupe.core.model.FileRecord;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Suggests text-similar DOCX, PPTX, and PDF files; it never classifies them as exact copies. */
final class SimilarDocumentScanner {
    private static final double MIN_SIMILARITY = 0.76;
    private static final int MIN_TEXT_CHARACTERS = 80;
    private static final int MAX_DOCUMENT_BYTES = 200 * 1024 * 1024;
    private static final int MAX_PDF_PAGES = 250;
    private static final int MAX_EXTRACTED_CHARACTERS = 2_000_000;

    StageResult scan(List<FileRecord> files, Map<Path, String> exactHashes,
                     BooleanSupplier cancelled, Consumer<ScanProgress> progress) {
        List<FileRecord> documents = files.stream()
                .filter(file -> file.category() == FileCategory.DOCUMENT && supported(file.path()))
                .filter(file -> exactHashes.get(file.path()) == null)
                .toList();
        List<DocumentText> extracted = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        long skipped = 0;
        long completed = 0;
        for (FileRecord file : documents) {
            if (cancelled.getAsBoolean()) break;
            try {
                if (file.sizeBytes() > MAX_DOCUMENT_BYTES) throw new IOException("Document exceeds the 200 MiB text-inspection limit");
                if (!ExactDuplicateScanner.unchanged(file)) throw new IOException("File changed before inspection");
                String text = extractText(file.path());
                if (!ExactDuplicateScanner.unchanged(file)) throw new IOException("File changed during inspection");
                if (text.length() >= MIN_TEXT_CHARACTERS) extracted.add(new DocumentText(file, shingles(text)));
            } catch (IOException | XMLStreamException ex) {
                skipped++;
                ExactDuplicateScanner.addWarning(warnings, "Could not inspect document text in " + file.path() + ": " + ex.getMessage());
            }
            progress.accept(new ScanProgress(ScanProgress.Stage.DOCUMENT_MATCH, ++completed, documents.size(), file.path()));
        }

        List<DuplicateCluster> clusters = new ArrayList<>();
        for (int i = 0; i < extracted.size() && !cancelled.getAsBoolean(); i++) {
            DocumentText left = extracted.get(i);
            for (int j = i + 1; j < extracted.size(); j++) {
                if (cancelled.getAsBoolean()) break;
                DocumentText right = extracted.get(j);
                if (!similarLength(left, right)) continue;
                double score = jaccard(left.shingles(), right.shingles());
                if (score >= MIN_SIMILARITY)
                    clusters.add(DuplicateCluster.similarDocument(List.of(left.file(), right.file()), score * 100.0));
            }
        }
        return new StageResult(clusters, skipped, warnings);
    }

    private static boolean supported(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".docx") || name.endsWith(".pptx") || name.endsWith(".pdf");
    }

    private static String extractText(Path path) throws IOException, XMLStreamException {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) return extractPdf(path);
        if (name.endsWith(".docx")) return extractOfficeXml(path, "word/document.xml");
        return extractPresentation(path);
    }

    private static String extractPdf(Path path) throws IOException {
        try (PDDocument document = Loader.loadPDF(path.toFile())) {
            if (document.getNumberOfPages() > MAX_PDF_PAGES)
                throw new IOException("PDF exceeds the 250 page text-inspection limit");
            PDFTextStripper stripper = new PDFTextStripper();
            BoundedTextWriter output = new BoundedTextWriter(MAX_EXTRACTED_CHARACTERS);
            stripper.writeText(document, output);
            return normalize(output.toString());
        }
    }

    private static String extractPresentation(Path path) throws IOException, XMLStreamException {
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().matches("ppt/slides/slide[0-9]+\\.xml")) continue;
                if (entry.getSize() > MAX_EXTRACTED_CHARACTERS * 4L) throw new IOException("Slide XML exceeds the text-inspection limit");
                readXmlText(zip.getInputStream(entry), text);
            }
        }
        return normalize(text.toString());
    }

    private static String extractOfficeXml(Path path, String targetEntry) throws IOException, XMLStreamException {
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry entry = zip.getEntry(targetEntry);
            if (entry == null) throw new IOException("Required Office document content was not found");
            if (entry.getSize() > MAX_EXTRACTED_CHARACTERS * 4L) throw new IOException("Document XML exceeds the text-inspection limit");
            readXmlText(zip.getInputStream(entry), text);
        }
        return normalize(text.toString());
    }

    private static void readXmlText(InputStream input, StringBuilder target) throws IOException, XMLStreamException {
        try (input) {
            XMLInputFactory factory = XMLInputFactory.newFactory();
            setIfSupported(factory, XMLInputFactory.SUPPORT_DTD, false);
            setIfSupported(factory, "javax.xml.stream.isSupportingExternalEntities", false);
            var reader = factory.createXMLStreamReader(input);
            try {
                while (reader.hasNext()) {
                    if (reader.next() == XMLStreamConstants.START_ELEMENT && "t".equals(reader.getLocalName())) {
                        String word = reader.getElementText();
                        if (!word.isBlank()) target.append(word).append(' ');
                        if (target.length() > MAX_EXTRACTED_CHARACTERS) throw new IOException("Extracted text exceeds the inspection limit");
                    }
                }
            } finally { reader.close(); }
        }
    }

    private static void setIfSupported(XMLInputFactory factory, String name, Object value) {
        try { factory.setProperty(name, value); }
        catch (IllegalArgumentException ignored) { /* Optional parser setting is unavailable. */ }
    }

    private static String normalize(String input) {
        return Normalizer.normalize(input, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim().replaceAll("\\s+", " ");
    }

    private static Set<String> shingles(String text) {
        String[] words = text.split(" ");
        Set<String> result = new HashSet<>();
        if (words.length < 3) {
            for (String word : words) result.add(word);
        } else {
            for (int i = 0; i <= words.length - 3; i++) result.add(words[i] + " " + words[i + 1] + " " + words[i + 2]);
        }
        return result;
    }

    private static boolean similarLength(DocumentText left, DocumentText right) {
        int a = left.shingles().size(), b = right.shingles().size();
        return Math.min(a, b) >= Math.ceil(Math.max(a, b) * 0.55);
    }

    private static double jaccard(Set<String> left, Set<String> right) {
        Set<String> smaller = left.size() <= right.size() ? left : right;
        Set<String> larger = smaller == left ? right : left;
        int intersection = 0;
        for (String shingle : smaller) if (larger.contains(shingle)) intersection++;
        int union = left.size() + right.size() - intersection;
        return union == 0 ? 0 : intersection / (double) union;
    }

    private record DocumentText(FileRecord file, Set<String> shingles) { }
    record StageResult(List<DuplicateCluster> clusters, long skipped, List<String> warnings) {
        StageResult { clusters = List.copyOf(clusters); warnings = List.copyOf(warnings); }
    }

    private static final class BoundedTextWriter extends Writer {
        private final int maxCharacters;
        private final StringBuilder text = new StringBuilder();
        BoundedTextWriter(int maxCharacters) { this.maxCharacters = maxCharacters; }
        @Override public void write(char[] buffer, int offset, int length) throws IOException {
            if (text.length() + length > maxCharacters) throw new IOException("Extracted PDF text exceeds the inspection limit");
            text.append(buffer, offset, length);
        }
        @Override public void flush() { }
        @Override public void close() { }
        @Override public String toString() { return text.toString(); }
    }
}

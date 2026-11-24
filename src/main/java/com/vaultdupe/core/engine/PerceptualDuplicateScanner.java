package com.vaultdupe.core.engine;

import com.vaultdupe.core.hash.DifferenceHashCalculator;
import com.vaultdupe.core.model.DuplicateCluster;
import com.vaultdupe.core.model.FileRecord;
import com.vaultdupe.core.model.FileCategory;
import com.vaultdupe.db.ImageHashCacheDao;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Approximate media matcher based on difference hashes and Hamming distance. */
final class PerceptualDuplicateScanner {
    private final ImageHashCacheDao cache;
    private final DifferenceHashCalculator calculator = new DifferenceHashCalculator();

    PerceptualDuplicateScanner(ImageHashCacheDao cache) { this.cache = cache; }

    StageResult scan(List<FileRecord> files, Map<Path, String> exactHashes, int threshold,
                     BooleanSupplier cancelled, Consumer<ScanProgress> progress) throws IOException {
        List<FileRecord> images = files.stream().filter(file -> file.category() == FileCategory.IMAGE).toList();
        Map<String, FileRecord> onePerExactContent = new LinkedHashMap<>();
        for (FileRecord image : images) {
            String sha = exactHashes.get(image.path());
            onePerExactContent.putIfAbsent(sha == null ? "path:" + image.path() : "sha:" + sha, image);
        }

        Map<Long, List<FileRecord>> byHash = new HashMap<>();
        List<String> warnings = new ArrayList<>();
        long skipped = 0;
        long completed = 0;
        for (FileRecord file : onePerExactContent.values()) {
            if (cancelled.getAsBoolean()) break;
            if (!ExactDuplicateScanner.unchanged(file)) {
                skipped++;
                ExactDuplicateScanner.addWarning(warnings, "Skipped changing image " + file.path());
                continue;
            }
            long hash;
            var cached = cache.getValidHash(file);
            if (cached.isPresent()) hash = cached.getAsLong();
            else {
                try {
                    hash = calculator.hash(file.path());
                    if (!ExactDuplicateScanner.unchanged(file)) throw new IOException("File metadata changed during image decoding");
                    cache.upsertHash(file, hash);
                } catch (IOException ex) {
                    skipped++;
                    ExactDuplicateScanner.addWarning(warnings, "Skipped unsupported, unreadable, or changing image " + file.path() + ": " + ex.getMessage());
                    continue;
                }
            }
            byHash.computeIfAbsent(hash, ignored -> new ArrayList<>()).add(file);
            progress.accept(new ScanProgress(ScanProgress.Stage.PERCEPTUAL_MATCH, ++completed,
                    onePerExactContent.size(), file.path()));
        }

        HammingTree tree = new HammingTree();
        byHash.keySet().forEach(tree::add);
        DisjointSet sets = new DisjointSet();
        Map<FileRecord, Integer> weakestMatch = new HashMap<>();
        for (var entry : byHash.entrySet()) {
            if (cancelled.getAsBoolean()) break;
            long hash = entry.getKey();
            List<FileRecord> sameHash = entry.getValue();
            unionAll(sameHash, sets);
            if (sameHash.size() > 1) for (FileRecord file : sameHash) weakestMatch.put(file, 0);
            for (HashMatch match : tree.within(hash, threshold)) {
                if (Long.compareUnsigned(hash, match.hash()) >= 0) continue;
                List<FileRecord> other = byHash.get(match.hash());
                for (FileRecord left : sameHash) {
                    for (FileRecord right : other) {
                        sets.union(left, right);
                        weakestMatch.merge(left, match.distance(), Math::max);
                        weakestMatch.merge(right, match.distance(), Math::max);
                    }
                }
            }
        }

        Map<FileRecord, List<FileRecord>> components = new HashMap<>();
        for (List<FileRecord> group : byHash.values()) for (FileRecord file : group)
            components.computeIfAbsent(sets.find(file), ignored -> new ArrayList<>()).add(file);
        List<DuplicateCluster> clusters = new ArrayList<>();
        for (List<FileRecord> component : components.values()) {
            if (component.size() < 2) continue;
            component.sort(Comparator.comparing(file -> file.path().toString()));
            int worstDistance = component.stream().mapToInt(file -> weakestMatch.getOrDefault(file, 0)).max().orElse(0);
            double similarity = (64.0 - worstDistance) * 100.0 / 64.0;
            clusters.add(DuplicateCluster.perceptual(component, similarity));
        }
        clusters.sort(Comparator.comparing(c -> c.files().get(0).path().toString()));
        return new StageResult(clusters, skipped, warnings);
    }

    private static void unionAll(List<FileRecord> files, DisjointSet sets) {
        if (files.size() < 2) return;
        FileRecord first = files.get(0);
        for (int i = 1; i < files.size(); i++) sets.union(first, files.get(i));
    }

    record StageResult(List<DuplicateCluster> clusters, long skipped, List<String> warnings) {
        StageResult { clusters = List.copyOf(clusters); warnings = List.copyOf(warnings); }
    }

    private record HashMatch(long hash, int distance) {}

    private static final class HammingTree {
        private Node root;
        void add(long hash) { root = insert(root, hash); }
        List<HashMatch> within(long hash, int radius) {
            List<HashMatch> matches = new ArrayList<>();
            search(root, hash, radius, matches);
            return matches;
        }
        private static Node insert(Node node, long hash) {
            if (node == null) return new Node(hash);
            int distance = Long.bitCount(node.hash ^ hash);
            if (distance != 0) node.children.put(distance, insert(node.children.get(distance), hash));
            return node;
        }
        private static void search(Node node, long target, int radius, List<HashMatch> matches) {
            if (node == null) return;
            int distance = Long.bitCount(node.hash ^ target);
            if (distance <= radius) matches.add(new HashMatch(node.hash, distance));
            int low = Math.max(0, distance - radius);
            int high = distance + radius;
            for (var child : node.children.subMap(low, true, high, true).values()) search(child, target, radius, matches);
        }
        private static final class Node {
            final long hash;
            final TreeMap<Integer, Node> children = new TreeMap<>();
            Node(long hash) { this.hash = hash; }
        }
    }

    private static final class DisjointSet {
        private final Map<FileRecord, FileRecord> parent = new HashMap<>();
        private FileRecord find(FileRecord file) {
            FileRecord current = parent.computeIfAbsent(file, ignored -> file);
            if (!current.equals(file)) {
                current = find(current);
                parent.put(file, current);
            }
            return current;
        }
        private void union(FileRecord left, FileRecord right) {
            FileRecord leftRoot = find(left);
            FileRecord rightRoot = find(right);
            if (!leftRoot.equals(rightRoot)) parent.put(rightRoot, leftRoot);
        }
    }
}

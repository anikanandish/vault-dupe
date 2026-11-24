package com.vaultdupe.ui;

import com.vaultdupe.core.model.FileRecord;
import javafx.geometry.Insets;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A proportional treemap of scanned file bytes grouped by the first directory below the root. */
final class StorageTreemapView extends BorderPane {
    private static final Color[] PALETTE = {
            Color.web("#6954dc"), Color.web("#3867c8"), Color.web("#197d93"), Color.web("#417d63"),
            Color.web("#a26b35"), Color.web("#a34e73"), Color.web("#536caf"), Color.web("#6e58a8")
    };
    private final Canvas canvas = new Canvas(700, 420);
    private final Label summary = new Label("Run a scan to see how the selected folder’s files are distributed.");
    private final List<Tile> drawnTiles = new ArrayList<>();
    private List<Tile> tiles = List.of();

    StorageTreemapView() {
        setPadding(new Insets(18));
        setTop(summary);
        summary.getStyleClass().add("muted");
        BorderPane.setMargin(summary, new Insets(0, 0, 14, 0));
        StackPane holder = new StackPane(canvas);
        holder.getStyleClass().add("treemap-holder");
        canvas.widthProperty().bind(holder.widthProperty());
        canvas.heightProperty().bind(holder.heightProperty());
        canvas.widthProperty().addListener((obs, oldValue, newValue) -> draw());
        canvas.heightProperty().addListener((obs, oldValue, newValue) -> draw());
        setCenter(holder);
        Tooltip tooltip = new Tooltip();
        Tooltip.install(canvas, tooltip);
        canvas.setOnMouseMoved(event -> {
            Tile hovered = drawnTiles.stream().filter(tile -> tile.contains(event.getX(), event.getY())).findFirst().orElse(null);
            tooltip.setText(hovered == null ? "" : hovered.name + "\n" + format(hovered.bytes) + " · " + hovered.files + " files");
        });
    }

    void showFiles(Path root, List<FileRecord> files) {
        Map<String, Aggregate> grouped = new LinkedHashMap<>();
        for (FileRecord file : files) {
            Path relative;
            try { relative = root.toAbsolutePath().normalize().relativize(file.path()); }
            catch (IllegalArgumentException ex) { continue; }
            String group = relative.getNameCount() == 0 ? "Selected folder" : relative.getName(0).toString();
            if (relative.getNameCount() == 1) group = "Files in selected folder";
            Aggregate aggregate = grouped.computeIfAbsent(group, ignored -> new Aggregate());
            aggregate.bytes = Math.addExact(aggregate.bytes, file.sizeBytes());
            aggregate.files++;
        }
        List<Tile> ranked = grouped.entrySet().stream()
                .map(entry -> new Tile(entry.getKey(), entry.getValue().bytes, entry.getValue().files, 0, 0, 0, 0))
                .sorted(Comparator.comparingLong((Tile tile) -> tile.bytes).reversed()).toList();
        if (ranked.size() > 28) {
            List<Tile> limited = new ArrayList<>(ranked.subList(0, 27));
            long otherBytes = 0;
            long otherFiles = 0;
            for (Tile tile : ranked.subList(27, ranked.size())) {
                otherBytes = Math.addExact(otherBytes, tile.bytes);
                otherFiles += tile.files;
            }
            limited.add(new Tile("Other folders", otherBytes, otherFiles, 0, 0, 0, 0));
            ranked = List.copyOf(limited);
        }
        tiles = List.copyOf(ranked);
        long total = files.stream().mapToLong(FileRecord::sizeBytes).sum();
        summary.setText(files.size() + " files · " + format(total) + " total · rectangle area represents file size");
        draw();
    }

    private void draw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width <= 1 || height <= 1) return;
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        graphics.setFill(Color.web("#0d1525"));
        graphics.fillRect(0, 0, width, height);
        drawnTiles.clear();
        if (tiles.isEmpty()) {
            graphics.setFill(Color.web("#8191aa"));
            graphics.setFont(Font.font("Segoe UI", 14));
            graphics.fillText("No file data yet", 20, 30);
            return;
        }
        layout(tiles, 0, 0, width, height, graphics);
    }

    private void layout(List<Tile> items, double x, double y, double width, double height, GraphicsContext graphics) {
        if (items.isEmpty() || width <= 0 || height <= 0) return;
        if (items.size() == 1) {
            paint(items.get(0), x, y, width, height, graphics);
            return;
        }
        long total = items.stream().mapToLong(tile -> Math.max(1, tile.bytes)).sum();
        long half = Math.max(1, total / 2);
        long running = 0;
        int split = 0;
        while (split < items.size() - 1 && running < half) running += Math.max(1, items.get(split++).bytes);
        List<Tile> first = items.subList(0, split);
        List<Tile> second = items.subList(split, items.size());
        long firstTotal = first.stream().mapToLong(tile -> Math.max(1, tile.bytes)).sum();
        double ratio = Math.max(0.08, Math.min(0.92, firstTotal / (double) total));
        if (width >= height) {
            double firstWidth = width * ratio;
            layout(first, x, y, firstWidth, height, graphics);
            layout(second, x + firstWidth, y, width - firstWidth, height, graphics);
        } else {
            double firstHeight = height * ratio;
            layout(first, x, y, width, firstHeight, graphics);
            layout(second, x, y + firstHeight, width, height - firstHeight, graphics);
        }
    }

    private void paint(Tile item, double x, double y, double width, double height, GraphicsContext graphics) {
        double gap = 3;
        double tileX = x + gap;
        double tileY = y + gap;
        double tileWidth = Math.max(0, width - 2 * gap);
        double tileHeight = Math.max(0, height - 2 * gap);
        int colorIndex = Math.floorMod(item.name.hashCode(), PALETTE.length);
        graphics.setFill(PALETTE[colorIndex]);
        graphics.fillRoundRect(tileX, tileY, tileWidth, tileHeight, 10, 10);
        graphics.setFill(Color.rgb(255, 255, 255, 0.08));
        graphics.fillRoundRect(tileX, tileY, tileWidth, Math.min(34, tileHeight), 10, 10);
        if (tileWidth > 85 && tileHeight > 40) {
            graphics.setFill(Color.WHITE);
            graphics.setFont(Font.font("Segoe UI", tileWidth > 170 ? 13 : 11));
            graphics.fillText(clip(item.name, (int) Math.max(8, tileWidth / 8)), tileX + 10, tileY + 20);
            if (tileHeight > 58) {
                graphics.setFont(Font.font("Segoe UI", 10));
                graphics.setFill(Color.web("#e3e9f6"));
                graphics.fillText(format(item.bytes) + " · " + item.files + " files", tileX + 10, tileY + 39);
            }
        }
        drawnTiles.add(new Tile(item.name, item.bytes, item.files, tileX, tileY, tileWidth, tileHeight));
    }

    private static String clip(String name, int limit) {
        return name.length() <= limit ? name : name.substring(0, Math.max(1, limit - 1)) + "…";
    }

    private static String format(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        do { value /= 1024.0; unit++; } while (value >= 1024 && unit < units.length - 1);
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit]);
    }

    private static final class Aggregate { long bytes; long files; }
    private record Tile(String name, long bytes, long files, double x, double y, double width, double height) {
        boolean contains(double px, double py) { return px >= x && py >= y && px <= x + width && py <= y + height; }
    }
}

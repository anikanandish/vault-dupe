package com.vaultdupe.core.hash;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;

/** Computes a 64-bit horizontal difference hash from a small sampled image. */
public final class DifferenceHashCalculator {
    private static final int HASH_WIDTH = 9;
    private static final int HASH_HEIGHT = 8;

    public long hash(Path path) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
            if (input == null) throw new IOException("Unsupported image or unreadable input");
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("No installed image reader supports this format");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(Math.max(1, (int) Math.ceil(width / (double) HASH_WIDTH)),
                        Math.max(1, (int) Math.ceil(height / (double) HASH_HEIGHT)), 0, 0);
                BufferedImage sample = reader.read(0, param);
                if (sample == null) throw new IOException("Image decoder returned no pixels");
                return hashSmallImage(sample);
            } finally {
                reader.dispose();
            }
        }
    }

    private static long hashSmallImage(BufferedImage source) {
        BufferedImage normalized = new BufferedImage(HASH_WIDTH, HASH_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = normalized.createGraphics();
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0, 0, HASH_WIDTH, HASH_HEIGHT);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, HASH_WIDTH, HASH_HEIGHT, null);
        } finally { graphics.dispose(); }

        int[] luminance = new int[HASH_WIDTH * HASH_HEIGHT];
        for (int y = 0; y < HASH_HEIGHT; y++) {
            for (int x = 0; x < HASH_WIDTH; x++) {
                int rgb = normalized.getRGB(x, y);
                int red = (rgb >>> 16) & 0xff;
                int green = (rgb >>> 8) & 0xff;
                int blue = rgb & 0xff;
                luminance[y * HASH_WIDTH + x] = (int) (0.299 * red + 0.587 * green + 0.114 * blue);
            }
        }
        long hash = 0;
        for (int y = 0; y < HASH_HEIGHT; y++) {
            for (int x = 0; x < HASH_WIDTH - 1; x++) {
                hash = (hash << 1) | (luminance[y * HASH_WIDTH + x] > luminance[y * HASH_WIDTH + x + 1] ? 1L : 0L);
            }
        }
        return hash;
    }
}

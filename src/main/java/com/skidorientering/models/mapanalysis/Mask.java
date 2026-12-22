package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;
import java.util.function.IntPredicate;

/**
 * A black-and-white version of the map where each pixel either has a symbol color or not.
 */
final class Mask {
    private static final int STRAIGHT = 10;
    private static final int DIAGONAL = 14;

    final int width;
    final int height;
    private final boolean[] bits;

    Mask(int width, int height) {
        this.width = width;
        this.height = height;
        this.bits = new boolean[width * height];
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return true if the pixel is set; false outside the mask
     */
    boolean get(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height && bits[y * width + x];
    }

    void set(int x, int y, boolean value) {
        bits[y * width + x] = value;
    }

    /**
     * Marks every pixel of the image whose color passes the test.
     */
    static Mask fromImage(BufferedImage image, IntPredicate colorTest) {
        Mask mask = new Mask(image.getWidth(), image.getHeight());
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, image.getWidth(), 1, row, 0, image.getWidth());
            for (int x = 0; x < row.length; x++) {
                mask.bits[y * mask.width + x] = colorTest.test(row[x]);
            }
        }
        return mask;
    }

    /**
     * @return for every set pixel, the approximate distance in pixels to the nearest unset pixel
     *         (0 on unset pixels). On a line this is about half the line width.
     */
    float[] distanceInside() {
        boolean[] zero = new boolean[bits.length];
        for (int i = 0; i < bits.length; i++) {
            zero[i] = !bits[i];
        }
        return chamfer(zero);
    }

    /** Two-pass 3-4 chamfer distance transform. */
    private float[] chamfer(boolean[] zero) {
        int inf = Integer.MAX_VALUE / 2;
        int[] d = new int[bits.length];
        for (int i = 0; i < d.length; i++) {
            d[i] = zero[i] ? 0 : inf;
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if (d[i] == 0) {
                    continue;
                }
                int v = d[i];
                if (x > 0) {
                    v = Math.min(v, d[i - 1] + STRAIGHT);
                }
                if (y > 0) {
                    v = Math.min(v, d[i - width] + STRAIGHT);
                    if (x > 0) {
                        v = Math.min(v, d[i - width - 1] + DIAGONAL);
                    }
                    if (x < width - 1) {
                        v = Math.min(v, d[i - width + 1] + DIAGONAL);
                    }
                }
                d[i] = v;
            }
        }
        for (int y = height - 1; y >= 0; y--) {
            for (int x = width - 1; x >= 0; x--) {
                int i = y * width + x;
                if (d[i] == 0) {
                    continue;
                }
                int v = d[i];
                if (x < width - 1) {
                    v = Math.min(v, d[i + 1] + STRAIGHT);
                }
                if (y < height - 1) {
                    v = Math.min(v, d[i + width] + STRAIGHT);
                    if (x < width - 1) {
                        v = Math.min(v, d[i + width + 1] + DIAGONAL);
                    }
                    if (x > 0) {
                        v = Math.min(v, d[i + width - 1] + DIAGONAL);
                    }
                }
                d[i] = v;
            }
        }
        float[] result = new float[d.length];
        for (int i = 0; i < d.length; i++) {
            result[i] = d[i] >= inf ? Float.MAX_VALUE : d[i] / (float) STRAIGHT;
        }
        return result;
    }
}

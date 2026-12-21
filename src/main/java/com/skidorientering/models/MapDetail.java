package com.skidorientering.models;

import java.awt.image.BufferedImage;

/**
 * A sharper copy of a map image for showing it zoomed in. The game reads trails and the course from a map
 * image of a fixed scale (see {@link CourseCatalog#loadMap}); many maps are exported with finer detail and
 * made smaller for that. The sharper copy covers the same part of the map with more pixels: taken from the
 * finer original where there is one, and otherwise enlarged with a sharp filter (Lanczos), so lines and
 * text keep sharp edges instead of blurring when the map is zoomed in.
 *
 * <p>A poor map, one with no finer original, is always made better: it is enlarged more ({@link
 * #MAX_ENLARGED_SCALE}), and each enlarged pixel then gets the nearest of the original's own colours around it
 * ({@link #snap}). A map is made of flat areas of a few colours, so the edges come out clean where they lie
 * smoothly between the old pixels, instead of a blur of mixed colours.</p>
 *
 * @param image the sharper image
 * @param scale how many of its pixels there are on each pixel of the game's map image, for example 2
 */
public record MapDetail(BufferedImage image, double scale) {
    /** The sharper copy has at most this many pixels on each pixel of the game's map image. */
    public static final double MAX_SCALE = 2;
    /** ...or this many for a map with no finer original, which needs it more. */
    public static final double MAX_ENLARGED_SCALE = 3;
    /** A map whose original has fewer than this many pixels on each game pixel counts as having no finer one. */
    static final double FINE_ORIGINAL = 1.5;
    /** ...and at most this many pixels in all, so it fits in a phone's memory. */
    public static final long MAX_PIXELS = 14_000_000L;
    /** Below this scale a sharper copy is not worth it. */
    static final double MIN_SCALE = 1.25;
    /** The Lanczos filter's reach, in source pixels. */
    private static final int LOBES = 3;

    /**
     * Makes the sharper copy of a part of a map.
     * @param original the map as exported, in its finest detail
     * @param originalScale how many original pixels there are on each pixel of the game's map image
     * @param left the left edge of the game's map image, in its own pixels on the whole (uncut) map
     * @param top the top edge, the same way
     * @param width the width of the game's map image
     * @param height the height of the game's map image
     * @return the sharper copy, or null if it would not be sharper (too little room)
     */
    public static MapDetail of(BufferedImage original, double originalScale, int left, int top, int width,
                               int height) {
        double most = originalScale < FINE_ORIGINAL ? MAX_ENLARGED_SCALE : MAX_SCALE;
        double scale = Math.min(most, Math.sqrt((double) MAX_PIXELS / ((double) width * height)));
        if (scale < MIN_SCALE) {
            return null;
        }
        int outW = (int) Math.round(width * scale);
        int outH = (int) Math.round(height * scale);
        scale = (double) outW / width;
        // The part of the original under the game's map image.
        double srcX = left * originalScale;
        double srcY = top * originalScale;
        double srcW = width * originalScale;
        double srcH = height * originalScale;
        BufferedImage image = resample(original, srcX, srcY, srcW, srcH, outW, outH);
        if (scale > originalScale * 1.05) {
            snap(image, original, srcX, srcY, srcW, srcH);
        }
        return new MapDetail(image, scale);
    }

    /** Lanczos resampling of a rectangle of the image to a new size, first along x, then along y. */
    private static BufferedImage resample(BufferedImage src, double sx, double sy, double sw, double sh,
                                          int outW, int outH) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] pixels = src.getRGB(0, 0, w, h, null, 0, w);
        int y0 = Math.max(0, (int) Math.floor(sy) - LOBES * 4);
        int y1 = Math.min(h, (int) Math.ceil(sy + sh) + LOBES * 4);
        int rows = y1 - y0;
        // Along x: every needed source row to the new width.
        float[][] horizontal = new float[3][rows * outW];
        Weights wx = weights(sx, sw, outW, w);
        for (int y = 0; y < rows; y++) {
            int row = (y0 + y) * w;
            for (int x = 0; x < outW; x++) {
                float r = 0;
                float g = 0;
                float b = 0;
                for (int k = 0; k < wx.count[x]; k++) {
                    int p = pixels[row + wx.first[x] + k];
                    float weight = wx.weight[x][k];
                    r += weight * (p >> 16 & 0xff);
                    g += weight * (p >> 8 & 0xff);
                    b += weight * (p & 0xff);
                }
                horizontal[0][y * outW + x] = r;
                horizontal[1][y * outW + x] = g;
                horizontal[2][y * outW + x] = b;
            }
        }
        // Along y.
        Weights wy = weights(sy - y0, sh, outH, rows);
        BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        int[] result = new int[outW * outH];
        for (int y = 0; y < outH; y++) {
            for (int x = 0; x < outW; x++) {
                float r = 0;
                float g = 0;
                float b = 0;
                for (int k = 0; k < wy.count[y]; k++) {
                    int i = (wy.first[y] + k) * outW + x;
                    float weight = wy.weight[y][k];
                    r += weight * horizontal[0][i];
                    g += weight * horizontal[1][i];
                    b += weight * horizontal[2][i];
                }
                result[y * outW + x] = 0xff000000 | clamp(r) << 16 | clamp(g) << 8 | clamp(b);
            }
        }
        out.setRGB(0, 0, outW, outH, result, 0, outW);
        return out;
    }

    /** The source pixels and their weights for each output pixel along one axis. */
    private record Weights(int[] first, int[] count, float[][] weight) {
    }

    private static Weights weights(double start, double length, int outLength, int srcLength) {
        double step = length / outLength;
        // When making smaller, the filter is widened so every source pixel counts.
        double support = Math.max(1, step);
        int[] first = new int[outLength];
        int[] count = new int[outLength];
        float[][] weight = new float[outLength][];
        for (int i = 0; i < outLength; i++) {
            double center = start + (i + 0.5) * step - 0.5;
            int lo = Math.max(0, (int) Math.floor(center - LOBES * support) + 1);
            int hi = Math.min(srcLength - 1, (int) Math.ceil(center + LOBES * support) - 1);
            if (hi < lo) {
                lo = hi = Math.max(0, Math.min(srcLength - 1, (int) Math.round(center)));
            }
            float[] ws = new float[hi - lo + 1];
            double sum = 0;
            for (int j = lo; j <= hi; j++) {
                double v = lanczos((j - center) / support);
                ws[j - lo] = (float) v;
                sum += v;
            }
            for (int k = 0; k < ws.length; k++) {
                ws[k] = sum == 0 ? 1f / ws.length : (float) (ws[k] / sum);
            }
            first[i] = lo;
            count[i] = ws.length;
            weight[i] = ws;
        }
        return new Weights(first, count, weight);
    }

    private static double lanczos(double x) {
        if (x == 0) {
            return 1;
        }
        if (Math.abs(x) >= LOBES) {
            return 0;
        }
        double px = Math.PI * x;
        return LOBES * Math.sin(px) * Math.sin(px / LOBES) / (px * px);
    }

    /**
     * Gives each pixel of an enlarged image the one of the four original pixels around it whose colour is
     * nearest its own: clean edges between a map's flat colours, where the smooth enlargement puts them.
     */
    static void snap(BufferedImage image, BufferedImage original, double sx, double sy, double sw, double sh) {
        int w = image.getWidth();
        int h = image.getHeight();
        int ow = original.getWidth();
        int oh = original.getHeight();
        int[] src = original.getRGB(0, 0, ow, oh, null, 0, ow);
        int[] p = image.getRGB(0, 0, w, h, null, 0, w);
        double stepX = sw / w;
        double stepY = sh / h;
        for (int y = 0; y < h; y++) {
            double v = sy + (y + 0.5) * stepY - 0.5;
            int y0 = Math.max(0, Math.min(oh - 1, (int) Math.floor(v)));
            int y1 = Math.min(oh - 1, y0 + 1);
            for (int x = 0; x < w; x++) {
                double u = sx + (x + 0.5) * stepX - 0.5;
                int x0 = Math.max(0, Math.min(ow - 1, (int) Math.floor(u)));
                int x1 = Math.min(ow - 1, x0 + 1);
                int a = src[y0 * ow + x0];
                int b = src[y0 * ow + x1];
                int c = src[y1 * ow + x0];
                int d = src[y1 * ow + x1];
                if (a == b && a == c && a == d) {
                    p[y * w + x] = 0xff000000 | a;
                    continue;
                }
                int q = p[y * w + x];
                int best = a;
                int bestDistance = distance(q, a);
                for (int candidate : new int[] {b, c, d}) {
                    int dd = distance(q, candidate);
                    if (dd < bestDistance) {
                        bestDistance = dd;
                        best = candidate;
                    }
                }
                p[y * w + x] = 0xff000000 | best;
            }
        }
        image.setRGB(0, 0, w, h, p, 0, w);
    }

    private static int distance(int p, int q) {
        int r = (p >> 16 & 0xff) - (q >> 16 & 0xff);
        int g = (p >> 8 & 0xff) - (q >> 8 & 0xff);
        int b = (p & 0xff) - (q & 0xff);
        return r * r + g * g + b * b;
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}

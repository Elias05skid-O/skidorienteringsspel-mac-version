package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;

/**
 * Decides which map symbol color a pixel has. The limits are tuned for maps exported from Livelox,
 * where the ski trails are dark green.
 */
public final class MapColors {
    private MapColors() {
    }

    /**
     * The dark green ski trails, and the bright, pure green some maps draw them in (as the JSM sprint in Järpen
     * 2026). Light green vegetation areas are not included: they have much more red and blue.
     */
    static boolean isTrail(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        boolean dark = g > r + 30 && g > b + 10 && r < 140 && g < 190;
        boolean bright = g >= 190 && r < 60 && b < 90;
        return dark || bright;
    }

    /**
     * A trail color with almost as much blue as green: the soft edge of a green trail, but also the blue
     * marsh dashes where they blend with yellow or orange (as on the Norwegian maps from Sjusjøen 2026).
     * Such a pixel counts as trail only next to a clear trail pixel, see {@link #trailMask}.
     */
    static boolean isBluish(int rgb) {
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return b > g * 0.75;
    }

    /**
     * The trails of a map image: the trail colors, where the bluish ones only count next to a clear trail
     * pixel. So the edges of the trails are kept, while marsh dashes are not read as narrow trails.
     */
    static Mask trailMask(BufferedImage map) {
        Mask clear = Mask.fromImage(map, rgb -> isTrail(rgb) && !isBluish(rgb));
        Mask any = Mask.fromImage(map, MapColors::isTrail);
        int w = any.width;
        int h = any.height;
        Mask result = new Mask(w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!any.get(x, y)) {
                    continue;
                }
                boolean keep = clear.get(x, y);
                for (int dy = -1; dy <= 1 && !keep; dy++) {
                    for (int dx = -1; dx <= 1 && !keep; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        keep = nx >= 0 && ny >= 0 && nx < w && ny < h && clear.get(nx, ny);
                    }
                }
                result.set(x, y, keep);
            }
        }
        dropFaint(result, map);
        return result;
    }

    /** A trail's middle is at least this dark: red below this... */
    static final int CORE_RED = 85;
    /** ...and still clearly green, green at least this (not where a light stripe blends with a black line)... */
    static final int CORE_GREEN = 100;
    /** ...in at least this many pixels of the piece. */
    static final int CORE_PIXELS = 1;
    /** A lighter trail pixel is at most this far (pixels, across or along) from a dark middle. */
    static final int EDGE_REACH = 2;

    /** The dark middle of a trail. */
    static boolean isCore(int rgb) {
        return (rgb >> 16 & 0xff) < CORE_RED && (rgb >> 8 & 0xff) >= CORE_GREEN && isTrail(rgb);
    }

    /**
     * Takes away pieces of trail color with no dark middle anywhere: the thin light green stripes of
     * vegetation (slow running), which are green enough at their middle but never as dark as a trail.
     */
    private static void dropFaint(Mask mask, BufferedImage map) {
        int w = mask.width;
        int h = mask.height;
        // A light pixel counts only close to a dark middle: the soft edge of a trail, not a light stripe that
        // touches one.
        boolean[] dark = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                dark[y * w + x] = mask.get(x, y) && isCore(map.getRGB(x, y));
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!mask.get(x, y) || dark[y * w + x]) {
                    continue;
                }
                boolean close = false;
                for (int dy = -EDGE_REACH; dy <= EDGE_REACH && !close; dy++) {
                    for (int dx = -EDGE_REACH; dx <= EDGE_REACH && !close; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        close = nx >= 0 && ny >= 0 && nx < w && ny < h && dark[ny * w + nx];
                    }
                }
                if (!close) {
                    mask.set(x, y, false);
                }
            }
        }
        boolean[] seen = new boolean[w * h];
        int[] queue = new int[w * h];
        for (int start = 0; start < w * h; start++) {
            if (seen[start] || !mask.get(start % w, start / w)) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            int core = 0;
            while (head < tail) {
                int i = queue[head++];
                int x = i % w;
                int y = i / w;
                int rgb = map.getRGB(x, y);
                if (isCore(rgb)) {
                    core++;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                            continue;
                        }
                        int k = ny * w + nx;
                        if (!seen[k] && mask.get(nx, ny)) {
                            seen[k] = true;
                            queue[tail++] = k;
                        }
                    }
                }
            }
            if (core < CORE_PIXELS) {
                for (int q = 0; q < tail; q++) {
                    mask.set(queue[q] % w, queue[q] / w, false);
                }
            }
        }
    }

    /**
     * The purple course overprint, together with the light purple edge pixels where it blends with the map:
     * everything that may hide a trail underneath.
     */
    static boolean isCourseOrEdge(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return isCourse(rgb) || (b >= 170 && r >= 140 && g <= r - 25 && b >= g + 50);
    }

    /**
     * The purple course overprint: the start triangle, the control circles, the finish and the lines between
     * them. Light purple edge pixels, where the purple blends with the map, are not included.
     */
    public static boolean isCourse(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return b >= 200 && r >= 110 && r <= 215 && g <= r - 45 && b >= r + 25;
    }
}

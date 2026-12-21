package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;

/**
 * Takes the purple course print away from a map image, so that the game can draw the course itself, one part at
 * a time, for courses printed on several maps (a map exchange). Each purple pixel, and the pixels next to it,
 * gets the colour of the map around it, filled in from the edges of the purple inwards.
 */
public final class CourseEraser {
    private CourseEraser() {
    }

    /**
     * @param map the map image
     * @return a copy without the purple course
     */
    public static BufferedImage erase(BufferedImage map) {
        int w = map.getWidth();
        int h = map.getHeight();
        int[] rgb = map.getRGB(0, 0, w, h, null, 0, w);
        boolean[] gone = new boolean[w * h];
        // The purple, and one pixel round it for the light edge where the purple blends with the map.
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!MapColors.isCourseOrEdge(rgb[y * w + x])) {
                    continue;
                }
                for (int dy = Math.max(0, y - 1); dy <= Math.min(h - 1, y + 1); dy++) {
                    for (int dx = Math.max(0, x - 1); dx <= Math.min(w - 1, x + 1); dx++) {
                        gone[dy * w + dx] = true;
                    }
                }
            }
        }
        int[] edge = new int[w * h];
        int count = 0;
        for (int i = 0; i < gone.length; i++) {
            if (gone[i] && hasKeptNeighbour(gone, w, h, i)) {
                edge[count++] = i;
            }
        }
        int[] next = new int[w * h];
        boolean[] queued = new boolean[w * h];
        while (count > 0) {
            // Each pixel on the edge gets the average of the kept pixels round it; then the next edge.
            int[] filled = new int[count];
            for (int k = 0; k < count; k++) {
                filled[k] = averageOfKept(rgb, gone, w, h, edge[k]);
            }
            for (int k = 0; k < count; k++) {
                rgb[edge[k]] = filled[k];
                gone[edge[k]] = false;
            }
            int nextCount = 0;
            for (int k = 0; k < count; k++) {
                int i = edge[k];
                int x = i % w;
                int y = i / w;
                for (int dy = Math.max(0, y - 1); dy <= Math.min(h - 1, y + 1); dy++) {
                    for (int dx = Math.max(0, x - 1); dx <= Math.min(w - 1, x + 1); dx++) {
                        int j = dy * w + dx;
                        if (gone[j] && !queued[j]) {
                            queued[j] = true;
                            next[nextCount++] = j;
                        }
                    }
                }
            }
            for (int k = 0; k < nextCount; k++) {
                queued[next[k]] = false;
            }
            int[] swap = edge;
            edge = next;
            next = swap;
            count = nextCount;
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, rgb, 0, w);
        return out;
    }

    private static boolean hasKeptNeighbour(boolean[] gone, int w, int h, int i) {
        int x = i % w;
        int y = i / w;
        for (int dy = Math.max(0, y - 1); dy <= Math.min(h - 1, y + 1); dy++) {
            for (int dx = Math.max(0, x - 1); dx <= Math.min(w - 1, x + 1); dx++) {
                if (!gone[dy * w + dx]) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int averageOfKept(int[] rgb, boolean[] gone, int w, int h, int i) {
        int x = i % w;
        int y = i / w;
        int a = 0;
        int r = 0;
        int g = 0;
        int b = 0;
        int n = 0;
        for (int dy = Math.max(0, y - 1); dy <= Math.min(h - 1, y + 1); dy++) {
            for (int dx = Math.max(0, x - 1); dx <= Math.min(w - 1, x + 1); dx++) {
                int j = dy * w + dx;
                if (gone[j]) {
                    continue;
                }
                int c = rgb[j];
                a += c >>> 24;
                r += c >> 16 & 0xff;
                g += c >> 8 & 0xff;
                b += c & 0xff;
                n++;
            }
        }
        if (n == 0) {
            return rgb[i];
        }
        return (a / n) << 24 | (r / n) << 16 | (g / n) << 8 | b / n;
    }
}

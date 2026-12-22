package com.skidorientering.models.mapanalysis;

/**
 * Finds the open ski areas of a map: the green cross-hatch (a grid of thin green lines), drawn where the snow is
 * prepared over a whole area, as at a stadium or below a finish (Lugnet in Falun has a lot of it). There one skis
 * as fast as on a wide trail, in any direction.
 *
 * <p>The green lines of the grid are read as trail like any green line; what tells a grid from trails is the many
 * small holes between its lines, all close together. A trail seldom closes a hole that small, and never many of
 * them side by side. So: every small enclosed spot without green is a hole; where at least {@value #MIN_HOLES}
 * holes lie close together, within {@value #CLUSTER_SPAN} times the size of a hole, it is a grid, and the area
 * around those holes is open ski area. The grids are drawn finer or coarser on different maps (a hole is from 3
 * to some 12 pixels across), so the distances go by the size of the holes.</p>
 */
final class SkiAreas {
    /** The most pixels a hole of the grid has. */
    static final int HOLE_MAX_AREA = 220;
    /** The widest and highest a hole may be, in pixels. */
    static final int HOLE_MAX_SIZE = 18;
    /** How far apart the holes of one grid lie at most, in times the size of a hole (at least 8 pixels). */
    static final double CLUSTER_SPAN = 2.6;
    /** How many holes, itself included, a hole must have around it to be part of a grid. */
    static final int MIN_HOLES = 7;
    /** Gaps in a grid narrower than twice this, in pixels, are filled. */
    static final int FILL = 4;
    /** The fewest pixels an open ski area has: a smaller spot is not a grid. */
    static final int MIN_AREA = 600;

    private SkiAreas() {
    }

    /**
     * @param trails the green of the map (see {@link MapColors#trailMask})
     * @return for each pixel whether it is in an open ski area
     */
    static boolean[] find(Mask trails) {
        int w = trails.width;
        int h = trails.height;
        // The small spots without green that green closes all round, and their middles.
        int[] label = new int[w * h];
        int[] queue = new int[w * h];
        boolean[] holeCenter = new boolean[w * h];
        int[] holeSize = new int[w * h];
        int next = 0;
        for (int start = 0; start < w * h; start++) {
            if (label[start] != 0 || trails.get(start % w, start / w)) {
                continue;
            }
            next++;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            label[start] = next;
            int minX = w;
            int minY = h;
            int maxX = -1;
            int maxY = -1;
            long sumX = 0;
            long sumY = 0;
            boolean edge = false;
            while (head < tail) {
                int i = queue[head++];
                int x = i % w;
                int y = i / w;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
                sumX += x;
                sumY += y;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    edge = true;
                }
                int[] around = {x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1};
                for (int n : around) {
                    if (n >= 0 && label[n] == 0 && !trails.get(n % w, n / w)) {
                        label[n] = next;
                        queue[tail++] = n;
                    }
                }
            }
            int area = tail;
            int size = Math.max(maxX - minX, maxY - minY) + 1;
            if (!edge && area <= HOLE_MAX_AREA && size <= HOLE_MAX_SIZE) {
                int center = (int) (sumY / area) * w + (int) (sumX / area);
                holeCenter[center] = true;
                holeSize[center] = size;
            }
        }

        // How many holes lie within the square around each pixel, from a summed table.
        int[] sum = new int[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) {
            int row = 0;
            for (int x = 0; x < w; x++) {
                row += holeCenter[y * w + x] ? 1 : 0;
                sum[(y + 1) * (w + 1) + x + 1] = sum[y * (w + 1) + x + 1] + row;
            }
        }
        // A hole with enough holes around it is in a grid. From those the grid grows to every hole of about the
        // same size close to a hole of the grid, so its edges are found too, where fewer holes lie around.
        boolean[] inGrid = new boolean[w * h];
        int[] grid = new int[w * h];
        int found = 0;
        for (int i = 0; i < w * h; i++) {
            if (holeCenter[i] && count(sum, w, h, i % w, i / w, span(holeSize[i])) >= MIN_HOLES) {
                inGrid[i] = true;
                grid[found++] = i;
            }
        }
        for (int k = 0; k < found; k++) {
            int i = grid[k];
            int x = i % w;
            int y = i / w;
            int r = span(holeSize[i]);
            for (int ny = Math.max(0, y - r); ny <= Math.min(h - 1, y + r); ny++) {
                for (int nx = Math.max(0, x - r); nx <= Math.min(w - 1, x + r); nx++) {
                    int n = ny * w + nx;
                    if (holeCenter[n] && !inGrid[n] && holeSize[n] <= 2 * holeSize[i] + 2
                            && holeSize[i] <= 2 * holeSize[n] + 2) {
                        inGrid[n] = true;
                        grid[found++] = n;
                    }
                }
            }
        }
        // The square around each hole of a grid, over the lines up to the next holes, is open ski area; then the
        // gaps between are filled (where a trail, a course line or a symbol hid the grid), and spots too small
        // to be a grid are left out.
        boolean[] open = new boolean[w * h];
        for (int k = 0; k < found; k++) {
            int i = grid[k];
            int reach = holeSize[i] / 2 + 3;
            for (int ny = Math.max(0, i / w - reach); ny <= Math.min(h - 1, i / w + reach); ny++) {
                for (int nx = Math.max(0, i % w - reach); nx <= Math.min(w - 1, i % w + reach); nx++) {
                    open[ny * w + nx] = true;
                }
            }
        }
        open = grow(open, w, h, FILL, true);
        open = grow(open, w, h, FILL, false);
        dropSmall(open, w, h, queue);
        return open;
    }

    /** How far apart the holes of one grid lie at most, for a hole of the given size, in pixels. */
    private static int span(int size) {
        return (int) Math.max(8, Math.round(CLUSTER_SPAN * size));
    }

    /**
     * Widens (or with {@code widen} false narrows) the marked pixels by a square of the given radius: widening and
     * then narrowing fills the gaps narrower than twice the radius.
     */
    private static boolean[] grow(boolean[] marked, int w, int h, int radius, boolean widen) {
        boolean[] rows = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean v = !widen;
                for (int nx = x - radius; nx <= x + radius && v != widen; nx++) {
                    boolean m = nx >= 0 && nx < w ? marked[y * w + nx] : !widen;
                    if (m == widen) {
                        v = widen;
                    }
                }
                rows[y * w + x] = v;
            }
        }
        boolean[] result = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean v = !widen;
                for (int ny = y - radius; ny <= y + radius && v != widen; ny++) {
                    boolean m = ny >= 0 && ny < h ? rows[ny * w + x] : !widen;
                    if (m == widen) {
                        v = widen;
                    }
                }
                result[y * w + x] = v;
            }
        }
        return result;
    }

    /** Leaves out the open spots of fewer than {@value #MIN_AREA} pixels. */
    private static void dropSmall(boolean[] open, int w, int h, int[] queue) {
        boolean[] seen = new boolean[w * h];
        for (int start = 0; start < w * h; start++) {
            if (!open[start] || seen[start]) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            while (head < tail) {
                int i = queue[head++];
                int x = i % w;
                int y = i / w;
                int[] around = {x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, y > 0 ? i - w : -1, y < h - 1 ? i + w : -1};
                for (int n : around) {
                    if (n >= 0 && open[n] && !seen[n]) {
                        seen[n] = true;
                        queue[tail++] = n;
                    }
                }
            }
            if (tail < MIN_AREA) {
                for (int k = 0; k < tail; k++) {
                    open[queue[k]] = false;
                }
            }
        }
    }

    /** The number of holes within the square of the given radius around a pixel. */
    private static int count(int[] sum, int w, int h, int x, int y, int radius) {
        int x0 = Math.max(0, x - radius);
        int y0 = Math.max(0, y - radius);
        int x1 = Math.min(w, x + radius + 1);
        int y1 = Math.min(h, y + radius + 1);
        return sum[y1 * (w + 1) + x1] - sum[y0 * (w + 1) + x1] - sum[y1 * (w + 1) + x0] + sum[y0 * (w + 1) + x0];
    }
}

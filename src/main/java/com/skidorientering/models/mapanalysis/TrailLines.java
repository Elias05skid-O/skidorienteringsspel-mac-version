package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The green ski trails as connected lines, for skiing along them automatically.
 *
 * <p>The trails on the map have small gaps: narrow trails are dashed, and the purple course lines and
 * circles are drawn on top of them. Gaps up to {@value #MAX_GAP} pixels are filled in (a morphological
 * closing), so the trails become unbroken.</p>
 */
public final class TrailLines {
    /** The widest gap in a trail that is filled in, in pixels. */
    public static final int MAX_GAP = 6;
    /** The widest gap filled in on a trail picture (see CourseCatalog.loadTrailPicture), in pixels. */
    public static final int PICTURE_GAP = 2;
    /** A filled-in strip at least this long, in pixels, lies between two trails side by side: see keepApart. */
    static final double APART_LENGTH = 12;
    /** ...if it is at most this wide on average, in pixels... */
    static final double APART_WIDTH = 6;
    /** ...and at least this share of the pixels round it are trail (it lies between trails)... */
    static final double APART_CONTACT = 0.5;
    /**
     * ...and the trail lines along it are this thick on average, in pixels: two trails. Thinner lines round a strip
     * are one trail drawn as a band with white holes in it (as in Svenska cupen 2026, about 4 pixels each).
     */
    static final double APART_THICKNESS = 4.5;
    /** ...and less than this share of it is under the purple course. */
    static final double APART_HIDDEN = 0.5;
    /** How far round a pixel the thickness of its trail line is looked for, in pixels. */
    private static final int THICKNESS_REACH = 2;
    /** A strip this near an open ski area, in pixels, is part of the grid, see keepApart. */
    static final int APART_GRID_REACH = 12;
    /** Where it is, gaps up to this wide are still filled in, in pixels: where trails really meet. */
    static final int APART_GAP = 2;
    /** A dot of a dotted trail is a piece of trail this small, in pixels... */
    static final int DOT_AREA = 20;
    /** ...no wider or taller than this, in pixels. */
    static final int DOT_SIZE = 6;
    /** A dot is joined to the next dot, or to a trail, this far away, in pixels (middle to middle or edge). */
    static final double DOT_REACH = 9;
    /** The second neighbour a dot is joined to lies at least this far round from the first. */
    private static final double DOT_OTHER_WAY = Math.toRadians(100);
    /** A dot is smallest this many pixels: specks are not dots. */
    static final int DOT_MIN_AREA = 4;
    /** A dotted trail has at least this many dots in a row: single dots are something else. */
    static final int DOT_CHAIN = 3;

    private final int width;
    private final int height;
    private final boolean[] on;
    /** Where the purple course is printed on top, so a trail may be hidden underneath. */
    private final boolean[] hidden;
    /**
     * Near a pixel of clear trail green (within {@value #CLEAR_REACH} pixels): not one of the bluish blends of
     * marsh dashes or streams with yellow, see {@link MapColors#isBluish}.
     */
    private final boolean[] nearClear;
    /** How near a pixel of clear trail green a trail line goes, in pixels. */
    static final int CLEAR_REACH = 2;

    /** Where a strip between two trails side by side was opened again, see keepApart. */
    private final boolean[] apart;

    private TrailLines(int width, int height, boolean[] on, boolean[] hidden, boolean[] nearClear, boolean[] apart) {
        this.width = width;
        this.height = height;
        this.on = on;
        this.apart = apart;
        this.hidden = hidden;
        this.nearClear = nearClear;
    }

    /**
     * Reads the trails from a map image.
     * @param map the map image
     * @return the trails
     */
    public static TrailLines fromImage(BufferedImage map) {
        return fromImage(map, MAX_GAP);
    }

    /**
     * Reads the trails from a map image, filling in gaps up to a width.
     * @param map the map image
     * @param maxGap the widest gap filled in, in pixels: {@value #MAX_GAP} for a map, less for a clean trail
     *               picture with no dashes ({@value #PICTURE_GAP}), so trails side by side stay apart
     * @return the trails
     */
    public static TrailLines fromImage(BufferedImage map, int maxGap) {
        Mask trails = MapColors.trailMask(map);
        int w = trails.width;
        int h = trails.height;
        int radius = maxGap / 2;
        float[] values = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                values[y * w + x] = trails.get(x, y) ? 1 : 0;
            }
        }
        boolean[] on = closing(values, w, h, radius);
        boolean[] hidden = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                hidden[y * w + x] = MapColors.isCourseOrEdge(map.getRGB(x, y));
            }
        }
        boolean[] apart = keepApart(trails, on, hidden, closing(values, w, h, APART_GAP / 2));
        joinDots(trails, on);
        float[] clear = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = map.getRGB(x, y);
                clear[y * w + x] = MapColors.isTrail(rgb) && !MapColors.isBluish(rgb) ? 1 : 0;
            }
        }
        float[] grownClear = TerrainMap.maxFilter(clear, w, h, CLEAR_REACH);
        boolean[] nearClear = new boolean[w * h];
        for (int i = 0; i < nearClear.length; i++) {
            nearClear[i] = grownClear[i] > 0;
        }
        return new TrailLines(w, h, on, hidden, nearClear, apart);
    }

    /** How thick the trail line is at a pixel of it: twice the largest distance to its edge close by, in pixels. */
    private static double thickness(float[] halfWidth, int w, int h, int x, int y) {
        float most = 0;
        for (int dy = -THICKNESS_REACH; dy <= THICKNESS_REACH; dy++) {
            for (int dx = -THICKNESS_REACH; dx <= THICKNESS_REACH; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if (nx >= 0 && ny >= 0 && nx < w && ny < h) {
                    most = Math.max(most, halfWidth[ny * w + nx]);
                }
            }
        }
        return 2 * most;
    }

    /** Grows the lines so gaps up to twice the radius close, then shrinks them back to their own width. */
    private static boolean[] closing(float[] values, int w, int h, int radius) {
        float[] grown = TerrainMap.maxFilter(values, w, h, radius);
        float[] outside = new float[grown.length];
        for (int i = 0; i < grown.length; i++) {
            outside[i] = 1 - grown[i];
        }
        float[] outsideGrown = TerrainMap.maxFilter(outside, w, h, radius);
        boolean[] on = new boolean[grown.length];
        for (int i = 0; i < on.length; i++) {
            on[i] = outsideGrown[i] == 0;
        }
        return on;
    }

    /**
     * Takes back what the closing filled in between two trails side by side. Where trails run a few meters apart
     * (as in the dense trail network at Sjusjøen 2026), the thin white strip between them is no wider than a gap in
     * a dashed trail, so the closing fills it and the two trails become one wide one. Such a fill is a long, thin
     * strip along the trails; a gap in a dashed trail, or under a purple course line across a trail, is short. So
     * each piece of filled-in pixels that is long ({@value #APART_LENGTH} pixels or more corner to corner), thin
     * (at most {@value #APART_WIDTH} pixels on average) and has trail along both its sides (at least
     * {@value #APART_CONTACT} of the pixels round it are trail: a gap along one trail, as under a purple line, has
     * trail only at its ends) and lies between thick trail lines (at least {@value #APART_THICKNESS} pixels: thinner
     * lines round white holes are one trail drawn as a band with holes, as in Svenska cupen 2026) is
     * filled again only as far as a gap of {@value #APART_GAP} pixels closes: so where
     * two trails really meet, in the tip of a sharp junction, they still meet. Not where the strip is mostly under
     * the purple course, where a trail may really be hidden, nor in an open ski area (the green grid).
     */
    private static boolean[] keepApart(Mask trails, boolean[] on, boolean[] hidden, boolean[] narrowClosing) {
        int w = trails.width;
        int h = trails.height;
        float[] halfWidth = trails.distanceInside();
        // In and next to an open ski area (the green grid) the squares are filled in as before: the lines of the grid
        // go on between the trails along its edge.
        boolean[] open = SkiAreas.find(trails);
        float[] openValues = new float[w * h];
        for (int i = 0; i < open.length; i++) {
            openValues[i] = open[i] ? 1 : 0;
        }
        float[] nearOpen = TerrainMap.maxFilter(openValues, w, h, APART_GRID_REACH);
        boolean[] openArea = new boolean[w * h];
        for (int i = 0; i < openArea.length; i++) {
            openArea[i] = nearOpen[i] > 0;
        }
        boolean[] seen = new boolean[w * h];
        boolean[] apart = new boolean[w * h];
        int[] stack = new int[w * h];
        int[] piece = new int[w * h];
        for (int start = 0; start < on.length; start++) {
            if (seen[start] || !on[start] || trails.get(start % w, start / w)) {
                continue;
            }
            int top = 0;
            int size = 0;
            int hiddenCount = 0;
            int around = 0;
            int aroundTrail = 0;
            double sideWidth = 0;
            boolean grid = false;
            stack[0] = start;
            seen[start] = true;
            int minX = start % w;
            int maxX = minX;
            int minY = start / w;
            int maxY = minY;
            while (top >= 0) {
                int i = stack[top--];
                piece[size++] = i;
                if (hidden[i]) {
                    hiddenCount++;
                }
                int px = i % w;
                int py = i / w;
                minX = Math.min(minX, px);
                maxX = Math.max(maxX, px);
                minY = Math.min(minY, py);
                maxY = Math.max(maxY, py);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = px + dx;
                        int ny = py + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                            continue;
                        }
                        int k = ny * w + nx;
                        if (openArea[k]) {
                            grid = true;
                        }
                        boolean trail = trails.get(nx, ny);
                        if ((dx == 0) != (dy == 0) && !(on[k] && !trail)) {
                            around++;
                            if (trail) {
                                aroundTrail++;
                                sideWidth += thickness(halfWidth, w, h, nx, ny);
                            }
                        }
                        if (!seen[k] && on[k] && !trail) {
                            seen[k] = true;
                            stack[++top] = k;
                        }
                    }
                }
            }
            double length = Math.hypot(maxX - minX + 1, maxY - minY + 1);
            boolean strip = length >= APART_LENGTH && size / length <= APART_WIDTH;
            boolean between = aroundTrail >= around * APART_CONTACT;
            double meanThickness = aroundTrail > 0 ? sideWidth / aroundTrail : 0;
            boolean thick = meanThickness >= APART_THICKNESS;
            if (strip && between && thick && !grid && hiddenCount < size * APART_HIDDEN) {
                for (int k = 0; k < size; k++) {
                    on[piece[k]] = narrowClosing[piece[k]];
                    apart[piece[k]] = true;
                }
            }
        }
        return apart;
    }

    /**
     * Joins the dots of dotted trails. Their dots can lie too far apart, or slanting, for the closing to join
     * them, so each dot is joined with a line to its nearest neighbour (another dot or a trail) and to the
     * nearest one the other way, if they are close enough.
     */
    private static void joinDots(Mask trails, boolean[] on) {
        int w = trails.width;
        int h = trails.height;
        int[] label = new int[w * h];
        List<double[]> dots = new ArrayList<>();
        int[] stackX = new int[w * h];
        int[] stackY = new int[w * h];
        int next = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!trails.get(x, y) || label[y * w + x] != 0) {
                    continue;
                }
                // One piece of trail: its size, and where its middle is.
                next++;
                int size = 0;
                int top = 0;
                stackX[0] = x;
                stackY[0] = y;
                label[y * w + x] = next;
                int minX = x;
                int maxX = x;
                int minY = y;
                int maxY = y;
                double sumX = 0;
                double sumY = 0;
                while (top >= 0) {
                    int px = stackX[top];
                    int py = stackY[top];
                    top--;
                    size++;
                    sumX += px;
                    sumY += py;
                    minX = Math.min(minX, px);
                    maxX = Math.max(maxX, px);
                    minY = Math.min(minY, py);
                    maxY = Math.max(maxY, py);
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = px + dx;
                            int ny = py + dy;
                            if (nx >= 0 && ny >= 0 && nx < w && ny < h && trails.get(nx, ny) && label[ny * w + nx] == 0) {
                                label[ny * w + nx] = next;
                                top++;
                                stackX[top] = nx;
                                stackY[top] = ny;
                            }
                        }
                    }
                }
                if (size >= DOT_MIN_AREA && size <= DOT_AREA && maxX - minX < DOT_SIZE && maxY - minY < DOT_SIZE) {
                    dots.add(new double[]{sumX / size, sumY / size, next});
                }
            }
        }
        dots = chains(dots);
        if (dots.isEmpty()) {
            return;
        }
        boolean[] isDot = new boolean[next + 1];
        for (double[] d : dots) {
            isDot[(int) d[2]] = true;
        }
        int reach = (int) Math.ceil(DOT_REACH);
        List<int[]> lines = new ArrayList<>();
        for (double[] dot : dots) {
            // The neighbours: other dots by their middles, trails by their nearest pixel.
            List<double[]> near = new ArrayList<>();
            for (double[] other : dots) {
                double d = Math.hypot(other[0] - dot[0], other[1] - dot[1]);
                if (other != dot && d <= DOT_REACH) {
                    near.add(new double[]{other[0], other[1], d});
                }
            }
            int cx = (int) Math.round(dot[0]);
            int cy = (int) Math.round(dot[1]);
            double[] trail = null;
            for (int dy = -reach; dy <= reach; dy++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    int nx = cx + dx;
                    int ny = cy + dy;
                    double d = Math.hypot(dx, dy);
                    if (nx >= 0 && ny >= 0 && nx < w && ny < h && d <= DOT_REACH && label[ny * w + nx] != 0
                            && !isDot[label[ny * w + nx]] && (trail == null || d < trail[2])) {
                        trail = new double[]{nx, ny, d};
                    }
                }
            }
            if (trail != null) {
                near.add(trail);
            }
            if (near.isEmpty()) {
                continue;
            }
            near.sort((a, b) -> Double.compare(a[2], b[2]));
            double[] first = near.getFirst();
            lines.add(new int[]{cx, cy, (int) Math.round(first[0]), (int) Math.round(first[1])});
            double firstAngle = Math.atan2(first[1] - dot[1], first[0] - dot[0]);
            for (double[] other : near.subList(1, near.size())) {
                double angle = Math.atan2(other[1] - dot[1], other[0] - dot[0]);
                if (Math.abs(Math.atan2(Math.sin(angle - firstAngle), Math.cos(angle - firstAngle))) >= DOT_OTHER_WAY) {
                    lines.add(new int[]{cx, cy, (int) Math.round(other[0]), (int) Math.round(other[1])});
                    break;
                }
            }
        }
        // Draw the joins two pixels wide, so the thinning keeps them as one line.
        for (int[] l : lines) {
            int steps = Math.max(Math.abs(l[2] - l[0]), Math.abs(l[3] - l[1]));
            for (int i = 0; i <= steps; i++) {
                double t = steps == 0 ? 0 : (double) i / steps;
                int x = (int) Math.round(l[0] + (l[2] - l[0]) * t);
                int y = (int) Math.round(l[1] + (l[3] - l[1]) * t);
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dx = 0; dx <= 1; dx++) {
                        if (x + dx < w && y + dy < h) {
                            on[(y + dy) * w + x + dx] = true;
                        }
                    }
                }
            }
        }
    }

    /**
     * @return the dots that lie in rows of at least {@value #DOT_CHAIN} dots, each next to the one before
     */
    private static List<double[]> chains(List<double[]> dots) {
        int n = dots.size();
        int[] group = new int[n];
        java.util.Arrays.fill(group, -1);
        List<double[]> kept = new ArrayList<>();
        int[] queue = new int[n];
        for (int i = 0; i < n; i++) {
            if (group[i] >= 0) {
                continue;
            }
            group[i] = i;
            int head = 0;
            int tail = 0;
            queue[tail++] = i;
            while (head < tail) {
                double[] a = dots.get(queue[head++]);
                for (int j = 0; j < n; j++) {
                    double[] b = dots.get(j);
                    if (group[j] < 0 && Math.hypot(a[0] - b[0], a[1] - b[1]) <= DOT_REACH) {
                        group[j] = i;
                        queue[tail++] = j;
                    }
                }
            }
            if (tail >= DOT_CHAIN) {
                for (int k = 0; k < tail; k++) {
                    kept.add(dots.get(queue[k]));
                }
            }
        }
        return kept;
    }

    /**
     * @return the map width in pixels
     */
    public int width() {
        return width;
    }

    /**
     * @return the map height in pixels
     */
    public int height() {
        return height;
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return true if the purple course is printed there, so a trail may be hidden underneath
     */
    public boolean isHidden(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        return ix >= 0 && iy >= 0 && ix < width && iy < height && hidden[iy * width + ix];
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @param reach how far round the point to look, in pixels
     * @return true if a strip between two trails side by side was opened again near the point (see keepApart)
     */
    public boolean isNearApart(double x, double y, int reach) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                int nx = ix + dx;
                int ny = iy + dy;
                if (nx >= 0 && ny >= 0 && nx < width && ny < height && apart[ny * width + nx]) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return true if there is clear trail green near the point (see {@link #CLEAR_REACH})
     */
    public boolean isNearClear(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        return ix >= 0 && iy >= 0 && ix < width && iy < height && nearClear[iy * width + ix];
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return true if the point is on a trail line
     */
    public boolean isOn(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        return ix >= 0 && iy >= 0 && ix < width && iy < height && on[iy * width + ix];
    }

    /**
     * @param p a point on the map
     * @param maxDistance how far away to look, in pixels
     * @return the nearest point on a trail line, if there is one within the distance
     */
    public Optional<MapPoint> nearest(MapPoint p, double maxDistance) {
        MapPoint best = null;
        double bestDistance = maxDistance;
        int r = (int) Math.ceil(maxDistance);
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                double d = Math.hypot(dx, dy);
                if (d <= bestDistance && isOn(p.x() + dx, p.y() + dy)) {
                    best = new MapPoint(Math.round(p.x()) + dx, Math.round(p.y()) + dy);
                    bestDistance = d;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Looks at a circle around a point and finds where trails cross it. On a plain trail there are two
     * crossings (ahead and behind); at a junction there are more.
     * @param at the middle of the circle
     * @param radius the radius of the circle, in pixels
     * @return the directions to the middle of each trail crossing, in radians clockwise from straight up on
     *         the map; a single direction (straight up) if the whole circle is on trails
     */
    public List<Double> branches(MapPoint at, double radius) {
        int samples = Math.max(36, (int) Math.round(2 * Math.PI * radius * 1.5));
        boolean[] hit = new boolean[samples];
        int hits = 0;
        for (int k = 0; k < samples; k++) {
            double angle = 2 * Math.PI * k / samples;
            hit[k] = isOn(at.x() + radius * Math.sin(angle), at.y() - radius * Math.cos(angle));
            if (hit[k]) {
                hits++;
            }
        }
        List<Double> branches = new ArrayList<>();
        if (hits == samples) {
            branches.add(0.0);
            return branches;
        }
        if (hits == 0) {
            return branches;
        }
        // Start counting just after a miss, so no run of hits wraps around.
        int first = 0;
        while (hit[first]) {
            first++;
        }
        int runStart = -1;
        for (int i = 1; i <= samples; i++) {
            int k = (first + i) % samples;
            if (hit[k] && runStart < 0) {
                runStart = i;
            } else if (!hit[k] && runStart >= 0) {
                double middle = first + (runStart + i - 1) / 2.0;
                branches.add(2 * Math.PI * middle / samples % (2 * Math.PI));
                runStart = -1;
            }
        }
        return branches;
    }
}

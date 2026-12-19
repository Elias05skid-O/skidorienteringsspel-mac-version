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
    static final int MAX_GAP = 6;

    private final int width;
    private final int height;
    private final boolean[] on;
    /** Where the purple course is printed on top, so a trail may be hidden underneath. */
    private final boolean[] hidden;

    private TrailLines(int width, int height, boolean[] on, boolean[] hidden) {
        this.width = width;
        this.height = height;
        this.on = on;
        this.hidden = hidden;
    }

    /**
     * Reads the trails from a map image.
     * @param map the map image
     * @return the trails
     */
    public static TrailLines fromImage(BufferedImage map) {
        Mask trails = Mask.fromImage(map, MapColors::isTrail);
        int w = trails.width;
        int h = trails.height;
        int radius = MAX_GAP / 2;
        float[] values = new float[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                values[y * w + x] = trails.get(x, y) ? 1 : 0;
            }
        }
        // Grow the lines so the gaps close, then shrink them back to their own width.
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
        boolean[] hidden = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                hidden[y * w + x] = MapColors.isCourseOrEdge(map.getRGB(x, y));
            }
        }
        return new TrailLines(w, h, on, hidden);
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

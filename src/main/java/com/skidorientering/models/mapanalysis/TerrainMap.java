package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;

/**
 * Knows which kind of trail there is at every pixel of a map, read from the green trail lines.
 *
 * <p>Wide trails are drawn with thicker lines than narrow ones, so the thickness of the green line decides
 * the kind. A point counts as on a trail if a trail line is within {@value #ON_TRAIL_RADIUS} pixels, so the
 * skier does not fall off where the purple course lines are drawn over a trail or in the gaps of a dashed
 * trail.</p>
 *
 * <p>It also knows the open ski areas, the green grid ({@link SkiAreas}): skiing freely they are as fast as a wide
 * trail ({@link #freeSkiingAt}).</p>
 */
public final class TerrainMap {
    /** How far from a green line the skier can be and still be on the trail, in pixels. */
    static final int ON_TRAIL_RADIUS = 3;
    /**
     * A line is a wide trail if its center is at least this far from its edge, in pixels (about half the line
     * width). Tuned for Livelox exports where a wide trail is about 5 pixels and a narrow one about 3.
     */
    static final float WIDE_HALF_WIDTH = 2.5f;
    /** How far from the middle of a wide trail line the skier can be and still be on it, in pixels. */
    static final int WIDE_RADIUS = ON_TRAIL_RADIUS + 2;

    private final int width;
    private final int height;
    private final TrailType[] types;
    /** Where the map has open ski area (the green grid), see {@link SkiAreas}. */
    private final boolean[] openArea;

    private TerrainMap(int width, int height, TrailType[] types, boolean[] openArea) {
        this.width = width;
        this.height = height;
        this.types = types;
        this.openArea = openArea;
    }

    /**
     * Reads the trails from a map image.
     * @param map the map image
     * @return the trails on the map
     */
    public static TerrainMap analyse(BufferedImage map) {
        Mask trails = MapColors.trailMask(map);
        float[] halfWidth = trails.distanceInside();
        float[] wideCore = new float[halfWidth.length];
        for (int i = 0; i < halfWidth.length; i++) {
            wideCore[i] = halfWidth[i] >= WIDE_HALF_WIDTH ? 1 : 0;
        }
        float[] nearWide = maxFilter(wideCore, trails.width, trails.height, WIDE_RADIUS);
        float[] nearTrail = maxFilter(halfWidth, trails.width, trails.height, ON_TRAIL_RADIUS);
        TrailType[] types = new TrailType[halfWidth.length];
        for (int i = 0; i < types.length; i++) {
            if (nearWide[i] > 0) {
                types[i] = TrailType.WIDE;
            } else if (nearTrail[i] > 0) {
                types[i] = TrailType.NARROW;
            } else {
                types[i] = TrailType.NONE;
            }
        }
        return new TerrainMap(trails.width, trails.height, types, SkiAreas.find(trails));
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return the kind of trail at the point, {@link TrailType#NONE} outside the map
     */
    public TrailType trailAt(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        if (ix < 0 || iy < 0 || ix >= width || iy >= height) {
            return TrailType.NONE;
        }
        return types[iy * width + ix];
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return true in an open ski area (the green grid), where one skis as fast as on a wide trail when cutting
     *     across; false outside the map
     */
    public boolean isOpenSkiArea(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        return ix >= 0 && iy >= 0 && ix < width && iy < height && openArea[iy * width + ix];
    }

    /**
     * The ground when skiing freely (cutting across): as {@link #trailAt}, but a wide trail in an open ski area.
     * Following the trails reads {@link #trailAt}, so the grid is skied there as before.
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return the kind of ground at the point
     */
    public TrailType freeSkiingAt(double x, double y) {
        return isOpenSkiArea(x, y) ? TrailType.WIDE : trailAt(x, y);
    }

    /**
     * @return the map width in pixels
     */
    public int getWidth() {
        return width;
    }

    /**
     * @return the map height in pixels
     */
    public int getHeight() {
        return height;
    }

    /** The largest value within a square of the given radius around each pixel, done one direction at a time. */
    static float[] maxFilter(float[] values, int width, int height, int radius) {
        float[] rows = new float[values.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float max = 0;
                for (int dx = Math.max(0, x - radius); dx <= Math.min(width - 1, x + radius); dx++) {
                    max = Math.max(max, values[y * width + dx]);
                }
                rows[y * width + x] = max;
            }
        }
        float[] result = new float[values.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                float max = 0;
                for (int dy = Math.max(0, y - radius); dy <= Math.min(height - 1, y + radius); dy++) {
                    max = Math.max(max, rows[dy * width + x]);
                }
                result[y * width + x] = max;
            }
        }
        return result;
    }
}

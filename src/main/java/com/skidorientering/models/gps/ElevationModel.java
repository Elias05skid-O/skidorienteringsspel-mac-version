package com.skidorientering.models.gps;

import com.skidorientering.models.mapanalysis.MapPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The height of the ground over the map, from a terrain model ({@link TerrainHeights}) or else from the
 * heights in a GPS track.
 *
 * <p>The map is divided into squares of {@value #CELL} pixels, and the height is known at the corners of each
 * square. From a terrain model it is read for each corner. From a GPS track it is a weighted average of the
 * track points near the corner, where closer points count more; far from the track the height is unknown, and
 * the ground is treated as flat there.</p>
 */
public final class ElevationModel {
    /** The size of each square in pixels. */
    static final int CELL = 8;
    /** Track points further away than this, in meters, do not affect a square. */
    private static final double REACH_METERS = 120;
    /** How far ahead and behind the slope is measured from a GPS track, in meters. */
    private static final double SLOPE_STEP_METERS = 12;
    /**
     * How far ahead and behind the slope is measured from a terrain model, in meters. The model has a height
     * about every 50 meters, so a longer step gives smoother slopes.
     */
    private static final double TERRAIN_SLOPE_STEP_METERS = 20;

    private final int columns;
    private final int rows;
    private final double[] heights;
    private final double metersPerPixel;
    private final double slopeStepMeters;

    private ElevationModel(int columns, int rows, double[] heights, double metersPerPixel,
                           double slopeStepMeters) {
        this.columns = columns;
        this.rows = rows;
        this.heights = heights;
        this.metersPerPixel = metersPerPixel;
        this.slopeStepMeters = slopeStepMeters;
    }

    /**
     * Reads the height of the ground over the map from a terrain model.
     * @param terrain the terrain model
     * @param geo where the map is on the earth
     * @param mapWidth the map width in pixels
     * @param mapHeight the map height in pixels
     * @return the height model, or empty if the terrain model does not cover the whole map
     */
    public static Optional<ElevationModel> fromTerrain(TerrainHeights terrain, GeoReference geo, int mapWidth,
                                                       int mapHeight) {
        int columns = mapWidth / CELL + 2;
        int rows = mapHeight / CELL + 2;
        double[] heights = new double[columns * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                double[] latLon = geo.toLatLon(c * CELL, r * CELL);
                double h = terrain.heightAt(latLon[0], latLon[1]);
                if (Double.isNaN(h)) {
                    return Optional.empty();
                }
                heights[r * columns + c] = h;
            }
        }
        return Optional.of(new ElevationModel(columns, rows, heights, geo.metersPerPixel(),
                TERRAIN_SLOPE_STEP_METERS));
    }

    /**
     * Builds the height model.
     * @param track the GPS track with heights
     * @param geo where the GPS positions are on the map
     * @param mapWidth the map width in pixels
     * @param mapHeight the map height in pixels
     * @return the height model
     */
    public static ElevationModel fromTrack(GpxTrack track, GeoReference geo, int mapWidth, int mapHeight) {
        List<double[]> points = new ArrayList<>();
        for (GpxTrack.TrackPoint p : track.points()) {
            MapPoint px = geo.toPixel(p.lat(), p.lon());
            points.add(new double[]{px.x(), px.y(), p.elevation()});
        }
        double reach = REACH_METERS / geo.metersPerPixel();
        int columns = mapWidth / CELL + 2;
        int rows = mapHeight / CELL + 2;
        double[] heights = new double[columns * rows];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                double x = c * CELL;
                double y = r * CELL;
                double sum = 0;
                double weights = 0;
                for (double[] p : points) {
                    double d2 = (p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y);
                    if (d2 < reach * reach) {
                        double w = 1 / (d2 + CELL * CELL);
                        sum += w * p[2];
                        weights += w;
                    }
                }
                heights[r * columns + c] = weights > 0 ? sum / weights : Double.NaN;
            }
        }
        return new ElevationModel(columns, rows, heights, geo.metersPerPixel(), SLOPE_STEP_METERS);
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @return the height in meters, or NaN where it is unknown
     */
    public double heightAt(double x, double y) {
        double gx = x / CELL;
        double gy = y / CELL;
        int c = (int) Math.floor(gx);
        int r = (int) Math.floor(gy);
        if (c < 0 || r < 0 || c >= columns - 1 || r >= rows - 1) {
            return Double.NaN;
        }
        double tx = gx - c;
        double ty = gy - r;
        double top = mix(heights[r * columns + c], heights[r * columns + c + 1], tx);
        double bottom = mix(heights[(r + 1) * columns + c], heights[(r + 1) * columns + c + 1], tx);
        return mix(top, bottom, ty);
    }

    /**
     * @param x pixels from the left edge
     * @param y pixels from the top edge
     * @param dirX the direction of travel, x part
     * @param dirY the direction of travel, y part
     * @return the slope in percent in the direction of travel, positive uphill, 0 where the height is unknown
     */
    public double gradeAt(double x, double y, double dirX, double dirY) {
        double length = Math.hypot(dirX, dirY);
        if (length == 0) {
            return 0;
        }
        double step = slopeStepMeters / metersPerPixel;
        double ux = dirX / length * step;
        double uy = dirY / length * step;
        double ahead = heightAt(x + ux, y + uy);
        double behind = heightAt(x - ux, y - uy);
        if (Double.isNaN(ahead) || Double.isNaN(behind)) {
            return 0;
        }
        return (ahead - behind) / (2 * slopeStepMeters) * 100;
    }

    /**
     * @return the number of corners across; corner c is at x = c × {@value #CELL}
     */
    public int columns() {
        return columns;
    }

    /**
     * @return the number of corners down
     */
    public int rows() {
        return rows;
    }

    /**
     * @return the size of each square, in pixels
     */
    public static int cell() {
        return CELL;
    }

    /**
     * @param column the corner across
     * @param row the corner down
     * @return the height at the corner in meters, or NaN where it is unknown
     */
    public double cornerHeight(int column, int row) {
        return heights[row * columns + column];
    }

    /**
     * @return how far ahead and behind the slope is measured, in meters
     */
    public double slopeStepMeters() {
        return slopeStepMeters;
    }

    /**
     * @return the map scale the model was made for, in meters per pixel
     */
    public double metersPerPixel() {
        return metersPerPixel;
    }

    /** Linear mix that uses the known value if the other one is unknown. */
    private static double mix(double a, double b, double t) {
        if (Double.isNaN(a)) {
            return b;
        }
        if (Double.isNaN(b)) {
            return a;
        }
        return a * (1 - t) + b * t;
    }
}

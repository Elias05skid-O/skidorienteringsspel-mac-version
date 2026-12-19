package com.skidorientering.models.mapanalysis;

/**
 * A position on the map image, in pixels. (0, 0) is the top left corner.
 * @param x pixels from the left edge
 * @param y pixels from the top edge
 */
public record MapPoint(double x, double y) {
    /**
     * @param other another point
     * @return the distance in pixels
     */
    public double distanceTo(MapPoint other) {
        return Math.hypot(x - other.x, y - other.y);
    }
}

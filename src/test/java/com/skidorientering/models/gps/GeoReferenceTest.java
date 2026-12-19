package com.skidorientering.models.gps;

import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.CourseInfo;
import com.skidorientering.models.mapanalysis.MapPoint;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeoReferenceTest {
    @Test
    void cornersAndCenterWithoutRotation() {
        GeoReference geo = new GeoReference(66, 65, 20, 19, 0, 1000, 2000);
        assertPoint(0, 0, geo.toPixel(66, 19));
        assertPoint(1000, 2000, geo.toPixel(65, 20));
        assertPoint(500, 1000, geo.toPixel(65.5, 19.5));
    }

    @Test
    void rotationTurnsAroundTheCenter() {
        // A map turned 90 degrees counterclockwise: north on the map is west on the earth.
        GeoReference geo = new GeoReference(65.51, 65.49, 19.52, 19.48, 90, 1000, 1000);
        MapPoint center = geo.toPixel(65.5, 19.5);
        assertPoint(500, 500, center);
        MapPoint west = geo.toPixel(65.5, 19.49);
        assertTrue(west.y() < 500 && Math.abs(west.x() - 500) < 1, "west is up on the map: " + west);
    }

    @Test
    void croppedHeaderMovesPointsUp() {
        GeoReference geo = new GeoReference(66, 65, 20, 19, 0, 1000, 2000).forImageHeight(1950);
        assertPoint(0, -50, geo.toPixel(66, 19));
    }

    @Test
    void readsThePackagedKmz() throws IOException {
        CourseInfo course = CourseCatalog.loadFromClasspath().getCourses().stream()
                .filter(c -> c.geoResource() != null).findFirst().orElseThrow();
        GeoReference geo = CourseCatalog.loadMap(course).geo();
        assertEquals(1.33, geo.metersPerPixel(), 0.05);
    }

    @Test
    void followsAScaledAndCutImage() {
        GeoReference whole = new GeoReference(66, 65, 20, 19, 0, 1000, 2000);
        MapPoint before = whole.toPixel(65.3, 19.6);
        GeoReference cut = whole.transformed(0.5, 100, 40);
        assertPoint(before.x() / 2 - 100, before.y() / 2 - 40, cut.toPixel(65.3, 19.6));
        double[] back = cut.toLatLon(before.x() / 2 - 100, before.y() / 2 - 40);
        assertEquals(65.3, back[0], 1e-9);
        assertEquals(19.6, back[1], 1e-9);
        assertEquals(whole.metersPerPixel() * 2, cut.metersPerPixel(), 1e-9);
    }

    private static void assertPoint(double x, double y, MapPoint p) {
        assertEquals(x, p.x(), 0.5, "x of " + p);
        assertEquals(y, p.y(), 0.5, "y of " + p);
    }
}

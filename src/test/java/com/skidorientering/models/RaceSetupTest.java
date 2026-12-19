package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.TrailType;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaceSetupTest {
    @Test
    void everyPackagedCourseCanBeSkied() throws IOException {
        for (CourseInfo course : CourseCatalog.loadFromClasspath().getCourses()) {
            RaceSetup setup = RaceSetup.load(course);
            assertNotNull(setup.terrain(), course.displayName());
            double wide = setup.speeds().speedKmh(TrailType.WIDE, 0);
            double narrow = setup.speeds().speedKmh(TrailType.NARROW, 0);
            double off = setup.speeds().speedKmh(TrailType.NONE, 0);
            assertTrue(wide >= narrow && narrow > off && off > 0, course.displayName() + ": " + setup.speeds());
            assertEquals(course.gpxResource() != null,
                    setup.speeds().sourceDescription().startsWith("Fart från GPX"), course.displayName());
            assertTrue(setup.layout() != null || setup.layoutProblem() != null, course.displayName());
            assertNotNull(setup.trails(), course.displayName());
            if (course.date().toString().equals("2026-11-29")) {
                assertEquals(7, setup.layout().controls().size(), course.displayName());
                assertEquals(setup.layout().start(), setup.start(), "the skier starts at the triangle");
            }
            assertTrue(setup.start().x() >= 0 && setup.start().x() < setup.map().getWidth()
                    && setup.start().y() >= 0 && setup.start().y() < setup.map().getHeight(), "start on the map");
        }
    }

    @Test
    void readsACourseWhereControlsAreTakenTwice() throws IOException {
        CourseInfo course = CourseCatalog.loadFromClasspath().getCourses().stream()
                .filter(c -> c.className().equals("H21") && c.date().toString().equals("2026-11-17"))
                .findFirst().orElseThrow();
        RaceSetup setup = RaceSetup.load(course);
        var controls = setup.layout().controls();
        // 19 circles; "4/11" and "7/14" are taken twice.
        assertEquals(21, controls.size());
        assertEquals(controls.get(3), controls.get(10), "control 4 is control 11");
        assertEquals(controls.get(6), controls.get(13), "control 7 is control 14");
        assertTrue(setup.terrain() != null, "the height data covers Bonäs");
    }

    @Test
    void makesAVeryDetailedMapSmallerAndCutsItToTheCourse() throws IOException {
        CourseInfo course = CourseCatalog.loadFromClasspath().getCourses().stream()
                .filter(c -> c.className().equals("H21") && c.date().toString().equals("2026-11-18"))
                .findFirst().orElseThrow();
        CourseCatalog.MapImage map = CourseCatalog.loadMap(course);
        assertTrue(map.image().getWidth() < 3000 && map.image().getHeight() < 3000, "was 7667 x 13974");
        assertEquals(0.8, map.geo().metersPerPixel(), 0.05);
        assertEquals(11, RaceSetup.load(course).layout().controls().size());
    }
}

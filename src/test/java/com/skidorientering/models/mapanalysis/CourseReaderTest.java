package com.skidorientering.models.mapanalysis;

import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.CourseInfo;
import org.junit.jupiter.api.Test;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourseReaderTest {
    private static final Color PURPLE = new Color(177, 97, 254);
    private static final double R = 20;

    /** Draws a course like Livelox does: triangle, circles, double circle and legs with gaps. */
    private static BufferedImage drawCourse(MapPoint start, List<MapPoint> controls, MapPoint finish) {
        BufferedImage img = new BufferedImage(600, 500, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 600, 500);
        g.setColor(PURPLE);
        g.setStroke(new BasicStroke(3));
        double side = R * 2.4;
        double reach = side / Math.sqrt(3);
        Path2D triangle = new Path2D.Double();
        for (int k = 0; k < 3; k++) {
            double a = Math.toRadians(20) + k * 2 * Math.PI / 3;
            double x = start.x() + reach * Math.sin(a);
            double y = start.y() - reach * Math.cos(a);
            if (k == 0) {
                triangle.moveTo(x, y);
            } else {
                triangle.lineTo(x, y);
            }
        }
        triangle.closePath();
        g.draw(triangle);
        for (MapPoint c : controls) {
            g.draw(new Ellipse2D.Double(c.x() - R, c.y() - R, 2 * R, 2 * R));
        }
        double inner = R * 0.85;
        double outer = R * 1.2;
        g.draw(new Ellipse2D.Double(finish.x() - inner, finish.y() - inner, 2 * inner, 2 * inner));
        g.draw(new Ellipse2D.Double(finish.x() - outer, finish.y() - outer, 2 * outer, 2 * outer));
        MapPoint previous = start;
        double previousReach = reach;
        for (int i = 0; i <= controls.size(); i++) {
            MapPoint next = i < controls.size() ? controls.get(i) : finish;
            double nextReach = i < controls.size() ? R : outer;
            double length = previous.distanceTo(next);
            double ux = (next.x() - previous.x()) / length;
            double uy = (next.y() - previous.y()) / length;
            double from = previousReach + 8;
            double to = length - nextReach - 8;
            g.drawLine((int) (previous.x() + ux * from), (int) (previous.y() + uy * from),
                    (int) (previous.x() + ux * to), (int) (previous.y() + uy * to));
            previous = next;
            previousReach = R;
        }
        g.dispose();
        return img;
    }

    @Test
    void readsStartControlsInOrderAndFinish() throws CourseNotFoundException {
        MapPoint start = new MapPoint(100, 400);
        // The legs 1-2 and 3-4 cross each other.
        List<MapPoint> controls = List.of(new MapPoint(150, 120), new MapPoint(450, 380), new MapPoint(480, 100),
                new MapPoint(250, 300));
        MapPoint finish = new MapPoint(320, 440);

        CourseLayout course = CourseReader.read(drawCourse(start, controls, finish));

        assertEquals(controls.size(), course.controls().size());
        for (int i = 0; i < controls.size(); i++) {
            assertTrue(controls.get(i).distanceTo(course.controls().get(i)) < 2, "control " + (i + 1));
        }
        assertTrue(start.distanceTo(course.start()) < 3, "start " + course.start());
        assertTrue(finish.distanceTo(course.finish()) < 2, "finish " + course.finish());
        assertEquals(R, course.controlRadius(), 2);
        assertTrue(course.joinedLegs().isEmpty());
        double towardsFirst = Math.atan2(150 - 100, -(120 - 400));
        assertEquals(towardsFirst, course.startHeading(), 0.05);
    }

    @Test
    void aMapWithoutACourseIsRejected() {
        BufferedImage blank = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        assertThrows(CourseNotFoundException.class, () -> CourseReader.read(blank));
    }

    @Test
    void readsTheSprintCourse() throws IOException, CourseNotFoundException {
        CourseInfo sprint = CourseCatalog.loadFromClasspath().getCourses().stream()
                .filter(c -> c.className().equals("H21") && c.distance().equals("sprint")
                        && c.date().toString().equals("2026-11-29"))
                .findFirst().orElseThrow();

        CourseLayout course = CourseReader.read(CourseCatalog.loadImage(sprint));

        // Read by hand from the map: start at the top, controls 1-7, finish next to the start.
        List<MapPoint> expected = List.of(new MapPoint(301, 330), new MapPoint(434, 387), new MapPoint(184, 636),
                new MapPoint(610, 672), new MapPoint(572, 830), new MapPoint(280, 595), new MapPoint(134, 248));
        assertEquals(expected.size(), course.controls().size());
        for (int i = 0; i < expected.size(); i++) {
            assertTrue(expected.get(i).distanceTo(course.controls().get(i)) < 4, "control " + (i + 1));
        }
        assertTrue(new MapPoint(251, 77).distanceTo(course.finish()) < 4);
        assertTrue(new MapPoint(234, 149).distanceTo(course.start()) < 6);
    }
}

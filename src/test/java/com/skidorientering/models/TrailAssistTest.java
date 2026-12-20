package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;
import com.skidorientering.models.mapanalysis.TrailLines;
import org.junit.jupiter.api.Test;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrailAssistTest {
    private static final double METERS_PER_PIXEL = 1;

    /** A trail from the bottom straight up to (100, 100), where it bends 90° to the right. */
    private static TrailGraph bend() {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.setColor(new Color(20, 130, 80));
        g.setStroke(new BasicStroke(5));
        g.drawLine(100, 199, 100, 100);
        g.drawLine(100, 100, 199, 100);
        g.dispose();
        return TrailGraph.fromLines(TrailLines.fromImage(img));
    }

    /** Skis 1 pixel a step with the stick held at a fixed angle (degrees, 0 = up, clockwise). */
    private static MapPoint ski(TrailAssist assist, double stickDegrees, int steps) {
        MapPoint p = new MapPoint(100, 190);
        double dirX = Math.sin(Math.toRadians(stickDegrees));
        double dirY = -Math.cos(Math.toRadians(stickDegrees));
        for (int i = 0; i < steps; i++) {
            double[] d = assist.direction(p, dirX, dirY);
            assertEquals(1, Math.hypot(d[0], d[1]), 1e-9);
            p = new MapPoint(p.x() + d[0], p.y() + d[1]);
        }
        return p;
    }

    @Test
    void steeringRoughlyAlongTheTrailFollowsIt() {
        // The stick 30° to the right of straight up: without help the skier would drift off to the right.
        MapPoint p = ski(new TrailAssist(bend(), METERS_PER_PIXEL), 30, 60);
        assertEquals(100, p.x(), 3);
        assertTrue(p.y() < 140, "went up the trail: " + p);
    }

    @Test
    void theTrailIsFollowedRoundTheBend() {
        // Held a bit to the right of up (35°) all the way: up the trail, round the bend and along to the right.
        MapPoint p = ski(new TrailAssist(bend(), METERS_PER_PIXEL), 35, 150);
        assertEquals(100, p.y(), 3);
        assertTrue(p.x() > 130, "went round the bend: " + p);
    }

    @Test
    void steeringClearlyAwayLeavesTheTrail() {
        MapPoint p = ski(new TrailAssist(bend(), METERS_PER_PIXEL), 75, 40);
        assertTrue(p.x() > 130, "left the trail to the right: " + p);
    }

    @Test
    void steeringAwayWhileFollowingLeavesTheTrail() {
        TrailAssist assist = new TrailAssist(bend(), METERS_PER_PIXEL);
        MapPoint p = ski(assist, 0, 30);
        // Now sharply to the left, off the trail.
        for (int i = 0; i < 30; i++) {
            double[] d = assist.direction(p, -1, -0.2);
            p = new MapPoint(p.x() + d[0], p.y() + d[1]);
        }
        assertTrue(p.x() < 80, "left the trail to the left: " + p);
    }

    @Test
    void offTheTrailNothingChanges() {
        TrailAssist assist = new TrailAssist(bend(), METERS_PER_PIXEL);
        double[] d = assist.direction(new MapPoint(30, 30), 0, -2);
        assertEquals(0, d[0], 1e-9);
        assertEquals(-1, d[1], 1e-9);
    }
}

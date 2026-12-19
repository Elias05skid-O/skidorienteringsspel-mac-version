package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;
import com.skidorientering.models.mapanalysis.TrailLines;
import org.junit.jupiter.api.Test;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrailFollowerTest {
    private static final Color TRAIL_GREEN = new Color(20, 130, 80);
    private static final Color COURSE_PURPLE = new Color(177, 97, 254);

    private static TrailGraph draw(Consumer<Graphics2D> trails) {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.setColor(TRAIL_GREEN);
        g.setStroke(new BasicStroke(5));
        trails.accept(g);
        g.dispose();
        return TrailGraph.fromLines(TrailLines.fromImage(img));
    }

    /**
     * A trail from the bottom up to a crossroads at (100, 100), with branches left, right and straight on.
     * A purple course line crosses the trail on the way, like on a real map.
     */
    private static TrailGraph crossroads() {
        return draw(g -> {
            g.drawLine(100, 0, 100, 199);
            g.drawLine(0, 100, 199, 100);
            g.setColor(COURSE_PURPLE);
            g.fillRect(80, 150, 40, 3);
        });
    }

    /** A T: the trail from the bottom ends at a trail across. */
    private static TrailGraph tJunction() {
        return draw(g -> {
            g.drawLine(100, 100, 100, 199);
            g.drawLine(0, 100, 199, 100);
        });
    }

    /** A sharp fork: the trail goes on straight up, and a branch turns back down to the right. */
    private static TrailGraph sharpFork() {
        return draw(g -> {
            g.drawLine(100, 0, 100, 199);
            g.drawLine(100, 100, 170, 180);
        });
    }

    /** Skis from the bottom, going up, a distance in small steps, and returns where the skier ends up. */
    private static MapPoint ski(TrailFollower follower, double pixels, double stepPixels) {
        TrailFollower.Step step = follower.start(new MapPoint(100, 190), 0);
        for (double done = 0; done < pixels; done += stepPixels) {
            step = follower.advance(stepPixels);
            assertEquals(TrailFollower.Stop.NONE, step.stop(), "stopped at " + step.position());
        }
        return step.position();
    }

    private static MapPoint ski(TrailFollower follower, double pixels) {
        return ski(follower, pixels, 1.5);
    }

    @Test
    void goesStraightOnWithoutAChoice() {
        MapPoint end = ski(new TrailFollower(crossroads()), 125);
        assertTrue(end.y() < 75 && Math.abs(end.x() - 100) < 3, "ended at " + end);
    }

    @Test
    void turnsRightAtTheNextJunctionWhenAsked() {
        TrailFollower follower = new TrailFollower(crossroads());
        follower.plan(TrailFollower.Turn.RIGHT);
        MapPoint end = ski(follower, 125);
        assertTrue(end.x() > 125 && Math.abs(end.y() - 100) < 3, "ended at " + end);
        assertEquals(TrailFollower.Turn.NONE, follower.getPlanned(), "the choice is used up");
    }

    @Test
    void turnsLeftAtTheNextJunctionWhenAsked() {
        TrailFollower follower = new TrailFollower(crossroads());
        follower.plan(TrailFollower.Turn.LEFT);
        MapPoint end = ski(follower, 125);
        assertTrue(end.x() < 75 && Math.abs(end.y() - 100) < 3, "ended at " + end);
    }

    @Test
    void neverMissesAJunctionEvenWhenFast() {
        for (double stepPixels : new double[]{7, 23, 60}) {
            TrailFollower follower = new TrailFollower(crossroads());
            follower.plan(TrailFollower.Turn.RIGHT);
            MapPoint end = ski(follower, 125, stepPixels);
            assertTrue(end.x() > 110 && Math.abs(end.y() - 100) < 3, stepPixels + " px a step, ended at " + end);
        }
    }

    @Test
    void takesASharpTurnBackwards() {
        TrailFollower follower = new TrailFollower(sharpFork());
        follower.plan(TrailFollower.Turn.RIGHT);
        MapPoint end = ski(follower, 140);
        assertTrue(end.x() > 125 && end.y() > 125, "should have turned back down the branch, ended at " + end);
    }

    @Test
    void goesStraightOnPastASharpBranchWithoutAChoice() {
        MapPoint end = ski(new TrailFollower(sharpFork()), 140);
        assertTrue(end.y() < 60 && Math.abs(end.x() - 100) < 3, "ended at " + end);
    }

    @Test
    void asksForAWayWhenThereIsNoWayStraightOn() {
        TrailFollower follower = new TrailFollower(tJunction());
        follower.start(new MapPoint(100, 190), 0);
        TrailFollower.Step step = follower.advance(200);
        assertEquals(TrailFollower.Stop.CHOOSE_WAY, step.stop());
        assertTrue(Math.abs(step.position().y() - 100) < 4, "stopped at the junction, at " + step.position());

        follower.plan(TrailFollower.Turn.LEFT);
        step = follower.advance(30);
        assertEquals(TrailFollower.Stop.NONE, step.stop(), "goes on after the choice");
        assertTrue(step.position().x() < 80, "went left, to " + step.position());
    }

    @Test
    void stopsWhereTheTrailEnds() {
        TrailFollower follower = new TrailFollower(tJunction());
        follower.start(new MapPoint(150, 100), Math.PI / 2);
        TrailFollower.Step step = follower.advance(200);
        assertEquals(TrailFollower.Stop.TRAIL_ENDS, step.stop());
        assertTrue(step.position().x() > 190, "stopped at the end, at " + step.position());
    }

    @Test
    void turnsAround() {
        TrailFollower follower = new TrailFollower(crossroads());
        follower.start(new MapPoint(100, 150), 0);
        follower.turnAround();
        TrailFollower.Step step = follower.advance(10);
        assertTrue(step.position().y() > 155, "now going down, at " + step.position());
        assertEquals(Math.PI, Math.abs(TrailFollower.angleBetween(0, step.heading())), 0.2);
    }
}

package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.MapPoint;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaceProgressTest {
    /** Controls with radius 20, so the skier must pass within 8 pixels of the middle. */
    private static final CourseLayout COURSE = new CourseLayout(new MapPoint(0, 0), 0,
            List.of(new MapPoint(100, 0), new MapPoint(200, 0)), new MapPoint(300, 0), 20, 25);

    @Test
    void controlsMustBeTakenInOrderBeforeTheFinish() {
        RaceProgress progress = new RaceProgress(COURSE);

        assertFalse(progress.update(new MapPoint(290, 0), new MapPoint(300, 0), 5), "finish before controls");
        assertFalse(progress.update(new MapPoint(195, 0), new MapPoint(200, 0), 6), "control 2 before 1");
        assertTrue(progress.update(new MapPoint(90, 3), new MapPoint(98, 3), 10));
        assertEquals(1, progress.getNextIndex());
        assertFalse(progress.update(new MapPoint(290, 0), new MapPoint(300, 0), 15), "finish before 2");
        assertTrue(progress.update(new MapPoint(195, 0), new MapPoint(200, 0), 20));
        assertFalse(progress.isFinished());
        assertTrue(progress.update(new MapPoint(290, 0), new MapPoint(299, 0), 31));

        assertTrue(progress.isFinished());
        assertEquals(List.of(10.0, 20.0, 31.0), progress.getPunchTimes());
        assertFalse(progress.update(new MapPoint(280, 0), new MapPoint(300, 0), 40), "nothing after the finish");
    }

    @Test
    void insideTheCircleIsNotEnoughTheSkierMustReachTheMiddle() {
        RaceProgress progress = new RaceProgress(COURSE);
        assertFalse(progress.update(new MapPoint(90, 15), new MapPoint(110, 15), 5), "15 px from the middle");
        assertTrue(progress.update(new MapPoint(90, 7), new MapPoint(110, 7), 6), "7 px from the middle");
    }

    @Test
    void aFastMoveThroughTheMiddleCounts() {
        RaceProgress progress = new RaceProgress(COURSE);
        assertTrue(progress.update(new MapPoint(50, 3), new MapPoint(150, 3), 7));
    }
}

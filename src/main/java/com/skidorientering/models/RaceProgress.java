package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.MapPoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps track of the controls during a race. The controls must be taken in order: a control counts when the
 * skier comes close to the middle of its circle and it is the next one. The finish counts only after the
 * last control.
 */
public final class RaceProgress {
    /**
     * How close to the middle of a control the skier must come, as a share of the circle radius. Controls are
     * placed on trails, so a skier on the trail through the control passes close enough.
     */
    public static final double PUNCH_SHARE = 0.4;

    private final CourseLayout course;
    private final List<Double> punchTimes = new ArrayList<>();
    private final double[] radii;

    /**
     * @param course the course to ski
     */
    public RaceProgress(CourseLayout course) {
        this(course, null);
    }

    /**
     * @param course the course to ski
     * @param radii how near each control and then the finish must be come, in pixels, instead of the usual
     *              (for controls off the trails when the skier follows the trails), or null for the usual
     */
    public RaceProgress(CourseLayout course, double[] radii) {
        this.course = course;
        this.radii = radii == null ? null : radii.clone();
    }

    /**
     * Checks whether the skier reached the next control (or the finish) while moving.
     * @param from where the skier was before the move
     * @param to where the skier is now
     * @param raceSeconds the race clock now
     * @return true if a control or the finish was reached
     */
    public boolean update(MapPoint from, MapPoint to, double raceSeconds) {
        if (isFinished()) {
            return false;
        }
        int next = getNextIndex();
        boolean finish = next == course.controls().size();
        MapPoint target = finish ? course.finish() : course.controls().get(next);
        double radius = radii != null && next < radii.length ? radii[next]
                : (finish ? course.finishRadius() : course.controlRadius()) * PUNCH_SHARE;
        if (distanceToSegment(target, from, to) > radius) {
            return false;
        }
        punchTimes.add(raceSeconds);
        return true;
    }

    /** The shortest distance from a point to the line between two other points, so fast moves count too. */
    private static double distanceToSegment(MapPoint p, MapPoint a, MapPoint b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double lengthSquared = dx * dx + dy * dy;
        if (lengthSquared == 0) {
            return p.distanceTo(a);
        }
        double t = Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.y() - a.y()) * dy) / lengthSquared));
        return p.distanceTo(new MapPoint(a.x() + t * dx, a.y() + t * dy));
    }

    /**
     * @return the index of the next control (0 for the first), or the number of controls when the finish is
     *         next
     */
    public int getNextIndex() {
        return punchTimes.size();
    }

    /**
     * @return true once the skier has reached the finish after every control
     */
    public boolean isFinished() {
        return punchTimes.size() > course.controls().size();
    }

    /**
     * @return the race time at each control reached so far, and at the finish last if it has been reached
     */
    public List<Double> getPunchTimes() {
        return List.copyOf(punchTimes);
    }

    /**
     * @return the course
     */
    public CourseLayout getCourse() {
        return course;
    }
}

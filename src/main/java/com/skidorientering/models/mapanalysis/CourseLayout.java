package com.skidorientering.models.mapanalysis;

import java.util.List;
import java.util.Set;

/**
 * The course printed on the map: where the start triangle is, the controls in the order they are taken,
 * and the finish. Positions are in map pixels.
 * @param start the middle of the start triangle
 * @param startHeading the direction from the start to the first control, in radians clockwise from
 *                     straight up on the map
 * @param controls the controls in the order they are taken; a control taken twice is in the list twice
 * @param finish the middle of the finish circles
 * @param controlRadius the radius of a control circle, in pixels
 * @param finishRadius the radius of the outer finish circle, in pixels
 * @param joinedLegs the legs that replace controls outside the map image: leg {@code k} goes to control
 *                   {@code k} (counted from 0), and leg {@code controls.size()} goes to the finish. Such a
 *                   leg is not printed on the map, and the numbers printed on the map no longer match.
 */
public record CourseLayout(MapPoint start, double startHeading, List<MapPoint> controls, MapPoint finish,
                           double controlRadius, double finishRadius, Set<Integer> joinedLegs) {
    /**
     * Makes unmodifiable copies of the lists.
     */
    public CourseLayout {
        controls = List.copyOf(controls);
        joinedLegs = Set.copyOf(joinedLegs);
    }

    /**
     * A course where every control is on the map.
     */
    public CourseLayout(MapPoint start, double startHeading, List<MapPoint> controls, MapPoint finish,
                        double controlRadius, double finishRadius) {
        this(start, startHeading, controls, finish, controlRadius, finishRadius, Set.of());
    }

    /**
     * @return true if controls outside the map image were left out, so the numbers on the map are wrong
     */
    public boolean isRenumbered() {
        return !joinedLegs.isEmpty();
    }
}

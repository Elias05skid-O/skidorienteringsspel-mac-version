package com.skidorientering.models.mapanalysis;

import java.util.Optional;

/**
 * Thrown when the course could not be read from the map image. The message says why, in Swedish, so it can
 * be shown to the player.
 */
public final class CourseNotFoundException extends Exception {
    /** The start triangle, if it was found even though the rest of the course was not. */
    private final transient MapPoint start;

    /**
     * @param message why the course could not be read, in Swedish
     */
    public CourseNotFoundException(String message) {
        this(message, null);
    }

    /**
     * @param message why the course could not be read, in Swedish
     * @param start the middle of the start triangle if it was found, or null
     */
    public CourseNotFoundException(String message, MapPoint start) {
        super(message);
        this.start = start;
    }

    /**
     * @return the middle of the start triangle, if it was found even though the rest of the course was not
     */
    public Optional<MapPoint> getStart() {
        return Optional.ofNullable(start);
    }
}

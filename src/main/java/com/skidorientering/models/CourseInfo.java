package com.skidorientering.models;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * Describes one course map that the player can choose.
 * @param event the competition the course belongs to
 * @param className the class, for example "H21" or "D21"
 * @param distance the distance as written in the file name, for example "sprint" or "lång"
 * @param round the round within the competition, for example "#2", or an empty string
 * @param date the day the course was run
 * @param imageResource the classpath path of the map image
 * @param geoResource the classpath path of a KMZ file with the map's GPS position, or null
 * @param gpxResource the classpath path of a GPX track from the race, or null
 */
public record CourseInfo(CompetitionEvent event, String className, String distance, String round,
                         LocalDate date, String imageResource, String geoResource, String gpxResource) {
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("sv-SE"));
    private static final Map<String, String> DISTANCE_NAMES = Map.of(
            "lång", "Långdistans",
            "lang", "Långdistans",
            "medel", "Medeldistans",
            "sprint", "Sprint",
            "stafett", "Stafett",
            "masstart", "Masstart");

    /**
     * Creates a course without a GPX track.
     */
    public CourseInfo(CompetitionEvent event, String className, String distance, String round,
                      LocalDate date, String imageResource, String geoResource) {
        this(event, className, distance, round, date, imageResource, geoResource, null);
    }

    /**
     * @param newEvent the competition
     * @return a copy of this course in another competition, or another part of it
     */
    public CourseInfo withEvent(CompetitionEvent newEvent) {
        return new CourseInfo(newEvent, className, distance, round, date, imageResource, geoResource, gpxResource);
    }

    /**
     * @param resource the classpath path of a GPX track from the race, or null
     * @return a copy of this course with the GPX track set
     */
    public CourseInfo withGpxResource(String resource) {
        return new CourseInfo(event, className, distance, round, date, imageResource, geoResource, resource);
    }

    /**
     * @return the distance as shown to the player, for example "Långdistans"
     */
    public String distanceDisplayName() {
        return distanceDisplayName(distance);
    }

    /**
     * @param distance a distance as written in a file name, for example "lång"
     * @return the distance as shown to the player, for example "Långdistans"
     */
    static String distanceDisplayName(String distance) {
        String known = DISTANCE_NAMES.get(distance.toLowerCase(Locale.ROOT));
        if (known != null) {
            return known;
        }
        if (distance.isEmpty()) {
            return distance;
        }
        return distance.substring(0, 1).toUpperCase(Locale.ROOT) + distance.substring(1);
    }

    /**
     * @return the date in Swedish, for example "28 november 2026"
     */
    public String dateDisplayName() {
        return DATE_FORMAT.format(date);
    }

    /**
     * @return the date with the round in front if there is one, for example "Deltävling 2 · 29 november 2026"
     */
    public String roundAndDateDisplayName() {
        if (round.isEmpty()) {
            return dateDisplayName();
        }
        return "Deltävling " + round.replace("#", "") + " · " + dateDisplayName();
    }

    /**
     * @return a full name for the course, for example "H21 Sprint – Svenska cupen 2026"
     */
    public String displayName() {
        return className + " " + distanceDisplayName() + " – " + event.displayName();
    }
}

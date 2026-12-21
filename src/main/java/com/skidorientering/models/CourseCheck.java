package com.skidorientering.models;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Finds the courses whose course can be read from the map, so that the others are not offered to the
 * player. Reading a course takes a moment, so the answers are saved in a file in the player's home folder
 * and only worked out again when a map or the game's map reading has changed.
 */
public final class CourseCheck {
    /** The answers are saved here, one line for each map. */
    private static final Path CACHE = Path.of(System.getProperty("user.home"), ".skidorienteringsspelet",
            "banor.properties");
    /** If any of these change, the map reading may have changed, and every course is checked again. */
    private static final List<String> READER_CLASSES = List.of(
            "com/skidorientering/models/mapanalysis/CourseReader.class",
            "com/skidorientering/models/mapanalysis/ControlNumbers.class",
            "com/skidorientering/models/mapanalysis/MapColors.class",
            "com/skidorientering/models/CourseCatalog.class");
    private static final String OK = "ok";
    private static final String NOT_READABLE = "fel";

    private CourseCheck() {
    }

    private static boolean mapOnly(CourseInfo course) {
        try {
            return HandCourse.mapOnly(course);
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * @param catalog all courses
     * @param progress told how many courses have been checked, and how many there are
     * @return the courses whose course can be read
     */
    public static CourseCatalog playable(CourseCatalog catalog, BiConsumer<Integer, Integer> progress) {
        Properties saved = new Properties();
        if (Files.isRegularFile(CACHE)) {
            try (Reader in = Files.newBufferedReader(CACHE, StandardCharsets.UTF_8)) {
                saved.load(in);
            } catch (IOException e) {
                System.err.println("Varning: kunde inte läsa " + CACHE + ": " + e.getMessage());
            }
        }
        String reader = fingerprint(READER_CLASSES);
        Set<CourseInfo> readable = new HashSet<>();
        List<CourseInfo> courses = catalog.getCourses();
        boolean changed = false;
        for (int i = 0; i < courses.size(); i++) {
            progress.accept(i, courses.size());
            CourseInfo course = courses.get(i);
            // A map with no course of its own is only for the web game, which lays new courses on it.
            if (mapOnly(course)) {
                continue;
            }
            String key = course.imageResource();
            String files = reader + "/" + fingerprint(Arrays.asList(
                    course.imageResource(), course.geoResource(), course.gpxResource()));
            String answer = saved.getProperty(key, "");
            if (!answer.startsWith(files + "=")) {
                answer = files + "=" + (check(course) ? OK : NOT_READABLE);
                saved.setProperty(key, answer);
                changed = true;
            }
            if (answer.endsWith("=" + OK)) {
                readable.add(course);
            } else {
                System.err.println("Visas inte i banvalet: " + course.displayName()
                        + " (banan går inte att läsa från kartan)");
            }
        }
        progress.accept(courses.size(), courses.size());
        if (changed) {
            save(saved);
        }
        return catalog.filter(readable::contains);
    }

    private static boolean check(CourseInfo course) {
        try {
            return RaceSetup.canReadCourse(course);
        } catch (IOException | RuntimeException e) {
            System.err.println("Kunde inte kontrollera " + course.displayName() + ": " + e.getMessage());
            return false;
        }
    }

    private static void save(Properties saved) {
        try {
            Files.createDirectories(CACHE.getParent());
            try (Writer out = Files.newBufferedWriter(CACHE, StandardCharsets.UTF_8)) {
                saved.store(out, "Banor som går att läsa från kartan. Ta bort filen för att kontrollera alla igen.");
            }
        } catch (IOException e) {
            System.err.println("Varning: kunde inte spara " + CACHE + ": " + e.getMessage());
        }
    }

    /** The sizes of the resources, which change when they are replaced; "-" for a missing one. */
    private static String fingerprint(List<String> resources) {
        StringBuilder text = new StringBuilder();
        for (String resource : resources) {
            if (!text.isEmpty()) {
                text.append(':');
            }
            URL url = resource == null ? null : CourseCheck.class.getClassLoader().getResource(resource);
            long size = -1;
            if (url != null) {
                try {
                    size = url.openConnection().getContentLengthLong();
                } catch (IOException e) {
                    size = -1;
                }
            }
            text.append(size < 0 ? "-" : Long.toString(size));
        }
        return text.toString();
    }
}

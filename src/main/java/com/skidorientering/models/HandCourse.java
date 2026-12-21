package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.MapPoint;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * A course entered by hand, for maps the game cannot read the course from: a text file next to the map
 * image with the same name and {@code .bana.txt} in place of {@code .png}. Places are pixels in the map
 * image file as it is, x to the right and y down from the top left corner:
 *
 * <pre>
 *   # SM lång, Järpen 2026-03-21, H21
 *   kontrollradie 28
 *   målradie 34
 *   start 1444 1224
 *   kontroll 1776 908
 *   kontroll 2201 789
 *   mål 840 2739
 * </pre>
 *
 * The controls come in the order they are taken; a control taken twice is written twice. Text after a
 * {@code #} is left out. {@code målradie} may be left out: the finish is then a little larger than a
 * control. A line {@code kartbyte} after a control says that the map is exchanged there: the course is
 * printed on several maps, and the game shows one part at a time (see {@link #mapExchanges}).
 */
public final class HandCourse {
    /** The end of the file name, in place of {@code .png}. */
    public static final String SUFFIX = ".bana.txt";
    /** The outer finish ring compared with a control, when the file does not say. */
    private static final double FINISH_SHARE = 1.2;

    private HandCourse() {
    }

    /**
     * Reads the course entered by hand for a map, if there is one.
     * @param course the course
     * @param map the map as the game uses it, so the places can be moved to it
     * @return the course, or empty if the map has no such file
     * @throws IOException if the file could not be read or is wrong
     */
    public static Optional<CourseLayout> load(CourseInfo course, CourseCatalog.MapImage map) throws IOException {
        Optional<List<String>> lines = readLines(course);
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        String image = course.imageResource();
        double scale = map.scaledWidth() / (double) imageWidth(HandCourse.class.getClassLoader(), image);
        return Optional.of(parse(lines.get(), scale, map.left(), map.top(), resourceOf(image)));
    }

    /**
     * Where the map is exchanged, for a course printed on several maps: the indexes of the controls (0 = the
     * first) after which a {@code kartbyte} line stands.
     * @param course the course
     * @return the indexes in order; empty if there is no course file or no exchange
     * @throws IOException if the file could not be read
     */
    public static List<Integer> mapExchanges(CourseInfo course) throws IOException {
        return exchanges(readLines(course).orElse(List.of()));
    }

    /**
     * @param course a course
     * @return true when its course file says {@code bara karta}: only the map is wanted, with no course of its
     *     own (the web game lays new courses on it)
     * @throws IOException if the file could not be read
     */
    public static boolean mapOnly(CourseInfo course) throws IOException {
        return readLines(course).orElse(List.of()).stream()
                .map(raw -> (raw.indexOf('#') >= 0 ? raw.substring(0, raw.indexOf('#')) : raw).strip())
                .anyMatch(line -> line.equalsIgnoreCase("bara karta"));
    }

    static List<Integer> exchanges(List<String> lines) {
        List<Integer> exchanges = new ArrayList<>();
        int controls = 0;
        for (String raw : lines) {
            int comment = raw.indexOf('#');
            String line = (comment >= 0 ? raw.substring(0, comment) : raw).strip().toLowerCase(Locale.ROOT);
            if (line.startsWith("kontroll ")) {
                controls++;
            } else if (line.equals("kartbyte") && controls > 0) {
                exchanges.add(controls - 1);
            }
        }
        return exchanges;
    }

    private static String resourceOf(String image) {
        return image.substring(0, image.length() - 4) + SUFFIX;
    }

    /** The lines of the course file of a map, or empty if it has none. */
    private static Optional<List<String>> readLines(CourseInfo course) throws IOException {
        String image = course.imageResource();
        if (!image.toLowerCase(Locale.ROOT).endsWith(".png")) {
            return Optional.empty();
        }
        try (InputStream in = HandCourse.class.getClassLoader().getResourceAsStream(resourceOf(image))) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.of(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList());
        }
    }

    /**
     * Reads the lines of a course file.
     * @param scale how much smaller the game made the map image
     * @param left pixels cut away on the left, after it was made smaller
     * @param top pixels cut away at the top, after it was made smaller
     * @param name the file, for the error messages
     */
    static CourseLayout parse(List<String> lines, double scale, int left, int top, String name)
            throws IOException {
        MapPoint start = null;
        MapPoint finish = null;
        double controlRadius = 0;
        double finishRadius = 0;
        List<MapPoint> controls = new ArrayList<>();
        int number = 0;
        for (String raw : lines) {
            number++;
            int comment = raw.indexOf('#');
            String line = (comment >= 0 ? raw.substring(0, comment) : raw).strip();
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\\s+");
            try {
                switch (parts[0].toLowerCase(Locale.ROOT)) {
                    case "kontrollradie" -> controlRadius = Double.parseDouble(parts[1]) * scale;
                    case "målradie" -> finishRadius = Double.parseDouble(parts[1]) * scale;
                    case "start" -> start = point(parts, scale, left, top);
                    case "kontroll" -> controls.add(point(parts, scale, left, top));
                    case "mål" -> finish = point(parts, scale, left, top);
                    case "kartbyte" -> { }
                    case "bara" -> { }
                    default -> throw new IOException("okänt ord " + parts[0]);
                }
            } catch (IOException | RuntimeException e) {
                throw new IOException("Fel på rad " + number + " i " + name + ": " + e.getMessage(), e);
            }
        }
        if (start == null || finish == null || controls.isEmpty() || controlRadius <= 0) {
            throw new IOException(name + " behöver start, mål, minst en kontroll och kontrollradie");
        }
        if (finishRadius <= 0) {
            finishRadius = controlRadius * FINISH_SHARE;
        }
        MapPoint first = controls.getFirst();
        double heading = Math.atan2(first.x() - start.x(), start.y() - first.y());
        return new CourseLayout(start, heading, controls, finish, controlRadius, finishRadius);
    }

    private static MapPoint point(String[] parts, double scale, int left, int top) throws IOException {
        if (parts.length != 3) {
            throw new IOException("skriv " + parts[0] + " x y");
        }
        return new MapPoint(Double.parseDouble(parts[1]) * scale - left, Double.parseDouble(parts[2]) * scale - top);
    }

    /** The width of an image file, read from its header only. */
    private static int imageWidth(ClassLoader loader, String resource) throws IOException {
        try (InputStream in = loader.getResourceAsStream(resource);
             ImageInputStream stream = in == null ? null : ImageIO.createImageInputStream(in)) {
            if (stream == null) {
                throw new IOException("Hittar inte filen " + resource);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IOException("Kan inte läsa kartbilden " + resource);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                return reader.getWidth(0);
            } finally {
                reader.dispose();
            }
        }
    }
}

package com.skidorientering.models;

import javax.imageio.ImageIO;
import com.skidorientering.models.gps.GpxTrack;
import com.skidorientering.models.gps.GeoReference;
import com.skidorientering.models.mapanalysis.MapColors;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds all course maps under {@code resources/courses/} and groups them by category,
 * competition and class.
 *
 * <p>The maps are expected at {@code courses/<kategori>/<år>/<klass>/<fil>.png}; the year folder may be
 * left out. Two file name patterns are understood:</p>
 * <ul>
 *   <li>Livelox: {@code <Sport>, <Tävling>, #<nr>, <distans>, <Klass>, <ÅÅÅÅ-MM-DD>.png},
 *       for example {@code SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29.png}</li>
 *   <li>Own maps: {@code <KLASS>-<distans>-<Ort>-<ÅÅÅÅ-MM-DD>.png},
 *       for example {@code H21-sprint-Arvidsjaur-2026-11-29.png}</li>
 * </ul>
 * <p>A KMZ file with the same name next to the image is remembered as the map's GPS position.</p>
 * <p>GPX tracks from the races are kept in {@code courses/gpx/} or {@code courses/gpx/<år>/}, named
 * {@code <Tävling>, #<nr>, <distans>, <ÅÅÅÅ-MM-DD>.gpx}, and belong to every class of that race.</p>
 */
public final class CourseCatalog {
    /** The classes shown first, in this order. Other classes are sorted alphabetically after them. */
    private static final List<String> PREFERRED_CLASS_ORDER = List.of("H21", "D21");
    private static final String ROOT = "courses";
    /** The end of the name of a map's trail picture, see {@link #loadTrailPicture}. */
    static final String TRAIL_PICTURE_SUFFIX = ".spar.png";
    /** Maps are halved in size while a pixel would still be at most this many meters. */
    private static final double FINEST_METERS_PER_PIXEL = 1.1;
    /** The scale used when the map has no KMZ file. Livelox exports are usually close to this. */
    private static final double DEFAULT_METERS_PER_PIXEL = 1.33;
    /** Rounds of a competition with maps closer than this are held in the same place. */
    private static final double SAME_PLACE_METERS = 30_000;
    /** Rounds without a map position run this many days apart or less are held in the same place. */
    private static final int SAME_PLACE_DAYS = 3;
    private static final DateTimeFormatter DAY_MONTH =
            DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("sv-SE"));
    /** How much map to keep around the course when a map is cut to it, in meters. */
    private static final double COURSE_MARGIN_METERS = 300;
    /** A map is only cut to its course if what is kept is at most this share of it. */
    private static final double MAX_SHARE_TO_CUT = 0.6;
    /**
     * How many of the purple pixels furthest out do not count when a map is cut to its course: a few stray
     * pixels, far fewer than a control circle has.
     */
    private static final int COURSE_OUTLIERS = 30;
    /** With fewer purple pixels than this the map has no course to cut it to. */
    private static final int MIN_COURSE_PIXELS = 2000;
    private static final String GPX_FOLDER = "gpx";
    private static final Pattern SIMPLE_NAME =
            Pattern.compile("^([^-,]+)-([^-,]+)-([^,]+)-(\\d{4}-\\d{2}-\\d{2})$");
    private static final Pattern ROUND = Pattern.compile("^#\\d+$");
    /** A folder for one year, such as {@code 2026}. */
    private static final Pattern YEAR = Pattern.compile("^\\d{4}$");
    /** Livelox puts a dark bar with its logo at the top of exported maps. */
    private static final int HEADER_GRAY_MAX = 90;

    private final List<CourseInfo> courses;

    /**
     * Creates a catalog with the given courses.
     * @param courses the courses in the catalog
     */
    public CourseCatalog(List<CourseInfo> courses) {
        this.courses = List.copyOf(courses);
    }

    /**
     * Reads all course maps that are packaged with the game.
     * @return the catalog, empty if there are no maps
     */
    public static CourseCatalog loadFromClasspath() {
        URL url = CourseCatalog.class.getClassLoader().getResource(ROOT);
        if (url == null) {
            return new CourseCatalog(List.of());
        }
        try {
            URI uri = url.toURI();
            if ("jar".equals(uri.getScheme())) {
                try (FileSystem jar = FileSystems.newFileSystem(uri, Map.of())) {
                    return scan(jar.getPath(ROOT));
                }
            }
            return scan(Path.of(uri));
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Invalid course folder: " + url, e);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the course folder", e);
        }
    }

    /**
     * Reads all course maps in a courses folder.
     * @param root the {@code courses} folder
     * @return the catalog
     * @throws IOException if the folder could not be read
     */
    static CourseCatalog scan(Path root) throws IOException {
        List<CourseInfo> found = new ArrayList<>();
        for (CompetitionCategory category : CompetitionCategory.values()) {
            Path categoryDir = root.resolve(category.getFolderName());
            if (!Files.isDirectory(categoryDir)) {
                continue;
            }
            for (Path dir : list(categoryDir)) {
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                if (YEAR.matcher(name(dir)).matches()) {
                    // courses/<kategori>/<år>/<klass>/
                    int year = Integer.parseInt(name(dir));
                    for (Path classDir : list(dir)) {
                        if (Files.isDirectory(classDir)) {
                            scanClass(root, category, classDir, year, found);
                        }
                    }
                } else {
                    // courses/<kategori>/<klass>/, without a year folder
                    scanClass(root, category, dir, null, found);
                }
            }
        }
        return new CourseCatalog(splitByPlace(root, attachGpx(root, found)));
    }

    /**
     * Splits competitions held in several places, such as a cup, into one part for each place: rounds whose
     * maps lie close to each other, or without maps on the earth, run within a few days of each other.
     */
    private static List<CourseInfo> splitByPlace(Path root, List<CourseInfo> courses) {
        Map<CompetitionEvent, List<CourseInfo>> byEvent = new LinkedHashMap<>();
        courses.forEach(c -> byEvent.computeIfAbsent(c.event(), k -> new ArrayList<>()).add(c));
        List<CourseInfo> result = new ArrayList<>();
        for (List<CourseInfo> event : byEvent.values()) {
            // One entry for each round: its day, its number and where its maps lie.
            Map<String, List<CourseInfo>> rounds = new TreeMap<>();
            event.forEach(c -> rounds.computeIfAbsent(c.date() + " " + c.round(), k -> new ArrayList<>()).add(c));
            List<List<List<CourseInfo>>> places = new ArrayList<>();
            List<List<double[]>> placePositions = new ArrayList<>();
            for (List<CourseInfo> round : rounds.values()) {
                double[] position = round.stream().map(c -> center(root, c)).filter(Objects::nonNull)
                        .findFirst().orElse(null);
                int place = -1;
                for (int i = 0; i < places.size() && place < 0; i++) {
                    boolean near = position != null && placePositions.get(i).stream()
                            .anyMatch(p -> GeoReference.distanceMeters(p, position) <= SAME_PLACE_METERS);
                    long day = round.getFirst().date().toEpochDay();
                    boolean soon = position == null && places.get(i).stream()
                            .anyMatch(r -> Math.abs(r.getFirst().date().toEpochDay() - day) <= SAME_PLACE_DAYS);
                    if (near || soon) {
                        place = i;
                    }
                }
                if (place < 0) {
                    places.add(new ArrayList<>());
                    placePositions.add(new ArrayList<>());
                    place = places.size() - 1;
                }
                places.get(place).add(round);
                if (position != null) {
                    placePositions.get(place).add(position);
                }
            }
            for (List<List<CourseInfo>> place : places) {
                boolean numbered = place.stream().noneMatch(r -> r.getFirst().round().isEmpty());
                String part = places.size() == 1 && !numbered ? "" : partName(place);
                for (List<CourseInfo> round : place) {
                    for (CourseInfo c : round) {
                        result.add(part.isEmpty() ? c : c.withEvent(c.event().withPart(part)));
                    }
                }
            }
        }
        return result;
    }

    /** For example "#1–#2", or the first day such as "17 nov" when the rounds have no numbers. */
    private static String partName(List<List<CourseInfo>> rounds) {
        List<Integer> numbers = new ArrayList<>();
        for (List<CourseInfo> round : rounds) {
            String r = round.getFirst().round();
            if (r.isEmpty()) {
                return DAY_MONTH.format(rounds.getFirst().getFirst().date());
            }
            numbers.add(Integer.parseInt(r.substring(1)));
        }
        numbers.sort(Comparator.naturalOrder());
        int first = numbers.getFirst();
        int last = numbers.getLast();
        if (first == last) {
            return "#" + first;
        }
        if (last - first == numbers.size() - 1) {
            return "#" + first + "–#" + last;
        }
        return String.join(", ", numbers.stream().map(n -> "#" + n).toList());
    }

    /** Where the middle of the course's map lies, or null if it has no readable KMZ file. */
    private static double[] center(Path root, CourseInfo course) {
        if (course.geoResource() == null) {
            return null;
        }
        Path kmz = root.resolve(course.geoResource().substring(ROOT.length() + 1));
        try (InputStream in = Files.newInputStream(kmz)) {
            return GeoReference.readKmzCenter(in);
        } catch (IOException e) {
            return null;
        }
    }

    /** Reads the maps in one class folder. */
    private static void scanClass(Path root, CompetitionCategory category, Path classDir, Integer year,
                                  List<CourseInfo> found) throws IOException {
        String className = name(classDir);
        List<Path> files = list(classDir);
        for (Path file : files) {
            String resource = ROOT + "/" + toResourcePath(root.relativize(file));
            String geoResource = findKmz(file, files)
                    .map(kmz -> ROOT + "/" + toResourcePath(root.relativize(kmz)))
                    .orElse(null);
            parse(category, className, name(file), resource, geoResource).ifPresent(course -> {
                if (year != null && course.date().getYear() != year) {
                    System.err.println("Varning: " + resource + " ligger i mappen " + year + " men är från "
                            + course.date().getYear() + ".");
                }
                found.add(course);
            });
        }
    }

    /**
     * Gives each course the GPX track from its race, if there is one in {@code courses/gpx/}.
     */
    private static List<CourseInfo> attachGpx(Path root, List<CourseInfo> courses) throws IOException {
        Path gpxDir = root.resolve(GPX_FOLDER);
        if (!Files.isDirectory(gpxDir)) {
            return courses;
        }
        List<CourseInfo> result = new ArrayList<>(courses);
        // The GPX files may lie in year folders, courses/gpx/<år>/.
        List<Path> gpxFiles;
        try (Stream<Path> walk = Files.walk(gpxDir)) {
            gpxFiles = walk.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path file : gpxFiles) {
            String fileName = name(file);
            if (!fileName.toLowerCase(Locale.ROOT).endsWith(".gpx")) {
                continue;
            }
            String resource = ROOT + "/" + toResourcePath(root.relativize(file));
            Optional<GpxName> gpx = parseGpxName(fileName);
            if (gpx.isEmpty()) {
                System.err.println("Hoppar över " + resource + ": namnet ska vara"
                        + " \"<Tävling>, #<nr>, <distans>, <ÅÅÅÅ-MM-DD>.gpx\", se courses/gpx/README.md");
                continue;
            }
            boolean used = false;
            for (int i = 0; i < result.size(); i++) {
                if (gpx.get().matches(result.get(i))) {
                    result.set(i, result.get(i).withGpxResource(resource));
                    used = true;
                }
            }
            if (!used) {
                System.err.println("Varning: " + resource + " hör inte till någon karta."
                        + " Kontrollera tävling, deltävling, distans och datum.");
            }
        }
        return result;
    }

    /**
     * What a GPX file name says about the race it belongs to.
     * @param competition the competition name, for example "Svenska cupen"
     * @param round the round, for example "#1", or an empty string if the name has none
     * @param distance the distance, for example "lång"
     * @param date the day of the race
     */
    record GpxName(String competition, String round, String distance, LocalDate date) {
        /**
         * @param course a course map
         * @return true if the GPX track is from the race on that map
         */
        boolean matches(CourseInfo course) {
            return course.date().equals(date)
                    && course.event().name().equalsIgnoreCase(competition)
                    && CourseInfo.distanceDisplayName(course.distance())
                            .equalsIgnoreCase(CourseInfo.distanceDisplayName(distance))
                    && (round.isEmpty() || round.equals(course.round()));
        }
    }

    /**
     * Interprets a GPX file name such as {@code Svenska cupen, #1, lång, 2026-11-28.gpx}.
     * @param fileName the file name
     * @return the race it belongs to, or empty if the name does not follow the pattern
     */
    static Optional<GpxName> parseGpxName(String fileName) {
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".gpx")) {
            return Optional.empty();
        }
        String base = Normalizer.normalize(fileName.substring(0, fileName.length() - 4).trim(), Normalizer.Form.NFC);
        List<String> parts = new ArrayList<>(List.of(base.split("\\s*,\\s*")));
        if (!parts.isEmpty() && parts.getFirst().equalsIgnoreCase("SkidO")) {
            parts.removeFirst();
        }
        if (parts.size() < 3) {
            return Optional.empty();
        }
        LocalDate date;
        try {
            date = LocalDate.parse(parts.getLast());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
        String distance = mainDistance(parts.get(parts.size() - 2));
        String round = "";
        List<String> nameParts = new ArrayList<>();
        for (String part : parts.subList(0, parts.size() - 2)) {
            if (ROUND.matcher(part).matches()) {
                round = part;
            } else {
                nameParts.add(part);
            }
        }
        if (nameParts.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new GpxName(String.join(", ", nameParts), round, distance, date));
    }

    /**
     * Reads the GPX track from the race of a course.
     * @param course the course
     * @return the track, or empty if the course has no GPX file
     * @throws IOException if the GPX file could not be read
     */
    public static Optional<GpxTrack> loadTrack(CourseInfo course) throws IOException {
        if (course.gpxResource() == null) {
            return Optional.empty();
        }
        try (InputStream in = open(course.gpxResource())) {
            return Optional.of(GpxTrack.read(in));
        }
    }

    private static InputStream open(String resource) throws IOException {
        InputStream in = CourseCatalog.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("Hittar inte filen " + resource);
        }
        return in;
    }

    /**
     * Interprets a map file name.
     * @param category the category folder the file is in
     * @param className the class folder the file is in
     * @param fileName the file name, see the class description for the patterns
     * @param resource the classpath path of the file
     * @param geoResource the classpath path of the matching KMZ file, or null
     * @return the course, or empty if the file is not a map with a valid name
     */
    static Optional<CourseInfo> parse(CompetitionCategory category, String className, String fileName,
                                      String resource, String geoResource) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".png") || lower.endsWith(TRAIL_PICTURE_SUFFIX)) {
            return Optional.empty();
        }
        String base = fileName.substring(0, fileName.length() - ".png".length()).trim();
        Optional<CourseInfo> course = base.contains(",")
                ? parseLivelox(category, className, base, resource, geoResource)
                : parseSimple(category, className, base, resource, geoResource);
        if (course.isEmpty()) {
            System.err.println("Hoppar över kartan " + resource + ": namnet följer inget av mönstren i"
                    + " courses/README.md");
        }
        return course;
    }

    /** {@code SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29} */
    private static Optional<CourseInfo> parseLivelox(CompetitionCategory category, String className, String base,
                                                     String resource, String geoResource) {
        String[] parts = base.split("\\s*,\\s*");
        if (parts.length < 5) {
            return Optional.empty();
        }
        Optional<LocalDate> date = parseDate(parts[parts.length - 1], resource);
        if (date.isEmpty()) {
            return Optional.empty();
        }
        String classLabel = parts[parts.length - 2];
        String distance = mainDistance(parts[parts.length - 3]);
        String round = "";
        List<String> nameParts = new ArrayList<>();
        for (int i = 1; i < parts.length - 3; i++) {
            if (ROUND.matcher(parts[i]).matches()) {
                round = parts[i];
            } else {
                nameParts.add(parts[i]);
            }
        }
        if (nameParts.isEmpty()) {
            return Optional.empty();
        }
        warnIfOtherClass(resource, className, classLabel);
        CompetitionEvent event = new CompetitionEvent(category, String.join(", ", nameParts), date.get().getYear());
        return Optional.of(new CourseInfo(event, className, distance.toLowerCase(Locale.ROOT), round, date.get(),
                resource, geoResource));
    }

    /** {@code H21-sprint-Arvidsjaur-2026-11-29} */
    private static Optional<CourseInfo> parseSimple(CompetitionCategory category, String className, String base,
                                                    String resource, String geoResource) {
        Matcher m = SIMPLE_NAME.matcher(base);
        if (!m.matches()) {
            return Optional.empty();
        }
        Optional<LocalDate> date = parseDate(m.group(4), resource);
        if (date.isEmpty()) {
            return Optional.empty();
        }
        warnIfOtherClass(resource, className, m.group(1));
        CompetitionEvent event = new CompetitionEvent(category, m.group(3), date.get().getYear());
        return Optional.of(new CourseInfo(event, className, m.group(2).toLowerCase(Locale.ROOT), "", date.get(),
                resource, geoResource));
    }

    private static Optional<LocalDate> parseDate(String text, String resource) {
        try {
            return Optional.of(LocalDate.parse(text));
        } catch (DateTimeParseException e) {
            System.err.println("Datum saknas eller är fel (\"" + text + "\") i " + resource
                    + ": namnet ska sluta med tävlingsdagen som ÅÅÅÅ-MM-DD");
            return Optional.empty();
        }
    }

    /**
     * The distance without what Livelox may add after a plus, so {@code sprint + publiktävling} is
     * {@code sprint}.
     */
    static String mainDistance(String distance) {
        return distance.split("\\+")[0].trim();
    }

    /**
     * Warns if the class in the file name is not the class folder. Spaces do not matter and the name may go
     * on after the class, so {@code H21 Elit} and {@code H 21 E} both are class {@code H21}.
     */
    private static void warnIfOtherClass(String resource, String folderClass, String nameClass) {
        String compact = nameClass.replace(" ", "").toUpperCase(Locale.ROOT);
        if (!compact.startsWith(folderClass.replace(" ", "").toUpperCase(Locale.ROOT))) {
            System.err.println("Varning: " + resource + " ligger i mappen " + folderClass
                    + " men namnet säger " + nameClass + ". Mappens klass används.");
        }
    }

    private static Optional<Path> findKmz(Path image, List<Path> siblings) {
        String imageName = name(image);
        if (!imageName.toLowerCase(Locale.ROOT).endsWith(".png")) {
            return Optional.empty();
        }
        String wanted = imageName.substring(0, imageName.length() - 4) + ".kmz";
        return siblings.stream().filter(p -> name(p).equalsIgnoreCase(wanted)).findFirst();
    }

    /**
     * @return all courses in the catalog
     */
    public List<CourseInfo> getCourses() {
        return courses;
    }

    /**
     * @param category the category to look in
     * @return the competitions in the category, newest first
     */
    public List<CompetitionEvent> events(CompetitionCategory category) {
        return courses.stream()
                .filter(c -> c.event().category() == category)
                .sorted(Comparator.comparing(CourseInfo::date).reversed())
                .map(CourseInfo::event)
                .distinct()
                .toList();
    }

    /**
     * @param category the category to look in
     * @return the years that have competitions in the category, newest first
     */
    public List<Integer> years(CompetitionCategory category) {
        return events(category).stream().map(CompetitionEvent::year).distinct()
                .sorted(Comparator.reverseOrder()).toList();
    }

    /**
     * @param category the category to look in
     * @param year the year
     * @return the competitions in the category that year, the newest first
     */
    public List<CompetitionEvent> events(CompetitionCategory category, int year) {
        List<CompetitionEvent> events = new ArrayList<>(events(category));
        events.removeIf(e -> e.year() != year);
        // The parts of a competition in the order they were run: #1–#2 before #3–#4.
        events.sort(Comparator.comparing(CompetitionEvent::name).thenComparingInt(this::firstRound));
        return events;
    }

    private int firstRound(CompetitionEvent event) {
        return courses(event).stream().map(CourseInfo::round).filter(r -> r.matches("#\\d+"))
                .mapToInt(r -> Integer.parseInt(r.substring(1))).min().orElse(0);
    }

    /**
     * @param keep which courses to keep
     * @return a catalog with only those courses
     */
    public CourseCatalog filter(Predicate<CourseInfo> keep) {
        return new CourseCatalog(courses.stream().filter(keep).toList());
    }

    /**
     * @param event the competition
     * @return all courses in the competition, for every class
     */
    public List<CourseInfo> courses(CompetitionEvent event) {
        return courses.stream().filter(c -> c.event().equals(event)).toList();
    }

    /**
     * @param event the competition
     * @param className the class
     * @return the courses for the class in the competition, in date order
     */
    public List<CourseInfo> courses(CompetitionEvent event, String className) {
        return courses.stream()
                .filter(c -> c.event().equals(event) && c.className().equals(className))
                .sorted(Comparator.comparing(CourseInfo::date).thenComparing(CourseInfo::distance))
                .toList();
    }

    /**
     * @param event the competition
     * @return the classes that have at least one course in the competition
     */
    public List<String> classes(CompetitionEvent event) {
        return sortClasses(courses(event).stream().map(CourseInfo::className).distinct().toList());
    }

    /**
     * @return every class found in the catalog, plus H21 and D21 even if they have no courses yet
     */
    public List<String> allClasses() {
        List<String> all = new ArrayList<>(PREFERRED_CLASS_ORDER);
        courses.stream().map(CourseInfo::className).distinct().filter(c -> !all.contains(c)).forEach(all::add);
        return sortClasses(all);
    }

    /**
     * A map image as the game uses it, and where it lies on the earth.
     * @param image the image: without a header bar, possibly made smaller and cut to the course
     * @param geo where the image lies, or null if the course has no KMZ file or it could not be read
     * @param scaledWidth the width the whole map image had after it was made smaller, before it was cut
     * @param left how many pixels were cut away on the left, after the image was made smaller
     * @param top how many pixels were cut away at the top, after the image was made smaller
     */
    public record MapImage(BufferedImage image, GeoReference geo, int scaledWidth, int left, int top) {
    }

    /**
     * Reads the trail picture of a map, if it has one: a file next to the map image with the same name ending in
     * {@code .spar.png}, as large as the map image, with only the trails drawn in green on white, wide trails
     * thick and narrow ones thin. It is made from the map's source file (such as an OCAD file) when the trails
     * cannot be read well enough from the map image itself; the game then reads the trails from it instead.
     * @param course the course
     * @param map the map image as the game uses it, see {@link #loadMap}
     * @return the trail picture made as small and cut as the map image, or empty if the map has none
     * @throws IOException if the picture is there but could not be read
     */
    public static Optional<BufferedImage> loadTrailPicture(CourseInfo course, MapImage map) throws IOException {
        String image = course.imageResource();
        String resource = image.substring(0, image.lastIndexOf('.')) + TRAIL_PICTURE_SUFFIX;
        InputStream in = CourseCatalog.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            return Optional.empty();
        }
        BufferedImage picture;
        try (in) {
            picture = ImageIO.read(in);
        }
        if (picture == null) {
            throw new IOException("Kan inte läsa spårbilden " + resource);
        }
        int width = map.scaledWidth();
        int height = (int) Math.round(picture.getHeight() * (double) width / picture.getWidth());
        BufferedImage scaled = new BufferedImage(map.image().getWidth(), map.image().getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, scaled.getWidth(), scaled.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(picture, -map.left(), -map.top(), width - map.left(), height - map.top(), 0, 0,
                picture.getWidth(), picture.getHeight(), null);
        g.dispose();
        return Optional.of(scaled);
    }

    /**
     * Reads the map image of a course.
     * @param course the course
     * @return the image as the game uses it, see {@link #loadMap}
     * @throws IOException if the image could not be read
     */
    public static BufferedImage loadImage(CourseInfo course) throws IOException {
        return loadMap(course).image();
    }

    /**
     * Reads the map image of a course and where it lies on the earth. The dark header bar Livelox puts at
     * the top is removed. A map exported with finer detail than the game is made for is made smaller, and a
     * map much larger than its course is cut to the course with a margin around it, so that the game stays
     * fast.
     * @param course the course
     * @return the image and its position
     * @throws IOException if the image could not be read
     */
    public static MapImage loadMap(CourseInfo course) throws IOException {
        Optional<MapCache.Entry> saved = MapCache.read(course.imageResource());
        if (saved.isPresent()) {
            MapCache.Entry entry = saved.get();
            GeoReference geo = readGeo(course);
            if (geo != null) {
                geo = geo.transformed(entry.scaledWidth() / geo.imageWidth(), entry.left(), entry.top());
            }
            return new MapImage(entry.image(), geo, entry.scaledWidth(), entry.left(), entry.top());
        }
        BufferedImage original;
        try (InputStream in = open(course.imageResource())) {
            original = ImageIO.read(in);
        }
        if (original == null) {
            throw new IOException("Kan inte läsa kartbilden " + course.imageResource());
        }
        GeoReference geo = readGeo(course);
        double metersPerPixel = geo == null ? DEFAULT_METERS_PER_PIXEL
                : geo.metersPerPixel() * geo.imageWidth() / original.getWidth();

        // Halve the size until a pixel is about as big as on the maps the game is made for.
        BufferedImage image = original;
        while (metersPerPixel * 2 <= FINEST_METERS_PER_PIXEL) {
            image = resize(image, image.getWidth() / 2, image.getHeight() / 2);
            metersPerPixel *= 2;
        }
        double scale = image.getWidth() / (double) original.getWidth();

        int top = headerHeight(image);
        Rectangle keep = courseArea(image, top, metersPerPixel);
        BufferedImage shown = new BufferedImage(keep.width, keep.height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = shown.createGraphics();
        g.drawImage(image, -keep.x, -keep.y, null);
        g.dispose();
        if (geo != null) {
            geo = geo.transformed(scale * original.getWidth() / geo.imageWidth(), keep.x, keep.y);
        }
        MapCache.write(course.imageResource(), new MapCache.Entry(shown, image.getWidth(), keep.x, keep.y));
        return new MapImage(shown, geo, image.getWidth(), keep.x, keep.y);
    }

    /**
     * Makes a sharper copy of the map image of a course for showing it zoomed in, see {@link MapDetail}.
     * @param course the course
     * @return the sharper copy, or empty if the map image is too large for one
     * @throws IOException if the image could not be read
     */
    public static Optional<MapDetail> loadDetail(CourseInfo course) throws IOException {
        BufferedImage shown = loadMap(course).image();
        Optional<MapCache.Entry> saved = MapCache.read(course.imageResource());
        BufferedImage original;
        try (InputStream in = open(course.imageResource())) {
            original = ImageIO.read(in);
        }
        if (original == null) {
            throw new IOException("Kan inte läsa kartbilden " + course.imageResource());
        }
        int scaledWidth = saved.map(MapCache.Entry::scaledWidth).orElse(original.getWidth());
        int left = saved.map(MapCache.Entry::left).orElse(0);
        int top = saved.map(MapCache.Entry::top).orElse(0);
        double originalScale = original.getWidth() / (double) scaledWidth;
        return Optional.ofNullable(MapDetail.of(original, originalScale, left, top, shown.getWidth(),
                shown.getHeight()));
    }

    /** Where the map lies on the earth, from its KMZ file, or null if it has none or it could not be read. */
    private static GeoReference readGeo(CourseInfo course) {
        if (course.geoResource() == null) {
            return null;
        }
        try (InputStream in = open(course.geoResource())) {
            return GeoReference.readKmz(in);
        } catch (IOException e) {
            System.err.println("Varning: " + e.getMessage() + " (" + course.geoResource() + ")");
            return null;
        }
    }

    /**
     * The part of the image to keep: everything below the header bar, or only the course with a margin
     * around it if that is much smaller.
     * @param image the map image
     * @param top the height of the header bar
     * @param metersPerPixel how many meters a pixel is
     */
    private static Rectangle courseArea(BufferedImage image, int top, double metersPerPixel) {
        int width = image.getWidth();
        int height = image.getHeight() - top;
        Rectangle all = new Rectangle(0, top, width, height);
        int[] columns = new int[width];
        int[] rows = new int[height];
        int total = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (MapColors.isCourse(image.getRGB(x, y + top))) {
                    columns[x]++;
                    rows[y]++;
                    total++;
                }
            }
        }
        if (total < MIN_COURSE_PIXELS) {
            return all;
        }
        // A few stray purple pixels far away should not count, so leave out the outermost ones.
        int skip = COURSE_OUTLIERS;
        int margin = (int) Math.round(COURSE_MARGIN_METERS / metersPerPixel);
        int x0 = Math.max(0, firstAfter(columns, skip) - margin);
        int x1 = Math.min(width, lastBefore(columns, skip) + 1 + margin);
        int y0 = Math.max(0, firstAfter(rows, skip) - margin);
        int y1 = Math.min(height, lastBefore(rows, skip) + 1 + margin);
        Rectangle course = new Rectangle(x0, top + y0, x1 - x0, y1 - y0);
        double share = (double) course.width * course.height / ((double) width * height);
        return share <= MAX_SHARE_TO_CUT ? course : all;
    }

    /** The first index after {@code skip} counted items. */
    private static int firstAfter(int[] counts, int skip) {
        int sum = 0;
        for (int i = 0; i < counts.length; i++) {
            sum += counts[i];
            if (sum > skip) {
                return i;
            }
        }
        return 0;
    }

    /** The last index before the last {@code skip} counted items. */
    private static int lastBefore(int[] counts, int skip) {
        int sum = 0;
        for (int i = counts.length - 1; i >= 0; i--) {
            sum += counts[i];
            if (sum > skip) {
                return i;
            }
        }
        return counts.length - 1;
    }

    private static BufferedImage resize(BufferedImage image, int width, int height) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(image, 0, 0, width, height, null);
        g.dispose();
        return result;
    }

    /**
     * Counts the rows at the top of the image that belong to a dark header bar, like the one Livelox
     * adds with its logo.
     * @param image the map image
     * @return the number of header rows, 0 if there is no header
     */
    static int headerHeight(BufferedImage image) {
        int rows = 0;
        while (rows < image.getHeight() / 3 && isHeaderRow(image, rows)) {
            rows++;
        }
        return rows;
    }

    private static boolean isHeaderRow(BufferedImage image, int y) {
        int dark = 0;
        for (int x = 0; x < image.getWidth(); x++) {
            int rgb = image.getRGB(x, y);
            int r = rgb >> 16 & 0xff;
            int g = rgb >> 8 & 0xff;
            int b = rgb & 0xff;
            if (r <= HEADER_GRAY_MAX && g <= HEADER_GRAY_MAX && b <= HEADER_GRAY_MAX
                    && Math.abs(r - g) < 12 && Math.abs(g - b) < 12) {
                dark++;
            }
        }
        // The logo covers part of the bar, so most but not all pixels are dark gray.
        return dark >= image.getWidth() * 0.5;
    }

    private static List<String> sortClasses(List<String> classes) {
        return classes.stream().sorted(Comparator
                .comparingInt((String c) -> {
                    int i = PREFERRED_CLASS_ORDER.indexOf(c);
                    return i < 0 ? PREFERRED_CLASS_ORDER.size() : i;
                })
                .thenComparing(Comparator.naturalOrder())).toList();
    }

    private static List<Path> list(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.sorted().toList();
        }
    }

    /** Returns the file name in composed Unicode form, since macOS stores "å" as "a" + ring. */
    private static String name(Path path) {
        String name = path.getFileName().toString();
        if (name.endsWith("/")) {
            name = name.substring(0, name.length() - 1);
        }
        return Normalizer.normalize(name, Normalizer.Form.NFC);
    }

    /** Keeps the original spelling of the path so the resource can be found again. */
    private static String toResourcePath(Path relative) {
        List<String> parts = new ArrayList<>();
        for (Path part : relative) {
            String s = part.toString();
            parts.add(s.endsWith("/") ? s.substring(0, s.length() - 1) : s);
        }
        return String.join("/", parts);
    }
}

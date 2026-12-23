package com.skidorientering.export;

import com.skidorientering.models.CompetitionCategory;
import com.skidorientering.models.CompetitionEvent;
import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.HandCourse;
import com.skidorientering.models.mapanalysis.CourseEraser;
import com.skidorientering.models.CourseInfo;
import com.skidorientering.models.MapDetail;
import com.skidorientering.models.RaceProgress;
import com.skidorientering.models.RaceSetup;
import com.skidorientering.models.gps.ElevationModel;
import com.skidorientering.models.gps.SkiSpeedModel;
import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;
import com.skidorientering.models.mapanalysis.TrailType;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Prepares every course for the web version of the game. The map analysis (the course, the trails and the
 * speeds) is done here, once, and saved as files the web version only has to read:
 *
 * <pre>
 *   data/catalog.json                  the competitions, classes and courses, in the order the menu shows them
 *   data/courses/&lt;id&gt;/map.png          the map image
 *   data/courses/&lt;id&gt;/map-detail.jpg   a sharper map image for zooming in, if there is room for one
 *   data/courses/&lt;id&gt;/preview.jpg      a smaller map for the course list
 *   data/courses/&lt;id&gt;/trails.png       the kind of trail at each pixel: black none, grey narrow, white wide (see trails())
 *   data/courses/&lt;id&gt;/course.json      the course, speeds, heights and trail network
 * </pre>
 *
 * Run: {@code mvn -q compile exec:java -Dexec.mainClass=com.skidorientering.export.WebExport
 * -Dexec.args=<web folder>}, or {@code tools/webb/exportera.sh <web folder>}. Courses whose course cannot be
 * read from the map are left out, as in the menu of the Mac game.
 */
public final class WebExport {
    private static final DateTimeFormatter DAY_MONTH_YEAR =
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("sv-SE"));
    /** The longest side of the preview image, in pixels. */
    private static final int PREVIEW_SIZE = 1000;
    /** The sharper map image for zooming in, see {@link MapDetail}. */
    private static final String DETAIL_FILE = "map-detail.jpg";
    /** JPEG quality of the sharper map: high, so thin lines get no blotches around them. */
    private static final float DETAIL_QUALITY = 0.9f;

    private WebExport() {
    }

    /**
     * @param args the folder of the web version; {@code data/} in it is made anew
     * @throws IOException if a file could not be written
     */
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.err.println("Ange webbversionens mapp, till exempel ../Skidorienteringsspel-webb");
            System.exit(2);
        }
        Path data = Path.of(args[0]).resolve("data");
        Path courses = data.resolve("courses");
        deleteFolder(courses);
        Files.createDirectories(courses);

        CourseCatalog all = CourseCatalog.loadFromClasspath();
        Map<CourseInfo, String> ids = new LinkedHashMap<>();
        Map<CourseInfo, Double> trailKm = new LinkedHashMap<>();
        for (CourseInfo course : all.getCourses()) {
            long started = System.nanoTime();
            RaceSetup setup = RaceSetup.load(course);
            if (setup.layout() == null) {
                System.out.println("Hoppar över " + course.displayName() + ": " + setup.layoutProblem());
                continue;
            }
            // Courses where controls outside the map were left out get new numbers and joined legs: that
            // was not good enough, so the web version leaves them out.
            if (!setup.layout().joinedLegs().isEmpty()) {
                System.out.println("Hoppar över " + course.displayName() + ": kontroller utanför kartan");
                continue;
            }
            String id = uniqueId(course, ids);
            ids.put(course, id);
            trailKm.put(course, trailKm(setup));
            Path folder = courses.resolve(id);
            Files.createDirectories(folder);
            // A course printed on several maps: the map without the print, and the game draws one part at a time.
            List<Integer> exchanges = HandCourse.mapExchanges(course);
            boolean erase = !exchanges.isEmpty();
            writePng(opaque(erase ? CourseEraser.erase(setup.map()) : setup.map()), folder.resolve("map.png"));
            writeJpeg(preview(setup.map()), folder.resolve("preview.jpg"));
            writePng(trails(setup), folder.resolve("trails.png"));
            Optional<MapDetail> detail = CourseCatalog.loadDetail(course);
            Files.deleteIfExists(folder.resolve(DETAIL_FILE));
            if (detail.isPresent()) {
                BufferedImage sharp = detail.get().image();
                writeJpeg(erase ? CourseEraser.erase(sharp) : sharp, folder.resolve(DETAIL_FILE), DETAIL_QUALITY);
            }
            Files.writeString(folder.resolve("course.json"), courseJson(course, id, setup, detail, exchanges),
                    StandardCharsets.UTF_8);
            System.out.printf(Locale.ROOT, "%s → %s (%.1f s)%n", course.displayName(), id,
                    (System.nanoTime() - started) / 1e9);
        }
        CourseCatalog playable = all.filter(ids::containsKey);
        Files.writeString(data.resolve("catalog.json"), catalogJson(playable, ids, trailKm), StandardCharsets.UTF_8);
        System.out.println(ids.size() + " banor exporterade till " + data.toAbsolutePath().normalize());
    }

    // ---------------------------------------------------------------- the catalog

    private static String catalogJson(CourseCatalog catalog, Map<CourseInfo, String> ids,
                                      Map<CourseInfo, Double> trailKm) {
        Json json = new Json();
        json.open('{');
        json.key("classes").array(catalog.allClasses().stream().map(Json::string).toList());
        json.key("categories").open('[');
        for (CompetitionCategory category : CompetitionCategory.values()) {
            json.item().open('{');
            json.key("key").value(Json.string(category.getFolderName()));
            json.key("name").value(Json.string(category.getDisplayName()));
            json.key("years").open('[');
            for (int year : catalog.years(category)) {
                json.item().open('{');
                json.key("year").value(Integer.toString(year));
                json.key("events").open('[');
                for (CompetitionEvent event : catalog.events(category, year)) {
                    json.item().open('{');
                    json.key("title").value(Json.string(event.title()));
                    json.key("description").value(Json.string(describe(catalog, event)));
                    json.key("classes").open('[');
                    for (String className : catalog.classes(event)) {
                        json.item().open('{');
                        json.key("name").value(Json.string(className));
                        json.key("courses").open('[');
                        for (CourseInfo course : catalog.courses(event, className)) {
                            json.item().open('{');
                            json.key("id").value(Json.string(ids.get(course)));
                            json.key("distance").value(Json.string(course.distanceDisplayName()));
                            json.key("roundAndDate").value(Json.string(course.roundAndDateDisplayName()));
                            json.key("name").value(Json.string(course.displayName()));
                            json.key("date").value(Json.string(course.dateDisplayName()));
                            json.key("trailKm").value(Json.number(Math.round(trailKm.get(course) * 100) / 100.0));
                            if (mapOnly(course)) {
                                json.key("mapOnly").value("true");
                            }
                            json.close('}');
                        }
                        json.close(']');
                        json.close('}');
                    }
                    json.close(']');
                    json.close('}');
                }
                json.close(']');
                json.close('}');
            }
            json.close(']');
            json.close('}');
        }
        json.close(']');
        json.close('}');
        return json.toString();
    }

    /** For example "H21, D21 · 28–29 november 2026", as in the menu of the Mac game. */
    private static String describe(CourseCatalog catalog, CompetitionEvent event) {
        List<CourseInfo> courses = catalog.courses(event);
        LocalDate first = courses.stream().map(CourseInfo::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last = courses.stream().map(CourseInfo::date).max(Comparator.naturalOrder()).orElseThrow();
        String dates;
        if (first.equals(last)) {
            dates = DAY_MONTH_YEAR.format(first);
        } else if (first.getMonth() == last.getMonth() && first.getYear() == last.getYear()) {
            dates = first.getDayOfMonth() + "–" + DAY_MONTH_YEAR.format(last);
        } else {
            dates = DAY_MONTH_YEAR.format(first) + " – " + DAY_MONTH_YEAR.format(last);
        }
        return String.join(", ", catalog.classes(event)) + " · " + dates;
    }

    // ---------------------------------------------------------------- one course

    private static String courseJson(CourseInfo course, String id, RaceSetup setup,
                                     Optional<MapDetail> detail, List<Integer> exchanges) {
        CourseLayout layout = setup.layout();
        SkiSpeedModel speeds = setup.speeds();
        Json json = new Json();
        json.open('{');
        json.key("id").value(Json.string(id));
        json.key("name").value(Json.string(course.displayName()));
        json.key("subtitle").value(Json.string(course.roundAndDateDisplayName()));
        json.key("width").value(Integer.toString(setup.map().getWidth()));
        json.key("height").value(Integer.toString(setup.map().getHeight()));
        json.key("metersPerPixel").value(Json.number(setup.metersPerPixel()));
        if (detail.isPresent()) {
            json.key("detail").value(Json.string(DETAIL_FILE));
            json.key("detailScale").value(Json.number(detail.get().scale()));
        }
        json.key("punchShare").value(Json.number(RaceProgress.PUNCH_SHARE));

        json.key("course").open('{');
        json.key("start").value(point(layout.start()));
        json.key("startHeading").value(Json.number(layout.startHeading()));
        json.key("controls").array(layout.controls().stream().map(WebExport::point).toList());
        json.key("finish").value(point(layout.finish()));
        json.key("controlRadius").value(Json.number(layout.controlRadius()));
        json.key("finishRadius").value(Json.number(layout.finishRadius()));
        json.key("joinedLegs").array(layout.joinedLegs().stream().sorted().map(String::valueOf).toList());
        json.key("mapExchanges").array(exchanges.stream().map(String::valueOf).toList());
        json.close('}');

        json.key("speeds").open('{');
        json.key("source").value(Json.string(speeds.sourceDescription()));
        json.key("wide").value(Json.number(speeds.flatKmh(TrailType.WIDE)));
        json.key("narrow").value(Json.number(speeds.flatKmh(TrailType.NARROW)));
        json.key("none").value(Json.number(speeds.flatKmh(TrailType.NONE)));
        double[] slopes = speeds.slopeGroupSpeeds();
        if (slopes == null) {
            json.key("slopes").value("null");
        } else {
            List<String> values = new ArrayList<>();
            for (double v : slopes) {
                values.add(Json.number(v));
            }
            json.key("slopes").array(values);
        }
        json.close('}');

        ElevationModel elevation = setup.elevation();
        if (elevation == null) {
            json.key("elevation").value("null");
        } else {
            json.key("elevation").open('{');
            json.key("cell").value(Integer.toString(ElevationModel.cell()));
            json.key("columns").value(Integer.toString(elevation.columns()));
            json.key("rows").value(Integer.toString(elevation.rows()));
            json.key("slopeStepMeters").value(Json.number(elevation.slopeStepMeters()));
            json.key("metersPerPixel").value(Json.number(elevation.metersPerPixel()));
            List<String> heights = new ArrayList<>();
            for (int r = 0; r < elevation.rows(); r++) {
                for (int c = 0; c < elevation.columns(); c++) {
                    double h = elevation.cornerHeight(c, r);
                    heights.add(Double.isNaN(h) ? "null" : String.format(Locale.ROOT, "%.2f", h));
                }
            }
            json.key("heights").array(heights);
            json.close('}');
        }

        TrailGraph graph = setup.trailGraph();
        json.key("graph").open('{');
        List<String> nodes = new ArrayList<>();
        for (int n = 0; n < graph.nodeCount(); n++) {
            nodes.add(point(graph.node(n)));
        }
        json.key("nodes").array(nodes);
        List<String> edges = new ArrayList<>();
        for (int e = 0; e < graph.edgeCount(); e++) {
            TrailGraph.Edge edge = graph.edge(e);
            StringBuilder flat = new StringBuilder("[").append(edge.from()).append(',').append(edge.to()).append(",[");
            List<MapPoint> points = edge.points();
            for (int i = 0; i < points.size(); i++) {
                if (i > 0) {
                    flat.append(',');
                }
                flat.append(Json.number(points.get(i).x())).append(',').append(Json.number(points.get(i).y()));
            }
            edges.add(flat.append("]]").toString());
        }
        json.key("edges").array(edges);
        json.close('}');
        json.close('}');
        return json.toString();
    }

    private static String point(MapPoint p) {
        return "[" + Json.number(p.x()) + "," + Json.number(p.y()) + "]";
    }

    /**
     * The kind of trail at each pixel, as grey levels: 0 none, 128 narrow, 255 wide; in an open ski area (the green
     * grid, as fast as a wide trail when skiing freely) 40 none and 160 narrow. An older game reads 40 as none and
     * 160 as narrow, as before.
     */
    private static BufferedImage trails(RaceSetup setup) {
        int w = setup.map().getWidth();
        int h = setup.map().getHeight();
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        byte[] pixels = ((java.awt.image.DataBufferByte) image.getRaster().getDataBuffer()).getData();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                TrailType type = setup.terrain().trailAt(x, y);
                boolean open = setup.terrain().isOpenSkiArea(x, y);
                pixels[y * w + x] = (byte) (type == TrailType.WIDE ? 255 : type == TrailType.NARROW ? (open ? 160 : 128)
                        : open ? 40 : 0);
            }
        }
        return image;
    }

    /** The map on white, without transparency: smaller files, and it looks the same. */
    private static BufferedImage opaque(BufferedImage map) {
        BufferedImage rgb = new BufferedImage(map.getWidth(), map.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, map.getWidth(), map.getHeight());
        g.drawImage(map, 0, 0, null);
        g.dispose();
        return rgb;
    }

    private static BufferedImage preview(BufferedImage map) {
        double scale = Math.min(1, PREVIEW_SIZE / (double) Math.max(map.getWidth(), map.getHeight()));
        int w = Math.max(1, (int) Math.round(map.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(map.getHeight() * scale));
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(map, 0, 0, w, h, null);
        g.dispose();
        return small;
    }

    private static void writePng(BufferedImage image, Path file) throws IOException {
        if (!ImageIO.write(image, "png", file.toFile())) {
            throw new IOException("Kan inte skriva " + file);
        }
    }

    private static void writeJpeg(BufferedImage image, Path file) throws IOException {
        writeJpeg(image, file, 0.85f);
    }

    private static void writeJpeg(BufferedImage image, Path file, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(quality);
        Files.deleteIfExists(file);
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    // ---------------------------------------------------------------- names and files

    /** A name for the course's folder, such as "svenska-2026-h21-sprint-2026-11-29". */
    /** A map with no course of its own, for courses the web game lays (bara karta in its course file). */
    /**
     * How large the trail network of a map is, corner to corner, in km: Dagens bana takes a map only if it is
     * large enough for the kind of course (dailyCourse.js), without loading every map to find out.
     */
    private static double trailKm(RaceSetup setup) {
        TrailGraph graph = setup.trailGraph();
        if (graph.nodeCount() == 0) {
            return 0;
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int n = 0; n < graph.nodeCount(); n++) {
            MapPoint p = graph.node(n);
            minX = Math.min(minX, p.x());
            maxX = Math.max(maxX, p.x());
            minY = Math.min(minY, p.y());
            maxY = Math.max(maxY, p.y());
        }
        return Math.hypot(maxX - minX, maxY - minY) * setup.metersPerPixel() / 1000;
    }

    private static boolean mapOnly(CourseInfo course) {
        try {
            return HandCourse.mapOnly(course);
        } catch (IOException e) {
            return false;
        }
    }

    private static String uniqueId(CourseInfo course, Map<CourseInfo, String> taken) {
        String base = slug(course.event().category().getFolderName() + "-" + course.date().getYear() + "-"
                + course.className() + "-" + course.distance() + "-" + course.date());
        String id = base;
        for (int n = 2; taken.containsValue(id); n++) {
            id = base + "-" + n;
        }
        return id;
    }

    private static String slug(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static void deleteFolder(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }

    /** Writes JSON by hand: the game has no JSON library, and the files are simple. */
    private static final class Json {
        private final StringBuilder text = new StringBuilder();
        /** For each open object or array: whether something has been written in it yet. */
        private final List<Boolean> started = new ArrayList<>();

        Json open(char bracket) {
            text.append(bracket);
            started.add(false);
            return this;
        }

        Json close(char bracket) {
            started.removeLast();
            text.append(bracket);
            return this;
        }

        /** Starts the next item in an array. */
        Json item() {
            comma();
            return this;
        }

        Json key(String name) {
            comma();
            text.append(string(name)).append(':');
            // The value that follows is not a new item.
            return this;
        }

        Json value(String json) {
            text.append(json);
            return this;
        }

        Json array(List<String> values) {
            text.append('[').append(String.join(",", values)).append(']');
            return this;
        }

        private void comma() {
            int last = started.size() - 1;
            if (started.get(last)) {
                text.append(',');
            }
            started.set(last, true);
        }

        static String string(String value) {
            StringBuilder s = new StringBuilder("\"");
            for (char c : value.toCharArray()) {
                switch (c) {
                    case '"' -> s.append("\\\"");
                    case '\\' -> s.append("\\\\");
                    case '\n' -> s.append("\\n");
                    default -> {
                        if (c < 0x20) {
                            s.append(String.format("\\u%04x", (int) c));
                        } else {
                            s.append(c);
                        }
                    }
                }
            }
            return s.append('"').toString();
        }

        static String number(double value) {
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                return "null";
            }
            String s = String.format(Locale.ROOT, "%.4f", value);
            s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
            return s.equals("-0") ? "0" : s;
        }

        @Override
        public String toString() {
            return text.toString();
        }
    }
}

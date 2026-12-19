package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Reads the purple course from a map image: the start triangle, the control circles, the finish (two circles
 * inside each other) and, from the lines between them, the order the controls are taken in.
 *
 * <p>How it works:</p>
 * <ol>
 *   <li>Every purple pixel votes for the circle centers it could lie on (a Hough transform). Places that get
 *       many votes and have purple all the way around are circles.</li>
 *   <li>The most common circle size is the control circle. Two circles with the same center are the
 *       finish.</li>
 *   <li>The start is the equilateral triangle whose sides are purple all along.</li>
 *   <li>Two points are joined by a leg if the straight line between them is purple. The order of the
 *       controls is the route from the start to the finish that uses every leg once.</li>
 * </ol>
 */
public final class CourseReader {
    /** Smaller circles are the loops in the control numbers, such as 6, 8 and 9. */
    static final int MIN_RADIUS = 8;
    static final int MAX_RADIUS = 40;
    private static final int HOUGH_ANGLES = 64;
    /** A circle center needs votes from at least this share of the angles. */
    private static final double MIN_VOTE_SHARE = 0.5;
    /** A circle must be purple at this share of the points around it. */
    private static final double FULL_CIRCLE = 0.97;
    private static final int CIRCLE_SAMPLES = 72;
    /** Circles with centers this close, in pixels, are rings of the same symbol. */
    private static final double SAME_CENTER = 4;
    /** The outer finish circle is this much larger than the inner one, at least and at most. */
    private static final double MIN_FINISH_RATIO = 1.15;
    private static final double MAX_FINISH_RATIO = 1.8;
    /**
     * A control ring is about as large as the finish rings (5 and 7 mm on the map). Digits in the control
     * numbers, such as 6, 8, 9 and 0, are much smaller round shapes: on maps with large numbers there can be more
     * of them than controls, so rings smaller than this share of the finish's outer ring are not controls.
     */
    private static final double MIN_CONTROL_SHARE_OF_FINISH = 0.5;
    /**
     * A map exported with little detail has a fine course print: lines one pixel wide and circles smaller than
     * {@link #MIN_RADIUS}. It is read again from the course made this many times larger.
     */
    private static final int FINE_SCALE = 3;
    /** ...but only on maps this small, in pixels: on larger maps it would take too long. */
    private static final int FINE_MAX_PIXELS = 2_000_000;
    /** The colour the course is drawn with in the larger image. */
    private static final int FINE_PURPLE = 0xA028F0;
    /** The side of the start triangle compared with the control circle radius, roughly. */
    /** The sizes of the start triangle side to try first, compared with the control radius. */
    private static final double[] ROUGH_TRIANGLE_SIZES = {2.3, 1.85};
    private static final double MIN_TRIANGLE_SCORE = 0.9;
    /** Rough triangles below this score are not looked at closer. */
    private static final double MIN_ROUGH_TRIANGLE_SCORE = 0.75;
    /** How many places that look like the start triangle are tried. */
    private static final int TRIANGLE_CANDIDATES = 6;
    /** The largest share of purple in the middle of the start triangle. */
    private static final double MAX_TRIANGLE_FILL = 0.2;
    /** Legs stop a bit before the circles; this much of the control radius is skipped at each end. */
    private static final double LEG_GAP = 0.55;
    private static final double MIN_LEG_COVERAGE = 0.9;
    /** The most steps when choosing guessed legs. */
    private static final int MAX_FILL_STEPS = 200_000;
    /** The most ways to choose guessed legs that are kept during the search, and that are tried. */
    private static final int MAX_FILLS_KEPT = 5_000;
    private static final int MAX_LEG_OPTIONS = 200;
    /** The length of a drawn stub of a leg, compared with the control radius. */
    private static final double STUB_LENGTH = 5;
    /**
     * How far to the side of the centers a leg may be drawn, as a share of the control radius. Map makers
     * sometimes move a short leg to the side so that it does not hide something on the map.
     */
    private static final double MAX_SIDE_SHIFT = 1.0;
    private static final int SIDE_SHIFT_STEPS = 8;
    /** Legs leaving a point closer than this, in degrees, go the same way. */
    private static final double SAME_DIRECTION_DEGREES = 12;
    /** A leg the map maker has cut in places still has this much of its line drawn. */
    private static final double MIN_CUT_LEG_COVERAGE = 0.55;
    private static final int MAX_ROUTE_STEPS = 2_000_000;
    /** A GPS track passes a control if it comes this close, in control radiuses. */
    private static final double GPS_REACH = 1.5;
    /** At most this many controls are guessed to lie outside the map each time the course leaves it. */
    private static final int MAX_CONTROLS_OUTSIDE = 5;
    /** How many directions are tried when looking for legs out of the map (every 0.2 degrees). */
    private static final int RAY_STEPS = 1800;

    private final Mask purple;
    private final int width;
    private final int height;
    /** True where a purple pixel is within one pixel. */
    private final boolean[] nearPurple;
    /** Purple pixel counts, for counting the purple pixels in a box quickly. */
    private final int[] integral;

    private record Circle(double x, double y, int radius) {
    }

    /** All the rings drawn around one center. */
    private record Symbol(double x, double y, List<Double> radii) {
    }

    /** A start, control or finish; legs are drawn from {@code reach} pixels away from its middle. */
    private record Point(double x, double y, double reach) {
        MapPoint toMapPoint() {
            return new MapPoint(x, y);
        }
    }

    private record Triangle(double x, double y, double side, double turn, double score) {
    }

    private CourseReader(Mask purple) {
        this.purple = purple;
        this.width = purple.width;
        this.height = purple.height;
        this.nearPurple = new boolean[width * height];
        this.integral = new int[(width + 1) * (height + 1)];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (purple.get(x, y)) {
                    for (int dy = Math.max(0, y - 1); dy <= Math.min(height - 1, y + 1); dy++) {
                        for (int dx = Math.max(0, x - 1); dx <= Math.min(width - 1, x + 1); dx++) {
                            nearPurple[dy * width + dx] = true;
                        }
                    }
                }
            }
        }
        for (int y = 0; y < height; y++) {
            int row = 0;
            for (int x = 0; x < width; x++) {
                if (purple.get(x, y)) {
                    row++;
                }
                integral[(y + 1) * (width + 1) + x + 1] = integral[y * (width + 1) + x + 1] + row;
            }
        }
    }

    /**
     * Reads the course printed on a map.
     * @param map the map image
     * @return the course
     * @throws CourseNotFoundException if no complete course could be found
     */
    public static CourseLayout read(BufferedImage map) throws CourseNotFoundException {
        return read(map, List.of());
    }

    /**
     * Reads the course printed on a map, using a GPS track from the race when the lines on the map can be
     * followed in more than one way (this happens when the course goes outside the map image).
     * @param map the map image
     * @param track where a skier went in the race, in map pixels and in time order, or an empty list
     * @return the course
     * @throws CourseNotFoundException if no complete course could be found
     */
    public static CourseLayout read(BufferedImage map, List<MapPoint> track) throws CourseNotFoundException {
        try {
            return new CourseReader(Mask.fromImage(map, MapColors::isCourse)).read(track);
        } catch (CourseNotFoundException e) {
            if ((long) map.getWidth() * map.getHeight() > FINE_MAX_PIXELS) {
                throw e;
            }
            try {
                return readFine(map, track);
            } catch (CourseNotFoundException fine) {
                throw e;
            }
        }
    }

    /**
     * Reads a fine course print: the course, with the light purple edge pixels, is drawn {@link #FINE_SCALE}
     * times as large and a little thicker, read there, and the result made small again.
     */
    private static CourseLayout readFine(BufferedImage map, List<MapPoint> track) throws CourseNotFoundException {
        int w = map.getWidth();
        int h = map.getHeight();
        boolean[] course = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                course[y * w + x] = MapColors.isCourseOrEdge(map.getRGB(x, y));
            }
        }
        BufferedImage large = new BufferedImage(w * FINE_SCALE, h * FINE_SCALE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < large.getHeight(); y++) {
            for (int x = 0; x < large.getWidth(); x++) {
                // Each pixel of the course covers its block and one pixel round it, so lines join up.
                boolean on = false;
                for (int dy = -1; dy <= 1 && !on; dy++) {
                    for (int dx = -1; dx <= 1 && !on; dx++) {
                        int sx = (x + dx) / FINE_SCALE;
                        int sy = (y + dy) / FINE_SCALE;
                        on = x + dx >= 0 && y + dy >= 0 && sx < w && sy < h && course[sy * w + sx];
                    }
                }
                large.setRGB(x, y, on ? FINE_PURPLE : 0xFFFFFF);
            }
        }
        double half = (FINE_SCALE - 1) / 2.0;
        List<MapPoint> largeTrack = track.stream()
                .map(p -> new MapPoint(p.x() * FINE_SCALE + half, p.y() * FINE_SCALE + half)).toList();
        CourseLayout l = new CourseReader(Mask.fromImage(large, MapColors::isCourse)).read(largeTrack);
        return new CourseLayout(small(l.start()), l.startHeading(), l.controls().stream().map(CourseReader::small).toList(),
                small(l.finish()), l.controlRadius() / FINE_SCALE, l.finishRadius() / FINE_SCALE, l.joinedLegs());
    }

    private static MapPoint small(MapPoint p) {
        double half = (FINE_SCALE - 1) / 2.0;
        return new MapPoint((p.x() - half) / FINE_SCALE, (p.y() - half) / FINE_SCALE);
    }

    private CourseLayout read(List<MapPoint> track) throws CourseNotFoundException {
        List<Symbol> symbols = symbols(findCircles());
        // The finish rings are larger than a control. Legs crossing inside a control can look like an inner
        // ring, so the double symbol with the largest outer ring is the finish.
        Symbol finish = symbols.stream().filter(CourseReader::isFinish)
                .max(Comparator.comparingDouble(s -> s.radii().getLast()))
                .orElseThrow(() -> new CourseNotFoundException("hittar inget mål (två ringar i varandra)"));
        double controlRadius = controlRadius(symbols, finish.radii().getLast() * MIN_CONTROL_SHARE_OF_FINISH);
        List<Point> controls = new ArrayList<>();
        for (Symbol s : symbols) {
            double outer = s.radii().getLast();
            boolean single = s.radii().size() == 1 || (s != finish && isFinish(s));
            if (single && Math.abs(outer - controlRadius) <= 1.5
                    && Math.hypot(s.x() - finish.x(), s.y() - finish.y()) > controlRadius) {
                controls.add(new Point(s.x(), s.y(), outer));
            }
        }
        // Letters in the map text, such as an A or a 4, can look like the start triangle too. Try the
        // triangles from the best one down, and use the first one the course can be read from.
        List<Triangle> triangles = findStarts(controlRadius, symbols);
        CourseNotFoundException first = null;
        for (Triangle triangle : triangles) {
            try {
                return readRoute(track, controls, finish, controlRadius, triangle);
            } catch (CourseNotFoundException e) {
                if (first == null) {
                    first = new CourseNotFoundException(e.getMessage(), new MapPoint(triangle.x(), triangle.y()));
                }
            }
        }
        throw first;
    }

    private CourseLayout readRoute(List<MapPoint> track, List<Point> controls, Symbol finish, double controlRadius,
                                   Triangle triangle) throws CourseNotFoundException {

        List<Point> points = new ArrayList<>();
        points.add(new Point(triangle.x(), triangle.y(), triangle.side() / Math.sqrt(3)));
        points.addAll(controls);
        double finishRadius = finish.radii().getLast();
        points.add(new Point(finish.x(), finish.y(), finishRadius));

        // A ring with no leg at all is not a control, but a letter or digit in the text on the map, such as
        // an O. Leave those out.
        List<List<int[]>> options = legOptions(points, controlRadius);
        List<Point> lonely = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            int index = i;
            boolean noLeg = options.stream().flatMap(List::stream).noneMatch(l -> l[0] == index || l[1] == index);
            if (noLeg && !exits(points, options.getFirst(), controlRadius).contains(index)) {
                lonely.add(points.get(i));
            }
        }
        if (!lonely.isEmpty()) {
            points.removeAll(lonely);
            options = legOptions(points, controlRadius);
        }
        // When legs had to be guessed, there are several ways to choose them: use the first that gives a
        // course from the start via every control to the finish.
        Set<List<Integer>> routes = null;
        List<int[]> usedLegs = List.of();
        CourseNotFoundException problem = null;
        for (List<int[]> legs : options) {
            try {
                routes = routes(points, legs, exits(points, legs, controlRadius));
                usedLegs = legs;
                break;
            } catch (CourseNotFoundException e) {
                problem = problem == null ? e : problem;
            }
        }
        if (routes == null) {
            throw problem;
        }
        List<Integer> route = choose(routes, points, usedLegs, track, controlRadius);

        // Controls outside the map are left out: the controls on each side of them are joined directly.
        int outside = points.size();
        List<MapPoint> ordered = new ArrayList<>();
        Set<Integer> joined = new HashSet<>();
        boolean skipping = false;
        for (int index : route) {
            if (index == outside) {
                skipping = true;
                continue;
            }
            if (skipping) {
                joined.add(ordered.size());
                skipping = false;
            }
            ordered.add(points.get(index).toMapPoint());
        }
        if (skipping) {
            joined.add(ordered.size());
        }
        MapPoint start = points.getFirst().toMapPoint();
        MapPoint finishPoint = points.getLast().toMapPoint();
        MapPoint first = ordered.isEmpty() ? finishPoint : ordered.getFirst();
        double heading = Math.atan2(first.x() - start.x(), start.y() - first.y());
        return new CourseLayout(start, heading, ordered, finishPoint, controlRadius, finishRadius, joined);
    }

    // ---- Circles ---------------------------------------------------------------------------------------

    /** Finds every circle that is purple all the way around, once for each radius it fits. */
    private List<Circle> findCircles() {
        int count = 0;
        int[] xs = new int[1024];
        int[] ys = new int[1024];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (purple.get(x, y)) {
                    if (count == xs.length) {
                        xs = Arrays.copyOf(xs, count * 2);
                        ys = Arrays.copyOf(ys, count * 2);
                    }
                    xs[count] = x;
                    ys[count] = y;
                    count++;
                }
            }
        }
        int[] purpleX = xs;
        int[] purpleY = ys;
        int purpleCount = count;
        // Each radius is searched on its own, several at the same time; the circles come in order of radius.
        List<List<Circle>> byRadius = IntStream.rangeClosed(MIN_RADIUS, MAX_RADIUS).parallel()
                .mapToObj(r -> findCircles(r, purpleX, purpleY, purpleCount)).toList();
        List<Circle> circles = new ArrayList<>();
        byRadius.forEach(circles::addAll);
        return circles;
    }

    /** The circles of one radius. */
    private List<Circle> findCircles(int r, int[] xs, int[] ys, int count) {
        List<Circle> circles = new ArrayList<>();
        int[] votes = new int[width * height];
        int[] dx = new int[HOUGH_ANGLES];
        int[] dy = new int[HOUGH_ANGLES];
        int minVotes = (int) (HOUGH_ANGLES * MIN_VOTE_SHARE);
        for (int k = 0; k < HOUGH_ANGLES; k++) {
            double angle = 2 * Math.PI * k / HOUGH_ANGLES;
            dx[k] = (int) Math.round(r * Math.cos(angle));
            dy[k] = (int) Math.round(r * Math.sin(angle));
        }
        for (int i = 0; i < count; i++) {
            for (int k = 0; k < HOUGH_ANGLES; k++) {
                int cx = xs[i] - dx[k];
                int cy = ys[i] - dy[k];
                if (cx >= 0 && cy >= 0 && cx < width && cy < height) {
                    votes[cy * width + cx]++;
                }
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (votes[y * width + x] >= minVotes && isLocalMax(votes, x, y)
                        && circleCoverage(x, y, r) >= FULL_CIRCLE) {
                    circles.add(new Circle(x, y, r));
                }
            }
        }
        return circles;
    }

    /** True if no other center within two pixels has more votes (ties go to the first one). */
    private boolean isLocalMax(int[] votes, int x, int y) {
        int v = votes[y * width + x];
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int nx = x + dx;
                int ny = y + dy;
                if ((dx == 0 && dy == 0) || nx < 0 || ny < 0 || nx >= width || ny >= height) {
                    continue;
                }
                int u = votes[ny * width + nx];
                if (u > v || (u == v && (dy < 0 || (dy == 0 && dx < 0)))) {
                    return false;
                }
            }
        }
        return true;
    }

    private double circleCoverage(double cx, double cy, double r) {
        int hits = 0;
        for (int k = 0; k < CIRCLE_SAMPLES; k++) {
            double angle = 2 * Math.PI * k / CIRCLE_SAMPLES;
            if (purpleNear(cx + r * Math.cos(angle), cy + r * Math.sin(angle))) {
                hits++;
            }
        }
        return hits / (double) CIRCLE_SAMPLES;
    }

    /**
     * Groups the circles by center. A thick ring fits several radii next to each other; they become one ring
     * with the radius in the middle of the line.
     */
    private static List<Symbol> symbols(List<Circle> circles) {
        List<List<Circle>> groups = new ArrayList<>();
        for (Circle c : circles) {
            List<Circle> group = groups.stream()
                    .filter(g -> Math.hypot(g.getFirst().x() - c.x(), g.getFirst().y() - c.y()) <= SAME_CENTER)
                    .findFirst().orElse(null);
            if (group == null) {
                group = new ArrayList<>();
                groups.add(group);
            }
            group.add(c);
        }
        List<Symbol> symbols = new ArrayList<>();
        for (List<Circle> group : groups) {
            double x = group.stream().mapToDouble(Circle::x).average().orElseThrow();
            double y = group.stream().mapToDouble(Circle::y).average().orElseThrow();
            List<Integer> radii = group.stream().map(Circle::radius).distinct().sorted().toList();
            List<Double> rings = new ArrayList<>();
            int runStart = 0;
            for (int i = 1; i <= radii.size(); i++) {
                if (i == radii.size() || radii.get(i) - radii.get(i - 1) > 1) {
                    rings.add((radii.get(runStart) + radii.get(i - 1)) / 2.0);
                    runStart = i;
                }
            }
            symbols.add(new Symbol(x, y, rings));
        }
        return symbols;
    }

    /** The control circle radius is the most common size of a single ring, of the rings large enough. */
    private static double controlRadius(List<Symbol> symbols, double smallest) throws CourseNotFoundException {
        Map<Long, Integer> counts = new HashMap<>();
        for (Symbol s : symbols) {
            if (s.radii().size() == 1 && s.radii().getFirst() >= smallest) {
                long r = Math.round(s.radii().getFirst());
                for (long near = r - 1; near <= r + 1; near++) {
                    counts.merge(near, 1, Integer::sum);
                }
            }
        }
        long best = counts.entrySet().stream()
                .max(Map.Entry.<Long, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey)
                .orElseThrow(() -> new CourseNotFoundException("hittar inga kontroller (lila ringar)"));
        List<Double> near = symbols.stream().filter(s -> s.radii().size() == 1)
                .map(s -> s.radii().getFirst()).filter(r -> Math.abs(r - best) <= 1).toList();
        return near.stream().mapToDouble(Double::doubleValue).average().orElse(best);
    }

    /**
     * The finish is two rings around the same center. On small maps a thin ring may also fit a radius in between,
     * so the smallest and the largest ring are compared.
     */
    private static boolean isFinish(Symbol s) {
        if (s.radii().size() < 2) {
            return false;
        }
        double ratio = s.radii().getLast() / s.radii().getFirst();
        return ratio >= MIN_FINISH_RATIO && ratio <= MAX_FINISH_RATIO;
    }

    // ---- Start triangle --------------------------------------------------------------------------------

    /**
     * Finds the places that look like the start triangle, the best one first.
     * @param controlRadius the size of the control circles; the triangle is about as big
     * @param rings the circles on the map; two rings, such as the finish, also fit a triangle inside them
     * @return at most {@value #TRIANGLE_CANDIDATES} triangles, never empty
     * @throws CourseNotFoundException if nothing looks like a triangle
     */
    private List<Triangle> findStarts(double controlRadius, List<Symbol> rings) throws CourseNotFoundException {
        // First a rough search with two sizes, every other pixel and every fourth degree (the rows several at
        // the same time, kept in order) ...
        List<Triangle> rough = new ArrayList<>();
        for (double size : ROUGH_TRIANGLE_SIZES) {
            double roughSide = controlRadius * size;
            IntStream.range(0, (height + 1) / 2).parallel()
                    .mapToObj(row -> roughTriangles(row * 2, roughSide, rings)).toList()
                    .forEach(rough::addAll);
        }
        // ... keep the best one in each place ...
        rough.sort(Comparator.comparingDouble(Triangle::score).reversed());
        List<Triangle> places = new ArrayList<>();
        for (Triangle t : rough) {
            boolean taken = places.stream().anyMatch(p -> Math.hypot(p.x() - t.x(), p.y() - t.y()) < p.side());
            if (!taken) {
                places.add(t);
                if (places.size() == TRIANGLE_CANDIDATES) {
                    break;
                }
            }
        }
        // ... then a fine search around each of them.
        List<Triangle> found = new ArrayList<>();
        for (Triangle coarse : places) {
            Triangle best = refine(coarse);
            if (best.score() >= MIN_TRIANGLE_SCORE) {
                found.add(best);
            }
        }
        if (found.isEmpty()) {
            throw new CourseNotFoundException("hittar ingen starttriangel");
        }
        found.sort(Comparator.comparingDouble(Triangle::score).reversed());
        return found;
    }

    /** The rough triangles along one row of the map. */
    private List<Triangle> roughTriangles(int y, double roughSide, List<Symbol> rings) {
        List<Triangle> found = new ArrayList<>();
        int half = (int) Math.ceil(roughSide * 0.6);
        for (int x = 0; x < width; x += 2) {
            if (purpleInBox(x - half, y - half, x + half, y + half) < roughSide * 4
                    || insideRing(x, y, rings) || !isHollow(x, y, roughSide)) {
                continue;
            }
            for (int degrees = 0; degrees < 120; degrees += 4) {
                double turn = Math.toRadians(degrees);
                if (roughTriangle(x, y, roughSide, turn)) {
                    double score = triangleScore(x, y, roughSide, turn, 16);
                    if (score >= MIN_ROUGH_TRIANGLE_SCORE) {
                        found.add(new Triangle(x, y, roughSide, turn, score));
                    }
                }
            }
        }
        return found;
    }

    /** Fits the size, place and turn of a roughly found triangle better. */
    private Triangle refine(Triangle coarse) {
        Triangle best = coarse;
        for (double scale = 0.8; scale <= 1.201; scale += 0.05) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int degrees = -2; degrees <= 2; degrees++) {
                        double side = coarse.side() * scale;
                        double turn = coarse.turn() + Math.toRadians(degrees);
                        double score = triangleScore(coarse.x() + dx, coarse.y() + dy, side, turn, 20);
                        if (score > best.score() && isHollow(coarse.x() + dx, coarse.y() + dy, side)) {
                            best = new Triangle(coarse.x() + dx, coarse.y() + dy, side, turn, score);
                        }
                    }
                }
            }
        }
        return best;
    }

    /** True if the point is inside one of the rings. */
    private static boolean insideRing(double x, double y, List<Symbol> rings) {
        for (Symbol ring : rings) {
            if (Math.hypot(x - ring.x(), y - ring.y()) < ring.radii().getLast()) {
                return true;
            }
        }
        return false;
    }

    /**
     * True if the middle of a triangle is mostly free from purple. The start triangle is drawn as a thin
     * outline, while thick purple letters in the map text would fit a triangle anywhere inside them.
     */
    private boolean isHollow(double cx, double cy, double side) {
        int half = Math.max(1, (int) Math.round(side / 7));
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        int box = (2 * half + 1) * (2 * half + 1);
        return purpleInBox(x - half, y - half, x + half + 1, y + half + 1) <= box * MAX_TRIANGLE_FILL;
    }

    /** A quick test with two points on each side; at most one of them may miss. */
    private boolean roughTriangle(double cx, double cy, double side, double turn) {
        double reach = side / Math.sqrt(3);
        int misses = 0;
        for (int k = 0; k < 3; k++) {
            double a = turn + k * 2 * Math.PI / 3;
            double b = a + 2 * Math.PI / 3;
            double ax = cx + reach * Math.sin(a);
            double ay = cy - reach * Math.cos(a);
            double bx = cx + reach * Math.sin(b);
            double by = cy - reach * Math.cos(b);
            if (!purpleNear(ax + (bx - ax) / 3, ay + (by - ay) / 3) && ++misses > 1) {
                return false;
            }
            if (!purpleNear(ax + (bx - ax) * 2 / 3, ay + (by - ay) * 2 / 3) && ++misses > 1) {
                return false;
            }
        }
        return true;
    }

    /** The share of points along the sides of an equilateral triangle that are purple. */
    private double triangleScore(double cx, double cy, double side, double turn, int steps) {
        double reach = side / Math.sqrt(3);
        double[] vx = new double[3];
        double[] vy = new double[3];
        for (int k = 0; k < 3; k++) {
            double angle = turn + k * 2 * Math.PI / 3;
            vx[k] = cx + reach * Math.sin(angle);
            vy[k] = cy - reach * Math.cos(angle);
        }
        int hits = 0;
        int total = 0;
        for (int k = 0; k < 3; k++) {
            int next = (k + 1) % 3;
            for (int i = 1; i < steps; i++) {
                double f = i / (double) steps;
                total++;
                if (purpleNear(vx[k] + (vx[next] - vx[k]) * f, vy[k] + (vy[next] - vy[k]) * f)) {
                    hits++;
                }
            }
        }
        return hits / (double) total;
    }

    // ---- Legs and order --------------------------------------------------------------------------------

    /** Every pair of points that a straight purple line joins. */
    private List<int[]> legs(List<Point> points, double controlRadius) {
        return legs(points, controlRadius, MIN_LEG_COVERAGE);
    }

    private List<int[]> legs(List<Point> points, double controlRadius, double minCoverage) {
        double gap = controlRadius * LEG_GAP;
        List<int[]> legs = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                double coverage = legCoverage(points, i, j, gap);
                if (coverage >= minCoverage) {
                    legs.add(new int[]{i, j, (int) Math.round(coverage * 1000)});
                }
            }
        }
        return legs;
    }

    /**
     * The ways the legs may go, the most likely first. Legs drawn all the way are always there. Map makers
     * also cut legs where they would hide something on the map, or draw only a short stub out from the
     * control; such legs are only used for points that lack legs otherwise: the start and finish need an odd
     * number, a control an even number and at least two, and a leg out of the map counts.
     * @return the legs of each way, as point indexes with the share of the line drawn, in thousandths, last
     */
    private List<List<int[]>> legOptions(List<Point> points, double controlRadius) {
        List<int[]> all = legs(points, controlRadius, MIN_CUT_LEG_COVERAGE);
        List<int[]> legs = new ArrayList<>(all.stream().filter(l -> l[2] >= MIN_LEG_COVERAGE * 1000).toList());
        // Every control is reached as many times as it is left, so it needs an even number of legs, at least
        // two; the start and finish need an odd number. A control taken twice needs four.
        int[] degree = new int[points.size()];
        for (int[] leg : legs) {
            degree[leg[0]]++;
            degree[leg[1]]++;
        }
        for (int exit : exits(points, legs, controlRadius)) {
            degree[exit]++;
        }
        int[] missing = new int[points.size()];
        for (int i = 0; i < points.size(); i++) {
            boolean end = i == 0 || i == points.size() - 1;
            missing[i] = end ? Math.max(1 - degree[i], (degree[i] + 1) % 2) : Math.max(2 - degree[i], degree[i] % 2);
        }
        // Guessed legs: cut ones count by how much of the line is drawn, stubs half as much.
        Map<Long, int[]> guesses = new HashMap<>();
        for (int[] leg : all) {
            if (leg[2] < MIN_LEG_COVERAGE * 1000 && missing[leg[0]] > 0 && missing[leg[1]] > 0) {
                guesses.put(leg[0] * 100_000L + leg[1], leg);
            }
        }
        for (int[] leg : stubLegs(points, legs, missing, controlRadius)) {
            guesses.merge(leg[0] * 100_000L + leg[1], leg, (a, b) -> a[2] >= b[2] ? a : b);
        }
        for (int[] leg : shiftedLegs(points, missing, controlRadius)) {
            guesses.merge(leg[0] * 100_000L + leg[1], leg, (a, b) -> a[2] >= b[2] ? a : b);
        }
        for (int[] leg : touchingLegs(points, missing, controlRadius)) {
            guesses.merge(leg[0] * 100_000L + leg[1], leg, (a, b) -> a[2] >= b[2] ? a : b);
        }
        List<int[]> candidates = new ArrayList<>(guesses.values());
        candidates.sort(Comparator.comparingInt((int[] l) -> l[2]).reversed());
        List<List<int[]>> options = new ArrayList<>();
        for (List<int[]> fill : bestFills(candidates, missing)) {
            List<int[]> option = new ArrayList<>(legs);
            option.addAll(fill);
            options.add(option);
        }
        return options;
    }

    /**
     * The ways to choose guessed legs that give the most points the legs they lack, the ones with the
     * most line drawn first. Picking the best leg first is not enough: a leg that passes close to another
     * control also looks like a cut leg from that control.
     * @param candidates the guessed legs, between points that lack legs
     * @param missing how many legs each point lacks; not changed
     * @return at least one way, which may be empty
     */
    private static List<List<int[]>> bestFills(List<int[]> candidates, int[] missing) {
        FillSearch search = new FillSearch(candidates, missing.clone());
        search.run(0, 0, 0);
        search.found.sort(Comparator.comparingInt((Fill f) -> f.coverage).reversed());
        return search.found.stream().limit(MAX_LEG_OPTIONS).map(f -> f.legs).toList();
    }

    /** A way to choose guessed legs, and how much of their lines are drawn in all. */
    private record Fill(List<int[]> legs, int coverage) {
    }

    /** A search through the ways to choose guessed legs, see {@link #bestFills}. */
    private static final class FillSearch {
        private final List<int[]> candidates;
        private final int[] missing;
        private final List<int[]> chosen = new ArrayList<>();
        private final List<Fill> found = new ArrayList<>();
        private int bestFilled = -1;
        private int steps;

        FillSearch(List<int[]> candidates, int[] missing) {
            this.candidates = candidates;
            this.missing = missing;
        }

        void run(int index, int filled, int coverage) {
            if (index == candidates.size() || ++steps > MAX_FILL_STEPS) {
                if (filled > bestFilled) {
                    found.clear();
                    bestFilled = filled;
                }
                if (filled == bestFilled && found.size() < MAX_FILLS_KEPT) {
                    found.add(new Fill(List.copyOf(chosen), coverage));
                }
                return;
            }
            if (filled + 2 * (candidates.size() - index) < bestFilled) {
                return;
            }
            int[] leg = candidates.get(index);
            if (missing[leg[0]] > 0 && missing[leg[1]] > 0) {
                missing[leg[0]]--;
                missing[leg[1]]--;
                chosen.add(leg);
                run(index + 1, filled + 2, coverage + leg[2]);
                chosen.removeLast();
                missing[leg[0]]++;
                missing[leg[1]]++;
            }
            run(index + 1, filled, coverage);
        }
    }

    /**
     * Legs where only a stub out from one of the controls is drawn: the stub points straight at another
     * point that lacks a leg, and no other leg already leaves the point in that direction.
     * @return the stub legs, with half the share of the stub that is drawn, in thousandths, last
     */
    private List<int[]> stubLegs(List<Point> points, List<int[]> legs, int[] missing, double controlRadius) {
        double gap = controlRadius * LEG_GAP;
        double stub = controlRadius * STUB_LENGTH;
        List<int[]> stubs = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                if (missing[i] <= 0 || missing[j] <= 0 || takenDirection(points, legs, i, j)
                        || takenDirection(points, legs, j, i)) {
                    continue;
                }
                double coverage = Math.max(legCoverage(points, i, j, gap, stub), legCoverage(points, j, i, gap, stub));
                if (coverage >= MIN_LEG_COVERAGE) {
                    stubs.add(new int[]{i, j, (int) Math.round(coverage * 500)});
                }
            }
        }
        return stubs;
    }

    /**
     * Legs with no line at all, because the two circles touch: a last control right next to the finish. Only
     * between points that lack legs.
     * @return the legs, counted as fully drawn
     */
    private static List<int[]> touchingLegs(List<Point> points, int[] missing, double controlRadius) {
        double gap = controlRadius * LEG_GAP;
        List<int[]> touching = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                Point a = points.get(i);
                Point b = points.get(j);
                if (missing[i] > 0 && missing[j] > 0
                        && Math.hypot(b.x() - a.x(), b.y() - a.y()) <= a.reach() + b.reach() + 2 * gap) {
                    touching.add(new int[]{i, j, 1000});
                }
            }
        }
        return touching;
    }

    /**
     * Legs drawn beside the line between the centers, moved to the side at one or both ends: the best such
     * line between two points that lack legs is purple nearly all the way.
     * @return the shifted legs, with half the share of the line that is drawn, in thousandths, last
     */
    private List<int[]> shiftedLegs(List<Point> points, int[] missing, double controlRadius) {
        double gap = controlRadius * LEG_GAP;
        List<int[]> shifted = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                if (missing[i] <= 0 || missing[j] <= 0) {
                    continue;
                }
                Point a = points.get(i);
                Point b = points.get(j);
                double length = Math.hypot(b.x() - a.x(), b.y() - a.y());
                double sideX = -(b.y() - a.y()) / length;
                double sideY = (b.x() - a.x()) / length;
                double best = 0;
                for (int sa = -SIDE_SHIFT_STEPS; sa <= SIDE_SHIFT_STEPS; sa++) {
                    double shiftA = a.reach() * MAX_SIDE_SHIFT * sa / SIDE_SHIFT_STEPS;
                    for (int sb = -SIDE_SHIFT_STEPS; sb <= SIDE_SHIFT_STEPS; sb++) {
                        double shiftB = b.reach() * MAX_SIDE_SHIFT * sb / SIDE_SHIFT_STEPS;
                        best = Math.max(best, lineCoverage(points, i, j, a.x() + sideX * shiftA, a.y() + sideY * shiftA,
                                b.x() + sideX * shiftB, b.y() + sideY * shiftB, gap));
                    }
                }
                if (best >= MIN_LEG_COVERAGE) {
                    shifted.add(new int[]{i, j, (int) Math.round(best * 500)});
                }
            }
        }
        return shifted;
    }

    /**
     * The share of a line between two places that is purple, outside the circles of the two points it joins
     * (and their gaps) and outside every other circle.
     */
    private double lineCoverage(List<Point> points, int from, int to, double ax, double ay, double bx, double by,
                                double gap) {
        Point a = points.get(from);
        Point b = points.get(to);
        double length = Math.hypot(bx - ax, by - ay);
        if (length < 1) {
            return 0;
        }
        double ux = (bx - ax) / length;
        double uy = (by - ay) / length;
        int hits = 0;
        int total = 0;
        for (double d = 0; d <= length; d++) {
            double x = ax + ux * d;
            double y = ay + uy * d;
            if (Math.hypot(x - a.x(), y - a.y()) < a.reach() + gap || Math.hypot(x - b.x(), y - b.y()) < b.reach() + gap) {
                continue;
            }
            boolean hidden = false;
            for (int k = 0; k < points.size() && !hidden; k++) {
                Point p = points.get(k);
                hidden = k != from && k != to && Math.hypot(x - p.x(), y - p.y()) < p.reach() + gap;
            }
            if (!hidden) {
                total++;
                if (purpleBeside(x, y, ux, uy)) {
                    hits++;
                }
            }
        }
        return total < 10 ? 0 : hits / (double) total;
    }

    /** True if a leg already leaves point {@code from} in about the direction of point {@code to}. */
    private static boolean takenDirection(List<Point> points, List<int[]> legs, int from, int to) {
        Point a = points.get(from);
        double wanted = Math.atan2(points.get(to).y() - a.y(), points.get(to).x() - a.x());
        for (int[] leg : legs) {
            if (leg[0] == from || leg[1] == from) {
                Point b = points.get(leg[0] == from ? leg[1] : leg[0]);
                double angle = Math.atan2(b.y() - a.y(), b.x() - a.x());
                double diff = Math.abs(Math.IEEEremainder(angle - wanted, 2 * Math.PI));
                if (diff < Math.toRadians(SAME_DIRECTION_DEGREES)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The share of the line between two points that is purple, not counting the gaps next to the circles
     * or the parts that pass through other circles (legs are cut there).
     */
    private double legCoverage(List<Point> points, int from, int to, double gap) {
        return legCoverage(points, from, to, gap, Double.MAX_VALUE);
    }

    /**
     * The share of the first part of the line between two points that is purple.
     * @param stub how far from point {@code from} to look; the whole line if it is shorter
     */
    private double legCoverage(List<Point> points, int from, int to, double gap, double stub) {
        Point a = points.get(from);
        Point b = points.get(to);
        double length = Math.hypot(b.x() - a.x(), b.y() - a.y());
        double first = a.reach() + gap;
        double last = Math.min(length - b.reach() - gap, first + stub);
        double margin = gap;
        if (last - first < 10) {
            // A short leg: look at all of it between the circles.
            first = a.reach() + 3;
            last = length - b.reach() - 3;
            margin = 3;
        }
        if (last - first < 4) {
            return 0;
        }
        double ux = (b.x() - a.x()) / length;
        double uy = (b.y() - a.y()) / length;
        int hits = 0;
        int total = 0;
        for (double d = first; d <= last; d++) {
            double x = a.x() + ux * d;
            double y = a.y() + uy * d;
            boolean hidden = false;
            for (int k = 0; k < points.size() && !hidden; k++) {
                Point p = points.get(k);
                hidden = k != from && k != to && Math.hypot(x - p.x(), y - p.y()) < p.reach() + margin;
            }
            if (!hidden) {
                total++;
                if (purpleBeside(x, y, ux, uy)) {
                    hits++;
                }
            }
        }
        return total < 4 ? 0 : hits / (double) total;
    }

    /**
     * Finds legs that leave the map, from points with an odd number of legs (every control is reached by
     * one leg and left by another, so an odd number means one is missing). A leg leaves the map if the line
     * from the point is purple all the way to the edge of the image.
     * @return the point indexes with a leg out of the map, once for each such leg
     */
    private List<Integer> exits(List<Point> points, List<int[]> legs, double controlRadius) {
        double gap = controlRadius * LEG_GAP;
        int[] count = new int[points.size()];
        for (int[] leg : legs) {
            count[leg[0]]++;
            count[leg[1]]++;
        }
        List<Integer> exits = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            if (count[i] % 2 == 0) {
                continue;
            }
            boolean[] out = new boolean[RAY_STEPS];
            for (int step = 0; step < RAY_STEPS; step++) {
                out[step] = rayCoverage(points, i, 2 * Math.PI * step / RAY_STEPS, gap) >= MIN_LEG_COVERAGE;
            }
            // Next to each other, the angles belong to the same line.
            for (int step = 0; step < RAY_STEPS; step++) {
                if (out[step] && !out[(step + RAY_STEPS - 1) % RAY_STEPS]) {
                    exits.add(i);
                }
            }
            if (exits.isEmpty() || exits.getLast() != i) {
                boolean all = true;
                for (boolean b : out) {
                    all &= b;
                }
                if (all) {
                    exits.add(i);
                }
            }
        }
        return exits;
    }

    /** The share of a line from a point to the edge of the image that is purple. */
    private double rayCoverage(List<Point> points, int from, double angle, double gap) {
        Point a = points.get(from);
        double ux = Math.sin(angle);
        double uy = -Math.cos(angle);
        int hits = 0;
        int total = 0;
        for (double d = a.reach() + gap; ; d++) {
            double x = a.x() + ux * d;
            double y = a.y() + uy * d;
            if (x < 0 || y < 0 || x > width - 1 || y > height - 1) {
                break;
            }
            boolean hidden = false;
            for (int k = 0; k < points.size() && !hidden; k++) {
                Point p = points.get(k);
                hidden = k != from && Math.hypot(x - p.x(), y - p.y()) < p.reach() + gap;
            }
            if (!hidden) {
                total++;
                if (purpleBeside(x, y, ux, uy)) {
                    hits++;
                } else if (total - hits > total * (1 - MIN_LEG_COVERAGE) + 5) {
                    return 0;
                }
            }
        }
        return total < 20 ? 0 : hits / (double) total;
    }

    /**
     * Finds the order of the controls: a route from the start (point 0) to the finish (the last point) that
     * takes every control and never uses a leg twice. The route that uses every leg is the course; if no
     * route does, the shortest one is used. Legs out of the map go to an extra point, "outside", which
     * has index {@code points.size()} and may be visited any number of times.
     * @param exits the points with a leg out of the map, once for each such leg
     * @return the possible routes: the indexes of the controls in the order they are taken, with "outside"
     *         where the course leaves the map
     */
    private static Set<List<Integer>> routes(List<Point> points, List<int[]> legs, List<Integer> exits)
            throws CourseNotFoundException {
        int finish = points.size() - 1;
        int outside = points.size();
        List<int[]> allLegs = new ArrayList<>(legs);
        for (int exit : exits) {
            allLegs.add(new int[]{exit, outside});
        }
        List<List<int[]>> next = new ArrayList<>();
        for (int i = 0; i <= outside; i++) {
            next.add(new ArrayList<>());
        }
        for (int l = 0; l < allLegs.size(); l++) {
            int[] leg = allLegs.get(l);
            next.get(leg[0]).add(new int[]{leg[1], l});
            next.get(leg[1]).add(new int[]{leg[0], l});
        }
        for (int i = 1; i < finish; i++) {
            if (next.get(i).size() < 2) {
                Point p = points.get(i);
                throw new CourseNotFoundException(String.format(
                        "kontrollen vid (%.0f, %.0f) har bara %d ben", p.x(), p.y(), next.get(i).size()));
            }
        }
        if (next.getFirst().isEmpty() || next.get(finish).isEmpty()) {
            throw new CourseNotFoundException("hittar inga ben från starten eller till målet");
        }
        RouteSearch search = new RouteSearch(next, finish, allLegs.size());
        search.from(0);
        Set<List<Integer>> best = search.allLegs.isEmpty() ? search.shortest : search.allLegs;
        if (best.isEmpty()) {
            throw new CourseNotFoundException("kan inte följa benen från starten via alla kontroller till målet");
        }
        return best;
    }

    /**
     * Picks the route when there are several: the one where the GPS track passes the most controls in
     * the right order, and then the one that agrees best with the numbers printed next to the controls.
     * There are several routes when the course leaves the map, or when a control is taken more than once.
     */
    private List<Integer> choose(Set<List<Integer>> routes, List<Point> points, List<int[]> legs,
                                 List<MapPoint> track, double controlRadius) throws CourseNotFoundException {
        if (routes.size() == 1) {
            return routes.iterator().next();
        }
        List<double[]> circles = new ArrayList<>();
        for (int i = 1; i < points.size() - 1; i++) {
            circles.add(new double[]{points.get(i).x(), points.get(i).y(), points.get(i).reach()});
        }
        // The circles are points 1 and on.
        Map<Integer, List<Integer>> numbers = new HashMap<>();
        List<double[]> lines = new ArrayList<>();
        for (int[] leg : legs) {
            Point a = points.get(leg[0]);
            Point b = points.get(leg[1]);
            lines.add(new double[]{a.x(), a.y(), b.x(), b.y()});
        }
        ControlNumbers.read(purple, circles, lines).forEach((circle, list) -> numbers.put(circle + 1, list));
        List<Integer> best = null;
        int bestTrack = -1;
        int bestNumbers = -1;
        boolean tie = false;
        for (List<Integer> route : routes) {
            int byTrack = passedInOrder(route, points, track, controlRadius * GPS_REACH);
            int byNumbers = numbersInPlace(route, numbers, points.size());
            if (byTrack > bestTrack || (byTrack == bestTrack && byNumbers > bestNumbers)) {
                best = route;
                bestTrack = byTrack;
                bestNumbers = byNumbers;
                tie = false;
            } else if (byTrack == bestTrack && byNumbers == bestNumbers) {
                tie = true;
            }
        }
        if (tie) {
            boolean leaves = routes.stream().anyMatch(r -> r.contains(points.size()));
            String reason = leaves ? "banan går utanför kartbilden" : "banan kan tas i flera ordningar";
            throw new CourseNotFoundException(reason + " och ordningen går inte att avgöra"
                    + (track.isEmpty() ? " utan GPX-fil" : " ens med GPX-filen"));
        }
        return best;
    }

    /**
     * How many of the route's controls have the number printed next to them that matches their place in
     * the route. After the course has left the map the place is not known exactly, since the controls
     * outside are not counted, so then a number a little higher also matches.
     * @param numbers for each point, the numbers read next to it
     * @param outside the index that marks a leg out of the map
     */
    private static int numbersInPlace(List<Integer> route, Map<Integer, List<Integer>> numbers, int outside) {
        int place = 0;
        int leaves = 0;
        int matches = 0;
        for (int index : route) {
            if (index == outside) {
                leaves++;
                continue;
            }
            place++;
            int first = place;
            int last = place + leaves * MAX_CONTROLS_OUTSIDE;
            if (numbers.getOrDefault(index, List.of()).stream().anyMatch(n -> n >= first && n <= last)) {
                matches++;
            }
        }
        return matches;
    }

    /** How many of the route's controls the track passes, one after the other. */
    private static int passedInOrder(List<Integer> route, List<Point> points, List<MapPoint> track,
                                     double reach) {
        int at = 0;
        int passed = 0;
        for (int index : route) {
            if (index >= points.size()) {
                continue;
            }
            Point p = points.get(index);
            for (int i = at; i < track.size(); i++) {
                if (Math.hypot(track.get(i).x() - p.x(), track.get(i).y() - p.y()) <= reach) {
                    passed++;
                    at = i;
                    break;
                }
            }
        }
        return passed;
    }

    /** Depth-first search over the legs, remembering the routes that take every control. */
    private static final class RouteSearch {
        private final List<List<int[]>> next;
        private final int finish;
        private final int legCount;
        private final boolean[] used;
        private final int[] visits;
        private final List<Integer> path = new ArrayList<>();
        private int distinct;
        private int steps;
        private int shortestLength = Integer.MAX_VALUE;
        final Set<List<Integer>> allLegs = new LinkedHashSet<>();
        final Set<List<Integer>> shortest = new HashSet<>();

        RouteSearch(List<List<int[]>> next, int finish, int legCount) {
            this.next = next;
            this.finish = finish;
            this.legCount = legCount;
            this.used = new boolean[legCount];
            this.visits = new int[finish + 2];
        }

        void from(int at) throws CourseNotFoundException {
            if (++steps > MAX_ROUTE_STEPS) {
                throw new CourseNotFoundException("banan har för många möjliga vägar mellan kontrollerna");
            }
            for (int[] step : next.get(at)) {
                int to = step[0];
                int leg = step[1];
                if (used[leg] || to == 0) {
                    continue;
                }
                if (to == finish) {
                    if (distinct == finish - 1) {
                        found(path.size() + 1);
                    }
                    continue;
                }
                used[leg] = true;
                if (visits[to]++ == 0 && to != finish + 1) {
                    distinct++;
                }
                path.add(to);
                from(to);
                path.removeLast();
                if (--visits[to] == 0 && to != finish + 1) {
                    distinct--;
                }
                used[leg] = false;
            }
        }

        private void found(int legsUsed) {
            List<Integer> route = List.copyOf(path);
            if (legsUsed == legCount) {
                allLegs.add(route);
            }
            if (legsUsed < shortestLength) {
                shortestLength = legsUsed;
                shortest.clear();
            }
            if (legsUsed == shortestLength) {
                shortest.add(route);
            }
        }
    }

    // ---- Pixels ----------------------------------------------------------------------------------------

    /**
     * True if there is purple near the point or one pixel to either side of a line going in direction
     * {@code (ux, uy)}. Thin legs on small maps do not always run exactly through the middle of the circles.
     */
    private boolean purpleBeside(double x, double y, double ux, double uy) {
        return purpleNear(x, y) || purpleNear(x - uy, y + ux) || purpleNear(x + uy, y - ux);
    }

    /** True if a purple pixel is within one pixel of the point. */
    private boolean purpleNear(double x, double y) {
        int ix = (int) Math.round(x);
        int iy = (int) Math.round(y);
        return ix >= 0 && iy >= 0 && ix < width && iy < height && nearPurple[iy * width + ix];
    }

    private int purpleInBox(int x0, int y0, int x1, int y1) {
        x0 = Math.max(0, x0);
        y0 = Math.max(0, y0);
        x1 = Math.min(width, x1);
        y1 = Math.min(height, y1);
        if (x1 <= x0 || y1 <= y0) {
            return 0;
        }
        int w = width + 1;
        return integral[y1 * w + x1] - integral[y0 * w + x1] - integral[y1 * w + x0] + integral[y0 * w + x0];
    }
}

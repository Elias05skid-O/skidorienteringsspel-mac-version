package com.skidorientering.models;

import com.skidorientering.models.gps.ElevationModel;
import com.skidorientering.models.gps.GeoReference;
import com.skidorientering.models.gps.GpxTrack;
import com.skidorientering.models.gps.SpeedProfile;
import com.skidorientering.models.gps.TerrainHeights;
import com.skidorientering.models.gps.SkiSpeedModel;
import com.skidorientering.models.mapanalysis.CourseLayout;
import com.skidorientering.models.mapanalysis.CourseNotFoundException;
import com.skidorientering.models.mapanalysis.CourseReader;
import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TerrainMap;
import com.skidorientering.models.mapanalysis.TrailGraph;
import com.skidorientering.models.mapanalysis.TrailLines;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Everything needed to ski a course: the map, its trails, the speeds, where to start and the controls.
 * @param course the course
 * @param map the map image
 * @param terrain the trails on the map
 * @param speeds how fast the skier goes
 * @param elevation the height of the ground, or null if it is unknown (the ground then counts as flat)
 * @param metersPerPixel the map scale
 * @param start where the skier starts, in map pixels: the start triangle if the course was read
 * @param layout the start, controls and finish read from the map, or null if they could not be read
 * @param layoutProblem why the course could not be read from the map, in Swedish, or null if it was read
 * @param trails the trails as connected lines
 * @param trailGraph the trails as a network of junctions, for following them automatically
 */
public record RaceSetup(CourseInfo course, BufferedImage map, TerrainMap terrain, SkiSpeedModel speeds,
                        ElevationModel elevation, double metersPerPixel, MapPoint start, CourseLayout layout,
                        String layoutProblem, TrailLines trails, TrailGraph trailGraph) {
    /**
     * The scale used when the map has no KMZ file. Livelox exports are usually close to this.
     */
    static final double DEFAULT_METERS_PER_PIXEL = 1.33;

    /**
     * Change this to make the game faster or slower than the real race, in percent.
     * For example 20 makes the skier 20 % faster than in the GPX file.
     */
    public static final double SPEED_BOOST_PERCENT = 21;
    /** The height of the ground, shared by all courses so each height file is read only once. */
    private static final TerrainHeights HEIGHTS = TerrainHeights.standard();
    /** Works out the parts of a course at the same time. */
    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(
            Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())), task -> {
                Thread thread = new Thread(task, "Banladdning");
                thread.setDaemon(true);
                return thread;
            });
    /** Loads the course chosen in the menu ahead of time, one course at a time. */
    private static final ExecutorService AHEAD = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Banladdning i förväg");
        thread.setDaemon(true);
        return thread;
    });
    /** The course loaded ahead of time, and its loading; only the latest chosen course is kept. */
    private static CourseInfo aheadCourse;
    private static CompletableFuture<RaceSetup> ahead;

    /**
     * Starts loading a course in the background, so that it is ready, or nearly, when the player starts it.
     * Only the course chosen last is kept; a course chosen before it is not loaded if it has not begun.
     * @param course the course the player chose
     */
    public static synchronized void loadAhead(CourseInfo course) {
        if (course == null || course.equals(aheadCourse)) {
            return;
        }
        aheadCourse = course;
        CompletableFuture<RaceSetup> loading = new CompletableFuture<>();
        ahead = loading;
        AHEAD.execute(() -> {
            if (!isAhead(course)) {
                loading.cancel(false);
                return;
            }
            try {
                loading.complete(loadNow(course));
            } catch (IOException | RuntimeException | Error e) {
                loading.completeExceptionally(e);
            }
        });
    }

    private static synchronized boolean isAhead(CourseInfo course) {
        return course.equals(aheadCourse);
    }

    /**
     * Checks that the course can be read from the map: the start, the controls in order and the finish. Much
     * quicker than {@link #load}, since the trails and the speeds are not worked out.
     * @param course the course
     * @return true if the course can be skied
     * @throws IOException if the map could not be read
     */
    public static boolean canReadCourse(CourseInfo course) throws IOException {
        CourseCatalog.MapImage map = CourseCatalog.loadMap(course);
        if (HandCourse.load(course, map).isPresent()) {
            return true;
        }
        List<MapPoint> track = List.of();
        Optional<GpxTrack> gpx = readOrWarn(() -> CourseCatalog.loadTrack(course));
        if (map.geo() != null && gpx.isPresent()) {
            track = gpx.get().points().stream().map(p -> map.geo().toPixel(p.lat(), p.lon())).toList();
        }
        try {
            CourseReader.read(map.image(), track);
            return true;
        } catch (CourseNotFoundException e) {
            System.err.println("Banan för " + course.displayName() + " går inte att läsa: " + e.getMessage());
            return false;
        }
    }

    /**
     * Reads the map, the KMZ and the GPX files of a course and works out the speeds.
     * @param course the course
     * @return the setup
     * @throws IOException if the map could not be read
     */
    public static RaceSetup load(CourseInfo course) throws IOException {
        CompletableFuture<RaceSetup> loading;
        synchronized (RaceSetup.class) {
            loading = course.equals(aheadCourse) ? ahead : null;
            // Used once: a race that is started again gets a fresh setup.
            aheadCourse = null;
            ahead = null;
        }
        if (loading != null) {
            try {
                return loading.join();
            } catch (CompletionException | java.util.concurrent.CancellationException e) {
                // Load it again below, so the player gets the real problem.
            }
        }
        return loadNow(course);
    }

    private static RaceSetup loadNow(CourseInfo course) throws IOException {
        CourseCatalog.MapImage loaded = CourseCatalog.loadMap(course);
        BufferedImage map = loaded.image();
        Optional<GeoReference> geo = Optional.ofNullable(loaded.geo());
        Optional<GpxTrack> track = readOrWarn(() -> CourseCatalog.loadTrack(course));
        List<MapPoint> trackOnMap = geo.isPresent() && track.isPresent()
                ? track.get().points().stream().map(p -> geo.get().toPixel(p.lat(), p.lon())).toList()
                : List.of();

        // The trails and the course are found in the map at the same time as the speeds are worked out.
        // A map with a trail picture (made from its OCAD file) has its trails read from that picture instead.
        Optional<BufferedImage> trailPicture = CourseCatalog.loadTrailPicture(course, loaded);
        BufferedImage trailSource = trailPicture.orElse(map);
        // A trail picture has no dashes to join: only small gaps are filled, so trails side by side stay apart.
        int maxGap = trailPicture.isPresent() ? TrailLines.PICTURE_GAP : TrailLines.MAX_GAP;
        CompletableFuture<TrailLines> trailLines = CompletableFuture.supplyAsync(
                () -> TrailLines.fromImage(trailSource, maxGap), WORKERS);
        CompletableFuture<TrailGraph> trailGraph = trailLines.thenApplyAsync(TrailGraph::fromLines, WORKERS);
        // A course entered by hand is used as it is; the map is only read when there is none.
        Optional<CourseLayout> byHand = HandCourse.load(course, loaded);
        CompletableFuture<Object> courseRead = CompletableFuture.supplyAsync(() -> {
            if (byHand.isPresent()) {
                return byHand.get();
            }
            try {
                return CourseReader.read(map, trackOnMap);
            } catch (CourseNotFoundException e) {
                return e;
            }
        }, WORKERS);
        TerrainMap terrain = TerrainMap.analyse(trailSource);

        SkiSpeedModel speeds = SkiSpeedModel.standard(course.distance());
        ElevationModel elevation = null;
        if (geo.isPresent()) {
            try {
                elevation = ElevationModel.fromTerrain(HEIGHTS, geo.get(), map.getWidth(), map.getHeight())
                        .orElse(null);
            } catch (UncheckedIOException e) {
                System.err.println("Varning: " + e.getMessage());
            }
            if (elevation == null) {
                System.err.println("Varning: ingen höjddata täcker kartan för " + course.displayName()
                        + " – lägg höjdfilen (till exempel N65E019.zip) i src/main/resources/elevation/");
            }
        }
        MapPoint start = new MapPoint(map.getWidth() / 2.0, map.getHeight() / 2.0);
        if (geo.isPresent() && track.isPresent() && !track.get().points().isEmpty()) {
            // GPX files from Livelox have no heights: take them from the terrain model, so the real speed
            // uphill and downhill can be measured.
            GpxTrack race = track.get();
            if (!race.hasElevation() && elevation != null) {
                race = race.withHeightsFrom(HEIGHTS);
            }
            speeds = SkiSpeedModel.fromRace(race, geo.get(), terrain);
            if (elevation == null && race.hasElevation()) {
                elevation = ElevationModel.fromTrack(race, geo.get(), map.getWidth(), map.getHeight());
            }
            GpxTrack.TrackPoint first = track.get().points().getFirst();
            MapPoint gpsStart = geo.get().toPixel(first.lat(), first.lon());
            if (gpsStart.x() >= 0 && gpsStart.y() >= 0 && gpsStart.x() < map.getWidth()
                    && gpsStart.y() < map.getHeight()) {
                start = gpsStart;
            }
        }
        if (elevation != null && !speeds.usesSlopes()) {
            speeds = speeds.withSlopes(SpeedProfile.standard());
        }
        double metersPerPixel = geo.map(GeoReference::metersPerPixel).orElse(DEFAULT_METERS_PER_PIXEL);
        System.out.println(course.displayName() + ": " + speeds);

        CourseLayout layout = null;
        String layoutProblem = null;
        Object read = join(courseRead);
        if (read instanceof CourseLayout found) {
            layout = found;
            start = layout.start();
            System.out.println(course.displayName() + ": " + layout.controls().size() + " kontroller"
                    + (layout.isRenumbered() ? " (kontroller utanför kartbilden hoppas över)" : ""));
        } else {
            CourseNotFoundException e = (CourseNotFoundException) read;
            layoutProblem = e.getMessage();
            start = e.getStart().orElse(start);
            System.err.println("Varning: kunde inte läsa banan på kartan för " + course.displayName() + ": "
                    + layoutProblem);
        }
        return new RaceSetup(course, map, terrain, speeds.boosted(SPEED_BOOST_PERCENT), elevation,
                metersPerPixel, start, layout, layoutProblem, join(trailLines), join(trailGraph));
    }

    /** The result of a part worked out at the same time, with its own exception if it failed. */
    private static <T> T join(CompletableFuture<T> part) {
        try {
            return part.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw e;
        }
    }

    private interface Reader<T> {
        Optional<T> read() throws IOException;
    }

    /** A broken KMZ or GPX file should not stop the game; it is played with standard speeds instead. */
    private static <T> Optional<T> readOrWarn(Reader<T> reader) {
        try {
            return reader.read();
        } catch (IOException e) {
            System.err.println("Varning: " + e.getMessage() + ". Standardfart används.");
            return Optional.empty();
        }
    }
}

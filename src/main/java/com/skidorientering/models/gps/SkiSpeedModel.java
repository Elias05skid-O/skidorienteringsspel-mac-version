package com.skidorientering.models.gps;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TerrainMap;
import com.skidorientering.models.mapanalysis.TrailType;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/**
 * How fast the skier goes on each kind of trail and on slopes.
 *
 * <p>Without a GPX track standard speeds are used: the mean of what was measured on the courses with GPX
 * tracks of the same distance (see {@link #STANDARD_SPEEDS}), or fixed values if there are none. With a GPX track from the race the track is laid over the
 * map, and the real speed on wide and narrow trails is measured. If the track also has heights, the speed on
 * slopes is measured too (see {@link SpeedProfile}); otherwise the ground counts as flat.</p>
 */
public final class SkiSpeedModel {
    /**
     * The classpath file with the standard speeds measured on the courses with GPX tracks, written by
     * {@code com.skidorientering.export.StandardSpeeds}. Keys are {@code <distance>.wide} and
     * {@code <distance>.narrow} in km/h, with the distance as in the file names or {@value #ALL_DISTANCES}.
     */
    public static final String STANDARD_SPEEDS = "courses/gpx/standardfart.properties";
    /** The key in {@link #STANDARD_SPEEDS} for the mean of all distances. */
    public static final String ALL_DISTANCES = "alla";
    /** Speed on a wide flat trail when there is no GPX track and no measured standard, in km/h. */
    static final double DEFAULT_WIDE_KMH = 15;
    /** Narrow trail speed compared with wide trail, when it cannot be measured. */
    static final double DEFAULT_NARROW_SHARE = 0.75;
    /** Speed outside the trails compared with a wide trail. Skiing in loose snow is very slow. */
    static final double OFF_TRAIL_SHARE = 0.25;
    /** At least this many measured pieces are needed to trust a speed. */
    private static final int MIN_SAMPLES = 8;
    /** The length of each measured piece of the track, in seconds. */
    private static final int WINDOW_SECONDS = 10;
    /** Pieces slower than this are stops and are left out. */
    private static final double STOP_KMH = 3.0;

    private final Map<TrailType, Double> flatKmh;
    private final SpeedProfile slopes;
    private final boolean fromGpx;
    /** True for standard speeds measured on other courses with GPX tracks. */
    private boolean measuredStandard;

    private SkiSpeedModel(Map<TrailType, Double> flatKmh, SpeedProfile slopes, boolean fromGpx) {
        this.flatKmh = new EnumMap<>(flatKmh);
        this.slopes = slopes;
        this.fromGpx = fromGpx;
    }

    /**
     * @return the standard speeds, used when a course has no GPX track
     */
    public static SkiSpeedModel standard() {
        return fromWideSpeed(DEFAULT_WIDE_KMH, DEFAULT_NARROW_SHARE, null, false);
    }

    /**
     * The standard speeds for a course without a GPX track: what was measured on the courses with GPX tracks
     * of the same distance, or of all distances if none has that distance.
     * @param distance the distance as written in the file names, for example "sprint"
     * @return the speeds
     */
    public static SkiSpeedModel standard(String distance) {
        Properties measured = MeasuredStandard.VALUES;
        String key = distance == null ? ALL_DISTANCES : distance.toLowerCase(Locale.ROOT);
        if (measured.getProperty(key + ".wide") == null) {
            key = ALL_DISTANCES;
        }
        String wide = measured.getProperty(key + ".wide");
        String narrow = measured.getProperty(key + ".narrow");
        if (wide == null) {
            return standard();
        }
        try {
            double wideKmh = Double.parseDouble(wide);
            double share = narrow == null ? DEFAULT_NARROW_SHARE : Double.parseDouble(narrow) / wideKmh;
            SkiSpeedModel model = fromWideSpeed(wideKmh, share, null, false);
            model.measuredStandard = true;
            return model;
        } catch (NumberFormatException e) {
            return standard();
        }
    }

    /** The measured standard speeds, read once. */
    private static final class MeasuredStandard {
        static final Properties VALUES = read();

        private static Properties read() {
            Properties values = new Properties();
            try (InputStream in = SkiSpeedModel.class.getClassLoader().getResourceAsStream(STANDARD_SPEEDS)) {
                if (in != null) {
                    values.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                System.err.println("Varning: kan inte läsa " + STANDARD_SPEEDS + ": " + e.getMessage());
            }
            return values;
        }
    }

    /**
     * Measures the speed on flat wide and narrow trails in a race track, for the standard speeds.
     * @param track the GPX track from the race
     * @param geo where the GPS positions are on the map
     * @param terrain the trails on the map
     * @return the median speeds in km/h on wide trails and on narrow trails (NaN if too little was skied
     *     there), or empty if too little was skied on wide trails
     */
    public static Optional<double[]> measureTrails(GpxTrack track, GeoReference geo, TerrainMap terrain) {
        Map<TrailType, List<Double>> samples = trailSamples(track, geo, terrain);
        List<Double> wide = samples.get(TrailType.WIDE);
        List<Double> narrow = samples.get(TrailType.NARROW);
        if (wide.size() < MIN_SAMPLES) {
            return Optional.empty();
        }
        return Optional.of(new double[]{median(wide), narrow.size() < MIN_SAMPLES ? Double.NaN : median(narrow)});
    }

    /**
     * Measures the speeds in a race track.
     * @param track the GPX track from the race
     * @param geo where the GPS positions are on the map
     * @param terrain the trails on the map
     * @return the measured speeds, with standard values for what could not be measured
     */
    public static SkiSpeedModel fromRace(GpxTrack track, GeoReference geo, TerrainMap terrain) {
        Map<TrailType, List<Double>> samples = trailSamples(track, geo, terrain);
        SpeedProfile slopes = null;
        if (track.hasElevation()) {
            try {
                slopes = SpeedProfile.fromTrack(track);
            } catch (IllegalArgumentException e) {
                slopes = null;
            }
        }
        List<Double> wide = samples.get(TrailType.WIDE);
        List<Double> narrow = samples.get(TrailType.NARROW);
        if (wide.size() < MIN_SAMPLES) {
            return fromWideSpeed(DEFAULT_WIDE_KMH, DEFAULT_NARROW_SHARE, slopes, slopes != null);
        }
        double wideKmh = median(wide);
        double narrowShare = narrow.size() < MIN_SAMPLES ? DEFAULT_NARROW_SHARE
                : Math.max(0.4, Math.min(1.0, median(narrow) / wideKmh));
        return fromWideSpeed(wideKmh, narrowShare, slopes, true);
    }

    /** The speeds of the pieces of the track, sorted by the kind of trail each piece is on. */
    private static Map<TrailType, List<Double>> trailSamples(GpxTrack track, GeoReference geo, TerrainMap terrain) {
        Map<TrailType, List<Double>> samples = new EnumMap<>(TrailType.class);
        for (TrailType t : TrailType.values()) {
            samples.put(t, new ArrayList<>());
        }
        List<GpxTrack.TrackPoint> pts = track.points();
        int start = 0;
        while (start < pts.size() - 1) {
            int end = start;
            double meters = 0;
            while (end < pts.size() - 1 && seconds(pts.get(start), pts.get(end)) < WINDOW_SECONDS) {
                meters += pts.get(end).distanceTo(pts.get(end + 1));
                end++;
            }
            double secs = seconds(pts.get(start), pts.get(end));
            double kmh = secs > 0 ? meters / secs * 3.6 : 0;
            if (kmh >= STOP_KMH) {
                GpxTrack.TrackPoint mid = pts.get((start + end) / 2);
                MapPoint px = geo.toPixel(mid.lat(), mid.lon());
                samples.get(terrain.trailAt(px.x(), px.y())).add(kmh);
            }
            start = end;
        }
        return samples;
    }

    private static SkiSpeedModel fromWideSpeed(double wideKmh, double narrowShare, SpeedProfile slopes,
                                               boolean fromGpx) {
        Map<TrailType, Double> flat = new EnumMap<>(TrailType.class);
        flat.put(TrailType.WIDE, wideKmh);
        flat.put(TrailType.NARROW, wideKmh * narrowShare);
        flat.put(TrailType.NONE, wideKmh * OFF_TRAIL_SHARE);
        return new SkiSpeedModel(flat, slopes, fromGpx);
    }

    /**
     * @param trail the kind of trail
     * @param grade the slope in percent in the direction of travel, positive uphill
     * @return the speed in km/h
     */
    public double speedKmh(TrailType trail, double grade) {
        double flat = flatKmh.get(trail);
        return slopes == null ? flat : flat * slopes.relativeSpeed(grade);
    }

    /**
     * @param trail the kind of trail
     * @return the speed on flat ground on it, in km/h
     */
    public double flatKmh(TrailType trail) {
        return flatKmh.get(trail);
    }

    /**
     * @return the speed in km/h for each slope group, from 12 % downhill to 12 % uphill in steps of 2 %, or
     *     null if the speed does not depend on the slope; only the shares between them matter
     */
    public double[] slopeGroupSpeeds() {
        return slopes == null ? null : slopes.groupSpeeds();
    }

    /**
     * Makes every speed faster or slower by the same share.
     * @param percent how much faster, for example 20 for 20 % faster
     * @return a new model with the changed speeds
     */
    public SkiSpeedModel boosted(double percent) {
        Map<TrailType, Double> flat = new EnumMap<>(TrailType.class);
        flatKmh.forEach((k, v) -> flat.put(k, v * (1 + percent / 100)));
        SkiSpeedModel boosted = new SkiSpeedModel(flat, slopes, fromGpx);
        boosted.measuredStandard = measuredStandard;
        return boosted;
    }

    /**
     * @param profile how the speed changes on slopes
     * @return a new model with the same flat speeds and that slope profile
     */
    public SkiSpeedModel withSlopes(SpeedProfile profile) {
        SkiSpeedModel withProfile = new SkiSpeedModel(flatKmh, profile, fromGpx);
        withProfile.measuredStandard = measuredStandard;
        return withProfile;
    }

    /**
     * @return true if the speed depends on the slope
     */
    public boolean usesSlopes() {
        return slopes != null;
    }

    /**
     * @return a short text for the player about where the speeds come from
     */
    public String sourceDescription() {
        if (!fromGpx) {
            String name = measuredStandard ? "Standardfart från GPX-banor" : "Standardfart";
            return usesSlopes() ? name + " (med lutning)" : name;
        }
        return usesSlopes() ? "Fart från GPX (spår och lutning)" : "Fart från GPX (spår)";
    }

    @Override
    public String toString() {
        return String.format("SkiSpeedModel[brett %.1f, smalt %.1f, utanför %.1f km/h, %s]",
                flatKmh.get(TrailType.WIDE), flatKmh.get(TrailType.NARROW), flatKmh.get(TrailType.NONE),
                sourceDescription());
    }

    private static double seconds(GpxTrack.TrackPoint a, GpxTrack.TrackPoint b) {
        return (b.time().toEpochMilli() - a.time().toEpochMilli()) / 1000.0;
    }

    private static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }
}

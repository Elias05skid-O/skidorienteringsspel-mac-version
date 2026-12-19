package com.skidorientering.models.gps;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * How fast a skier goes depending on the slope, worked out from a real race track.
 *
 * <p>The track is cut into pieces of about {@value #WINDOW_SECONDS} seconds. For each piece the speed and the
 * slope (height change divided by distance) are measured. The pieces are sorted into slope groups
 * {@value #STEP_PERCENT} % wide, from {@value #MAX_GRADE_PERCENT} % downhill to {@value #MAX_GRADE_PERCENT} %
 * uphill, and the median speed of each group is used. Groups with too few pieces get a value in between their
 * neighbours.</p>
 */
public final class SpeedProfile {
    /** The length of each measured piece of the track. GPS height is too noisy for shorter pieces. */
    static final int WINDOW_SECONDS = 20;
    /** The width of each slope group, in percent. */
    static final int STEP_PERCENT = 2;
    /** Steeper slopes than this count as this steep. */
    static final int MAX_GRADE_PERCENT = 12;
    /** A slope group needs at least this many pieces to be trusted. */
    private static final int MIN_SAMPLES = 3;
    /** Pieces slower than this are stops (at a control, a fall, ...) and are left out. */
    private static final double STOP_KMH = 3.0;
    private static final int GROUPS = 2 * MAX_GRADE_PERCENT / STEP_PERCENT + 1;
    /** In the standard profile, how much slower each percent uphill makes the skier. */
    private static final double STANDARD_UPHILL = 0.1;
    /** In the standard profile, how much faster each percent downhill makes the skier. */
    private static final double STANDARD_DOWNHILL = 0.04;
    /** In the standard profile, the skier is at most this many times faster downhill than on the flat. */
    private static final double STANDARD_DOWNHILL_MAX = 1.5;

    /** Speed in km/h for each slope group, index 0 is the steepest downhill. */
    private final double[] speedKmh;

    private SpeedProfile(double[] speedKmh) {
        this.speedKmh = speedKmh;
    }

    /**
     * A usual profile for skiing on trails, for when it cannot be measured: on a 10 % uphill about half the
     * flat speed, on a 10 % downhill about 40 % faster.
     * @return the profile, with 1 km/h on flat ground (only the share of the flat speed matters)
     */
    public static SpeedProfile standard() {
        double[] speeds = new double[GROUPS];
        for (int i = 0; i < GROUPS; i++) {
            double grade = i * STEP_PERCENT - MAX_GRADE_PERCENT;
            speeds[i] = grade >= 0 ? 1 / (1 + STANDARD_UPHILL * grade)
                    : Math.min(STANDARD_DOWNHILL_MAX, 1 - STANDARD_DOWNHILL * grade);
        }
        return new SpeedProfile(speeds);
    }

    /**
     * Works out the speed profile from a race track.
     * @param track the GPS track
     * @return the profile
     * @throws IllegalArgumentException if the track has no heights or too little movement to measure
     */
    public static SpeedProfile fromTrack(GpxTrack track) {
        if (!track.hasElevation()) {
            throw new IllegalArgumentException("GPX-spåret saknar höjd, så lutningen kan inte mätas");
        }
        List<List<Double>> groups = new ArrayList<>();
        for (int i = 0; i < GROUPS; i++) {
            groups.add(new ArrayList<>());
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
            if (secs > 0 && meters > 10) {
                double kmh = meters / secs * 3.6;
                double rise = pts.get(end).elevation() - pts.get(start).elevation();
                if (kmh >= STOP_KMH && !Double.isNaN(rise)) {
                    double grade = rise / meters * 100;
                    groups.get(groupOf(grade)).add(kmh);
                }
            }
            start = end;
        }
        double[] speeds = new double[GROUPS];
        Arrays.fill(speeds, Double.NaN);
        for (int i = 0; i < GROUPS; i++) {
            if (groups.get(i).size() >= MIN_SAMPLES) {
                speeds[i] = median(groups.get(i));
            }
        }
        fillGaps(speeds);
        return new SpeedProfile(speeds);
    }

    /**
     * @param grade the slope in percent, positive uphill and negative downhill
     * @return the speed in km/h on that slope
     */
    public double speedKmh(double grade) {
        double pos = (clamp(grade) + MAX_GRADE_PERCENT) / STEP_PERCENT;
        int low = (int) Math.floor(pos);
        int high = Math.min(low + 1, GROUPS - 1);
        double t = pos - low;
        return speedKmh[low] * (1 - t) + speedKmh[high] * t;
    }

    /**
     * Useful for the game: multiply the player's normal speed by this to get the speed on a slope.
     * @param grade the slope in percent, positive uphill and negative downhill
     * @return the speed on the slope divided by the speed on flat ground, for example 0.5 on a steep uphill
     */
    public double relativeSpeed(double grade) {
        return speedKmh(grade) / speedKmh(0);
    }

    /**
     * Makes every speed faster or slower by the same share, for example to make the game feel faster than
     * the real race.
     * @param percent how much faster, for example 20 for 20 % faster or -10 for 10 % slower
     * @return a new profile with the changed speeds
     */
    public SpeedProfile boosted(double percent) {
        double factor = 1 + percent / 100;
        return new SpeedProfile(Arrays.stream(speedKmh).map(v -> v * factor).toArray());
    }

    /**
     * @return the speed in km/h for each slope group, from {@value #MAX_GRADE_PERCENT} % downhill to
     *     {@value #MAX_GRADE_PERCENT} % uphill in steps of {@value #STEP_PERCENT} %
     */
    double[] groupSpeeds() {
        return speedKmh.clone();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("SpeedProfile[");
        for (int i = 0; i < GROUPS; i++) {
            sb.append(String.format("%+d%%=%.1f", i * STEP_PERCENT - MAX_GRADE_PERCENT, speedKmh[i]));
            sb.append(i < GROUPS - 1 ? ", " : "]");
        }
        return sb.toString();
    }

    private static int groupOf(double grade) {
        return (int) Math.round((clamp(grade) + MAX_GRADE_PERCENT) / STEP_PERCENT);
    }

    private static double clamp(double grade) {
        return Math.max(-MAX_GRADE_PERCENT, Math.min(MAX_GRADE_PERCENT, grade));
    }

    private static double seconds(GpxTrack.TrackPoint a, GpxTrack.TrackPoint b) {
        return (b.time().toEpochMilli() - a.time().toEpochMilli()) / 1000.0;
    }

    private static double median(List<Double> values) {
        List<Double> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    /** Fills groups without data: between two known groups by a straight line, at the ends with the nearest. */
    private static void fillGaps(double[] v) {
        double[] usual = standard().speedKmh;
        int firstMeasured = -1;
        int previous = -1;
        for (int i = 0; i < v.length; i++) {
            if (Double.isNaN(v[i])) {
                continue;
            }
            if (previous < 0) {
                firstMeasured = i;
            } else {
                for (int j = previous + 1; j < i; j++) {
                    double t = (double) (j - previous) / (i - previous);
                    v[j] = v[previous] * (1 - t) + v[i] * t;
                }
            }
            previous = i;
        }
        if (previous < 0) {
            throw new IllegalArgumentException("GPX-spåret har för lite rörelse för att mäta farten");
        }
        // Slopes steeper than any measured one follow the usual shape from the steepest measured slope.
        for (int i = 0; i < firstMeasured; i++) {
            v[i] = v[firstMeasured] * usual[i] / usual[firstMeasured];
        }
        for (int i = previous + 1; i < v.length; i++) {
            v[i] = v[previous] * usual[i] / usual[previous];
        }
        // Few pieces on steep slopes make the medians uneven: steeper uphill is never faster, and steeper
        // downhill never slower, than a gentler slope.
        int flat = MAX_GRADE_PERCENT / STEP_PERCENT;
        for (int i = flat + 1; i < v.length; i++) {
            v[i] = Math.min(v[i], v[i - 1]);
        }
        for (int i = flat - 1; i >= 0; i--) {
            v[i] = Math.max(v[i], v[i + 1]);
        }
    }
}

package com.skidorientering.models.erg;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The SkiErg's speed averaged over the last {@value #SECONDS} seconds. The monitor's own speed jumps during
 * each pull: high in the middle of the pull and low between pulls, and now and then a reading is plain wrong.
 * The average follows how fast the skier really pulls, so the skier on the map moves evenly.
 *
 * <p>Readings faster than {@value #MAX_METERS_PER_SECOND} m/s (a pace of 1:00 per 500 m, faster than any
 * human on a SkiErg) are errors and are left out.</p>
 */
public final class ErgAverage {
    /** How far back the average reaches, in seconds. */
    static final double SECONDS = 3;
    /** Faster than this, in m/s, is not a real reading. */
    static final double MAX_METERS_PER_SECOND = 500.0 / 60;

    private record Sample(long nanos, double metersPerSecond, double strokesPerMinute) {
    }

    private final Deque<Sample> samples = new ArrayDeque<>();

    /**
     * Adds what the SkiErg says now and returns the average of the last seconds. Call it often and evenly, for
     * example once a frame: each call counts for the time since the call before.
     * @param nowNanos the time now, from {@link System#nanoTime()}
     * @param reading what the SkiErg says now
     * @return the average speed, and the latest stroke rate
     */
    public ErgReading add(long nowNanos, ErgReading reading) {
        double speed = reading.metersPerSecond();
        if (!Double.isFinite(speed) || speed > MAX_METERS_PER_SECOND) {
            // An impossible reading: keep the speed of the reading before.
            speed = samples.isEmpty() ? 0 : samples.peekLast().metersPerSecond();
        }
        samples.addLast(new Sample(nowNanos, Math.max(0, speed), reading.strokesPerMinute()));
        long oldest = nowNanos - (long) (SECONDS * 1e9);
        while (samples.size() > 1 && samples.peekFirst().nanos() < oldest) {
            samples.removeFirst();
        }
        // Each sample counts for the time until the next one, so an uneven frame rate does not matter.
        double weighted = 0;
        double total = 0;
        Sample previous = null;
        for (Sample sample : samples) {
            if (previous != null) {
                double seconds = (sample.nanos() - previous.nanos()) / 1e9;
                weighted += previous.metersPerSecond() * seconds;
                total += seconds;
            }
            previous = sample;
        }
        double average = total > 0 ? weighted / total : samples.peekLast().metersPerSecond();
        return new ErgReading(average < 0.05 ? 0 : average, samples.peekLast().strokesPerMinute());
    }

    /** Forgets the readings so far, for example when the race starts over. */
    public void clear() {
        samples.clear();
    }
}

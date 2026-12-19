package com.skidorientering.models.erg;

/**
 * A stand-in for the SkiErg, for playing without one: every key press is one pull. Like the SkiErg's
 * flywheel, each pull speeds the skier up and the speed then dies away, so the faster the pulls come, the
 * faster the skier goes. About {@value #STEADY_RATE} pulls a minute give {@value #STEADY_SPEED} m/s, a usual
 * SkiErg pace of 2:00 per 500 m.
 */
public final class KeyboardErg implements ErgSource {
    /** A usual stroke rate, in pulls a minute. */
    static final double STEADY_RATE = 40;
    /** The speed at the usual stroke rate, in meters per second. */
    static final double STEADY_SPEED = 4.2;
    /** How quickly the speed dies away without pulls, in seconds. */
    private static final double FADE_SECONDS = 2.5;
    /** How much each pull adds to the speed, in m/s, so that the usual rate gives the usual speed. */
    private static final double PULL = STEADY_SPEED * 60 / (STEADY_RATE * FADE_SECONDS);
    /** Pulls further apart than this, in seconds, do not count for the stroke rate. */
    private static final double MAX_STROKE_SECONDS = 4;

    private double speed;
    private long speedNanos = -1;
    private long lastPullNanos = -1;
    private double strokesPerMinute;

    /**
     * One pull on the handles.
     * @param nowNanos the time now, from {@link System#nanoTime()}
     */
    public void pull(long nowNanos) {
        fade(nowNanos);
        speed += PULL;
        if (lastPullNanos >= 0) {
            double seconds = (nowNanos - lastPullNanos) / 1e9;
            double rate = seconds > 0 && seconds < MAX_STROKE_SECONDS ? 60 / seconds : 0;
            strokesPerMinute = strokesPerMinute == 0 ? rate : strokesPerMinute * 0.5 + rate * 0.5;
        }
        lastPullNanos = nowNanos;
    }

    @Override
    public ErgReading read(long nowNanos) {
        fade(nowNanos);
        boolean stopped = lastPullNanos < 0 || (nowNanos - lastPullNanos) / 1e9 > MAX_STROKE_SECONDS;
        return new ErgReading(speed < 0.05 ? 0 : speed, stopped ? 0 : strokesPerMinute);
    }

    @Override
    public boolean isConnected(long nowNanos) {
        return true;
    }

    @Override
    public void close() {
        // Nothing to stop.
    }

    private void fade(long nowNanos) {
        if (speedNanos >= 0) {
            speed *= Math.exp(-(nowNanos - speedNanos) / 1e9 / FADE_SECONDS);
        }
        speedNanos = nowNanos;
    }
}

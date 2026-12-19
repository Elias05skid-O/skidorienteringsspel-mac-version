package com.skidorientering.models.erg;

/**
 * What the SkiErg (or its stand-in) says right now.
 * @param metersPerSecond how fast the skier pulls, as the SkiErg's own speed in meters per second (a pace of
 *                        2:00 per 500 m is about 4.2 m/s); 0 when not pulling
 * @param strokesPerMinute the stroke rate, or 0 if it is not known
 */
public record ErgReading(double metersPerSecond, double strokesPerMinute) {
    /** Nothing: the skier stands still. */
    public static final ErgReading NONE = new ErgReading(0, 0);

    /**
     * @return the time to pull 500 m at this speed, in seconds, or infinity when not pulling
     */
    public double secondsPer500m() {
        return metersPerSecond > 0 ? 500 / metersPerSecond : Double.POSITIVE_INFINITY;
    }

    /**
     * @return the pace as the SkiErg shows it, such as {@code 2:05}, or {@code –:––} when not pulling
     */
    public String paceText() {
        double seconds = secondsPer500m();
        if (Double.isInfinite(seconds) || seconds >= 600) {
            return "–:––";
        }
        int whole = (int) Math.round(seconds);
        return String.format("%d:%02d", whole / 60, whole % 60);
    }
}

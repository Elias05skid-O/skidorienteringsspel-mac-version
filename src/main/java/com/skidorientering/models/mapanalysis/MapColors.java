package com.skidorientering.models.mapanalysis;

/**
 * Decides which map symbol color a pixel has. The limits are tuned for maps exported from Livelox,
 * where the ski trails are dark green.
 */
public final class MapColors {
    private MapColors() {
    }

    /**
     * The dark green ski trails, and the bright, pure green some maps draw them in (as the JSM sprint in Järpen
     * 2026). Light green vegetation areas are not included: they have much more red and blue.
     */
    static boolean isTrail(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        boolean dark = g > r + 30 && g > b + 10 && r < 140 && g < 190;
        boolean bright = g >= 190 && r < 60 && b < 90;
        return dark || bright;
    }

    /**
     * The purple course overprint, together with the light purple edge pixels where it blends with the map:
     * everything that may hide a trail underneath.
     */
    static boolean isCourseOrEdge(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return isCourse(rgb) || (b >= 170 && r >= 140 && g <= r - 25 && b >= g + 50);
    }

    /**
     * The purple course overprint: the start triangle, the control circles, the finish and the lines between
     * them. Light purple edge pixels, where the purple blends with the map, are not included.
     */
    public static boolean isCourse(int rgb) {
        int r = rgb >> 16 & 0xff;
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return b >= 200 && r >= 110 && r <= 215 && g <= r - 45 && b >= r + 25;
    }
}

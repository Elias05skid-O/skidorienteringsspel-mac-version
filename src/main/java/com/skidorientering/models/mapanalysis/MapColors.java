package com.skidorientering.models.mapanalysis;

import java.awt.image.BufferedImage;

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
     * A trail color with almost as much blue as green: the soft edge of a green trail, but also the blue
     * marsh dashes where they blend with yellow or orange (as on the Norwegian maps from Sjusjøen 2026).
     * Such a pixel counts as trail only next to a clear trail pixel, see {@link #trailMask}.
     */
    static boolean isBluish(int rgb) {
        int g = rgb >> 8 & 0xff;
        int b = rgb & 0xff;
        return b > g * 0.75;
    }

    /**
     * The trails of a map image: the trail colors, where the bluish ones only count next to a clear trail
     * pixel. So the edges of the trails are kept, while marsh dashes are not read as narrow trails.
     */
    static Mask trailMask(BufferedImage map) {
        Mask clear = Mask.fromImage(map, rgb -> isTrail(rgb) && !isBluish(rgb));
        Mask any = Mask.fromImage(map, MapColors::isTrail);
        int w = any.width;
        int h = any.height;
        Mask result = new Mask(w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!any.get(x, y)) {
                    continue;
                }
                boolean keep = clear.get(x, y);
                for (int dy = -1; dy <= 1 && !keep; dy++) {
                    for (int dx = -1; dx <= 1 && !keep; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        keep = nx >= 0 && ny >= 0 && nx < w && ny < h && clear.get(nx, ny);
                    }
                }
                result.set(x, y, keep);
            }
        }
        return result;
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

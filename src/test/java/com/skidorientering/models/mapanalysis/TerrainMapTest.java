package com.skidorientering.models.mapanalysis;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainMapTest {
    private static final Color TRAIL_GREEN = new Color(20, 130, 80);

    @Test
    void thickLinesAreWideAndThinLinesNarrow() {
        BufferedImage img = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 100);
        g.setColor(TRAIL_GREEN);
        g.fillRect(0, 20, 200, 6);   // wide trail, 6 px
        g.fillRect(0, 70, 200, 3);   // narrow trail, 3 px
        g.dispose();

        TerrainMap map = TerrainMap.analyse(img);

        assertEquals(TrailType.WIDE, map.trailAt(100, 22));
        assertEquals(TrailType.WIDE, map.trailAt(100, 28), "3 px beside a wide trail still counts");
        assertEquals(TrailType.NARROW, map.trailAt(100, 71));
        assertEquals(TrailType.NARROW, map.trailAt(100, 74));
        assertEquals(TrailType.NONE, map.trailAt(100, 50));
        assertEquals(TrailType.NONE, map.trailAt(-5, 22), "outside the map");
    }

    @Test
    void aGreenGridIsOpenSkiAreaAsFastAsAWideTrailWhenSkiingFreely() {
        BufferedImage img = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(250, 220, 160));
        g.fillRect(0, 0, 300, 200);
        g.setColor(TRAIL_GREEN);
        // A diagonal grid of 1 px lines, 6 px apart, in a square 100 by 100 at (20, 40) – as at Lugnet in Falun.
        g.setClip(20, 40, 100, 100);
        for (int k = -100; k < 200; k += 6) {
            g.drawLine(20 + k, 40, 120 + k, 140);
            g.drawLine(20 + k, 140, 120 + k, 40);
        }
        g.setClip(null);
        // Trails beside it: a narrow one, and a loop of a wide one.
        g.fillRect(150, 30, 140, 3);
        g.fillRect(160, 80, 120, 6);
        g.fillRect(160, 120, 120, 6);
        g.fillRect(160, 80, 6, 46);
        g.fillRect(274, 80, 6, 46);
        g.dispose();

        TerrainMap map = TerrainMap.analyse(img);

        assertTrue(map.isOpenSkiArea(70, 90), "the middle of the grid");
        assertTrue(map.isOpenSkiArea(25, 45), "near its corner");
        assertEquals(TrailType.WIDE, map.freeSkiingAt(70, 90));
        assertEquals(TrailType.NARROW, map.trailAt(70, 90), "following the trails reads it as before");
        assertFalse(map.isOpenSkiArea(200, 31), "a narrow trail");
        assertFalse(map.isOpenSkiArea(220, 100), "inside a loop of trail");
        assertFalse(map.isOpenSkiArea(200, 170), "open ground");
        assertEquals(TrailType.NONE, map.freeSkiingAt(200, 170));
    }
}

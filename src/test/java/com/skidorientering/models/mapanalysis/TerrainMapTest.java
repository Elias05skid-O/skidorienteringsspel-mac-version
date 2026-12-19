package com.skidorientering.models.mapanalysis;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}

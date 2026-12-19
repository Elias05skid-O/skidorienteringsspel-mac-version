package com.skidorientering.models.gps;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainHeightsTest {
    /** A small tile, 3 × 3 heights: 100 along the north edge, 200 in the middle row, 300 in the south. */
    private static byte[] tile() {
        short[] heights = {100, 100, 100, 200, 200, 200, 300, 300, Short.MIN_VALUE};
        byte[] bytes = new byte[heights.length * 2];
        for (int i = 0; i < heights.length; i++) {
            bytes[2 * i] = (byte) (heights[i] >> 8);
            bytes[2 * i + 1] = (byte) heights[i];
        }
        return bytes;
    }

    private static byte[] zipped(String name, byte[] content) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(name));
            zip.write(content);
        }
        return out.toByteArray();
    }

    private static TerrainHeights heightsWith(String fileName, byte[] content) {
        return new TerrainHeights(name -> name.equals(fileName)
                ? Optional.<InputStream>of(new ByteArrayInputStream(content)) : Optional.empty());
    }

    @Test
    void namesTilesAfterTheirSouthWestCorner() {
        assertEquals("N65E019", TerrainHeights.tileName(65, 19));
        assertEquals("N05E008", TerrainHeights.tileName(5, 8));
    }

    @Test
    void readsHeightsBetweenThePoints() {
        TerrainHeights heights = heightsWith("N65E019.hgt", tile());
        assertEquals(100, heights.heightAt(65.999, 19.2), 1);
        assertEquals(200, heights.heightAt(65.5, 19.5), 1e-9);
        assertEquals(150, heights.heightAt(65.75, 19.25), 1e-9);
        assertEquals(300, heights.heightAt(65.0, 19.9), 1, "an unknown height uses the known neighbour");
    }

    @Test
    void readsZippedTiles() throws IOException {
        TerrainHeights heights = heightsWith("N65E019.zip", zipped("N65E019.hgt", tile()));
        assertEquals(200, heights.heightAt(65.5, 19.5), 1e-9);
    }

    @Test
    void knowsNothingOutsideItsTiles() {
        TerrainHeights heights = heightsWith("N65E019.hgt", tile());
        assertTrue(heights.covers(65.5, 19.5));
        assertFalse(heights.covers(64.5, 19.5));
        assertTrue(Double.isNaN(heights.heightAt(65.5, 20.5)));
    }

    @Test
    void theRealTileCoversTheCourses() {
        TerrainHeights heights = TerrainHeights.standard();
        double h = heights.heightAt(65.575, 19.18);
        assertTrue(h > 350 && h < 500, "Arvidsjaur is about 400 m up, got " + h);
    }
}

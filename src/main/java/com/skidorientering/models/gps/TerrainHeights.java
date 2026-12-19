package com.skidorientering.models.gps;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The height of the ground anywhere, read from a terrain model in SRTM format: files of 1 × 1 degree named
 * after their south-west corner, like {@code N65E019.hgt}, each a square of big-endian 16-bit heights in
 * meters, from the north-west corner row by row. The files may be zipped one by one ({@code N65E019.zip}).
 *
 * <p>The files are looked for first in {@value #RESOURCE_FOLDER} on the classpath (the tiles the courses
 * need, kept small), and then anywhere under the folder {@value #DATA_FOLDER} in the working folder (the whole
 * of Sweden can be put there; it is not built into the game).</p>
 */
public final class TerrainHeights {
    /** Where on the classpath the tiles the courses need are kept. */
    static final String RESOURCE_FOLDER = "/elevation/";
    /** A folder in the working folder where a whole terrain model may be put. */
    static final String DATA_FOLDER = "hojddata";
    /** Heights the terrain model does not know. */
    private static final short VOID = Short.MIN_VALUE;

    /** Opens a tile file by its name, such as {@code N65E019.hgt} or {@code N65E019.zip}. */
    @FunctionalInterface
    interface Source {
        Optional<InputStream> open(String fileName) throws IOException;
    }

    private record Tile(int size, short[] heights) {
    }

    private final Source source;
    /** The tiles read so far; an empty tile is one that could not be found. */
    /** Shared by courses loaded at the same time, so it may be used from several threads. */
    private final Map<String, Optional<Tile>> tiles = new ConcurrentHashMap<>();

    TerrainHeights(Source source) {
        this.source = source;
    }

    /**
     * @return heights from the classpath and from the {@value #DATA_FOLDER} folder
     */
    public static TerrainHeights standard() {
        Path data = Path.of(DATA_FOLDER);
        return new TerrainHeights(name -> {
            InputStream in = TerrainHeights.class.getResourceAsStream(RESOURCE_FOLDER + name);
            if (in != null) {
                return Optional.of(in);
            }
            if (!Files.isDirectory(data)) {
                return Optional.empty();
            }
            try (Stream<Path> files = Files.walk(data)) {
                Optional<Path> found = files.filter(p -> p.getFileName().toString().equalsIgnoreCase(name))
                        .findFirst();
                return found.isPresent() ? Optional.of(Files.newInputStream(found.get())) : Optional.empty();
            }
        });
    }

    /**
     * @param lat latitude in degrees (WGS 84)
     * @param lon longitude in degrees (WGS 84)
     * @return the height above sea level in meters, or NaN if the terrain model does not cover the place
     */
    public double heightAt(double lat, double lon) {
        int south = (int) Math.floor(lat);
        int west = (int) Math.floor(lon);
        Optional<Tile> found = tiles.computeIfAbsent(tileName(south, west), this::load);
        if (found.isEmpty()) {
            return Double.NaN;
        }
        Tile tile = found.get();
        int last = tile.size() - 1;
        double row = (south + 1 - lat) * last;
        double column = (lon - west) * last;
        int r = Math.min((int) Math.floor(row), last - 1);
        int c = Math.min((int) Math.floor(column), last - 1);
        double tr = row - r;
        double tc = column - c;
        double top = mix(height(tile, r, c), height(tile, r, c + 1), tc);
        double bottom = mix(height(tile, r + 1, c), height(tile, r + 1, c + 1), tc);
        return mix(top, bottom, tr);
    }

    /**
     * @param lat latitude in degrees
     * @param lon longitude in degrees
     * @return true if the terrain model covers the place
     */
    public boolean covers(double lat, double lon) {
        return !Double.isNaN(heightAt(lat, lon));
    }

    /**
     * @param south the latitude of the tile's south edge
     * @param west the longitude of the tile's west edge
     * @return the tile's name without file ending, such as {@code N65E019}
     */
    static String tileName(int south, int west) {
        return String.format(Locale.ROOT, "%s%02d%s%03d", south >= 0 ? "N" : "S", Math.abs(south),
                west >= 0 ? "E" : "W", Math.abs(west));
    }

    private Optional<Tile> load(String name) {
        try {
            Optional<InputStream> hgt = source.open(name + ".hgt");
            if (hgt.isPresent()) {
                try (InputStream in = hgt.get()) {
                    return Optional.of(read(in.readAllBytes(), name));
                }
            }
            Optional<InputStream> zip = source.open(name + ".zip");
            if (zip.isPresent()) {
                try (ZipInputStream in = new ZipInputStream(zip.get())) {
                    for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                        if (entry.getName().toLowerCase(Locale.ROOT).endsWith(".hgt")) {
                            return Optional.of(read(in.readAllBytes(), name));
                        }
                    }
                }
            }
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("Kunde inte läsa höjdfilen " + name + ": " + e.getMessage(), e);
        }
    }

    private static Tile read(byte[] bytes, String name) throws IOException {
        int size = (int) Math.round(Math.sqrt(bytes.length / 2.0));
        if (size < 2 || size * size * 2 != bytes.length) {
            throw new IOException(name + " har fel storlek för en höjdfil (" + bytes.length + " byte)");
        }
        short[] heights = new short[size * size];
        for (int i = 0; i < heights.length; i++) {
            heights[i] = (short) (((bytes[2 * i] & 0xff) << 8) | (bytes[2 * i + 1] & 0xff));
        }
        return new Tile(size, heights);
    }

    private static double height(Tile tile, int row, int column) {
        short h = tile.heights()[row * tile.size() + column];
        return h == VOID ? Double.NaN : h;
    }

    /** Linear mix that uses the known value if the other one is unknown. */
    private static double mix(double a, double b, double t) {
        if (Double.isNaN(a)) {
            return b;
        }
        if (Double.isNaN(b)) {
            return a;
        }
        return a * (1 - t) + b * t;
    }
}

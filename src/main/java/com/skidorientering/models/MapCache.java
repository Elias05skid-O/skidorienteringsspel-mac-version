package com.skidorientering.models;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Keeps the map images as the game uses them (made smaller and cut to the course) in a folder in the player's
 * home folder. Some maps are exported very large, and reading and shrinking such an image takes seconds; the
 * saved copy is read in a fraction of that. A saved copy is made again when the map file or the game's way
 * of preparing maps has changed.
 */
final class MapCache {
    private static final Path FOLDER = Path.of(System.getProperty("user.home"), ".skidorienteringsspelet",
            "kartor");
    /** Change this when the saved format or the preparing of maps changes. */
    private static final int VERSION = 1;
    private static final int MAGIC = 0x534b4f31;

    /**
     * A prepared map.
     * @param image the image as the game uses it
     * @param scaledWidth the width of the whole map after it was made smaller, before it was cut
     * @param left how many pixels were cut off the left of the smaller map
     * @param top how many pixels were cut off the top of the smaller map
     */
    record Entry(BufferedImage image, int scaledWidth, int left, int top) {
    }

    private MapCache() {
    }

    /**
     * @param resource the map image on the classpath
     * @return the saved prepared map, or empty if there is none for this version of the map
     */
    static Optional<Entry> read(String resource) {
        Path file = file(resource);
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new InflaterInputStream(Files.newInputStream(file)), 1 << 16))) {
            if (in.readInt() != MAGIC) {
                return Optional.empty();
            }
            int width = in.readInt();
            int height = in.readInt();
            int scaledWidth = in.readInt();
            int left = in.readInt();
            int top = in.readInt();
            if (width <= 0 || height <= 0 || (long) width * height > 200_000_000L) {
                return Optional.empty();
            }
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            byte[] bytes = new byte[1 << 16];
            ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
            int at = 0;
            while (at < pixels.length) {
                int count = Math.min(bytes.length / 4, pixels.length - at);
                in.readFully(bytes, 0, count * 4);
                buffer.clear();
                buffer.asIntBuffer().get(pixels, at, count);
                at += count;
            }
            return Optional.of(new Entry(image, scaledWidth, left, top));
        } catch (IOException | RuntimeException e) {
            System.err.println("Varning: kunde inte läsa den sparade kartan " + file + ": " + e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Saves a prepared map. A failure is only warned about: the map is then prepared again next time.
     * @param resource the map image on the classpath
     * @param entry the prepared map
     */
    static void write(String resource, Entry entry) {
        Path file = file(resource);
        if (file == null) {
            return;
        }
        BufferedImage image = entry.image();
        int width = image.getWidth();
        int height = image.getHeight();
        try {
            Files.createDirectories(FOLDER);
            Path temporary = Files.createTempFile(FOLDER, "karta", ".tmp");
            try {
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(
                        Files.newOutputStream(temporary), new Deflater(Deflater.BEST_SPEED), 1 << 16), 1 << 16))) {
                    out.writeInt(MAGIC);
                    out.writeInt(width);
                    out.writeInt(height);
                    out.writeInt(entry.scaledWidth());
                    out.writeInt(entry.left());
                    out.writeInt(entry.top());
                    int[] row = new int[width];
                    ByteBuffer bytes = ByteBuffer.allocate(width * 4).order(ByteOrder.BIG_ENDIAN);
                    for (int y = 0; y < height; y++) {
                        image.getRGB(0, y, width, 1, row, 0, width);
                        bytes.clear();
                        bytes.asIntBuffer().put(row);
                        out.write(bytes.array(), 0, width * 4);
                    }
                }
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Varning: kunde inte spara kartan " + file + ": " + e.getMessage());
        }
    }

    /**
     * The file for a map: its name follows the map's path and size and the game's way of preparing maps, so a
     * changed map or game gets a new file.
     */
    private static Path file(String resource) {
        long size = size(resource);
        long prepare = size("com/skidorientering/models/CourseCatalog.class");
        if (size < 0) {
            return null;
        }
        String key = VERSION + "|" + resource + "|" + size + "|" + prepare;
        return FOLDER.resolve(UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)) + ".karta");
    }

    private static long size(String resource) {
        URL url = MapCache.class.getClassLoader().getResource(resource);
        if (url == null) {
            return -1;
        }
        try {
            return url.openConnection().getContentLengthLong();
        } catch (IOException e) {
            return -1;
        }
    }
}

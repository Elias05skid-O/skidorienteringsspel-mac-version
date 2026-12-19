package com.skidorientering.models.gps;

import com.skidorientering.models.mapanalysis.MapPoint;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Says where on the map image a GPS position is. Read from the KMZ file that Livelox exports next to the map,
 * which holds the map's corners in latitude and longitude and how much it is turned.
 */
public final class GeoReference {
    private static final double METERS_PER_DEGREE = 6_371_000 * Math.PI / 180;

    private final double centerLat;
    private final double centerLon;
    private final double widthMeters;
    private final double heightMeters;
    private final double rotation;
    private final double metersPerDegreeLon;
    /** The size of the whole map image in pixels, as it is scaled. */
    private final double imageWidth;
    private final double imageHeight;
    /** How many pixels have been cut off the left and top of the image. */
    private final double cropLeft;
    private final double cropTop;

    /**
     * Creates a reference from the corners of the map.
     * @param north latitude of the top edge before the map is turned
     * @param south latitude of the bottom edge
     * @param east longitude of the right edge
     * @param west longitude of the left edge
     * @param rotationDegrees how much the map is turned counterclockwise, in degrees
     * @param imageWidth the width of the map image in pixels
     * @param imageHeight the height of the map image in pixels
     */
    public GeoReference(double north, double south, double east, double west, double rotationDegrees,
                        int imageWidth, int imageHeight) {
        this(north, south, east, west, Math.toRadians(rotationDegrees), imageWidth, imageHeight, 0);
    }

    private GeoReference(double north, double south, double east, double west, double rotation,
                         int imageWidth, int imageHeight, int cropTop) {
        this.centerLat = (north + south) / 2;
        this.centerLon = (east + west) / 2;
        this.metersPerDegreeLon = METERS_PER_DEGREE * Math.cos(Math.toRadians(centerLat));
        this.widthMeters = (east - west) * metersPerDegreeLon;
        this.heightMeters = (north - south) * METERS_PER_DEGREE;
        this.rotation = rotation;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.cropLeft = 0;
        this.cropTop = cropTop;
    }

    /**
     * Reads a KMZ file with a map (a GroundOverlay with a LatLonBox).
     * @param in the KMZ file
     * @return the reference
     * @throws IOException if the file could not be read or has no map position
     */
    public static GeoReference readKmz(InputStream in) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                files.put(e.getName(), zip.readAllBytes());
            }
        }
        byte[] kml = files.entrySet().stream().filter(e -> e.getKey().toLowerCase().endsWith(".kml"))
                .map(Map.Entry::getValue).findFirst()
                .orElseThrow(() -> new IOException("KMZ-filen saknar en .kml-fil"));
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(kml));
            byte[] image = files.get(text(doc, "href", null));
            if (image == null) {
                throw new IOException("KMZ-filen saknar kartbilden");
            }
            int[] size = imageSize(image);
            return new GeoReference(number(doc, "north"), number(doc, "south"), number(doc, "east"),
                    number(doc, "west"), Double.parseDouble(text(doc, "rotation", "0")), size[0], size[1]);
        } catch (ParserConfigurationException | SAXException | NumberFormatException e) {
            throw new IOException("Ogiltig KMZ-fil: " + e.getMessage(), e);
        }
    }

    /**
     * Reads only where the middle of a map in a KMZ file lies, without reading its image.
     * @param in the KMZ file
     * @return {latitude, longitude} of the middle of the map
     * @throws IOException if the file could not be read or has no map position
     */
    public static double[] readKmzCenter(InputStream in) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                if (e.getName().toLowerCase().endsWith(".kml")) {
                    try {
                        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                        factory.setNamespaceAware(true);
                        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                        byte[] kml = zip.readAllBytes();
                        Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(kml));
                        return new double[]{(number(doc, "north") + number(doc, "south")) / 2,
                                (number(doc, "east") + number(doc, "west")) / 2};
                    } catch (ParserConfigurationException | SAXException | NumberFormatException ex) {
                        throw new IOException("Ogiltig KMZ-fil: " + ex.getMessage(), ex);
                    }
                }
            }
        }
        throw new IOException("KMZ-filen saknar en .kml-fil");
    }

    /**
     * @param a {latitude, longitude} in degrees
     * @param b {latitude, longitude} in degrees
     * @return about how many meters apart the two places are
     */
    public static double distanceMeters(double[] a, double[] b) {
        double east = (b[1] - a[1]) * METERS_PER_DEGREE * Math.cos(Math.toRadians((a[0] + b[0]) / 2));
        double north = (b[0] - a[0]) * METERS_PER_DEGREE;
        return Math.hypot(east, north);
    }

    private static double number(Document doc, String tag) throws IOException {
        String value = text(doc, tag, null);
        if (value == null) {
            throw new IOException("KMZ-filen saknar <" + tag + ">");
        }
        return Double.parseDouble(value);
    }

    private static String text(Document doc, String tag, String fallback) {
        NodeList list = doc.getElementsByTagNameNS("*", tag);
        return list.getLength() == 0 ? fallback : list.item(0).getTextContent().trim();
    }

    /** Reads only the image header, not the pixels. */
    private static int[] imageSize(byte[] image) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(image))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new IOException("Kan inte läsa kartbilden i KMZ-filen");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * Adjusts the reference to an image that has been scaled and then cut.
     * @param scale how much the image has been scaled, for example 0.5 when it is half as big
     * @param left how many pixels have been cut off the left edge of the scaled image
     * @param top how many pixels have been cut off the top of the scaled image
     * @return the adjusted reference
     */
    public GeoReference transformed(double scale, double left, double top) {
        return new GeoReference(this, imageWidth * scale, imageHeight * scale, cropLeft * scale + left,
                cropTop * scale + top);
    }

    /** A copy of the reference for an image of another size. */
    private GeoReference(GeoReference other, double imageWidth, double imageHeight, double cropLeft,
                         double cropTop) {
        this.centerLat = other.centerLat;
        this.centerLon = other.centerLon;
        this.metersPerDegreeLon = other.metersPerDegreeLon;
        this.widthMeters = other.widthMeters;
        this.heightMeters = other.heightMeters;
        this.rotation = other.rotation;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
        this.cropLeft = cropLeft;
        this.cropTop = cropTop;
    }

    /**
     * @return the width in pixels of the whole map image, before any cut
     */
    public double imageWidth() {
        return imageWidth;
    }

    /**
     * Adjusts the reference to an image where rows have been cut off at the top, so that its height becomes
     * {@code croppedHeight}. Used when a header bar has been removed from the map.
     * @param croppedHeight the height of the image actually shown
     * @return the adjusted reference
     */
    public GeoReference forImageHeight(int croppedHeight) {
        return new GeoReference(this, imageWidth, imageHeight, cropLeft, Math.max(0, imageHeight - croppedHeight));
    }

    /**
     * @param lat latitude in degrees
     * @param lon longitude in degrees
     * @return where the position is on the map image, in pixels
     */
    public MapPoint toPixel(double lat, double lon) {
        double east = (lon - centerLon) * metersPerDegreeLon;
        double north = (lat - centerLat) * METERS_PER_DEGREE;
        // The image is turned counterclockwise by the rotation, so turn the position back the other way.
        double cos = Math.cos(rotation);
        double sin = Math.sin(rotation);
        double u = east * cos + north * sin;
        double v = -east * sin + north * cos;
        double x = (u / widthMeters + 0.5) * imageWidth - cropLeft;
        double y = (0.5 - v / heightMeters) * imageHeight - cropTop;
        return new MapPoint(x, y);
    }

    /**
     * The opposite of {@link #toPixel}.
     * @param x pixels from the left edge of the image
     * @param y pixels from the top edge of the image
     * @return the latitude and longitude there, in degrees, as {latitude, longitude}
     */
    public double[] toLatLon(double x, double y) {
        double u = ((x + cropLeft) / imageWidth - 0.5) * widthMeters;
        double v = (0.5 - (y + cropTop) / imageHeight) * heightMeters;
        double cos = Math.cos(rotation);
        double sin = Math.sin(rotation);
        double east = u * cos - v * sin;
        double north = u * sin + v * cos;
        return new double[]{centerLat + north / METERS_PER_DEGREE, centerLon + east / metersPerDegreeLon};
    }

    /**
     * @return how many meters one pixel on the map is
     */
    public double metersPerPixel() {
        return widthMeters / imageWidth;
    }
}

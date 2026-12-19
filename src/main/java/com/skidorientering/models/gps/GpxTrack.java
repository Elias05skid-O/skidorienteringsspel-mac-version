package com.skidorientering.models.gps;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * A GPS track read from a GPX file, for example a race exported from Strava or Garmin.
 * Only points with a time are kept, since the time is needed to work out the speed. The height is optional:
 * Livelox leaves it out, while files exported from Strava or Garmin Connect have it.
 * @param points the track points in the order they were recorded
 */
public record GpxTrack(List<TrackPoint> points) {
    private static final double EARTH_RADIUS_M = 6_371_000;

    /**
     * One recorded position.
     * @param lat latitude in degrees
     * @param lon longitude in degrees
     * @param elevation height above sea level in meters, or NaN if the file has no heights
     * @param time when the point was recorded
     */
    public record TrackPoint(double lat, double lon, double elevation, Instant time) {
        /**
         * @param other another point
         * @return the distance along the ground in meters
         */
        public double distanceTo(TrackPoint other) {
            double meanLat = Math.toRadians((lat + other.lat) / 2);
            double dx = Math.toRadians(other.lon - lon) * Math.cos(meanLat);
            double dy = Math.toRadians(other.lat - lat);
            return EARTH_RADIUS_M * Math.hypot(dx, dy);
        }
    }

    /**
     * Creates a track.
     * @param points the track points
     */
    public GpxTrack {
        points = List.copyOf(points);
    }

    /**
     * Reads a GPX file.
     * @param in the file contents
     * @return the track
     * @throws IOException if the file could not be read or is not valid GPX
     */
    public static GpxTrack read(InputStream in) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            NodeList nodes = factory.newDocumentBuilder().parse(in).getElementsByTagNameNS("*", "trkpt");
            List<TrackPoint> points = new ArrayList<>();
            for (int i = 0; i < nodes.getLength(); i++) {
                Element pt = (Element) nodes.item(i);
                String ele = childText(pt, "ele");
                String time = childText(pt, "time");
                if (time == null) {
                    continue;
                }
                points.add(new TrackPoint(Double.parseDouble(pt.getAttribute("lat")),
                        Double.parseDouble(pt.getAttribute("lon")),
                        ele == null ? Double.NaN : Double.parseDouble(ele), Instant.parse(time)));
            }
            return new GpxTrack(points);
        } catch (ParserConfigurationException | SAXException | NumberFormatException | DateTimeParseException e) {
            throw new IOException("Ogiltig GPX-fil: " + e.getMessage(), e);
        }
    }

    private static String childText(Element parent, String name) {
        NodeList list = parent.getElementsByTagNameNS("*", name);
        return list.getLength() == 0 ? null : list.item(0).getTextContent().trim();
    }

    /**
     * Gives the points without a height the height from a terrain model, as for GPX files from Livelox.
     * @param terrain the terrain model
     * @return a track where every point the terrain model covers has a height
     */
    public GpxTrack withHeightsFrom(TerrainHeights terrain) {
        List<TrackPoint> filled = new ArrayList<>(points.size());
        for (TrackPoint p : points) {
            double elevation = Double.isNaN(p.elevation()) ? terrain.heightAt(p.lat(), p.lon()) : p.elevation();
            filled.add(new TrackPoint(p.lat(), p.lon(), elevation, p.time()));
        }
        return new GpxTrack(filled);
    }

    /**
     * @return true if most points have a height, so that slopes can be measured
     */
    public boolean hasElevation() {
        long withHeight = points.stream().filter(p -> !Double.isNaN(p.elevation())).count();
        return !points.isEmpty() && withHeight >= points.size() * 0.9;
    }

    /**
     * @return the length of the track in meters
     */
    public double lengthMeters() {
        double sum = 0;
        for (int i = 1; i < points.size(); i++) {
            sum += points.get(i - 1).distanceTo(points.get(i));
        }
        return sum;
    }

    /**
     * @return the time from the first to the last point in seconds
     */
    public double durationSeconds() {
        if (points.size() < 2) {
            return 0;
        }
        return (points.getLast().time().toEpochMilli() - points.getFirst().time().toEpochMilli()) / 1000.0;
    }
}

package com.skidorientering.models.gps;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedProfileTest {
    private static final double METERS_PER_DEGREE_LAT = 111_195;

    @Test
    void readsGpx() throws IOException {
        String gpx = """
                <?xml version="1.0" encoding="UTF-8"?>
                <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><trkseg>
                  <trkpt lat="65.5810840" lon="19.1639890"><ele>403.8</ele><time>2026-12-01T07:33:56Z</time></trkpt>
                  <trkpt lat="65.5811840" lon="19.1639890"><ele>404.0</ele><time>2026-12-01T07:33:58Z</time></trkpt>
                  <trkpt lat="65.5812840" lon="19.1639890"><time>2026-12-01T07:34:00Z</time></trkpt>
                  <trkpt lat="65.5813840" lon="19.1639890"><ele>404.0</ele></trkpt>
                </trkseg></trk></gpx>
                """;
        GpxTrack track = GpxTrack.read(new ByteArrayInputStream(gpx.getBytes(StandardCharsets.UTF_8)));
        assertEquals(3, track.points().size(), "the point without time is skipped");
        assertTrue(Double.isNaN(track.points().get(2).elevation()), "height is optional");
        assertEquals(22.2, track.lengthMeters(), 0.1);
        assertEquals(4, track.durationSeconds());
        assertFalse(track.hasElevation(), "a third of the points lack height");
    }

    @Test
    void slowerUphillFasterDownhill() {
        // 4 minutes flat at 15 km/h, 4 minutes up 8 % at 7 km/h, 4 minutes down 6 % at 22 km/h
        List<GpxTrack.TrackPoint> pts = new ArrayList<>();
        double[] state = {65.0, 400.0};
        Instant[] time = {Instant.parse("2026-11-28T10:00:00Z")};
        addSection(pts, state, time, 240, 15, 0);
        addSection(pts, state, time, 240, 7, 8);
        addSection(pts, state, time, 240, 22, -6);
        SpeedProfile profile = SpeedProfile.fromTrack(new GpxTrack(pts));

        assertEquals(15, profile.speedKmh(0), 0.5);
        assertEquals(7, profile.speedKmh(8), 0.5);
        assertEquals(22, profile.speedKmh(-6), 0.5);
        assertTrue(profile.speedKmh(4) < 15 && profile.speedKmh(4) > 7, "filled in between");
        assertTrue(profile.speedKmh(30) < 7 && profile.speedKmh(30) > 4, "steeper than measured is slower still");
        assertTrue(profile.speedKmh(-12) >= 22, "steeper downhill is never slower");
        assertEquals(7.0 / 15, profile.relativeSpeed(8), 0.05);
        assertEquals(18, profile.boosted(20).speedKmh(0), 0.6);
    }

    @Test
    void theStandardProfileIsSlowerUphillAndFasterDownhill() {
        SpeedProfile standard = SpeedProfile.standard();
        assertEquals(0.5, standard.relativeSpeed(10), 0.01);
        assertEquals(1.4, standard.relativeSpeed(-10), 0.01);
        assertEquals(1.0, standard.relativeSpeed(0), 1e-9);
    }

    @Test
    void needsHeightsForSlopes() {
        List<GpxTrack.TrackPoint> pts = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            pts.add(new GpxTrack.TrackPoint(65 + i * 0.0001, 19, Double.NaN, Instant.ofEpochSecond(i)));
        }
        assertThrows(IllegalArgumentException.class, () -> SpeedProfile.fromTrack(new GpxTrack(pts)));
    }

    @Test
    void standingStillIsNotEnough() {
        List<GpxTrack.TrackPoint> pts = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            pts.add(new GpxTrack.TrackPoint(65, 19, 400, Instant.ofEpochSecond(i)));
        }
        assertThrows(IllegalArgumentException.class, () -> SpeedProfile.fromTrack(new GpxTrack(pts)));
    }

    /** Adds one point per second going north. */
    private static void addSection(List<GpxTrack.TrackPoint> pts, double[] state, Instant[] time,
                                   int seconds, double kmh, double gradePercent) {
        double metersPerSecond = kmh / 3.6;
        for (int s = 0; s < seconds; s++) {
            pts.add(new GpxTrack.TrackPoint(state[0], 19, state[1], time[0]));
            state[0] += metersPerSecond / METERS_PER_DEGREE_LAT;
            state[1] += metersPerSecond * gradePercent / 100;
            time[0] = time[0].plusSeconds(1);
        }
    }
}

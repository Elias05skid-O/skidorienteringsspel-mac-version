package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkierTest {
    @Test
    void skisRightAtTheGivenSpeed() {
        Skier skier = new Skier(new MapPoint(100, 100));
        // 36 km/h = 10 m/s, 1 meter per pixel, 60 seconds after the speed-up
        for (int i = 0; i < 600; i++) {
            skier.advance(1, 0, 36, 0.1, 1, 10_000, 10_000);
        }
        assertEquals(10, skier.getSpeedKmh() / 3.6, 0.01);
        assertEquals(100, skier.getPosition().y(), 0.001);
        assertTrue(skier.getPosition().x() > 100 + 550 && skier.getPosition().x() < 100 + 600);
        assertEquals(Math.PI / 2, skier.getHeading(), 1e-9);
        assertEquals(60, skier.getRaceSeconds(), 1e-6);
    }

    @Test
    void tailKeepsThirtySeconds() {
        Skier skier = new Skier(new MapPoint(100, 100));
        for (int i = 0; i < 1000; i++) {
            skier.advance(0, -1, 10, 0.1, 1, 10_000, 10_000);
        }
        var tail = skier.getTail();
        double oldest = skier.getRaceSeconds() - tail.getFirst().time();
        assertTrue(oldest <= Skier.TAIL_SECONDS && oldest > Skier.TAIL_SECONDS - 0.5, "tail length " + oldest);
        assertEquals(skier.getPosition(), tail.getLast().position());
    }

    @Test
    void stopsWithoutKeysAndStaysOnTheMap() {
        Skier skier = new Skier(new MapPoint(5, 5));
        for (int i = 0; i < 100; i++) {
            skier.advance(-1, -1, 30, 0.1, 1, 50, 50);
        }
        assertEquals(new MapPoint(0, 0), skier.getPosition());
        for (int i = 0; i < 100; i++) {
            skier.advance(0, 0, 30, 0.1, 1, 50, 50);
        }
        assertEquals(0, skier.getSpeedKmh());
    }

    @Test
    void glidesAtExactlyTheGivenSpeed() {
        Skier skier = new Skier(new com.skidorientering.models.mapanalysis.MapPoint(100, 500));
        // 15 km/h is 500 m in 2 minutes; 1 meter per pixel.
        for (int i = 0; i < 120; i++) {
            skier.glide(0, -1, 15, 1, 1, 1000, 1000);
        }
        org.junit.jupiter.api.Assertions.assertEquals(0, skier.getPosition().y(), 1e-6);
        org.junit.jupiter.api.Assertions.assertEquals(15, skier.getSpeedKmh(), 1e-9);
    }

    @Test
    void gasGivesSpeedAndTheBrakeStopsQuickerThanGliding() {
        Skier gliding = new Skier(new MapPoint(100, 100));
        Skier braking = new Skier(new MapPoint(100, 100));
        for (int i = 0; i < 300; i++) {
            gliding.drive(1, 0, 20, 0, 0.1, 1, 10_000, 10_000);
            braking.drive(1, 0, 20, 0, 0.1, 1, 10_000, 10_000);
        }
        assertEquals(20, gliding.getSpeedKmh(), 0.01);
        // Half gas: the skier glides slowly down towards 10 km/h.
        gliding.drive(0, 0, 10, 0, 1, 1, 10_000, 10_000);
        assertTrue(gliding.getSpeedKmh() > 15, "glides: " + gliding.getSpeedKmh());
        // Full brake and no gas: almost stopped after one second.
        braking.drive(0, 0, 0, 1, 1, 1, 10_000, 10_000);
        assertTrue(braking.getSpeedKmh() < 1.5, "brakes: " + braking.getSpeedKmh());
        // With the stick let go the heading is kept.
        assertEquals(Math.PI / 2, gliding.getHeading(), 1e-9);
    }
}

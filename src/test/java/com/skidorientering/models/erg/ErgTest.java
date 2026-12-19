package com.skidorientering.models.erg;

import org.junit.jupiter.api.Test;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErgTest {
    private static final long SECOND = 1_000_000_000L;

    @Test
    void showsThePaceLikeTheSkiErg() {
        assertEquals("2:00", new ErgReading(500.0 / 120, 0).paceText());
        assertEquals("–:––", ErgReading.NONE.paceText());
    }

    @Test
    void theSkierMovesAsFarAsTheSkiErgSaysWithTheBoostOnTop() {
        double twoMinutes = 500.0 / 120;
        assertEquals(twoMinutes, ErgSettings.STANDARD.mapMetersPerSecond(twoMinutes), 1e-9, "500 m in 2:00");
        assertEquals(500.0 / 60, new ErgSettings(100).mapMetersPerSecond(twoMinutes), 1e-9, "500 m in 1:00");
        assertEquals("1:40", new ErgReading(new ErgSettings(20).mapMetersPerSecond(twoMinutes), 0).paceText());
        assertTrue(new ErgSettings(20).describe().contains("1:40"));
    }

    @Test
    void onlyTheOfferedBoostsCanBeChosen() {
        assertEquals(61, ErgSettings.BOOST_STEPS.size());
        assertEquals(150, ErgSettings.BOOST_STEPS.get(30));
        assertEquals(500.0 / 30, new ErgSettings(300).mapMetersPerSecond(500.0 / 120), 1e-9, "500 m in 0:30");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> new ErgSettings(33));
    }

    @Test
    void pullingAtTheUsualRateGivesTheUsualSpeed() {
        KeyboardErg erg = new KeyboardErg();
        long now = 0;
        long between = Math.round(60 / KeyboardErg.STEADY_RATE * SECOND);
        for (int i = 0; i < 60; i++) {
            erg.pull(now);
            now += between;
        }
        // Average over one stroke.
        double sum = 0;
        for (int i = 0; i < 10; i++) {
            sum += erg.read(now - between + i * between / 10).metersPerSecond();
        }
        assertEquals(KeyboardErg.STEADY_SPEED, sum / 10, 0.4);
        assertEquals(KeyboardErg.STEADY_RATE, erg.read(now).strokesPerMinute(), 1);
    }

    @Test
    void fasterPullsGoFasterAndTheSpeedDiesAway() {
        KeyboardErg slow = new KeyboardErg();
        KeyboardErg fast = new KeyboardErg();
        for (int i = 0; i < 40; i++) {
            slow.pull(i * 2 * SECOND);
            fast.pull(i * SECOND);
        }
        assertTrue(fast.read(40 * SECOND).metersPerSecond() > slow.read(80 * SECOND).metersPerSecond());
        assertEquals(0, fast.read(70 * SECOND).metersPerSecond(), 1e-9, "stopped pulling");
    }

    @Test
    void readsMessagesFromTheHelper() {
        ErgReading r = NetworkErg.parse("speed=4.21 spm=38").orElseThrow();
        assertEquals(4.21, r.metersPerSecond(), 1e-9);
        assertEquals(38, r.strokesPerMinute(), 1e-9);
        assertEquals(3.5, NetworkErg.parse("spm:30;speed:3.5;hr=150").orElseThrow().metersPerSecond(), 1e-9);
        assertTrue(NetworkErg.parse("hello").isEmpty());
        assertTrue(NetworkErg.parse("speed=-1").isEmpty());
    }

    @Test
    void receivesReadingsOverTheNetwork() throws Exception {
        int port;
        try (DatagramSocket free = new DatagramSocket(0, InetAddress.getLoopbackAddress())) {
            port = free.getLocalPort();
        }
        try (NetworkErg erg = NetworkErg.listen(port).orElseThrow();
             DatagramSocket sender = new DatagramSocket()) {
            assertFalse(erg.isConnected(System.nanoTime()));
            byte[] message = "speed=3.9 spm=41".getBytes(StandardCharsets.UTF_8);
            sender.send(new DatagramPacket(message, message.length, InetAddress.getLoopbackAddress(), port));
            long until = System.nanoTime() + 2 * SECOND;
            while (!erg.isConnected(System.nanoTime()) && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertTrue(erg.isConnected(System.nanoTime()));
            assertEquals(3.9, erg.read(System.nanoTime()).metersPerSecond(), 1e-9);
            assertEquals(0, erg.read(System.nanoTime() + 4 * SECOND).metersPerSecond(), 1e-9, "out of date");
        }
    }
}

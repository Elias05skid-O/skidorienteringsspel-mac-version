package com.skidorientering.models.erg;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

/**
 * Readings from a real SkiErg, sent to the game by a small helper program (see {@code tools/skierg/}) as
 * UDP messages to this computer, port {@value #PORT}. A message is text such as
 * {@code speed=4.21 spm=38}: the speed in meters per second and the stroke rate in pulls a minute. The game
 * does not care how the helper talks to the SkiErg (Bluetooth, USB or something else).
 *
 * <p>Readings older than {@value #STALE_SECONDS} seconds count as no pulling.</p>
 */
public final class NetworkErg implements ErgSource {
    /** The UDP port the game listens on. */
    public static final int PORT = 47321;
    /** A reading older than this, in seconds, is out of date. */
    static final double STALE_SECONDS = 3;

    private final DatagramSocket socket;
    private final Thread listener;
    private volatile ErgReading latest = ErgReading.NONE;
    private volatile long latestNanos = -1;

    private NetworkErg(DatagramSocket socket) {
        this.socket = socket;
        this.listener = new Thread(this::listen, "SkiErg");
        listener.setDaemon(true);
        listener.start();
    }

    /**
     * Starts listening for readings, on this computer only.
     * @param port the UDP port
     * @return the source, or empty if the port could not be opened (for example if it is in use)
     */
    public static Optional<NetworkErg> listen(int port) {
        try {
            return Optional.of(new NetworkErg(new DatagramSocket(port, InetAddress.getLoopbackAddress())));
        } catch (SocketException e) {
            System.err.println("Varning: kunde inte lyssna efter SkiErgen på port " + port + ": " + e.getMessage());
            return Optional.empty();
        }
    }

    private void listen() {
        byte[] buffer = new byte[512];
        while (!socket.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (IOException e) {
                return;
            }
            parse(new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8)).ifPresent(r -> {
                latest = r;
                latestNanos = System.nanoTime();
            });
        }
    }

    /**
     * Reads a message such as {@code speed=4.21 spm=38}. The parts may come in any order, separated by
     * spaces, commas or semicolons; unknown parts are left out.
     * @param message the message
     * @return the reading, or empty if the message has no speed
     */
    static Optional<ErgReading> parse(String message) {
        Double speed = null;
        double spm = 0;
        for (String part : message.trim().split("[\\s,;]+")) {
            String[] keyValue = part.split("[=:]", 2);
            if (keyValue.length != 2) {
                continue;
            }
            try {
                double value = Double.parseDouble(keyValue[1]);
                switch (keyValue[0].toLowerCase(Locale.ROOT)) {
                    case "speed" -> speed = value;
                    case "spm" -> spm = value;
                    default -> {
                    }
                }
            } catch (NumberFormatException e) {
                // Not a number: leave the part out.
            }
        }
        if (speed == null || speed < 0 || speed.isNaN()) {
            return Optional.empty();
        }
        return Optional.of(new ErgReading(speed, Math.max(0, spm)));
    }

    @Override
    public ErgReading read(long nowNanos) {
        return isConnected(nowNanos) ? latest : ErgReading.NONE;
    }

    @Override
    public boolean isConnected(long nowNanos) {
        return latestNanos >= 0 && (nowNanos - latestNanos) / 1e9 <= STALE_SECONDS;
    }

    @Override
    public void close() {
        socket.close();
    }
}

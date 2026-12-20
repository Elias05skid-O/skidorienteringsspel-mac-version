package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The skier on a real course map: where they are, which way they are going, how fast, and where they have
 * been during the last {@value #TAIL_SECONDS} seconds (the tail behind the arrow, like in Livelox).
 * Positions are in map pixels and times in race seconds.
 */
public final class Skier {
    /** How long the tail behind the skier is, in race seconds. */
    public static final double TAIL_SECONDS = 30;
    /** How quickly the skier reaches a new speed when skiing, in seconds. */
    private static final double SPEED_UP_SECONDS = 1.5;
    /** How quickly the skier stops when no key is pressed, in seconds. */
    private static final double SLOW_DOWN_SECONDS = 0.6;
    /** With a game controller: how quickly the skier glides to a lower speed with less gas, in seconds. */
    private static final double GLIDE_SECONDS = 2.5;
    /** With a game controller: how quickly the skier stops with the brake fully pressed, in seconds. */
    private static final double BRAKE_SECONDS = 0.35;
    /** A new tail point is saved at most this often, in race seconds. */
    private static final double TAIL_STEP_SECONDS = 0.2;

    /**
     * A place the skier has been.
     * @param position where on the map
     * @param time the race time when the skier was there
     */
    public record TailPoint(MapPoint position, double time) {
    }

    private double x;
    private double y;
    private double heading;
    private double speedKmh;
    private double raceSeconds;
    private final Deque<TailPoint> tail = new ArrayDeque<>();

    /**
     * Puts the skier at the start, facing up on the map.
     * @param start the start position in map pixels
     */
    public Skier(MapPoint start) {
        this(start, 0);
    }

    /**
     * Puts the skier at the start, facing the given way.
     * @param start the start position in map pixels
     * @param heading the direction the skier faces, in radians clockwise from straight up on the map
     */
    public Skier(MapPoint start, double heading) {
        x = start.x();
        y = start.y();
        this.heading = heading;
        tail.add(new TailPoint(start, 0));
    }

    /**
     * Moves the skier forward in time.
     * @param dirX the wanted direction, x part (right is positive), or 0 together with dirY to slow down
     * @param dirY the wanted direction, y part (down is positive)
     * @param targetKmh the speed the skier can hold here, in km/h
     * @param seconds how much race time has passed
     * @param metersPerPixel the map scale
     * @param mapWidth the map width in pixels; the skier cannot leave the map
     * @param mapHeight the map height in pixels
     */
    public void advance(double dirX, double dirY, double targetKmh, double seconds, double metersPerPixel,
                        int mapWidth, int mapHeight) {
        boolean steering = dirX != 0 || dirY != 0;
        if (steering) {
            heading = Math.atan2(dirX, -dirY);
        }
        double pixels = changeSpeed(steering ? targetKmh : 0, seconds, metersPerPixel);
        x = Math.max(0, Math.min(mapWidth - 1, x + Math.sin(heading) * pixels));
        y = Math.max(0, Math.min(mapHeight - 1, y - Math.cos(heading) * pixels));
        passTime(seconds);
    }

    /**
     * Moves the skier as with a game controller: speeds up towards the speed the gas gives, glides slowly down
     * to it with less gas, and stops quicker the harder the brake is pressed.
     * @param dirX the direction, x part (right is positive); 0 together with dirY keeps the heading
     * @param dirY the direction, y part (down is positive)
     * @param targetKmh the speed the gas gives here, in km/h
     * @param brake how hard the brake is pressed, from 0 to 1
     * @param seconds how much race time has passed
     * @param metersPerPixel the map scale
     * @param mapWidth the map width in pixels; the skier cannot leave the map
     * @param mapHeight the map height in pixels
     */
    public void drive(double dirX, double dirY, double targetKmh, double brake, double seconds,
                      double metersPerPixel, int mapWidth, int mapHeight) {
        if (dirX != 0 || dirY != 0) {
            heading = Math.atan2(dirX, -dirY);
        }
        double timeConstant = targetKmh > speedKmh ? SPEED_UP_SECONDS : GLIDE_SECONDS;
        speedKmh += (targetKmh - speedKmh) * (1 - Math.exp(-seconds / timeConstant));
        if (brake > 0) {
            speedKmh *= Math.exp(-seconds * brake / BRAKE_SECONDS);
        }
        if (targetKmh <= 0 && speedKmh < 0.3) {
            speedKmh = 0;
        }
        double pixels = speedKmh / 3.6 * seconds / metersPerPixel;
        x = Math.max(0, Math.min(mapWidth - 1, x + Math.sin(heading) * pixels));
        y = Math.max(0, Math.min(mapHeight - 1, y - Math.cos(heading) * pixels));
        passTime(seconds);
    }

    /**
     * Moves the skier at exactly the given speed, with no speeding up or slowing down, as when the speed
     * comes from a SkiErg.
     * @param dirX the direction, x part (right is positive)
     * @param dirY the direction, y part (down is positive)
     * @param kmh the speed, in km/h; 0 stands still
     * @param seconds how much race time has passed
     * @param metersPerPixel the map scale
     * @param mapWidth the map width in pixels; the skier cannot leave the map
     * @param mapHeight the map height in pixels
     */
    public void glide(double dirX, double dirY, double kmh, double seconds, double metersPerPixel,
                      int mapWidth, int mapHeight) {
        if (dirX != 0 || dirY != 0) {
            heading = Math.atan2(dirX, -dirY);
        }
        speedKmh = Math.max(0, kmh);
        double pixels = speedKmh / 3.6 * seconds / metersPerPixel;
        x = Math.max(0, Math.min(mapWidth - 1, x + Math.sin(heading) * pixels));
        y = Math.max(0, Math.min(mapHeight - 1, y - Math.cos(heading) * pixels));
        passTime(seconds);
    }

    /**
     * Speeds up or slows down towards a speed, without moving; for when something else, like a trail,
     * decides where the skier goes. Call {@link #moveTo} afterwards.
     * @param targetKmh the speed to reach, in km/h; 0 to slow down and stop
     * @param seconds how much race time has passed
     * @param metersPerPixel the map scale
     * @return how far the skier goes at the new speed in that time, in map pixels
     */
    public double changeSpeed(double targetKmh, double seconds, double metersPerPixel) {
        double timeConstant = targetKmh > 0 ? SPEED_UP_SECONDS : SLOW_DOWN_SECONDS;
        speedKmh += (targetKmh - speedKmh) * (1 - Math.exp(-seconds / timeConstant));
        if (targetKmh <= 0 && speedKmh < 0.3) {
            speedKmh = 0;
        }
        return speedKmh / 3.6 * seconds / metersPerPixel;
    }

    /**
     * Sets the speed exactly, without speeding up or slowing down, as when the speed comes from a SkiErg,
     * without moving; call {@link #moveTo} afterwards.
     * @param kmh the speed, in km/h; 0 stands still
     * @param seconds how much race time passes
     * @param metersPerPixel the map scale
     * @return how far the skier goes at that speed in that time, in map pixels
     */
    public double holdSpeed(double kmh, double seconds, double metersPerPixel) {
        speedKmh = Math.max(0, kmh);
        return speedKmh / 3.6 * seconds / metersPerPixel;
    }

    /**
     * Puts the skier at a new place after some race time.
     * @param position where the skier is now, in map pixels
     * @param newHeading the way the skier faces, in radians clockwise from straight up on the map
     * @param seconds how much race time has passed
     */
    public void moveTo(MapPoint position, double newHeading, double seconds) {
        x = position.x();
        y = position.y();
        heading = newHeading;
        passTime(seconds);
    }

    /** Stops the skier at once, as at the end of a trail. */
    public void halt() {
        speedKmh = 0;
    }

    private void passTime(double seconds) {
        raceSeconds += seconds;
        if (raceSeconds - tail.getLast().time() >= TAIL_STEP_SECONDS) {
            tail.addLast(new TailPoint(getPosition(), raceSeconds));
        }
        while (tail.size() > 1 && tail.getFirst().time() < raceSeconds - TAIL_SECONDS) {
            tail.removeFirst();
        }
    }

    /**
     * @return the position in map pixels
     */
    public MapPoint getPosition() {
        return new MapPoint(x, y);
    }

    /**
     * @return the direction the skier faces, in radians clockwise from straight up on the map
     */
    public double getHeading() {
        return heading;
    }

    /**
     * @return the current speed in km/h
     */
    public double getSpeedKmh() {
        return speedKmh;
    }

    /**
     * @return the race time in seconds
     */
    public double getRaceSeconds() {
        return raceSeconds;
    }

    /**
     * @return where the skier has been during the last {@value #TAIL_SECONDS} seconds, oldest first,
     *         ending at the current position
     */
    public List<TailPoint> getTail() {
        List<TailPoint> points = new ArrayList<>(tail);
        points.add(new TailPoint(getPosition(), raceSeconds));
        return points;
    }
}

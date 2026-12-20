package com.skidorientering.views;

import java.awt.geom.Point2D;
import java.util.List;

/**
 * What the race view shows in one frame.
 * @param position the skier's position in map pixels
 * @param heading the direction of the arrow, in radians clockwise from straight up
 * @param tail where the skier has been during the last 30 seconds, oldest first
 * @param raceSeconds the race clock
 * @param speedKmh the current speed
 * @param trail the name of the ground the skier is on, for example "Brett spår"
 * @param grade the slope in percent in the direction of travel, or NaN if it is unknown
 * @param tempo how many times faster than real time the race clock runs
 * @param started false until the player first steers
 * @param punchTimes the race time at each control reached so far, and at the finish last once reached
 * @param finished true once the skier has reached the finish after every control
 * @param notice a message for the player right now, such as "Nästa korsning: höger", or an empty string
 * @param effort how much of the skier's speed is used, in percent from 0 to 100
 * @param erg what the SkiErg says, one line for each thing (split by line breaks), such as
 *            "SkiErg 2:05 /500 m · 38 drag/min", or an empty string when the SkiErg is not used
 * @param boostCharge how far the boost has charged, from 0 to 1 (1 = ready), or NaN when there is no boost
 * @param boosting true while the boost is on
 */
public record RaceStatus(Point2D position, double heading, List<Point2D> tail, double raceSeconds,
                         double speedKmh, String trail, double grade, int tempo, boolean started,
                         List<Double> punchTimes, boolean finished, String notice, int effort,
                         String erg, double boostCharge, boolean boosting) {
}

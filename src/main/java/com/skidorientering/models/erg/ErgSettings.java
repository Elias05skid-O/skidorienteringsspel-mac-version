package com.skidorientering.models.erg;

import java.util.List;

/**
 * What the player chooses before skiing with the SkiErg. On the map the skier moves exactly as far as the
 * SkiErg says, made faster by the boost: at 0 % a pace of 2:00 per 500 m on the SkiErg takes the skier 500 m
 * across the map in 2 minutes, at 100 % in 1 minute.
 * @param boostPercent how much faster than the pulling the skier goes on the map, in percent; one of
 *                     {@link #BOOST_STEPS}
 */
public record ErgSettings(int boostPercent) {
    /** The boosts the player can choose between, in percent. */
    public static final List<Integer> BOOST_STEPS = List.of(0, 5, 10, 15, 20, 25, 30, 40, 50, 60, 70, 80, 90, 100);

    /** The settings at first: the real speed. */
    public static final ErgSettings STANDARD = new ErgSettings(0);

    /**
     * @param boostPercent how much faster than the pulling, in percent
     * @throws IllegalArgumentException if it is not one of {@link #BOOST_STEPS}
     */
    public ErgSettings {
        if (!BOOST_STEPS.contains(boostPercent)) {
            throw new IllegalArgumentException("Ogiltig fartökning: " + boostPercent + " %");
        }
    }

    /**
     * @return how many times faster than the pulling the skier goes on the map
     */
    public double speedFactor() {
        return 1 + boostPercent / 100.0;
    }

    /**
     * @param ergMetersPerSecond the speed on the SkiErg
     * @return the speed on the map, in meters per second
     */
    public double mapMetersPerSecond(double ergMetersPerSecond) {
        return ergMetersPerSecond * speedFactor();
    }

    /**
     * @return a description for the player, such as "+20 %: 2:00 på SkiErgen blir 1:40 /500 m på kartan"
     */
    public String describe() {
        ErgReading twoMinutes = new ErgReading(mapMetersPerSecond(500.0 / 120), 0);
        String speed = boostPercent == 0 ? "Verklig fart" : "+" + boostPercent + " %";
        return speed + ": 2:00 på SkiErgen blir " + twoMinutes.paceText() + " /500 m på kartan";
    }
}

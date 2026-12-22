package com.skidorientering.models;

/**
 * How the skier is steered in the race.
 */
public enum SkiingMode {
    /** The player steers freely and may cut across the terrain between the trails. */
    FREE("Fri åkning", "gena där du vill", 1.0, null),
    /**
     * The skier follows the green trails by itself; the player chooses the way at the junctions. Faster,
     * since the skier never has to slow down to find the way.
     */
    TRAILS("Följ spåren", "välj väg i korsningarna", 1.5,
            "Spåren läses in från kartan, så i vissa korsningar går det inte att svänga än.");

    private final String shortName;
    private final String description;
    private final double speedFactor;
    private final String betaNote;

    SkiingMode(String shortName, String description, double speedFactor, String betaNote) {
        this.shortName = shortName;
        this.description = description;
        this.speedFactor = speedFactor;
        this.betaNote = betaNote;
    }

    /**
     * @return why the mode is still in beta (shown as a BETA tag, with this as its tooltip), or null when it is
     *     finished
     */
    public String getBetaNote() {
        return betaNote;
    }

    /**
     * @return the name shown to the player, such as "Fri åkning – gena där du vill"
     */
    public String getDisplayName() {
        return shortName + " – " + description;
    }

    /**
     * @return a short name, such as "Fri åkning"
     */
    public String getShortName() {
        return shortName;
    }

    /**
     * @return what the mode is about, such as "gena där du vill"
     */
    public String getDescription() {
        return description;
    }

    /**
     * @return how many times faster than the normal speed the skier goes in this mode
     */
    public double getSpeedFactor() {
        return speedFactor;
    }
}

package com.skidorientering.models.mapanalysis;

/**
 * What kind of ground the skier is on.
 */
public enum TrailType {
    /** A wide trail, drawn as a thick green line. */
    WIDE("Brett spår"),
    /** A narrow trail, drawn as a thin or dashed green line. */
    NARROW("Smalt spår"),
    /** Not on any trail. */
    NONE("Utanför spår");

    private final String displayName;

    TrailType(String displayName) {
        this.displayName = displayName;
    }

    /**
     * @return the name shown to the player
     */
    public String getDisplayName() {
        return displayName;
    }
}

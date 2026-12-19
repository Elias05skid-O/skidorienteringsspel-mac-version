package com.skidorientering.models;

/**
 * A competition, such as "Svenska cupen 2026" or "Arvidsjaur 2026", that can have several
 * courses for several classes. A competition held in several places, such as a cup, is split into one
 * part for each place.
 * @param category whether the competition is national or international
 * @param name the competition name or place, for example "Svenska cupen"
 * @param year the year the competition was held
 * @param part which rounds of the competition this part has, for example "#1–#2", or an empty string if the
 *             competition was held in one place
 */
public record CompetitionEvent(CompetitionCategory category, String name, int year, String part) {
    /**
     * Creates a competition held in one place.
     */
    public CompetitionEvent(CompetitionCategory category, String name, int year) {
        this(category, name, year, "");
    }

    /**
     * @param newPart the rounds of the part, for example "#3–#4"
     * @return this competition, but for one of its parts
     */
    public CompetitionEvent withPart(String newPart) {
        return new CompetitionEvent(category, name, year, newPart);
    }

    /**
     * @return the name with the part but without the year, for example "Svenska cupen #1–#2"
     */
    public String title() {
        return part.isEmpty() ? name : name + " " + part;
    }

    /**
     * @return the name shown to the player, for example "Svenska cupen #1–#2 2026"
     */
    public String displayName() {
        return title() + " " + year;
    }
}

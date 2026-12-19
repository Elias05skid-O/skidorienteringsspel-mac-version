package com.skidorientering.models;

/**
 * The kinds of competitions a course can belong to. Each one matches a folder under
 * {@code resources/courses/}.
 */
public enum CompetitionCategory {
    /** Swedish competitions, stored in {@code courses/svenska}. */
    NATIONAL("svenska", "Nationella tävlingar"),
    /** International competitions, stored in {@code courses/internationella}. */
    INTERNATIONAL("internationella", "Internationella tävlingar");

    private final String folderName;
    private final String displayName;

    CompetitionCategory(String folderName, String displayName) {
        this.folderName = folderName;
        this.displayName = displayName;
    }

    /**
     * @return the name of the folder under {@code courses/} that holds this category
     */
    public String getFolderName() {
        return folderName;
    }

    /**
     * @return the name shown to the player
     */
    public String getDisplayName() {
        return displayName;
    }
}

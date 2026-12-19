package com.skidorientering;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * The game's version and where new versions are published, written into {@code app.properties} when the game
 * is built (see pom.xml).
 */
public final class AppInfo {
    private static final Properties PROPERTIES = load();

    private AppInfo() {
    }

    /**
     * @return the version, such as "1.0.0", or "utveckling" when run without being built by Maven
     */
    public static String version() {
        String version = PROPERTIES.getProperty("version", "");
        return version.isBlank() || version.startsWith("${") ? "utveckling" : version;
    }

    /**
     * @return the GitHub repository new versions are published in, such as "user/repo", or "" if none
     */
    public static String updatesRepo() {
        String repo = PROPERTIES.getProperty("updates.repo", "").trim();
        return repo.startsWith("${") ? "" : repo;
    }

    private static Properties load() {
        Properties properties = new Properties();
        try (InputStream in = AppInfo.class.getResourceAsStream("/app.properties")) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException e) {
            System.err.println("Varning: kunde inte läsa app.properties: " + e.getMessage());
        }
        return properties;
    }
}

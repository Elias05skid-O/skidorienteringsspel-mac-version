package com.skidorientering;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UpdateCheckTest {
    private static final String RELEASE = "{\"html_url\": \"https://github.com/user/repo/releases/tag/v1.2.0\","
            + " \"tag_name\": \"v1.2.0\", \"name\": \"Version 1.2.0\"}";

    @Test
    void comparesVersionsNumberByNumber() {
        assertTrue(UpdateCheck.compare("1.10.0", "1.9.2") > 0);
        assertTrue(UpdateCheck.compare("1.0.0", "1.0.1") < 0);
        assertEquals(0, UpdateCheck.compare("1.0", "1.0.0"));
    }

    @Test
    void findsANewerRelease() {
        UpdateCheck.Update update = UpdateCheck.parse(RELEASE, "1.1.5").orElseThrow();
        assertEquals("1.2.0", update.version());
        assertEquals("https://github.com/user/repo/releases/tag/v1.2.0", update.page().toString());
    }

    @Test
    void saysNothingWhenTheGameIsUpToDate() {
        assertTrue(UpdateCheck.parse(RELEASE, "1.2.0").isEmpty());
        assertTrue(UpdateCheck.parse(RELEASE, "2.0.0").isEmpty());
    }
}

package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.CourseLayout;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HandCourseTest {
    @Test
    void readsCourseAndMovesItToTheShownMap() throws IOException {
        List<String> lines = List.of(
                "# en bana",
                "kontrollradie 28",
                "start 100 300   # starten",
                "kontroll 100 200",
                "kontroll 100 200",
                "mål 300 400");
        CourseLayout course = HandCourse.parse(lines, 0.5, 10, 20, "test");
        assertEquals(40, course.start().x(), 1e-9);
        assertEquals(130, course.start().y(), 1e-9);
        assertEquals(2, course.controls().size());
        assertEquals(80, course.controls().getFirst().y(), 1e-9);
        assertEquals(140, course.finish().x(), 1e-9);
        assertEquals(14, course.controlRadius(), 1e-9);
        assertEquals(14 * 1.2, course.finishRadius(), 1e-9);
        assertEquals(0, course.startHeading(), 1e-9);
    }

    @Test
    void refusesIncompleteCourse() {
        assertThrows(IOException.class, () -> HandCourse.parse(List.of("kontrollradie 9", "start 1 2"), 1, 0, 0, "test"));
        assertThrows(IOException.class, () -> HandCourse.parse(List.of("kontroll 1"), 1, 0, 0, "test"));
    }
}

package com.skidorientering.models;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CourseCatalogTest {
    private static final CompetitionCategory NAT = CompetitionCategory.NATIONAL;

    @Test
    void parsesLiveloxFileName() {
        CourseInfo c = CourseCatalog.parse(NAT, "H21",
                "SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29.png", "r.png", "r.kmz").orElseThrow();

        assertEquals(new CompetitionEvent(NAT, "Svenska cupen", 2026), c.event());
        assertEquals("Svenska cupen 2026", c.event().displayName());
        assertEquals("H21", c.className());
        assertEquals("Sprint", c.distanceDisplayName());
        assertEquals("#2", c.round());
        assertEquals(LocalDate.of(2026, 11, 29), c.date());
        assertEquals("Deltävling 2 · 29 november 2026", c.roundAndDateDisplayName());
        assertEquals("r.kmz", c.geoResource());
    }

    @Test
    void liveloxLongDistanceIsShownInFull() {
        CourseInfo c = CourseCatalog.parse(NAT, "D21",
                "SkidO, Svenska cupen, #1, lång, D21 Elit, 2026-11-28.png", "r", null).orElseThrow();
        assertEquals("Långdistans", c.distanceDisplayName());
        assertEquals("D21 Långdistans – Svenska cupen 2026", c.displayName());
    }

    @Test
    void parsesSimpleFileName() {
        CourseInfo c = CourseCatalog.parse(NAT, "H21",
                "H21-långdistans-Arvidsjaur-2026-11-28.png", "r", null).orElseThrow();
        assertEquals(new CompetitionEvent(NAT, "Arvidsjaur", 2026), c.event());
        assertEquals("Långdistans", c.distanceDisplayName());
        assertEquals("28 november 2026", c.roundAndDateDisplayName());
        assertNull(c.geoResource());
    }

    @Test
    void simpleNameMayHaveHyphenInPlace() {
        CourseInfo c = CourseCatalog.parse(NAT, "D21",
                "D21-sprint-Östersund-Frösön-2027-01-05.png", "r", null).orElseThrow();
        assertEquals("Östersund-Frösön", c.event().name());
    }

    @Test
    void ignoresFilesThatAreNotMaps() {
        assertTrue(CourseCatalog.parse(NAT, "H21", "README.md", "r", null).isEmpty());
        assertTrue(CourseCatalog.parse(NAT, "H21", "karta.png", "r", null).isEmpty());
        assertTrue(CourseCatalog.parse(NAT, "H21", "SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-1129.png",
                "r", null).isEmpty());
    }

    @Test
    void groupsCoursesAndFindsKmz(@TempDir Path root) throws IOException {
        create(root, "svenska/H21/SkidO, Svenska cupen, #1, lång, H21 Elit, 2026-11-28.png");
        create(root, "svenska/H21/SkidO, Svenska cupen, #1, lång, H21 Elit, 2026-11-28.kmz");
        create(root, "svenska/H21/SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29.png");
        create(root, "svenska/D21/SkidO, Svenska cupen, #2, sprint, D21 Elit, 2026-11-29.png");
        create(root, "svenska/D21/README.md");
        create(root, "internationella/H21/H21-sprint-Lillehammer-2025-02-01.png");

        CourseCatalog catalog = CourseCatalog.scan(root);

        CompetitionEvent cup = new CompetitionEvent(NAT, "Svenska cupen", 2026, "#1–#2");
        assertEquals(List.of(cup), catalog.events(NAT));
        assertEquals(List.of("H21", "D21"), catalog.classes(cup));
        List<CourseInfo> h21 = catalog.courses(cup, "H21");
        assertEquals(List.of("lång", "sprint"), h21.stream().map(CourseInfo::distance).toList());
        assertEquals("courses/svenska/H21/SkidO, Svenska cupen, #1, lång, H21 Elit, 2026-11-28.kmz",
                h21.get(0).geoResource());
        assertNull(h21.get(1).geoResource());
        assertEquals(1, catalog.events(CompetitionCategory.INTERNATIONAL).size());
    }

    @Test
    void readsYearFoldersAndLiveloxSpellings(@TempDir Path root) throws IOException {
        create(root, "svenska/2025/H21/SkidO, Svenska cupen, #1, sprint + publiktävling, H 21 E, 2025-11-29.png");
        create(root, "svenska/2025/H21/SkidO, Svenska cupen, #1, sprint + publiktävling, H 21 E, 2025-11-29.kmz");
        create(root, "svenska/2026/H21/SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29.png");
        create(root, "svenska/2026/D21/SkidO, Svenska cupen, #2, sprint, D21 Elit, 2026-11-29.png");
        create(root, "svenska/README.md");
        create(root, "gpx/2025/Svenska cupen, #1, sprint, 2025-11-29.gpx");

        CourseCatalog catalog = CourseCatalog.scan(root);

        CompetitionEvent cup2025 = new CompetitionEvent(NAT, "Svenska cupen", 2025, "#1");
        CompetitionEvent cup2026 = new CompetitionEvent(NAT, "Svenska cupen", 2026, "#2");
        assertEquals(2, catalog.events(NAT).size());
        assertTrue(catalog.events(NAT).containsAll(List.of(cup2025, cup2026)));
        CourseInfo sprint2025 = catalog.courses(cup2025, "H21").getFirst();
        assertEquals("sprint", sprint2025.distance());
        assertEquals("H21", sprint2025.className());
        assertEquals("courses/gpx/2025/Svenska cupen, #1, sprint, 2025-11-29.gpx", sprint2025.gpxResource());
        assertTrue(sprint2025.geoResource().endsWith(".kmz"));
        assertEquals(List.of("H21", "D21"), catalog.classes(cup2026));
    }

    @Test
    void splitsACupIntoOnePartForEachPlace(@TempDir Path root) throws IOException {
        createKmz(root, "svenska/2026/H21/SkidO, Svenska cupen, #1, lång, H21 Elit, 2026-11-28", 65.57, 19.18);
        createKmz(root, "svenska/2026/H21/SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29", 65.58, 19.19);
        createKmz(root, "svenska/2026/H21/SkidO, Svenska cupen, #3, lång, H21 Elit, 2026-11-17", 61.07, 14.47);
        createKmz(root, "svenska/2026/H21/SkidO, Svenska cupen, #4, sprint, H21 Elit, 2026-11-18", 61.07, 14.46);
        create(root, "svenska/2025/H21/SkidO, Svenska cupen, #1, sprint, H21 Elit, 2025-11-29.png");

        CourseCatalog catalog = CourseCatalog.scan(root);

        assertEquals(List.of(2026, 2025), catalog.years(NAT));
        assertEquals(List.of("Svenska cupen #1–#2", "Svenska cupen #3–#4"),
                catalog.events(NAT, 2026).stream().map(CompetitionEvent::title).toList());
        assertEquals(2, catalog.courses(catalog.events(NAT, 2026).getLast()).size());
        assertEquals("Svenska cupen #1 2025", catalog.events(NAT, 2025).getFirst().displayName());
    }

    @Test
    void parsesGpxFileName() {
        CourseCatalog.GpxName gpx = CourseCatalog.parseGpxName("Svenska cupen, #1, lång, 2026-11-28.gpx").orElseThrow();
        assertEquals(new CourseCatalog.GpxName("Svenska cupen", "#1", "lång", LocalDate.of(2026, 11, 28)), gpx);
        assertTrue(CourseCatalog.parseGpxName("SkidO, Svenska cupen, #1, lång, 2026-11-28.gpx").isPresent());
        assertTrue(CourseCatalog.parseGpxName("Svenska cupen, lång, 2026-11-28.gpx").isPresent());
        assertTrue(CourseCatalog.parseGpxName("Svenska cupen, #1, lång, 28 nov.gpx").isEmpty());
        assertTrue(CourseCatalog.parseGpxName("pass.gpx").isEmpty());
    }

    @Test
    void attachesGpxToEveryClassOfTheRace(@TempDir Path root) throws IOException {
        create(root, "svenska/H21/SkidO, Svenska cupen, #1, lång, H21 Elit, 2026-11-28.png");
        create(root, "svenska/D21/SkidO, Svenska cupen, #1, lång, D21 Elit, 2026-11-28.png");
        create(root, "svenska/H21/SkidO, Svenska cupen, #2, sprint, H21 Elit, 2026-11-29.png");
        create(root, "gpx/svenska cupen, #1, långdistans, 2026-11-28.gpx");
        create(root, "gpx/README.md");

        CourseCatalog catalog = CourseCatalog.scan(root);

        for (CourseInfo c : catalog.getCourses()) {
            if (c.distance().equals("lång")) {
                assertEquals("courses/gpx/svenska cupen, #1, långdistans, 2026-11-28.gpx", c.gpxResource());
            } else {
                assertNull(c.gpxResource());
            }
        }
        assertEquals(List.of("H21", "D21"), catalog.allClasses());
    }

    @Test
    void measuresDarkHeaderBar() {
        BufferedImage img = new BufferedImage(100, 200, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 200; y++) {
            for (int x = 0; x < 100; x++) {
                boolean logo = y < 30 && x > 10 && x < 40;
                img.setRGB(x, y, y < 30 && !logo ? 0x3c3c3c : 0xffffff);
            }
        }
        assertEquals(30, CourseCatalog.headerHeight(img));
    }

    @Test
    void findsTheMapsPackagedWithTheGame() throws IOException {
        CourseCatalog catalog = CourseCatalog.loadFromClasspath();
        assertFalse(catalog.getCourses().isEmpty());
        for (CourseInfo course : catalog.getCourses()) {
            BufferedImage map = CourseCatalog.loadImage(course);
            assertTrue(map.getWidth() > 0, course.imageResource());
            assertEquals(0, CourseCatalog.headerHeight(map), "header should be removed: " + course.imageResource());
        }
    }

    /** A map image and a KMZ file with only the map's position. */
    private static void createKmz(Path root, String name, double lat, double lon) throws IOException {
        create(root, name + ".png");
        String kml = "<kml><GroundOverlay><LatLonBox><north>" + (lat + 0.01) + "</north><south>" + (lat - 0.01)
                + "</south><east>" + (lon + 0.02) + "</east><west>" + (lon - 0.02) + "</west></LatLonBox>"
                + "</GroundOverlay></kml>";
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(root.resolve(name + ".kmz")))) {
            zip.putNextEntry(new ZipEntry("doc.kml"));
            zip.write(kml.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void create(Path root, String relative) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.createFile(file);
    }
}

package com.skidorientering.export;

import com.skidorientering.models.CourseCatalog;
import com.skidorientering.models.CourseInfo;
import com.skidorientering.models.gps.GpxTrack;
import com.skidorientering.models.gps.SkiSpeedModel;
import com.skidorientering.models.mapanalysis.TerrainMap;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Measures the standard speeds for courses without a GPX track: the speed on flat wide and narrow trails in
 * every GPX track, as a mean for each distance and for all distances. The result is saved in
 * {@value SkiSpeedModel#STANDARD_SPEEDS} under {@code src/main/resources}, where the game reads it.
 *
 * <p>Run it after adding GPX files (the web export script does):</p>
 * <pre>java -cp target/classes com.skidorientering.export.StandardSpeeds [src/main/resources]</pre>
 */
public final class StandardSpeeds {
    private StandardSpeeds() {
    }

    /**
     * @param args the resources folder to write to, default {@code src/main/resources}
     * @throws IOException if the file could not be written
     */
    public static void main(String[] args) throws IOException {
        Path resources = Path.of(args.length > 0 ? args[0] : "src/main/resources");
        // One GPX track can belong to several classes' maps: measure it on each and count it once.
        Map<String, List<double[]>> byTrack = new TreeMap<>();
        Map<String, String> distanceOfTrack = new TreeMap<>();
        for (CourseInfo course : CourseCatalog.loadFromClasspath().getCourses()) {
            if (course.gpxResource() == null) {
                continue;
            }
            CourseCatalog.MapImage map = CourseCatalog.loadMap(course);
            Optional<GpxTrack> track = CourseCatalog.loadTrack(course);
            if (map.geo() == null || track.isEmpty()) {
                continue;
            }
            TerrainMap terrain = TerrainMap.analyse(map.image());
            Optional<double[]> measured = SkiSpeedModel.measureTrails(track.get(), map.geo(), terrain);
            if (measured.isEmpty()) {
                System.out.println(course.displayName() + ": för lite brett spår i GPX-spåret, räknas inte");
                continue;
            }
            System.out.printf(Locale.ROOT, "%s: brett %.1f, smalt %.1f km/h%n", course.displayName(),
                    measured.get()[0], measured.get()[1]);
            byTrack.computeIfAbsent(course.gpxResource(), k -> new ArrayList<>()).add(measured.get());
            distanceOfTrack.put(course.gpxResource(), course.distance().toLowerCase(Locale.ROOT));
        }
        Map<String, List<double[]>> byDistance = new TreeMap<>();
        byTrack.forEach((gpx, values) -> {
            double[] mean = {mean(values, 0), mean(values, 1)};
            byDistance.computeIfAbsent(distanceOfTrack.get(gpx), k -> new ArrayList<>()).add(mean);
            byDistance.computeIfAbsent(SkiSpeedModel.ALL_DISTANCES, k -> new ArrayList<>()).add(mean);
        });

        StringBuilder out = new StringBuilder();
        out.append("# Standardfart för banor utan GPX-fil: medelvärdet av farten på plant brett och smalt spår\n");
        out.append("# i GPX-spåren med samma distans (alla = alla distanser), i km/h.\n");
        out.append("# Skapas av com.skidorientering.export.StandardSpeeds (körs av tools/webb/exportera.sh).\n");
        byDistance.forEach((distance, values) -> {
            out.append(String.format(Locale.ROOT, "# %s: %d GPX-spår%n", distance, values.size()));
            out.append(String.format(Locale.ROOT, "%s.wide=%.2f%n", distance, mean(values, 0)));
            double narrow = mean(values, 1);
            if (!Double.isNaN(narrow)) {
                out.append(String.format(Locale.ROOT, "%s.narrow=%.2f%n", distance, narrow));
            }
        });
        Path file = resources.resolve(SkiSpeedModel.STANDARD_SPEEDS);
        Files.createDirectories(file.getParent());
        Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
        System.out.println("Sparade " + file);
        System.out.print(out);
    }

    /** The mean of one column, leaving out NaN; NaN if all are NaN. */
    private static double mean(List<double[]> values, int column) {
        return values.stream().mapToDouble(v -> v[column]).filter(v -> !Double.isNaN(v)).average()
                .orElse(Double.NaN);
    }
}

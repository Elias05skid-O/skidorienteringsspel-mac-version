package com.skidorientering.models.mapanalysis;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads the numbers printed next to the control circles, such as {@code 5}, {@code 8-58} or {@code 7/14-57}:
 * the control is the 5th, the 8th, or both the 7th and the 14th on the course (the number after the dash is
 * the control's code). The digits are compared with digits drawn by the game itself.
 *
 * <p>The numbers only help to choose between courses that use the same legs, so a number read wrong now
 * and then does little harm.</p>
 */
final class ControlNumbers {
    /** The size of the grid a glyph is compared on. */
    private static final int GRID_W = 10;
    private static final int GRID_H = 14;
    /** Digits are about this high compared with the control radius. */
    private static final double MIN_DIGIT_HEIGHT = 0.7;
    private static final double MAX_DIGIT_HEIGHT = 2.4;
    /** A glyph that differs more than this share of the grid from every digit is not a digit. */
    private static final double MAX_DIFFERENCE = 0.3;
    /** A number further from its circle's ring than this, compared with the radius, is not its number. */
    private static final double MAX_LABEL_DISTANCE = 4;
    /** Half the width of a leg line, compared with the control radius. */
    private static final double LEG_HALF_WIDTH = 0.1;
    private static final char[] DIGITS = "0123456789".toCharArray();
    private static final float[][][] TEMPLATES = templates();

    /** A connected group of purple pixels. */
    private record Blob(int x0, int y0, int x1, int y1, List<int[]> pixels) {
        int width() {
            return x1 - x0 + 1;
        }

        int height() {
            return y1 - y0 + 1;
        }

        double centerY() {
            return (y0 + y1) / 2.0;
        }
    }

    /** One glyph that has been read. */
    private record Glyph(Blob blob, char symbol) {
    }

    private ControlNumbers() {
    }

    /**
     * Reads the numbers next to the circles.
     * @param purple the course color on the map
     * @param circles the circles, each as {x, y, radius}
     * @param legs the leg lines, each as {x1, y1, x2, y2}; they are left out, since a number that touches
     *             a leg would otherwise look like one big shape
     * @return for each circle index that has a number, the course positions it is taken at, smallest first
     */
    static Map<Integer, List<Integer>> read(Mask purple, List<double[]> circles, List<double[]> legs) {
        if (circles.isEmpty()) {
            return Map.of();
        }
        double radius = circles.stream().mapToDouble(c -> c[2]).average().orElseThrow();
        List<Glyph> glyphs = new ArrayList<>();
        for (Blob blob : blobs(purple, circles, legs, radius)) {
            char symbol = classify(blob, radius);
            if (symbol != 0) {
                glyphs.add(new Glyph(blob, symbol));
            }
        }
        Map<Integer, List<Integer>> numbers = new HashMap<>();
        for (List<Glyph> label : labels(glyphs)) {
            List<Integer> positions = positions(label);
            if (positions.isEmpty()) {
                continue;
            }
            int circle = nearestCircle(label, circles);
            if (circle >= 0) {
                numbers.computeIfAbsent(circle, k -> new ArrayList<>()).addAll(positions);
            }
        }
        numbers.values().forEach(list -> list.sort(Comparator.naturalOrder()));
        return numbers;
    }

    /** The groups of purple pixels that are not part of a circle and small enough to be a character. */
    private static List<Blob> blobs(Mask purple, List<double[]> circles, List<double[]> legs, double radius) {
        int w = purple.width;
        int h = purple.height;
        boolean[] text = new boolean[w * h];
        // Only look near the circles, and leave out the rings themselves.
        double ring = Math.max(2.5, radius * 0.2);
        double reach = radius * (2 + MAX_LABEL_DISTANCE + MAX_DIGIT_HEIGHT);
        for (double[] c : circles) {
            int x0 = (int) Math.max(0, c[0] - reach);
            int x1 = (int) Math.min(w - 1, c[0] + reach);
            int y0 = (int) Math.max(0, c[1] - reach);
            int y1 = (int) Math.min(h - 1, c[1] + reach);
            for (int y = y0; y <= y1; y++) {
                for (int x = x0; x <= x1; x++) {
                    if (purple.get(x, y)) {
                        text[y * w + x] = true;
                    }
                }
            }
        }
        for (double[] c : circles) {
            int r = (int) Math.ceil(c[2] + ring);
            for (int y = (int) c[1] - r; y <= c[1] + r; y++) {
                for (int x = (int) c[0] - r; x <= c[0] + r; x++) {
                    if (x >= 0 && y >= 0 && x < w && y < h
                            && Math.abs(Math.hypot(x - c[0], y - c[1]) - c[2]) <= ring) {
                        text[y * w + x] = false;
                    }
                }
            }
        }
        double line = Math.max(2, radius * LEG_HALF_WIDTH) + 0.5;
        for (double[] leg : legs) {
            double length = Math.hypot(leg[2] - leg[0], leg[3] - leg[1]);
            for (double d = 0; d <= length; d += 0.5) {
                double cx = leg[0] + (leg[2] - leg[0]) * d / length;
                double cy = leg[1] + (leg[3] - leg[1]) * d / length;
                for (int y = (int) Math.floor(cy - line); y <= cy + line; y++) {
                    for (int x = (int) Math.floor(cx - line); x <= cx + line; x++) {
                        if (x >= 0 && y >= 0 && x < w && y < h && Math.hypot(x - cx, y - cy) <= line) {
                            text[y * w + x] = false;
                        }
                    }
                }
            }
        }
        List<Blob> blobs = new ArrayList<>();
        boolean[] seen = new boolean[w * h];
        int maxSize = (int) Math.ceil(radius * MAX_DIGIT_HEIGHT * 1.2);
        int[] queue = new int[w * h];
        for (int start = 0; start < text.length; start++) {
            if (!text[start] || seen[start]) {
                continue;
            }
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            int x0 = Integer.MAX_VALUE;
            int y0 = Integer.MAX_VALUE;
            int x1 = -1;
            int y1 = -1;
            List<int[]> pixels = new ArrayList<>();
            while (head < tail) {
                int i = queue[head++];
                int x = i % w;
                int y = i / w;
                pixels.add(new int[]{x, y});
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx >= 0 && ny >= 0 && nx < w && ny < h) {
                            int j = ny * w + nx;
                            if (text[j] && !seen[j]) {
                                seen[j] = true;
                                queue[tail++] = j;
                            }
                        }
                    }
                }
            }
            if (x1 - x0 < maxSize && y1 - y0 < maxSize) {
                blobs.add(new Blob(x0, y0, x1, y1, pixels));
            }
        }
        return blobs;
    }

    /**
     * @return the character the blob is: a digit, '/' or '-', or 0 if it is none of them
     */
    private static char classify(Blob blob, double radius) {
        int w = blob.width();
        int h = blob.height();
        if (h < radius * 0.35 && w >= radius * 0.25 && w <= radius * 1.2 && w >= h * 1.8) {
            return '-';
        }
        if (h < radius * MIN_DIGIT_HEIGHT || h > radius * MAX_DIGIT_HEIGHT || w > h * 1.1) {
            return 0;
        }
        if (w < h * 0.5) {
            return slant(blob) > 0.45 ? '/' : '1';
        }
        float[][] grid = grid(blob);
        char best = 0;
        double bestDifference = Double.MAX_VALUE;
        for (int d = 0; d < DIGITS.length; d++) {
            if (DIGITS[d] == '1') {
                continue;
            }
            double difference = difference(grid, TEMPLATES[d]);
            if (difference < bestDifference) {
                bestDifference = difference;
                best = DIGITS[d];
            }
        }
        if (bestDifference > MAX_DIFFERENCE * GRID_W * GRID_H) {
            // A '/' leans so much that it is as wide as a digit.
            return slant(blob) > 0.45 ? '/' : 0;
        }
        return best;
    }

    /** How far the top of the blob lies to the right of its bottom, compared with its width. */
    private static double slant(Blob blob) {
        double top = 0;
        int topCount = 0;
        double bottom = 0;
        int bottomCount = 0;
        int quarter = Math.max(1, blob.height() / 4);
        for (int[] p : blob.pixels()) {
            if (p[1] < blob.y0() + quarter) {
                top += p[0];
                topCount++;
            } else if (p[1] > blob.y1() - quarter) {
                bottom += p[0];
                bottomCount++;
            }
        }
        if (topCount == 0 || bottomCount == 0) {
            return 0;
        }
        return (top / topCount - bottom / bottomCount) / blob.width();
    }

    /** How much of each grid cell the blob covers, with the blob stretched to fill the grid. */
    private static float[][] grid(Blob blob) {
        float[][] grid = new float[GRID_H][GRID_W];
        double cellW = blob.width() / (double) GRID_W;
        double cellH = blob.height() / (double) GRID_H;
        for (int[] p : blob.pixels()) {
            int gx = Math.min(GRID_W - 1, (int) ((p[0] - blob.x0()) / cellW));
            int gy = Math.min(GRID_H - 1, (int) ((p[1] - blob.y0()) / cellH));
            grid[gy][gx]++;
        }
        double cell = cellW * cellH;
        for (float[] row : grid) {
            for (int x = 0; x < row.length; x++) {
                row[x] = (float) Math.min(1, row[x] / cell);
            }
        }
        return grid;
    }

    private static double difference(float[][] a, float[][] b) {
        double sum = 0;
        for (int y = 0; y < GRID_H; y++) {
            for (int x = 0; x < GRID_W; x++) {
                sum += Math.abs(a[y][x] - b[y][x]);
            }
        }
        return sum;
    }

    /** The digits drawn with the font maps are usually printed in, each stretched to fill the grid. */
    private static float[][][] templates() {
        String family = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getAvailableFontFamilyNames()).contains("Arial") ? "Arial" : Font.SANS_SERIF;
        Font font = new Font(family, Font.PLAIN, 120);
        float[][][] templates = new float[DIGITS.length][][];
        for (int d = 0; d < DIGITS.length; d++) {
            BufferedImage image = new BufferedImage(160, 160, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            g.setFont(font);
            g.drawString(String.valueOf(DIGITS[d]), 20, 140);
            g.dispose();
            List<int[]> pixels = new ArrayList<>();
            int x0 = Integer.MAX_VALUE;
            int y0 = Integer.MAX_VALUE;
            int x1 = -1;
            int y1 = -1;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    if ((image.getRGB(x, y) & 0xff) > 128) {
                        pixels.add(new int[]{x, y});
                        x0 = Math.min(x0, x);
                        y0 = Math.min(y0, y);
                        x1 = Math.max(x1, x);
                        y1 = Math.max(y1, y);
                    }
                }
            }
            templates[d] = grid(new Blob(x0, y0, x1, y1, pixels));
        }
        return templates;
    }

    /**
     * Groups the glyphs into labels: characters next to each other on a line. A dash is much lower than a
     * digit, so it belongs to a label if it lies at the middle height of the digits before it.
     */
    private static List<List<Glyph>> labels(List<Glyph> glyphs) {
        List<Glyph> sorted = new ArrayList<>(glyphs);
        sorted.sort(Comparator.comparingInt(g -> g.blob().x0()));
        List<List<Glyph>> labels = new ArrayList<>();
        for (Glyph glyph : sorted) {
            Blob b = glyph.blob();
            List<Glyph> joined = null;
            for (List<Glyph> label : labels) {
                Blob digit = label.stream().filter(g -> g.symbol() != '-').findFirst().orElseThrow().blob();
                Blob last = label.getLast().blob();
                double height = digit.height();
                boolean sameLine = Math.abs(digit.centerY() - b.centerY()) < height * 0.3
                        && (glyph.symbol() == '-' || (b.height() < height * 1.4 && height < b.height() * 1.4));
                if (sameLine && b.x0() - last.x1() < height * 0.6 && b.x0() > last.x0()) {
                    joined = label;
                    break;
                }
            }
            if (joined == null) {
                if (glyph.symbol() == '-') {
                    continue;
                }
                joined = new ArrayList<>();
                labels.add(joined);
            }
            joined.add(glyph);
        }
        return labels;
    }

    /**
     * The course positions a label gives: {@code 5} → [5], {@code 8-58} → [8], {@code 7/14-57} → [7, 14].
     */
    private static List<Integer> positions(List<Glyph> label) {
        StringBuilder text = new StringBuilder();
        for (Glyph g : label) {
            text.append(g.symbol());
        }
        String order = text.toString().split("-", -1)[0];
        List<Integer> positions = new ArrayList<>();
        for (String part : order.split("/")) {
            if (!part.isEmpty() && part.length() <= 2 && part.charAt(0) != '0') {
                positions.add(Integer.parseInt(part));
            }
        }
        return positions;
    }

    /** The circle whose ring is nearest the label, or -1 if none is near enough. */
    private static int nearestCircle(List<Glyph> label, List<double[]> circles) {
        int x0 = label.stream().mapToInt(g -> g.blob().x0()).min().orElseThrow();
        int x1 = label.stream().mapToInt(g -> g.blob().x1()).max().orElseThrow();
        int y0 = label.stream().mapToInt(g -> g.blob().y0()).min().orElseThrow();
        int y1 = label.stream().mapToInt(g -> g.blob().y1()).max().orElseThrow();
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < circles.size(); i++) {
            double[] c = circles.get(i);
            double dx = Math.max(0, Math.max(x0 - c[0], c[0] - x1));
            double dy = Math.max(0, Math.max(y0 - c[1], c[1] - y1));
            double distance = Math.hypot(dx, dy) - c[2];
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        double radius = circles.get(Math.max(0, best))[2];
        return bestDistance <= radius * MAX_LABEL_DISTANCE ? best : -1;
    }
}

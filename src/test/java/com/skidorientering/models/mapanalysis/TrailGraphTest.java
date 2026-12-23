package com.skidorientering.models.mapanalysis;

import org.junit.jupiter.api.Test;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrailGraphTest {
    private static final Color TRAIL_GREEN = new Color(20, 130, 80);

    private static TrailGraph draw(Consumer<Graphics2D> trails) {
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.setColor(TRAIL_GREEN);
        g.setStroke(new BasicStroke(5));
        trails.accept(g);
        g.dispose();
        return TrailGraph.fromLines(TrailLines.fromImage(img));
    }

    /** The nodes that can be reached from the node nearest to a point. */
    private static Set<Integer> reachable(TrailGraph graph, MapPoint from) {
        int start = graph.edge(graph.nearest(from).edge()).from();
        Set<Integer> seen = new HashSet<>(List.of(start));
        ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(start));
        while (!queue.isEmpty()) {
            int node = queue.poll();
            for (int e : graph.edgesAt(node)) {
                int other = graph.edge(e).from() == node ? graph.edge(e).to() : graph.edge(e).from();
                if (seen.add(other)) {
                    queue.add(other);
                }
            }
        }
        return seen;
    }

    private static boolean connected(TrailGraph graph, MapPoint a, MapPoint b) {
        return reachable(graph, a).contains(graph.edge(graph.nearest(b).edge()).from());
    }

    @Test
    void aCrossingIsOneJunctionWithFourWays() {
        TrailGraph graph = draw(g -> {
            g.drawLine(100, 0, 100, 199);
            g.drawLine(0, 100, 199, 100);
        });
        int junctions = 0;
        for (int node = 0; node < graph.nodeCount(); node++) {
            if (graph.edgesAt(node).size() >= 3) {
                junctions++;
                assertEquals(4, graph.edgesAt(node).size());
                assertTrue(graph.node(node).distanceTo(new MapPoint(100, 100)) < 4, "at " + graph.node(node));
            }
        }
        assertEquals(1, junctions);
    }

    @Test
    void aTrailThatStopsShortOfAnotherIsJoinedToIt() {
        TrailGraph graph = draw(g -> {
            g.drawLine(0, 100, 199, 100);
            g.drawLine(100, 115, 100, 199);
        });
        assertTrue(connected(graph, new MapPoint(100, 190), new MapPoint(10, 100)));
    }

    @Test
    void aDashedTrailIsOneTrail() {
        TrailGraph graph = draw(g -> {
            for (int y = 5; y < 195; y += 20) {
                g.drawLine(100, y, 100, y + 11);
            }
        });
        assertTrue(connected(graph, new MapPoint(100, 8), new MapPoint(100, 190)));
    }

    @Test
    void aPieceOfTrailCutOffBesideAnotherIsJoinedToIt() {
        // A short piece beside the trail, as when a control circle hides where it meets the trail.
        TrailGraph graph = draw(g -> {
            g.drawLine(0, 100, 199, 100);
            g.drawLine(60, 120, 140, 120);
        });
        assertTrue(connected(graph, new MapPoint(100, 120), new MapPoint(10, 100)));
    }

    @Test
    void trailsFarApartStayApart() {
        TrailGraph graph = draw(g -> {
            g.drawLine(0, 40, 199, 40);
            g.drawLine(0, 160, 199, 160);
        });
        assertTrue(!connected(graph, new MapPoint(100, 40), new MapPoint(100, 160)));
    }

    @Test
    void twoThickTrailsCloseSideBySideStayTwoTrails() {
        // Two trails a few meters apart, meeting at the left (as in the dense trail network at Sjusjøen 2026): the
        // thin white strip between them is no wider than a gap in a dashed trail, but it is not filled in.
        BufferedImage img = new BufferedImage(200, 200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 200, 200);
        g.setColor(TRAIL_GREEN);
        g.setStroke(new BasicStroke(6));
        g.drawLine(0, 100, 199, 100);
        g.drawLine(40, 100, 70, 110);
        g.drawLine(70, 110, 199, 110);
        g.dispose();
        TrailGraph graph = TrailGraph.fromLines(TrailLines.fromImage(img));
        for (int x = 100; x <= 180; x += 20) {
            TrailGraph.Place upper = graph.nearest(new MapPoint(x, 100));
            TrailGraph.Place lower = graph.nearest(new MapPoint(x, 110));
            assertTrue(upper.gap() < 2 && lower.gap() < 2, "two trails at x " + x);
            assertTrue(upper.edge() != lower.edge(), "two trails at x " + x);
        }
    }
}

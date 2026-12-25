package com.skidorientering.models.mapanalysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * The trails as a network: junctions and trail ends (nodes) joined by stretches of trail (edges). Built from
 * the middle lines of the trails, so every junction knows exactly which trails leave it, whatever the angle.
 *
 * <p>How it is built:</p>
 * <ol>
 *   <li>The trail lines are thinned to one pixel wide middle lines (Zhang–Suen thinning).</li>
 *   <li>Pixels where three or more lines meet are junctions, pixels with one neighbour are trail ends. The
 *       lines between them become edges.</li>
 *   <li>Junctions that lie very close together (a crossing often becomes two junctions) are merged, and short
 *       stubs left by the thinning are removed.</li>
 *   <li>Where a trail ends and goes on a bit further ahead (a gap the closing did not fill), the gap is
 *       bridged with a straight edge.</li>
 * </ol>
 */
public final class TrailGraph {
    /** Junctions closer than this, in pixels, are one junction. */
    static final double MERGE_JUNCTIONS = 7;
    /** Dead-end stubs shorter than this, in pixels, are left over from the thinning and removed. */
    static final double SHORT_STUB = 8;
    /** The share of a trail's length that runs along clear trail green, see Builder.removeFakeEdges. */
    static final double REAL_SHARE = 0.6;
    /** How far a trail end looks ahead for where the trail goes on, in pixels. */
    static final double BRIDGE_REACH = 22;
    /** ... in a direction at most this far from straight on. */
    private static final double BRIDGE_ANGLE = Math.toRadians(35);
    /** A junction arm shorter than this, in pixels, that ends is the last dash before a junction gap... */
    static final double ARM_LENGTH = 16;
    /** ...and is joined to a trail ahead this far round from straight on. */
    private static final double ARM_ANGLE = Math.toRadians(50);
    /** A short junction arm at least this long (pixels; thinning leaves shorter specks)... */
    static final double DASH_ARM = 4;
    /** ...pointing at a trail at most this far... */
    static final double DASH_REACH = 20;
    /** ...and at most this far round from straight on... */
    private static final double DASH_ANGLE = Math.toRadians(20);
    /** ...across a gap: at most this share of the way on trail color... */
    private static final double DASH_GAP_SHARE = 0.75;
    /** ...a narrow dash, at most this wide (pixels), from a trail as narrow this far beside it... */
    static final double DASH_BESIDE = 4;
    /** (the width) and at least this wide, from a trail at most this wide: */
    static final int DASH_MIN_WIDTH = 3;
    static final int DASH_BASE_WIDTH = 9;
    static final int DASH_WIDTH = 6;
    /** ...not across the gap between two thick trails side by side (TrailLines.isNearApart, this near)... */
    static final int DASH_APART_REACH = 3;
    /** ...to a trail the arm's junction does not already reach within this many times the gap. */
    private static final double DASH_DETOUR = 3;
    /** Two trail ends pointing at each other are joined this far apart, in pixels. */
    static final double FACING_REACH = 34;
    /** A trail end is joined this far ahead, in pixels, where the gap is hidden under the purple course. */
    static final double HIDDEN_REACH = 60;
    /** ...if the other trail is at most this far round from straight ahead... */
    private static final double HIDDEN_ANGLE = Math.toRadians(25);
    /** ...and at least this share of the gap is purple course or trail. */
    private static final double HIDDEN_SHARE = 0.85;
    /**
     * A trail end is joined to a trail this close, in pixels, whichever way it points (not backwards), where the
     * gap is under the purple course: two trails meeting at a corner hidden by a course line.
     */
    static final double HIDDEN_CORNER_REACH = 18;
    /** Two trail ends this close, in pixels, are one trail broken in two, if neither points away. */
    static final double ENDS_REACH = 16;
    /** A trail end this close to another trail is joined to it whichever way it points, in pixels. */
    static final double TOUCH_REACH = 10;
    /** ...unless the other trail is behind the end, more than this far round from straight ahead. */
    private static final double TOUCH_ANGLE = Math.toRadians(100);
    /**
     * A piece of trail cut off from the rest (often under a control circle) is joined to the nearest trail
     * within this many pixels.
     */
    static final double ISLAND_REACH = 26;
    /** Pieces of trail shorter than this in all are specks of green, not trail, and are not joined. */
    static final double MIN_ISLAND = 18;
    /** Two edges between the same nodes, both shorter than this, are the same trail, in pixels. */
    static final double SHORT_PARALLEL = 15;
    /** A bridge that would land this close to a node lands on the node instead, in pixels. */
    private static final double SNAP_TO_NODE = 4;
    /** A dash, see {@link #restoreDashes}, is a piece of trail at most this many pixels... */
    static final int DASH_MAX_AREA = 400;
    /** ...at least this long, in pixels... */
    static final double DASH_MIN_LENGTH = 6;
    /** ...whose thinned line keeps less than this share of its length. */
    static final double DASH_KEPT = 0.6;
    /** A rung between two trails side by side, see Builder.removeRungs, is at most this long, in pixels... */
    static final double RUNG_LENGTH = 13;
    /** ...lies this near a strip opened between them, in pixels... */
    private static final int RUNG_APART_REACH = 3;
    /** ...joins two trails that each go on straight through, within this... */
    private static final double RUNG_STRAIGHT = Math.toRadians(40);
    /** ...side by side, within this... */
    private static final double RUNG_PARALLEL = Math.toRadians(30);
    /** ...and goes across them, at least this far round from each. */
    private static final double RUNG_ACROSS = Math.toRadians(45);
    /** The direction an edge leaves a node is measured this far along it, in pixels. */
    static final double DIRECTION_LENGTH = 10;

    private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] DY = {-1, -1, 0, 1, 1, 1, 0, -1};

    /** A stretch of trail between two nodes. The points go from the first node to the second. */
    public static final class Edge {
        private int from;
        private int to;
        private final List<MapPoint> points;
        private double[] distances;

        Edge(int from, int to, List<MapPoint> points) {
            this.from = from;
            this.to = to;
            this.points = new ArrayList<>(points);
            measure();
        }

        private void measure() {
            distances = new double[points.size()];
            for (int i = 1; i < points.size(); i++) {
                distances[i] = distances[i - 1] + points.get(i).distanceTo(points.get(i - 1));
            }
        }

        /**
         * @return the node at the start of the edge
         */
        public int from() {
            return from;
        }

        /**
         * @return the node at the end of the edge
         */
        public int to() {
            return to;
        }

        /**
         * @return the points along the edge, from the first node to the second
         */
        public List<MapPoint> points() {
            return java.util.Collections.unmodifiableList(points);
        }

        /**
         * @return the length in pixels
         */
        public double length() {
            return distances[distances.length - 1];
        }

        /**
         * @param distance pixels from the start of the edge
         * @return the point that far along the edge
         */
        public MapPoint pointAt(double distance) {
            if (distance <= 0) {
                return points.getFirst();
            }
            if (distance >= length()) {
                return points.getLast();
            }
            int i = Arrays.binarySearch(distances, distance);
            if (i >= 0) {
                return points.get(i);
            }
            int after = -i - 1;
            MapPoint a = points.get(after - 1);
            MapPoint b = points.get(after);
            double f = (distance - distances[after - 1]) / (distances[after] - distances[after - 1]);
            return new MapPoint(a.x() + (b.x() - a.x()) * f, a.y() + (b.y() - a.y()) * f);
        }

        /**
         * Finds the point of the edge nearest to a position, looking only near a known place on the edge.
         * @param p the position
         * @param near pixels from the start of the edge to look around
         * @param window how far before and after to look, in pixels
         * @return the distance from the start of the edge of the nearest point
         */
        public double project(MapPoint p, double near, double window) {
            double best = near;
            double bestDistance = Double.POSITIVE_INFINITY;
            for (int i = 1; i < points.size(); i++) {
                if (distances[i] < near - window || distances[i - 1] > near + window) {
                    continue;
                }
                MapPoint a = points.get(i - 1);
                MapPoint b = points.get(i);
                double dx = b.x() - a.x();
                double dy = b.y() - a.y();
                double lengthSquared = dx * dx + dy * dy;
                double t = lengthSquared == 0 ? 0
                        : Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.y() - a.y()) * dy) / lengthSquared));
                MapPoint q = new MapPoint(a.x() + dx * t, a.y() + dy * t);
                double d = q.distanceTo(p);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = distances[i - 1] + t * Math.sqrt(lengthSquared);
                }
            }
            return best;
        }

        /**
         * @param node one of the edge's nodes
         * @return the direction the edge leaves that node, in radians clockwise from straight up
         */
        public double directionFrom(int node) {
            double along = Math.min(DIRECTION_LENGTH, length());
            MapPoint start = node == from ? points.getFirst() : points.getLast();
            MapPoint ahead = node == from ? pointAt(along) : pointAt(length() - along);
            return Math.atan2(ahead.x() - start.x(), start.y() - ahead.y());
        }
    }

    private final List<MapPoint> nodes;
    private final List<Edge> edges;
    private final List<List<Integer>> nodeEdges;

    private TrailGraph(List<MapPoint> nodes, List<Edge> edges) {
        this.nodes = nodes;
        this.edges = edges;
        this.nodeEdges = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            nodeEdges.add(new ArrayList<>());
        }
        for (int e = 0; e < edges.size(); e++) {
            nodeEdges.get(edges.get(e).from).add(e);
            if (edges.get(e).to != edges.get(e).from) {
                nodeEdges.get(edges.get(e).to).add(e);
            }
        }
    }

    /**
     * @param index a node
     * @return where the node is
     */
    public MapPoint node(int index) {
        return nodes.get(index);
    }

    /**
     * @return the number of nodes
     */
    public int nodeCount() {
        return nodes.size();
    }

    /**
     * @param index an edge
     * @return the edge
     */
    public Edge edge(int index) {
        return edges.get(index);
    }

    /**
     * @return the number of edges
     */
    public int edgeCount() {
        return edges.size();
    }

    /**
     * @param node a node
     * @return the edges that meet at the node
     */
    public List<Integer> edgesAt(int node) {
        return nodeEdges.get(node);
    }

    /**
     * A place on an edge.
     * @param edge the edge
     * @param distance pixels from the start of the edge
     * @param gap how far the position is from the edge, in pixels
     */
    public record Place(int edge, double distance, double gap) {
    }

    /**
     * @param p a position
     * @return the nearest place on any edge, or null if there are no edges
     */
    public Place nearest(MapPoint p) {
        Place best = null;
        for (int e = 0; e < edges.size(); e++) {
            Edge edge = edges.get(e);
            double distance = edge.project(p, 0, Double.POSITIVE_INFINITY);
            double gap = edge.pointAt(distance).distanceTo(p);
            if (best == null || gap < best.gap()) {
                best = new Place(e, distance, gap);
            }
        }
        return best;
    }

    // ---- Building ---------------------------------------------------------------------------------------

    /**
     * Builds the network from the trail lines.
     * @param lines the trail lines
     * @return the network
     */
    public static TrailGraph fromLines(TrailLines lines) {
        int w = lines.width();
        int h = lines.height();
        boolean[] on = new boolean[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                on[y * w + x] = lines.isOn(x, y);
            }
        }
        boolean[] before = on.clone();
        thin(on, w, h);
        restoreDashes(before, on, w, h);
        Builder builder = new Builder(on, w, h, lines);
        builder.trace();
        builder.mergeJunctions();
        builder.removeFakeEdges();
        // Bridges first, so a short arm of a junction can still be reached by a dashed trail; the arms that
        // nothing joins are thinning leftovers and are removed after.
        builder.bridgeGaps();
        builder.removeStubs();
        // Once the thinning leftovers are gone, some junctions are trail ends: the last dash of a dashed trail
        // with two specks of arms at its tip. Those ends are joined now.
        builder.bridgeGaps();
        builder.removeStubs();
        builder.joinIslands();
        builder.removeRungs();
        return builder.build();
    }

    /** Zhang–Suen thinning: peels the lines until they are one pixel wide, without breaking them. */
    static void thin(boolean[] on, int w, int h) {
        List<Integer> remove = new ArrayList<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int pass = 0; pass < 2; pass++) {
                remove.clear();
                for (int y = 1; y < h - 1; y++) {
                    for (int x = 1; x < w - 1; x++) {
                        int i = y * w + x;
                        if (!on[i]) {
                            continue;
                        }
                        boolean[] n = new boolean[8];
                        int count = 0;
                        for (int k = 0; k < 8; k++) {
                            n[k] = on[(y + DY[k]) * w + x + DX[k]];
                            if (n[k]) {
                                count++;
                            }
                        }
                        if (count < 2 || count > 6 || transitions(n) != 1) {
                            continue;
                        }
                        // n: 0 = N, 2 = E, 4 = S, 6 = W
                        boolean ok = pass == 0
                                ? !(n[0] && n[2] && n[4]) && !(n[2] && n[4] && n[6])
                                : !(n[0] && n[2] && n[6]) && !(n[0] && n[4] && n[6]);
                        if (ok) {
                            remove.add(i);
                        }
                    }
                }
                for (int i : remove) {
                    on[i] = false;
                }
                changed |= !remove.isEmpty();
            }
        }
    }

    /**
     * The thinning eats into the ends of short, thick pieces of trail: a dash of a dashed trail standing on its
     * own (its gaps too wide to close) can shrink to a pixel or two, and then the trail ends there instead of
     * going on. Such a dash, a piece longer than it is wide whose thinned line is much shorter than the piece,
     * gets a straight line along its length instead.
     */
    static void restoreDashes(boolean[] before, boolean[] on, int w, int h) {
        int[] label = new int[w * h];
        int[] stack = new int[w * h];
        List<Integer> piece = new ArrayList<>();
        for (int start = 0; start < w * h; start++) {
            if (!before[start] || label[start] != 0) {
                continue;
            }
            piece.clear();
            int top = 0;
            stack[top++] = start;
            label[start] = 1;
            while (top > 0 && piece.size() <= DASH_MAX_AREA) {
                int c = stack[--top];
                piece.add(c);
                int cx = c % w;
                int cy = c / w;
                for (int k = 0; k < 8; k++) {
                    int nx = cx + DX[k];
                    int ny = cy + DY[k];
                    if (nx >= 0 && ny >= 0 && nx < w && ny < h && before[ny * w + nx] && label[ny * w + nx] == 0) {
                        label[ny * w + nx] = 1;
                        stack[top++] = ny * w + nx;
                    }
                }
            }
            if (top > 0 || piece.size() > DASH_MAX_AREA) {
                // A large piece: a trail, not a dash. Label the rest of it so it is not looked at again.
                while (top > 0) {
                    int c = stack[--top];
                    int cx = c % w;
                    int cy = c / w;
                    for (int k = 0; k < 8; k++) {
                        int nx = cx + DX[k];
                        int ny = cy + DY[k];
                        if (nx >= 0 && ny >= 0 && nx < w && ny < h && before[ny * w + nx] && label[ny * w + nx] == 0) {
                            label[ny * w + nx] = 1;
                            stack[top++] = ny * w + nx;
                        }
                    }
                }
                continue;
            }
            // Its main direction (the principal axis), and how long and wide it is along that.
            double mx = 0;
            double my = 0;
            for (int c : piece) {
                mx += c % w;
                my += c / w;
            }
            mx /= piece.size();
            my /= piece.size();
            double sxx = 0;
            double syy = 0;
            double sxy = 0;
            for (int c : piece) {
                double dx = c % w - mx;
                double dy = c / w - my;
                sxx += dx * dx;
                syy += dy * dy;
                sxy += dx * dy;
            }
            double angle = 0.5 * Math.atan2(2 * sxy, sxx - syy);
            double ux = Math.cos(angle);
            double uy = Math.sin(angle);
            double lo = Double.POSITIVE_INFINITY;
            double hi = Double.NEGATIVE_INFINITY;
            double across = 0;
            int kept = 0;
            for (int c : piece) {
                double dx = c % w - mx;
                double dy = c / w - my;
                double along = dx * ux + dy * uy;
                lo = Math.min(lo, along);
                hi = Math.max(hi, along);
                across = Math.max(across, Math.abs(-dx * uy + dy * ux));
                if (on[c]) {
                    kept++;
                }
            }
            double length = hi - lo;
            if (length < DASH_MIN_LENGTH || length < 2 * (2 * across + 1) || kept >= length * DASH_KEPT) {
                continue;
            }
            for (int c : piece) {
                on[c] = false;
            }
            // From end to end, a pixel in from each end, as a one-pixel line.
            double from = lo + 1;
            double to = hi - 1;
            int steps = (int) Math.ceil(to - from);
            int lastX = Integer.MIN_VALUE;
            int lastY = Integer.MIN_VALUE;
            for (int i = 0; i <= steps; i++) {
                double t = from + (to - from) * i / Math.max(1, steps);
                int x = (int) Math.round(mx + ux * t);
                int y = (int) Math.round(my + uy * t);
                if (x < 0 || y < 0 || x >= w || y >= h || (x == lastX && y == lastY)) {
                    continue;
                }
                on[y * w + x] = true;
                lastX = x;
                lastY = y;
            }
        }
        // The line may come out two pixels thick where it steps; thin it again.
        thin(on, w, h);
    }

    /** The number of times the neighbours go from off to on, once around. */
    private static int transitions(boolean[] n) {
        int t = 0;
        for (int k = 0; k < 8; k++) {
            if (!n[k] && n[(k + 1) % 8]) {
                t++;
            }
        }
        return t;
    }

    /** Turns the thinned lines into nodes and edges and tidies them up. */
    private static final class Builder {
        private final TrailLines lines;
        private final boolean[] on;
        private final int w;
        private final int h;
        /** The node of each pixel that is a junction or a trail end, -1 for other pixels. */
        private final int[] nodeOf;
        private final List<double[]> nodeSums = new ArrayList<>();
        private final List<Edge> edges = new ArrayList<>();
        private List<MapPoint> nodes = new ArrayList<>();

        Builder(boolean[] on, int w, int h, TrailLines lines) {
            this.lines = lines;
            this.on = on;
            this.w = w;
            this.h = h;
            this.nodeOf = new int[w * h];
            Arrays.fill(nodeOf, -1);
        }

        private boolean on(int x, int y) {
            return x >= 0 && y >= 0 && x < w && y < h && on[y * w + x];
        }

        private boolean[] neighbours(int x, int y) {
            boolean[] n = new boolean[8];
            for (int k = 0; k < 8; k++) {
                n[k] = on(x + DX[k], y + DY[k]);
            }
            return n;
        }

        /** Finds the nodes and follows the lines between them. */
        void trace() {
            // Junction pixels next to each other form one node; every trail end is a node.
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!on(x, y) || nodeOf[y * w + x] >= 0) {
                        continue;
                    }
                    int t = transitions(neighbours(x, y));
                    if (t == 1) {
                        newNode(x, y);
                    } else if (t >= 3) {
                        int node = newNode(x, y);
                        Deque<int[]> queue = new ArrayDeque<>();
                        queue.add(new int[]{x, y});
                        while (!queue.isEmpty()) {
                            int[] p = queue.poll();
                            for (int k = 0; k < 8; k++) {
                                int nx = p[0] + DX[k];
                                int ny = p[1] + DY[k];
                                if (on(nx, ny) && nodeOf[ny * w + nx] < 0 && transitions(neighbours(nx, ny)) >= 3) {
                                    nodeOf[ny * w + nx] = node;
                                    nodeSums.get(node)[0] += nx;
                                    nodeSums.get(node)[1] += ny;
                                    nodeSums.get(node)[2]++;
                                    queue.add(new int[]{nx, ny});
                                }
                            }
                        }
                    }
                }
            }
            for (double[] sum : nodeSums) {
                nodes.add(new MapPoint(sum[0] / sum[2], sum[1] / sum[2]));
            }
            boolean[] visited = new boolean[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int node = nodeOf[y * w + x];
                    if (node < 0) {
                        continue;
                    }
                    for (int k = 0; k < 8; k++) {
                        int nx = x + DX[k];
                        int ny = y + DY[k];
                        if (!on(nx, ny) || visited[ny * w + nx]) {
                            continue;
                        }
                        int other = nodeOf[ny * w + nx];
                        if (other >= 0) {
                            // Two nodes next to each other: one short edge, added once.
                            if (other > node) {
                                edges.add(new Edge(node, other, List.of(nodes.get(node), nodes.get(other))));
                            }
                            continue;
                        }
                        follow(node, x, y, nx, ny, visited);
                    }
                }
            }
            traceLeftovers(visited);
        }

        /**
         * Traces the lines the first pass missed. Where a branch leaves a line in a staircase of pixels, no
         * pixel looks like a junction, so the first pass follows only one way and the branch is left over.
         * Each left-over line gets a junction where it touches a traced line (that line is split there), or,
         * for a ring with no junction at all, a node of its own.
         */
        private void traceLeftovers(boolean[] visited) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int i = y * w + x;
                    if (!on(x, y) || visited[i] || nodeOf[i] >= 0) {
                        continue;
                    }
                    // A traced pixel next to it, where the branch leaves the traced line.
                    int node = -1;
                    for (int k = 0; k < 8 && node < 0; k++) {
                        int nx = x + DX[k];
                        int ny = y + DY[k];
                        if (!on(nx, ny)) {
                            continue;
                        }
                        int j = ny * w + nx;
                        if (nodeOf[j] >= 0) {
                            node = nodeOf[j];
                        } else if (visited[j]) {
                            node = junctionOnEdge(nx, ny);
                        }
                    }
                    if (node < 0) {
                        node = nodes.size();
                        nodes.add(new MapPoint(x, y));
                        nodeOf[i] = node;
                        for (int k = 0; k < 8; k++) {
                            int nx = x + DX[k];
                            int ny = y + DY[k];
                            if (on(nx, ny) && !visited[ny * w + nx] && nodeOf[ny * w + nx] < 0) {
                                follow(node, x, y, nx, ny, visited);
                            }
                        }
                        continue;
                    }
                    MapPoint at = nodes.get(node);
                    follow(node, (int) Math.round(at.x()), (int) Math.round(at.y()), x, y, visited);
                }
            }
        }

        /** Makes a junction at a pixel inside a traced edge, splitting the edge there. */
        private int junctionOnEdge(int x, int y) {
            for (int e = 0; e < edges.size(); e++) {
                List<MapPoint> points = edges.get(e).points;
                for (int p = 1; p < points.size() - 1; p++) {
                    if (points.get(p).x() == x && points.get(p).y() == y) {
                        int node = splitAt(e, p);
                        nodeOf[y * w + x] = node;
                        return node;
                    }
                }
            }
            return -1;
        }

        private int newNode(int x, int y) {
            int node = nodeSums.size();
            nodeSums.add(new double[]{x, y, 1});
            nodeOf[y * w + x] = node;
            return node;
        }

        /** Follows a line from a node until it reaches another node. */
        private void follow(int start, int sx, int sy, int x, int y, boolean[] visited) {
            List<MapPoint> points = new ArrayList<>();
            points.add(nodes.get(start));
            points.add(new MapPoint(x, y));
            visited[y * w + x] = true;
            int px = sx;
            int py = sy;
            while (true) {
                int end = -1;
                int nextX = -1;
                int nextY = -1;
                for (int k = 0; k < 8 && end < 0; k++) {
                    int nx = x + DX[k];
                    int ny = y + DY[k];
                    if (!on(nx, ny) || (nx == px && ny == py)) {
                        continue;
                    }
                    int node = nodeOf[ny * w + nx];
                    if (node >= 0 && (node != start || points.size() > 3)) {
                        end = node;
                    } else if (node < 0 && !visited[ny * w + nx]
                            && (nextX < 0 || DX[k] == 0 || DY[k] == 0)) {
                        nextX = nx;
                        nextY = ny;
                    }
                }
                if (end >= 0) {
                    points.add(nodes.get(end));
                    edges.add(new Edge(start, end, points));
                    return;
                }
                if (nextX < 0) {
                    // The line stops without a node (it should not happen): make this a trail end.
                    int node = nodes.size();
                    nodes.add(new MapPoint(x, y));
                    nodeSums.add(new double[]{x, y, 1});
                    nodeOf[y * w + x] = node;
                    edges.add(new Edge(start, node, points));
                    return;
                }
                visited[nextY * w + nextX] = true;
                px = x;
                py = y;
                x = nextX;
                y = nextY;
                points.add(new MapPoint(x, y));
            }
        }

        private int[] degrees() {
            int[] degree = new int[nodes.size()];
            for (Edge e : edges) {
                degree[e.from]++;
                degree[e.to]++;
            }
            return degree;
        }

        /** Merges junctions joined by a very short edge, so a crossing is one junction. */
        void mergeJunctions() {
            boolean merged = true;
            while (merged) {
                merged = false;
                int[] degree = degrees();
                for (int i = 0; i < edges.size(); i++) {
                    Edge e = edges.get(i);
                    if (e.length() >= MERGE_JUNCTIONS || degree[e.from] < 3 || degree[e.to] < 3) {
                        continue;
                    }
                    int keep = e.from;
                    int gone = e.to;
                    MapPoint middle = new MapPoint((nodes.get(keep).x() + nodes.get(gone).x()) / 2,
                            (nodes.get(keep).y() + nodes.get(gone).y()) / 2);
                    nodes.set(keep, middle);
                    edges.remove(i);
                    for (Edge other : edges) {
                        if (other.from == gone) {
                            other.from = keep;
                        }
                        if (other.to == gone) {
                            other.to = keep;
                        }
                        if (other.from == keep) {
                            other.points.set(0, middle);
                            other.measure();
                        }
                        if (other.to == keep) {
                            other.points.set(other.points.size() - 1, middle);
                            other.measure();
                        }
                    }
                    merged = true;
                    break;
                }
            }
            edges.removeIf(e -> e.from == e.to && e.length() < MERGE_JUNCTIONS * 2);
        }

        /** Removes short dead ends that the thinning leaves at the sides of thick lines. */
        /**
         * Removes stretches that are not really trails: lines found where marsh dashes, streams or other
         * symbols blend with yellow or orange into a color like the trails' (as on the Norwegian maps), which
         * then give junctions that are not on the map. A real trail runs along clear trail green, or under the
         * purple course, for at least {@value #REAL_SHARE} of its length.
         */
        void removeFakeEdges() {
            edges.removeIf(edge -> {
                double length = edge.length();
                if (length < 1) {
                    return false;
                }
                int samples = 0;
                int real = 0;
                for (double d = 0; d <= length; d += 1) {
                    MapPoint p = edge.pointAt(d);
                    samples++;
                    if (lines.isNearClear(p.x(), p.y()) || lines.isHidden(p.x(), p.y())) {
                        real++;
                    }
                }
                return real < samples * REAL_SHARE;
            });
        }

        /**
         * Removes the rungs between two trails side by side. Where two trails run so close that the white line
         * between them is in places too thin for the map image to show (TrailLines.keepApart opened the strip
         * between them elsewhere), the trails touch there, and short edges across, like the rungs of a ladder,
         * join them where the map has no junction. A rung is a short edge ({@value #RUNG_LENGTH} pixels at most)
         * from a trail that goes straight through its node to another trail going straight through, the two
         * trails side by side (the same way or opposite, within {@link #RUNG_PARALLEL}), and the rung across
         * them (at least {@link #RUNG_ACROSS} from each), next to such an opened strip.
         */
        void removeRungs() {
            int[] degree = degrees();
            List<List<Integer>> at = new ArrayList<>();
            for (int n = 0; n < nodes.size(); n++) {
                at.add(new ArrayList<>());
            }
            for (int e = 0; e < edges.size(); e++) {
                at.get(edges.get(e).from).add(e);
                at.get(edges.get(e).to).add(e);
            }
            Set<Edge> rungs = new HashSet<>();
            for (int e = 0; e < edges.size(); e++) {
                Edge rung = edges.get(e);
                if (rung.length() > RUNG_LENGTH || rung.from == rung.to
                        || degree[rung.from] != 3 || degree[rung.to] != 3) {
                    continue;
                }
                MapPoint middle = rung.pointAt(rung.length() / 2);
                if (!lines.isNearApart(middle.x(), middle.y(), RUNG_APART_REACH)) {
                    continue;
                }
                double[] through = new double[2];
                boolean ok = true;
                for (int side = 0; side < 2 && ok; side++) {
                    int node = side == 0 ? rung.from : rung.to;
                    double across = rung.directionFrom(node);
                    List<Double> others = new ArrayList<>();
                    for (int o : at.get(node)) {
                        if (o != e) {
                            others.add(directionAlong(o, node, at));
                        }
                    }
                    if (others.size() != 2) {
                        ok = false;
                        break;
                    }
                    double a = others.get(0);
                    double b = others.get(1);
                    // Straight through the node, and the rung across.
                    ok = Math.abs(angle(a, b + Math.PI)) <= RUNG_STRAIGHT
                            && Math.abs(angle(across, a)) >= RUNG_ACROSS && Math.abs(angle(across, b)) >= RUNG_ACROSS;
                    // The way the trail goes through: halfway between its two arms.
                    through[side] = a + angle(a, b + Math.PI) / 2;
                }
                // The two trails side by side.
                if (ok && Math.min(Math.abs(angle(through[0], through[1])),
                        Math.abs(angle(through[0], through[1] + Math.PI))) <= RUNG_PARALLEL) {
                    rungs.add(rung);
                }
            }
            edges.removeAll(rungs);
        }

        /**
         * The direction a trail leaves a node along an edge, measured {@value #DIRECTION_LENGTH} pixels along it and
         * on through nodes with no other way, so a very short edge does not decide it alone.
         */
        private double directionAlong(int e, int node, List<List<Integer>> at) {
            MapPoint start = nodes.get(node);
            MapPoint end = start;
            double left = DIRECTION_LENGTH;
            int current = e;
            int from = node;
            for (int hop = 0; hop < 8 && left > 0; hop++) {
                Edge edge = edges.get(current);
                double d = Math.min(left, edge.length());
                end = edge.from == from ? edge.pointAt(d) : edge.pointAt(edge.length() - d);
                left -= edge.length();
                int next = edge.from == from ? edge.to : edge.from;
                List<Integer> there = at.get(next);
                if (left <= 0 || there.size() != 2) {
                    break;
                }
                int on = there.get(0) == current ? there.get(1) : there.get(0);
                if (on == current) {
                    break;
                }
                current = on;
                from = next;
            }
            return Math.atan2(end.x() - start.x(), start.y() - end.y());
        }

        /** The angle from one direction to another, between -π and π. */
        private static double angle(double from, double to) {
            double d = to - from;
            return Math.atan2(Math.sin(d), Math.cos(d));
        }

        void removeStubs() {
            int[] degree = degrees();
            edges.removeIf(e -> e.length() < SHORT_STUB
                    && ((degree[e.from] == 1 && degree[e.to] >= 3) || (degree[e.to] == 1 && degree[e.from] >= 3)));
        }

        /** Joins trail ends to where the trail goes on a little further ahead. */
        /**
         * True if point {@code i} of the edge is a trail end (a node with only this edge) and the trail ends
         * pointing no more than {@link #TOUCH_ANGLE} away from {@code towards}.
         */
        private boolean endTowards(Edge edge, int i, MapPoint towards, int[] degree) {
            return pointsAt(edge, i, towards, degree, TOUCH_ANGLE);
        }

        /**
         * True if point {@code i} of the edge is a trail end (a node with only this edge) and the trail ends
         * pointing no more than an angle away from {@code towards}.
         */
        private boolean pointsAt(Edge edge, int i, MapPoint towards, int[] degree, double angle) {
            int node;
            if (i == 0) {
                node = edge.from;
            } else if (i == edge.points.size() - 1) {
                node = edge.to;
            } else {
                return false;
            }
            if (degree[node] != 1) {
                return false;
            }
            MapPoint p = edge.points.get(i);
            double outward = edge.directionFrom(node) + Math.PI;
            double direction = Math.atan2(towards.x() - p.x(), p.y() - towards.y());
            return Math.abs(Math.atan2(Math.sin(direction - outward), Math.cos(direction - outward))) <= angle;
        }

        void bridgeGaps() {
            int[] degree = degrees();
            // Only the trail ends there were before any bridge is built; the nodes added when an edge is
            // split for a bridge are not trail ends.
            int ends = nodes.size();
            List<Edge> bridges = new ArrayList<>();
            for (int node = 0; node < ends; node++) {
                if (degree[node] != 1) {
                    continue;
                }
                int own = -1;
                for (int e = 0; e < edges.size(); e++) {
                    if (edges.get(e).from == node || edges.get(e).to == node) {
                        own = e;
                    }
                }
                Edge edge = edges.get(own);
                int other = edge.from == node ? edge.to : edge.from;
                // A short arm of a junction is probably left by the thinning: it only starts a bridge to another
                // trail end that points straight back at it (two dashes of one trail on either side of a gap).
                boolean shortArm = edge.length() < SHORT_STUB && degree[other] >= 3;
                double inward = edge.directionFrom(node);
                double outward = inward + Math.PI;
                MapPoint end = nodes.get(node);
                int bestEdge = -1;
                int bestIndex = -1;
                double bestScore = Double.POSITIVE_INFINITY;
                for (int e = 0; e < edges.size(); e++) {
                    if (e == own) {
                        continue;
                    }
                    List<MapPoint> points = edges.get(e).points;
                    for (int i = 0; i < points.size(); i++) {
                        MapPoint p = points.get(i);
                        double d = p.distanceTo(end);
                        if (d > Math.max(HIDDEN_REACH, FACING_REACH) || d < 1) {
                            continue;
                        }
                        double direction = Math.atan2(p.x() - end.x(), end.y() - p.y());
                        double off = Math.abs(Math.atan2(Math.sin(direction - outward),
                                Math.cos(direction - outward)));
                        // Straight ahead reaches far; any way but backwards only reaches a little. Where the gap
                        // is hidden under the purple course, the trail goes on underneath: reach further.
                        if (shortArm) {
                            // Two dashes of one trail on either side of a gap, or the first dash of a dashed
                            // trail from a junction pointing straight at the next trail across a clear gap.
                            boolean facingEnd = d <= ENDS_REACH && off <= BRIDGE_ANGLE
                                    && pointsAt(edges.get(e), i, end, degree, BRIDGE_ANGLE);
                            boolean dashAcross = edge.length() >= DASH_ARM && d <= DASH_REACH && off <= DASH_ANGLE
                                    && hiddenShare(end, p) <= DASH_GAP_SHARE && narrowDash(edge, node)
                                    && !lines.isNearApart((end.x() + p.x()) / 2, (end.y() + p.y()) / 2, DASH_APART_REACH)
                                    && !closeAlong(other, e, i, d * DASH_DETOUR);
                            if (facingEnd || dashAcross) {
                                double score = d * (1 + off);
                                if (score < bestScore) {
                                    bestEdge = e;
                                    bestIndex = i;
                                    bestScore = score;
                                }
                            }
                            continue;
                        }
                        boolean ahead = d <= BRIDGE_REACH && off <= BRIDGE_ANGLE;
                        // A short arm of a junction that ends: the last dash of a dashed trail before the gap the
                        // map leaves where it meets the next trail. It may point a little more to the side.
                        boolean lastDash = d <= BRIDGE_REACH && off <= ARM_ANGLE && edge.length() < ARM_LENGTH
                                && degree[other] >= 3;
                        boolean touching = d <= TOUCH_REACH && off <= TOUCH_ANGLE;
                        boolean underCourse = off <= HIDDEN_ANGLE && hiddenShare(end, p) >= HIDDEN_SHARE;
                        boolean facing = d <= FACING_REACH && off <= BRIDGE_ANGLE
                                && facesBack(edges.get(e), i, end, degree);
                        boolean hiddenCorner = d <= HIDDEN_CORNER_REACH && off <= TOUCH_ANGLE
                                && hiddenShare(end, p) >= HIDDEN_SHARE;
                        boolean twoEnds = d <= ENDS_REACH && off <= TOUCH_ANGLE
                                && endTowards(edges.get(e), i, end, degree);
                        // A dashed trail with a long gap between two dashes: this end of a real piece of trail
                        // (not a speck of green) points at the other end, and the other end points roughly
                        // back, even if its last dash bends away.
                        boolean dashGap = d <= FACING_REACH && off <= BRIDGE_ANGLE && edge.length() >= MIN_ISLAND
                                && endTowards(edges.get(e), i, end, degree);
                        if (!ahead && !lastDash && !touching && !underCourse && !facing && !hiddenCorner && !twoEnds && !dashGap) {
                            continue;
                        }
                        double score = d * (1 + off);
                        if (score < bestScore) {
                            bestEdge = e;
                            bestIndex = i;
                            bestScore = score;
                        }
                    }
                }
                if (bestEdge < 0) {
                    continue;
                }
                bestIndex = snapToNode(edges.get(bestEdge), bestIndex);
                int before = nodes.size();
                int target = splitAt(bestEdge, bestIndex);
                if (target == node || connected(node, target, bridges)) {
                    continue;
                }
                bridges.add(new Edge(node, target, List.of(end, nodes.get(target))));
                degree = Arrays.copyOf(degree, nodes.size());
                if (target >= before) {
                    degree[target] = 2;
                }
                degree[node]++;
                degree[target]++;
            }
            edges.addAll(bridges);
        }

        /**
         * Joins pieces of trail that are cut off from the rest, by their trail ends or else by their
         * nearest point, to the nearest trail of another piece. The pieces are joined one at a time,
         * smallest first, until no piece is close enough to another.
         */
        void joinIslands() {
            for (int round = 0; round < 500; round++) {
                int[] piece = pieces();
                int[] sizes = new int[nodes.size() + 1];
                for (int node = 0; node < nodes.size(); node++) {
                    if (piece[node] >= 0) {
                        sizes[piece[node]]++;
                    }
                }
                double[] lengths = new double[nodes.size() + 1];
                for (Edge e : edges) {
                    lengths[piece[e.from]] += e.length();
                }
                int[] degree = degrees();
                // The best join from a smaller piece: from one of its nodes to a point of another piece.
                int bestNode = -1;
                int bestEdge = -1;
                int bestIndex = -1;
                double bestScore = Double.POSITIVE_INFINITY;
                for (int node = 0; node < nodes.size(); node++) {
                    if (piece[node] < 0 || degree[node] == 0 || lengths[piece[node]] < MIN_ISLAND) {
                        continue;
                    }
                    MapPoint from = nodes.get(node);
                    for (int e = 0; e < edges.size(); e++) {
                        Edge edge = edges.get(e);
                        int other = piece[edge.from];
                        if (other == piece[node] || sizes[other] < sizes[piece[node]]
                                || lengths[other] < MIN_ISLAND) {
                            continue;
                        }
                        for (int i = 0; i < edge.points.size(); i++) {
                            double d = edge.points.get(i).distanceTo(from);
                            // Trail ends join first; any other node only if the piece has no end close enough.
                            double score = d + (degree[node] == 1 ? 0 : ISLAND_REACH);
                            if (d <= ISLAND_REACH && score < bestScore) {
                                bestScore = score;
                                bestNode = node;
                                bestEdge = e;
                                bestIndex = i;
                            }
                        }
                    }
                }
                if (bestNode < 0) {
                    return;
                }
                int target = splitAt(bestEdge, snapToNode(edges.get(bestEdge), bestIndex));
                edges.add(new Edge(bestNode, target, List.of(nodes.get(bestNode), nodes.get(target))));
            }
        }

        /** The piece of connected trail each node belongs to, -1 for nodes without edges. */
        private int[] pieces() {
            List<List<Integer>> neighbours = new ArrayList<>();
            for (int i = 0; i < nodes.size(); i++) {
                neighbours.add(new ArrayList<>());
            }
            for (Edge e : edges) {
                neighbours.get(e.from).add(e.to);
                neighbours.get(e.to).add(e.from);
            }
            int[] piece = new int[nodes.size()];
            Arrays.fill(piece, -1);
            int count = 0;
            for (int start = 0; start < nodes.size(); start++) {
                if (piece[start] >= 0 || neighbours.get(start).isEmpty()) {
                    continue;
                }
                ArrayDeque<Integer> queue = new ArrayDeque<>(List.of(start));
                piece[start] = count;
                while (!queue.isEmpty()) {
                    for (int next : neighbours.get(queue.poll())) {
                        if (piece[next] < 0) {
                            piece[next] = count;
                            queue.add(next);
                        }
                    }
                }
                count++;
            }
            return piece;
        }

        /** True if a point of an edge is a trail end that points back towards a position. */
        private boolean facesBack(Edge edge, int index, MapPoint towards, int[] degree) {
            int node = index == 0 ? edge.from : index == edge.points.size() - 1 ? edge.to : -1;
            if (node < 0 || node >= degree.length || degree[node] != 1) {
                return false;
            }
            MapPoint at = nodes.get(node);
            double outward = edge.directionFrom(node) + Math.PI;
            double direction = Math.atan2(towards.x() - at.x(), at.y() - towards.y());
            return Math.abs(Math.atan2(Math.sin(direction - outward), Math.cos(direction - outward))) <= BRIDGE_ANGLE;
        }

        /** How much of the straight line between two points is trail or purple course on top of a trail. */
        private double hiddenShare(MapPoint a, MapPoint b) {
            int steps = (int) Math.ceil(a.distanceTo(b));
            int covered = 0;
            for (int i = 0; i <= steps; i++) {
                double t = steps == 0 ? 0 : (double) i / steps;
                double x = a.x() + (b.x() - a.x()) * t;
                double y = a.y() + (b.y() - a.y()) * t;
                if (lines.isOn(x, y) || lines.isHidden(x, y)) {
                    covered++;
                }
            }
            return (double) covered / (steps + 1);
        }

        /**
         * True if a short arm is a narrow dash of its own: across it, at its tip, the trail color is no wider
         * than {@link #DASH_WIDTH}. The thinning of a wide trail leaves specks of arms too, but across those the
         * wide trail goes on.
         */
        private boolean narrowDash(Edge arm, int end) {
            MapPoint b = nodes.get(end);
            MapPoint a = nodes.get(arm.from == end ? arm.to : arm.from);
            double length = a.distanceTo(b);
            if (length < 1) {
                return false;
            }
            double mx = b.x();
            double my = b.y();
            double ax = -(b.y() - a.y()) / length;
            double ay = (b.x() - a.x()) / length;
            int width = 1;
            for (int side : new int[]{-1, 1}) {
                for (int k = 1; k <= DASH_WIDTH + 1; k++) {
                    if (!lines.isOn(mx + side * ax * k, my + side * ay * k)) {
                        break;
                    }
                    width++;
                }
            }
            // A speck of an arm at the edge of a trail ends in a notch a pixel wide; a dash is wider.
            if (width > DASH_WIDTH || width < DASH_MIN_WIDTH) {
                return false;
            }
            // The trail the arm starts from is narrow too: across it (along the arm), a little to each side of the
            // arm. From a wide trail (the lanes of a stadium) a speck of an arm points at the next lane.
            double ux = (b.x() - a.x()) / length;
            double uy = (b.y() - a.y()) / length;
            int narrowest = Integer.MAX_VALUE;
            for (int side : new int[]{-1, 1}) {
                double sx = a.x() + side * ax * DASH_BESIDE;
                double sy = a.y() + side * ay * DASH_BESIDE;
                if (!lines.isOn(sx, sy)) {
                    continue;
                }
                int run = 1;
                for (int dir : new int[]{-1, 1}) {
                    for (int k = 1; k <= 3 * DASH_WIDTH; k++) {
                        if (!lines.isOn(sx + dir * ux * k, sy + dir * uy * k)) {
                            break;
                        }
                        run++;
                    }
                }
                narrowest = Math.min(narrowest, run);
            }
            return narrowest == Integer.MAX_VALUE || narrowest <= DASH_BASE_WIDTH;
        }

        /** True if point {@code i} of edge {@code e} is at most {@code limit} along the trails from the node. */
        private boolean closeAlong(int node, int e, int i, double limit) {
            Map<Integer, Double> best = new HashMap<>();
            PriorityQueue<double[]> queue = new PriorityQueue<>(Comparator.comparingDouble(q -> q[1]));
            queue.add(new double[]{node, 0});
            Edge target = edges.get(e);
            while (!queue.isEmpty()) {
                double[] q = queue.poll();
                int n = (int) q[0];
                if (best.containsKey(n) || q[1] > limit) {
                    continue;
                }
                best.put(n, q[1]);
                if (n == target.from && q[1] + target.distances[i] <= limit) {
                    return true;
                }
                if (n == target.to && q[1] + target.length() - target.distances[i] <= limit) {
                    return true;
                }
                for (Edge x : edges) {
                    if (x.from == n && !best.containsKey(x.to)) {
                        queue.add(new double[]{x.to, q[1] + x.length()});
                    } else if (x.to == n && !best.containsKey(x.from)) {
                        queue.add(new double[]{x.from, q[1] + x.length()});
                    }
                }
            }
            return false;
        }

        /** Moves a point of an edge onto the edge's node if it is very close to it. */
        private static int snapToNode(Edge edge, int index) {
            if (edge.distances[index] <= SNAP_TO_NODE) {
                return 0;
            }
            if (edge.length() - edge.distances[index] <= SNAP_TO_NODE) {
                return edge.points.size() - 1;
            }
            return index;
        }

        /** True if an edge, or a bridge about to be added, already joins the two nodes directly. */
        private boolean connected(int a, int b, List<Edge> bridges) {
            for (List<Edge> list : List.of(edges, bridges)) {
                for (Edge e : list) {
                    if ((e.from == a && e.to == b) || (e.from == b && e.to == a)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Makes a node at a point of an edge, splitting the edge in two if needed. */
        private int splitAt(int e, int index) {
            Edge edge = edges.get(e);
            if (index == 0) {
                return edge.from;
            }
            if (index == edge.points.size() - 1) {
                return edge.to;
            }
            int node = nodes.size();
            nodes.add(edge.points.get(index));
            Edge second = new Edge(node, edge.to, edge.points.subList(index, edge.points.size()));
            List<MapPoint> first = new ArrayList<>(edge.points.subList(0, index + 1));
            edges.set(e, new Edge(edge.from, node, first));
            edges.add(second);
            return node;
        }

        TrailGraph build() {
            // Two short edges between the same two nodes are one trail drawn a little thick: keep the shorter.
            edges.sort(Comparator.comparingDouble(Edge::length));
            Set<Long> pairs = new HashSet<>();
            edges.removeIf(e -> e.length() < SHORT_PARALLEL
                    && !pairs.add((long) Math.min(e.from, e.to) * nodes.size() + Math.max(e.from, e.to)));
            // Drop nodes no edge uses and number the rest from 0.
            int[] renumber = new int[nodes.size()];
            Arrays.fill(renumber, -1);
            List<MapPoint> used = new ArrayList<>();
            for (Edge e : edges) {
                for (int node : new int[]{e.from, e.to}) {
                    if (renumber[node] < 0) {
                        renumber[node] = used.size();
                        used.add(nodes.get(node));
                    }
                }
            }
            for (Edge e : edges) {
                e.from = renumber[e.from];
                e.to = renumber[e.to];
            }
            nodes = used;
            return new TrailGraph(nodes, edges);
        }
    }
}

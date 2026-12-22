package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Skis along the green trails by itself, on the trail network ({@link TrailGraph}). The player only chooses
 * which way to go at the next junction: left, right or straight on. Without a choice the skier keeps as
 * straight as possible, and stops where the trail ends or where there is no way straight on.
 *
 * <p>The skier moves exactly along the edges of the network, from node to node, so it reaches every
 * junction whatever the speed. At a junction every trail that leaves it can be taken, except going back
 * the way the skier came, so sharp turns work from every direction. "Right" is the trail furthest round to
 * the right, "left" the one furthest to the left. A choice that the junction does not have (right where
 * only left and straight on are possible) is kept for the next junction.</p>
 *
 * <p>Where two trails cross, the thinned lines often make two or more nodes close together instead of one.
 * So a junction is all the nodes within {@link #JUNCTION_REACHES} pixels joined by short edges: the choice is
 * between the trails that leave the whole junction, and the skier passes through it to the chosen one.</p>
 */
public final class TrailFollower {
    /** A branch at least this far to the side always counts as a turn to the left or right. */
    private static final double SIDE = Math.toRadians(20);
    /** A branch on the right side that is at least this much further right than the next one is "right". */
    private static final double APART = Math.toRadians(25);
    /** Edges this short, in pixels, are inside a junction, between nodes that are really one junction. */
    private static final double JUNCTION_LINK = 12;
    /**
     * A junction reaches at most this far from where the skier comes in, in pixels. If that gives more than
     * three ways on, more than the keys can choose between, the next smaller reach is tried, down to the node
     * alone: then the trails meet in two junctions close together, and the player chooses at each.
     */
    private static final double[] JUNCTION_REACHES = {16, 9, 0};
    /** Two ways out of a junction that are this close, in pixels, {@link #SAME_TRAIL_ALONG} along are one. */
    private static final double SAME_TRAIL = 4;
    /** ...measured this far along, in pixels. */
    private static final double SAME_TRAIL_ALONG = 15;
    /** Two branches both at most this far from straight on are a fork: left and right mean its two arms. */
    private static final double FORK = Math.toRadians(45);
    /** ...if they are at least this far apart. */
    private static final double FORK_APART = Math.toRadians(6);
    /** Without a choice, the skier goes on at a junction only if a branch is at most this far to the side. */
    private static final double STRAIGHT_ON = Math.toRadians(50);
    /** How far along a trail its direction at a junction is measured, in pixels. */
    private static final double DIRECTION_LENGTH = 12;
    /** The arrow points at the trail this far ahead, in pixels. */
    private static final double HEADING_LENGTH = 5;
    /**
     * How far along to look, in map pixels, to tell which of two trails that leave in the same direction is
     * the left one: they part further on.
     */
    private static final double LATER_LENGTH = 30;
    /**
     * A stub this short (pixels) that ends at once is not a way to choose: a leftover of the map reading, or a
     * trail end no one skis into. It does not make a junction, so a chosen turn waits for the real one.
     */
    static final double STUB = 14;

    /** The choice for the next junction. */
    public enum Turn {
        /** No choice: as straight as possible. */
        NONE("–"),
        /** Take the trail furthest to the left. */
        LEFT("vänster"),
        /** Take the trail furthest to the right. */
        RIGHT("höger"),
        /** Take the trail closest to straight on. */
        STRAIGHT("rakt fram"),
        /** Left pressed twice: in a junction with two trails to the left (five ways in all), the inner one. */
        LEFT2("andra vänster"),
        /** Right pressed twice: the same to the right. */
        RIGHT2("andra höger");

        private final String displayName;

        Turn(String displayName) {
            this.displayName = displayName;
        }

        /**
         * @return the name shown to the player
         */
        public String getDisplayName() {
            return displayName;
        }
    }

    /** Why the skier cannot go on by itself. */
    public enum Stop {
        /** The skier can go on. */
        NONE,
        /** The trail ends here. */
        TRAIL_ENDS,
        /** A junction with no way straight on: the player must choose left or right. */
        CHOOSE_WAY
    }

    /**
     * Where the skier is after a move.
     * @param position the place on the trail
     * @param heading the way the trail goes there, in radians clockwise from straight up
     * @param stop why the skier stopped before going the whole way, or {@link Stop#NONE}
     */
    public record Step(MapPoint position, double heading, Stop stop) {
    }

    /** One edge to ski along, forwards (from its first node) or backwards. */
    private record Hop(int edge, boolean forward) {
    }

    /**
     * A way to leave a junction: along an edge, forwards or backwards, after the hops through the junction
     * that lead to it.
     */
    private record Option(int edge, boolean forward, double relative, double later, List<Hop> via, MapPoint ahead) {
    }

    private final TrailGraph graph;
    private Turn planned = Turn.NONE;
    /** The edge the skier is on, or -1 when not on a trail. */
    private int edge = -1;
    /** True if the skier goes from the edge's first node to its second. */
    private boolean forward;
    /** How far along the edge the skier is, in pixels, counted in the direction of travel. */
    private double along;
    /** Why the skier stands still at a node, or {@link Stop#NONE}. */
    private Stop stopped = Stop.NONE;
    /** The edges still to ski through a junction to the chosen trail. */
    private final ArrayDeque<Hop> route = new ArrayDeque<>();

    /**
     * @param graph the trails to follow
     */
    public TrailFollower(TrailGraph graph) {
        this.graph = graph;
    }

    /**
     * Puts the skier on the nearest trail, going the way that is closest to the heading.
     * @param at where the skier is
     * @param heading the way the skier faces, in radians clockwise from straight up
     * @return the place on the trail, or null if there are no trails
     */
    public Step start(MapPoint at, double heading) {
        TrailGraph.Place place = graph.nearest(at);
        stopped = Stop.NONE;
        route.clear();
        if (place == null) {
            edge = -1;
            return null;
        }
        TrailGraph.Edge e = graph.edge(place.edge());
        MapPoint ahead = e.pointAt(Math.min(e.length(), place.distance() + 3));
        MapPoint behind = e.pointAt(Math.max(0, place.distance() - 3));
        double forwards = Math.atan2(ahead.x() - behind.x(), behind.y() - ahead.y());
        edge = place.edge();
        forward = Math.abs(angleBetween(heading, forwards)) <= Math.PI / 2;
        along = forward ? place.distance() : e.length() - place.distance();
        return here(Stop.NONE);
    }

    /**
     * @param turn the choice for the next junction
     */
    public void plan(Turn turn) {
        planned = turn;
    }

    /**
     * @return the choice for the next junction
     */
    public Turn getPlanned() {
        return planned;
    }

    /**
     * @return the edge the skier is on, or -1 when not on a trail
     */
    public int getEdge() {
        return edge;
    }

    /**
     * @return true if the skier goes from the edge's first node to its second
     */
    public boolean isForward() {
        return forward;
    }

    /**
     * @return how far the skier is from the start of the edge (its first node), in pixels
     */
    public double getDistanceOnEdge() {
        return edge < 0 ? 0 : forward ? along : graph.edge(edge).length() - along;
    }

    /** Turns the skier around on the trail. */
    public void turnAround() {
        if (edge >= 0) {
            forward = !forward;
            along = graph.edge(edge).length() - along;
        }
        planned = Turn.NONE;
        stopped = Stop.NONE;
        route.clear();
    }

    /**
     * Skis a distance along the trails, through the junctions on the way.
     * @param pixels how far to ski
     * @return where the skier ends up, and why it stopped early if it did
     */
    public Step advance(double pixels) {
        if (edge < 0) {
            return null;
        }
        double left = Math.max(0, pixels);
        // Each round passes one node; the limit only guards against a broken network.
        for (int round = 0; round < 10_000; round++) {
            double room = graph.edge(edge).length() - along;
            if (left <= room && (left > 0 || room > 0)) {
                along += left;
                stopped = Stop.NONE;
                return here(Stop.NONE);
            }
            left -= Math.max(0, room);
            along = graph.edge(edge).length();
            int node = forward ? graph.edge(edge).to() : graph.edge(edge).from();
            if (route.isEmpty()) {
                List<Option> options = options(node);
                Option chosen = choose(options);
                if (chosen == null) {
                    stopped = options.isEmpty() ? Stop.TRAIL_ENDS : Stop.CHOOSE_WAY;
                    return here(stopped);
                }
                route.addAll(chosen.via());
                route.add(new Hop(chosen.edge(), chosen.forward()));
            }
            Hop next = route.poll();
            stopped = Stop.NONE;
            edge = next.edge();
            forward = next.forward();
            along = 0;
        }
        return here(Stop.NONE);
    }

    /**
     * @return why the skier stands still at a node, or {@link Stop#NONE} if it can go on
     */
    public Stop getStop() {
        return stopped;
    }

    private Step here(Stop stop) {
        TrailGraph.Edge e = graph.edge(edge);
        MapPoint position = pointOnEdge(along);
        MapPoint ahead = pointOnEdge(Math.min(e.length(), along + HEADING_LENGTH));
        MapPoint behind = pointOnEdge(Math.max(0, along - HEADING_LENGTH));
        if (ahead.distanceTo(behind) < 0.5) {
            behind = pointOnEdge(0);
            ahead = pointOnEdge(e.length());
        }
        double heading = Math.atan2(ahead.x() - behind.x(), behind.y() - ahead.y());
        return new Step(position, heading, stop);
    }

    private MapPoint pointOnEdge(double distance) {
        TrailGraph.Edge e = graph.edge(edge);
        return e.pointAt(forward ? distance : e.length() - distance);
    }

    /**
     * The ways to leave the junction the skier has come to, except straight back along the edge the skier
     * came on. The junction is the node and the nodes close by that short edges join to it.
     */
    private List<Option> options(int node) {
        List<Option> options = List.of();
        for (double reach : JUNCTION_REACHES) {
            options = options(node, reach);
            if (options.size() <= 3) {
                break;
            }
        }
        return options;
    }

    private List<Option> options(int node, double reach) {
        double arriving = direction(edge, !forward, DIRECTION_LENGTH) + Math.PI;
        Map<Integer, List<Hop>> inside = junction(node, reach);
        List<Option> options = new ArrayList<>();
        for (Map.Entry<Integer, List<Hop>> at : inside.entrySet()) {
            int from = at.getKey();
            for (int e : new LinkedHashSet<>(graph.edgesAt(from))) {
                TrailGraph.Edge candidate = graph.edge(e);
                boolean internal = e != edge && candidate.length() <= JUNCTION_LINK
                        && inside.containsKey(candidate.from()) && inside.containsKey(candidate.to());
                if (internal || (e != edge && isStub(e, from))) {
                    continue;
                }
                for (boolean fwd : new boolean[]{true, false}) {
                    if ((fwd ? candidate.from() : candidate.to()) != from) {
                        continue;
                    }
                    // Going back along the same edge is turning around, not a choice at the junction.
                    if (e == edge && fwd != forward) {
                        continue;
                    }
                    double leaving = direction(e, fwd, DIRECTION_LENGTH);
                    MapPoint ahead = along(e, fwd, SAME_TRAIL_ALONG)[1];
                    // The same trail traced twice by the thinning, side by side, is one way, not two.
                    boolean twin = options.stream().anyMatch(o -> o.ahead().distanceTo(ahead) <= SAME_TRAIL);
                    if (!twin) {
                        double later = angleBetween(arriving, direction(e, fwd, LATER_LENGTH));
                        options.add(new Option(e, fwd, angleBetween(arriving, leaving), later, at.getValue(), ahead));
                    }
                }
            }
        }
        return options;
    }

    /**
     * The nodes of the junction at a node: those that short edges lead to, not too far away, each with the
     * shortest way there through the junction. The edge the skier is on is not part of it.
     */
    private Map<Integer, List<Hop>> junction(int node, double reach) {
        Map<Integer, List<Hop>> paths = new LinkedHashMap<>();
        Map<Integer, Double> distances = new HashMap<>();
        PriorityQueue<Integer> queue = new PriorityQueue<>(Comparator.comparingDouble(distances::get));
        paths.put(node, List.of());
        distances.put(node, 0.0);
        queue.add(node);
        Set<Integer> done = new HashSet<>();
        while (!queue.isEmpty()) {
            int at = queue.poll();
            if (!done.add(at)) {
                continue;
            }
            for (int e : graph.edgesAt(at)) {
                TrailGraph.Edge link = graph.edge(e);
                if (e == edge || link.length() > JUNCTION_LINK) {
                    continue;
                }
                boolean fwd = link.from() == at;
                int other = fwd ? link.to() : link.from();
                double distance = distances.get(at) + link.length();
                if (distance > reach || distance >= distances.getOrDefault(other, Double.MAX_VALUE)) {
                    continue;
                }
                List<Hop> path = new ArrayList<>(paths.get(at));
                path.add(new Hop(e, fwd));
                paths.put(other, path);
                distances.put(other, distance);
                queue.add(other);
            }
        }
        return paths;
    }

    /**
     * The direction of a trail leaving a node, measured some way along it. Where the edge is short, the
     * measure goes on through nodes with only one way on, so a node that only splits a trail does not
     * matter.
     */
    private double direction(int e, boolean fwd, double length) {
        MapPoint[] ends = along(e, fwd, length);
        MapPoint start = ends[0];
        MapPoint end = ends[1];
        if (end.distanceTo(start) < 0.5) {
            return 0;
        }
        return Math.atan2(end.x() - start.x(), start.y() - end.y());
    }

    /**
     * Where a trail starts at a node, and where it is a distance along, going on through nodes with only one
     * way on.
     * @return the start and the point along
     */
    private MapPoint[] along(int e, boolean fwd, double length) {
        TrailGraph.Edge first = graph.edge(e);
        MapPoint start = fwd ? first.pointAt(0) : first.pointAt(first.length());
        MapPoint end = start;
        double left = length;
        int current = e;
        boolean currentForward = fwd;
        for (int hop = 0; hop < 8 && left > 0; hop++) {
            TrailGraph.Edge edgeNow = graph.edge(current);
            double d = Math.min(left, edgeNow.length());
            end = edgeNow.pointAt(currentForward ? d : edgeNow.length() - d);
            left -= edgeNow.length();
            int node = currentForward ? edgeNow.to() : edgeNow.from();
            List<Integer> at = graph.edgesAt(node);
            if (left <= 0 || at.size() != 2) {
                break;
            }
            int next = at.get(0) == current ? at.get(1) : at.get(0);
            if (next == current) {
                break;
            }
            currentForward = graph.edge(next).from() == node;
            current = next;
        }
        return new MapPoint[]{start, end};
    }

    /** Picks the way to go at a node, or null if the skier must stop. */
    /** True if the edge, left from the node, is a short stub that ends at once (see {@link #STUB}). */
    private boolean isStub(int e, int from) {
        TrailGraph.Edge candidate = graph.edge(e);
        if (candidate.length() > STUB || candidate.from() == candidate.to()) {
            return false;
        }
        int end = candidate.from() == from ? candidate.to() : candidate.from();
        return graph.edgesAt(end).size() == 1;
    }

    private Option choose(List<Option> options) {
        if (options.isEmpty()) {
            return null;
        }
        if (options.size() == 1) {
            return options.getFirst();
        }
        List<Option> byRelative = new ArrayList<>(options);
        byRelative.sort(Comparator.comparingDouble(Option::relative).thenComparingDouble(Option::later));
        Option leftmost = byRelative.getFirst();
        Option rightmost = byRelative.getLast();
        Option straightest = options.stream()
                .min(Comparator.comparingDouble(o -> Math.abs(o.relative()))).orElseThrow();
        // Straight on takes one of the middle trails when there are any, so that with three ways on every one
        // of them has its own key: the leftmost is left, the rightmost is right, and the middle one is straight
        // on, even where it is not the straightest.
        Option straight = byRelative.size() >= 3
                ? byRelative.subList(1, byRelative.size() - 1).stream()
                        .min(Comparator.comparingDouble(o -> Math.abs(o.relative()))).orElseThrow()
                : straightest;
        // Standing at a junction waiting for a choice, left and right simply mean the leftmost and
        // rightmost trail. So do they at a fork, where both arms go on ahead.
        boolean waiting = stopped == Stop.CHOOSE_WAY;
        boolean fork = byRelative.size() == 2 && Math.abs(leftmost.relative()) <= FORK
                && Math.abs(rightmost.relative()) <= FORK
                && rightmost.relative() - leftmost.relative() >= FORK_APART;
        // Two trails that both go on ahead, close to each other in direction, are neither clearly left nor
        // right: then right takes the one to the right of the trail straight on, so that every trail out of
        // every junction can be chosen, and the same for left.
        boolean rightAhead = rightmost != straightest && Math.abs(rightmost.relative()) <= FORK
                && Math.abs(straightest.relative()) <= FORK;
        boolean leftAhead = leftmost != straightest && Math.abs(leftmost.relative()) <= FORK
                && Math.abs(straightest.relative()) <= FORK;
        Option chosen = null;
        // Five ways (four out): the trail between the straight one and the outermost on one side is chosen by
        // pressing that side twice. In other junctions pressing twice is as pressing once.
        Turn turn = planned;
        if (turn == Turn.LEFT2 || turn == Turn.RIGHT2) {
            boolean left = turn == Turn.LEFT2;
            if (byRelative.size() >= 4) {
                for (Option o : byRelative) {
                    boolean inner = o != straight && o != leftmost && o != rightmost
                            && (left ? o.relative() < straight.relative() : o.relative() > straight.relative());
                    if (inner) {
                        planned = Turn.NONE;
                        return o;
                    }
                }
            }
            turn = left ? Turn.LEFT : Turn.RIGHT;
        }
        if (turn == Turn.RIGHT
                && (waiting || fork || rightAhead || isRight(rightmost, byRelative.get(byRelative.size() - 2)))) {
            chosen = rightmost;
        } else if (turn == Turn.LEFT && (waiting || fork || leftAhead || isLeft(leftmost, byRelative.get(1)))) {
            chosen = leftmost;
        } else if (turn == Turn.STRAIGHT) {
            chosen = straight;
        }
        if (chosen != null) {
            planned = Turn.NONE;
            return chosen;
        }
        return Math.abs(straightest.relative()) <= STRAIGHT_ON ? straightest : null;
    }

    /** True if the rightmost trail really is a way to the right, next to the one left of it. */
    private static boolean isRight(Option rightmost, Option next) {
        return rightmost.relative() >= SIDE
                || (rightmost.relative() > 0 && rightmost.relative() - next.relative() >= APART);
    }

    private static boolean isLeft(Option leftmost, Option next) {
        return leftmost.relative() <= -SIDE
                || (leftmost.relative() < 0 && next.relative() - leftmost.relative() >= APART);
    }

    /**
     * @param from a direction, in radians
     * @param to another direction, in radians
     * @return the angle from one direction to the other, between -π and π (positive is clockwise)
     */
    public static double angleBetween(double from, double to) {
        double d = to - from;
        return Math.atan2(Math.sin(d), Math.cos(d));
    }
}

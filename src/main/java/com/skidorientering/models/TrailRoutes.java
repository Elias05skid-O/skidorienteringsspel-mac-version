package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * The fastest way along the trails to a control, for skiing that follows the trails (Följ spåren and SkiErg):
 * the camera frames it so a way there is always seen, and knows when no junction is left before the control.
 * Only the network the start is on counts, so a control or finish off the trails is reached from the nearest
 * place on that network. As js/trailRoutes.js in the web game.
 */
public final class TrailRoutes {
    /**
     * How far each node is from a point along the trails, and the edge to take from it towards the point.
     * @param point the point
     * @param place the nearest place to it on the network
     * @param cost pixels along the trails from each node to the point
     * @param via the edge to take from each node, or -1 at the ends of the point's own edge
     */
    public record Field(MapPoint point, TrailGraph.Place place, double[] cost, int[] via) {
    }

    /**
     * A way along the trails.
     * @param points the points of the way, in order
     * @param ahead true if it goes on the way the skier goes
     * @param junction true if it passes a junction before the point
     */
    public record Route(List<MapPoint> points, boolean ahead, boolean junction) {
    }

    private final TrailGraph graph;
    private final List<Integer> reachable;
    private final Map<Integer, Field> fields = new HashMap<>();

    /**
     * @param graph the trails
     * @param startEdge the edge the skier starts on (the network reached from it is the one that counts)
     */
    public TrailRoutes(TrailGraph graph, int startEdge) {
        this.graph = graph;
        Set<Integer> edges = new LinkedHashSet<>();
        Set<Integer> seen = new HashSet<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        if (startEdge >= 0) {
            queue.push(graph.edge(startEdge).from());
            queue.push(graph.edge(startEdge).to());
        }
        while (!queue.isEmpty()) {
            int node = queue.pop();
            if (!seen.add(node)) {
                continue;
            }
            for (int e : graph.edgesAt(node)) {
                edges.add(e);
                TrailGraph.Edge edge = graph.edge(e);
                queue.push(edge.from() == node ? edge.to() : edge.from());
            }
        }
        reachable = new ArrayList<>(edges);
    }

    /**
     * @param p a position
     * @return the nearest place on the network the start is on, or null if there is none
     */
    public TrailGraph.Place nearest(MapPoint p) {
        TrailGraph.Place best = null;
        for (int e : reachable) {
            TrailGraph.Edge edge = graph.edge(e);
            double distance = edge.project(p, 0, Double.POSITIVE_INFINITY);
            double gap = edge.pointAt(distance).distanceTo(p);
            if (best == null || gap < best.gap()) {
                best = new TrailGraph.Place(e, distance, gap);
            }
        }
        return best;
    }

    /**
     * How far each junction is from a point along the trails, and the way there: worked out once per point.
     * @param key what to remember it by (such as the index of the control)
     * @param p the point
     * @return the field, or null if there are no trails
     */
    public Field field(int key, MapPoint p) {
        if (fields.containsKey(key)) {
            return fields.get(key);
        }
        TrailGraph.Place place = nearest(p);
        Field field = null;
        if (place != null) {
            int n = graph.nodeCount();
            double[] cost = new double[n];
            int[] via = new int[n];
            Arrays.fill(cost, Double.POSITIVE_INFINITY);
            Arrays.fill(via, -1);
            TrailGraph.Edge target = graph.edge(place.edge());
            cost[target.from()] = place.distance();
            cost[target.to()] = Math.min(cost[target.to()], target.length() - place.distance());
            PriorityQueue<double[]> heap = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
            heap.add(new double[]{cost[target.from()], target.from()});
            heap.add(new double[]{cost[target.to()], target.to()});
            while (!heap.isEmpty()) {
                double[] top = heap.poll();
                int node = (int) top[1];
                if (top[0] > cost[node]) {
                    continue;
                }
                for (int e : graph.edgesAt(node)) {
                    TrailGraph.Edge edge = graph.edge(e);
                    int other = edge.from() == node ? edge.to() : edge.from();
                    double next = top[0] + edge.length();
                    if (next < cost[other]) {
                        cost[other] = next;
                        via[other] = e;
                        heap.add(new double[]{next, other});
                    }
                }
            }
            field = new Field(p, place, cost, via);
        }
        fields.put(key, field);
        return field;
    }

    /**
     * The fastest way from a place on the trails to the point of a field.
     * @param field the field of the point
     * @param edge the edge the place is on
     * @param distance how far along the edge from its start
     * @param forward the way the skier goes on the edge, or null if either way is fine
     * @param near junctions this near the point do not count (the control is taken before them)
     * @return the way, or null if there is none
     */
    public Route route(Field field, int edge, double distance, Boolean forward, double near) {
        if (field == null || edge < 0) {
            return null;
        }
        TrailGraph.Edge here = graph.edge(edge);
        TrailGraph.Place target = field.place();
        List<MapPoint> points = new ArrayList<>();
        Boolean only = null;
        if (edge == target.edge()) {
            boolean aheadDirect = forward == null
                    || (forward ? target.distance() >= distance : target.distance() <= distance);
            double direct = Math.abs(target.distance() - distance);
            double round = forward == null ? Double.POSITIVE_INFINITY
                    : (forward ? here.length() - distance : distance) + field.cost()[forward ? here.to() : here.from()];
            // On the control's own edge: straight there, unless it is behind and the way round is shorter.
            if (aheadDirect || direct <= round) {
                along(points, edge, distance, target.distance());
                return new Route(points, aheadDirect, false);
            }
            only = forward;
        }
        double viaTo = here.length() - distance + field.cost()[here.to()];
        double viaFrom = distance + field.cost()[here.from()];
        if (Double.isInfinite(Math.min(viaTo, viaFrom))) {
            return null;
        }
        boolean toEnd = only != null ? only : viaTo <= viaFrom;
        along(points, edge, distance, toEnd ? here.length() : 0);
        int node = toEnd ? here.to() : here.from();
        boolean ahead = forward == null || forward == toEnd;
        boolean junction = false;
        for (int hop = 0; hop < 100_000; hop++) {
            if (graph.node(node).distanceTo(field.point()) > near && isJunction(node)) {
                junction = true;
            }
            int e = field.via()[node];
            if (e < 0) {
                break;
            }
            TrailGraph.Edge next = graph.edge(e);
            boolean forwards = next.from() == node;
            along(points, e, forwards ? 0 : next.length(), forwards ? next.length() : 0);
            node = forwards ? next.to() : next.from();
        }
        TrailGraph.Edge last = graph.edge(target.edge());
        along(points, target.edge(), node == last.from() ? 0 : last.length(), target.distance());
        return new Route(points, ahead, junction);
    }

    /** Adds the points of an edge from one distance along it to another, in that order. */
    private void along(List<MapPoint> points, int e, double from, double to) {
        TrailGraph.Edge edge = graph.edge(e);
        List<MapPoint> own = edge.points();
        points.add(edge.pointAt(from));
        double walked = 0;
        double[] distances = new double[own.size()];
        for (int i = 1; i < own.size(); i++) {
            walked += own.get(i).distanceTo(own.get(i - 1));
            distances[i] = walked;
        }
        if (from <= to) {
            for (int i = 0; i < own.size(); i++) {
                if (distances[i] > from && distances[i] < to) {
                    points.add(own.get(i));
                }
            }
        } else {
            for (int i = own.size() - 1; i >= 0; i--) {
                if (distances[i] < from && distances[i] > to) {
                    points.add(own.get(i));
                }
            }
        }
        points.add(edge.pointAt(to));
    }

    /** True if more than two ways meet at a node, not counting short stubs that end at once. */
    private boolean isJunction(int node) {
        int ways = 0;
        for (int e : new LinkedHashSet<>(graph.edgesAt(node))) {
            TrailGraph.Edge edge = graph.edge(e);
            if (edge.from() == edge.to()) {
                ways += 2;
                continue;
            }
            int end = edge.from() == node ? edge.to() : edge.from();
            if (edge.length() <= TrailFollower.STUB && graph.edgesAt(end).size() == 1) {
                continue;
            }
            ways++;
        }
        return ways > 2;
    }
}

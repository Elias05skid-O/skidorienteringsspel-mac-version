package com.skidorientering.models;

import com.skidorientering.models.mapanalysis.MapPoint;
import com.skidorientering.models.mapanalysis.TrailGraph;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Help to follow a trail when skiing freely: on a trail, steering roughly along it bends the direction so the
 * skier follows the trail, also round bends and the way the stick points at junctions. Steering clearly away
 * from the trail leaves it as usual. As trailAssist.js in the web game.
 */
public final class TrailAssist {

    /** How near a trail the skier must be for the help, in meters. */
    private static final double CAPTURE_METERS = 7;
    /** Steering at most this far from the trail's direction starts following it, in degrees … */
    private static final double START_DEGREES = 40;
    /** … and while following, this far keeps following (so a slight wobble does not drop the trail). */
    private static final double KEEP_DEGREES = 60;
    /**
     * The trail's direction is judged over this far ahead, in meters: long enough that the small steps of the
     * drawn trail do not count.
     */
    private static final double JUDGE_METERS = 8;
    /** The skier aims at the middle of the trail this far ahead, in meters: shorter is more exact. */
    private static final double AIM_METERS = 5;
    /**
     * Where aiming does not work (a stretch that turns back near a junction), the skier goes along the trail's
     * direction and is pulled in towards its middle this strongly instead.
     */
    private static final double PULL = 0.6;
    /** Aiming is used only when the aim is at most this far from the trail's direction, in degrees. */
    private static final double AIM_DEGREES = 60;

    private final TrailGraph graph;
    private final double capture;
    private final double judge;
    private final double aim;
    private final double cell;
    /** For each edge, the distance along it at each of its points. */
    private final double[][] distances;
    /** The stretches of trail (edge, index of the end point) in each cell of the map. */
    private final Map<Long, List<int[]>> cells = new HashMap<>();
    private boolean following;

    /**
     * @param graph the trails
     * @param metersPerPixel the map's scale
     */
    public TrailAssist(TrailGraph graph, double metersPerPixel) {
        this.graph = graph;
        this.capture = CAPTURE_METERS / metersPerPixel;
        this.judge = JUDGE_METERS / metersPerPixel;
        this.aim = AIM_METERS / metersPerPixel;
        this.cell = Math.max(8, capture * 2);
        distances = new double[graph.edgeCount()][];
        for (int e = 0; e < graph.edgeCount(); e++) {
            List<MapPoint> points = graph.edge(e).points();
            double[] d = new double[points.size()];
            for (int i = 1; i < points.size(); i++) {
                d[i] = d[i - 1] + points.get(i).distanceTo(points.get(i - 1));
                index(e, i, points.get(i - 1), points.get(i));
            }
            distances[e] = d;
        }
    }

    private static long key(long x, long y) {
        return (x << 32) ^ (y & 0xffffffffL);
    }

    private void index(int e, int i, MapPoint a, MapPoint b) {
        long x0 = (long) Math.floor(Math.min(a.x(), b.x()) / cell);
        long x1 = (long) Math.floor(Math.max(a.x(), b.x()) / cell);
        long y0 = (long) Math.floor(Math.min(a.y(), b.y()) / cell);
        long y1 = (long) Math.floor(Math.max(a.y(), b.y()) / cell);
        for (long x = x0; x <= x1; x++) {
            for (long y = y0; y <= y1; y++) {
                cells.computeIfAbsent(key(x, y), k -> new ArrayList<>()).add(new int[] {e, i});
            }
        }
    }

    /**
     * The direction to ski in.
     *
     * @param at where the skier is, in map pixels
     * @param dirX the direction steered, along x (any length; 0, 0 = not steering)
     * @param dirY the direction steered, along y
     * @return {x, y}: a unit vector along the trail when steering roughly along one, else the direction steered
     *     (made a unit vector)
     */
    public double[] direction(MapPoint at, double dirX, double dirY) {
        double steered = Math.hypot(dirX, dirY);
        if (steered == 0) {
            following = false;
            return new double[] {dirX, dirY};
        }
        dirX /= steered;
        dirY /= steered;
        double limit = Math.cos(Math.toRadians(following ? KEEP_DEGREES : START_DEGREES));
        long cx = (long) Math.floor(at.x() / cell);
        long cy = (long) Math.floor(at.y() / cell);
        double bestScore = Double.NEGATIVE_INFINITY;
        double[] best = null;
        for (long x = cx - 1; x <= cx + 1; x++) {
            for (long y = cy - 1; y <= cy + 1; y++) {
                for (int[] stretch : cells.getOrDefault(key(x, y), List.of())) {
                    TrailGraph.Edge edge = graph.edge(stretch[0]);
                    int i = stretch[1];
                    MapPoint a = edge.points().get(i - 1);
                    MapPoint b = edge.points().get(i);
                    double dx = b.x() - a.x();
                    double dy = b.y() - a.y();
                    double lengthSquared = dx * dx + dy * dy;
                    if (lengthSquared == 0) {
                        continue;
                    }
                    double t = Math.max(0, Math.min(1,
                            ((at.x() - a.x()) * dx + (at.y() - a.y()) * dy) / lengthSquared));
                    double nearX = a.x() + dx * t;
                    double nearY = a.y() + dy * t;
                    double gap = Math.hypot(nearX - at.x(), nearY - at.y());
                    if (gap > capture) {
                        continue;
                    }
                    // Along the trail the way the skier steers, aiming a bit ahead so bends are followed smoothly.
                    int forward = dx * dirX + dy * dirY >= 0 ? 1 : -1;
                    double along = distances[stretch[0]][i - 1] + t * Math.sqrt(lengthSquared);
                    MapPoint ahead = edge.pointAt(along + forward * judge);
                    double tx = ahead.x() - nearX;
                    double ty = ahead.y() - nearY;
                    double length = Math.hypot(tx, ty);
                    if (length < judge * 0.3) {
                        // At the end of the stretch: its own direction.
                        tx = dx * forward;
                        ty = dy * forward;
                        length = Math.sqrt(lengthSquared);
                    }
                    tx /= length;
                    ty /= length;
                    // Whether the trail goes the way steered is judged by the trail's own direction …
                    double match = tx * dirX + ty * dirY;
                    if (match < limit) {
                        continue;
                    }
                    // The best stretch points most like the stick; nearer ones win a little at junctions.
                    double score = match - 0.2 * gap / capture;
                    if (score > bestScore) {
                        bestScore = score;
                        // … but the skier aims at the middle of the trail a bit ahead, which brings it back on.
                        MapPoint target = edge.pointAt(along + forward * aim);
                        best = new double[] {tx, ty, nearX, nearY, gap, target.x(), target.y()};
                    }
                }
            }
        }
        if (best == null) {
            following = false;
            return new double[] {dirX, dirY};
        }
        following = true;
        double ax = best[5] - at.x();
        double ay = best[6] - at.y();
        double aimLength = Math.hypot(ax, ay);
        if (aimLength > aim * 0.5 && (ax * best[0] + ay * best[1]) / aimLength >= Math.cos(Math.toRadians(AIM_DEGREES))) {
            return new double[] {ax / aimLength, ay / aimLength};
        }
        // Along the trail's direction, pulled in towards its middle the more the further out the skier is.
        double gap = best[4];
        double pull = gap > 0 ? PULL * Math.min(1, gap / capture) / gap : 0;
        double x = best[0] + (best[2] - at.x()) * pull;
        double y = best[1] + (best[3] - at.y()) * pull;
        double length = Math.hypot(x, y);
        return new double[] {x / length, y / length};
    }
}

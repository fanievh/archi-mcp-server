package net.vheerden.archi.mcp.model.routing;

import java.util.List;

/**
 * How much room a connection label has to another connection's drawn line, and how much it needs. Shared by the label
 * optimizer and the layout-quality assessor, so a label the optimizer calls cramped is one the assessor reports.
 */
public final class LabelLineClearance {

    /**
     * Room (px) a label needs to every other connection's line to be read as its own line's label: half the height of
     * a capital letter, about 12 px in Archi's default connection font. A project choice, not a published figure: no
     * source gives one. It was set on two real models, where labels had either less than 4 px or more than 9, so any
     * value between sorts them the same way. It is also more than the 5 px a label keeps to its own horizontal or
     * vertical line, so beside such a line a label with this much room is nearest its own. Beside a diagonal its own
     * line can be further off, and another one nearer.
     */
    public static final double LEGIBLE_PX = 6.0;

    private LabelLineClearance() {
    }

    /**
     * Distance in px from a label box to a drawn line: 0 when the line touches the box, infinite when the line has no
     * segment.
     */
    public static double distance(double x, double y, double width, double height, List<double[]> line) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < line.size() - 1 && nearest > 0; i++) {
            nearest = Math.min(nearest, segmentDistance(line.get(i), line.get(i + 1), x, y, x + width, y + height));
        }
        return nearest;
    }

    /** Zero where the two meet; else the nearest points are a segment end and the box, or a corner and the segment. */
    private static double segmentDistance(double[] p, double[] q, double left, double top, double right,
            double bottom) {
        if (meets(p, q, left, top, right, bottom)) {
            return 0;
        }
        double nearest = Math.min(boxDistance(p, left, top, right, bottom), boxDistance(q, left, top, right, bottom));
        for (double cx : new double[]{left, right}) {
            for (double cy : new double[]{top, bottom}) {
                nearest = Math.min(nearest, segmentToPoint(p, q, cx, cy));
            }
        }
        return nearest;
    }

    /** Whether the segment has a point in the box, its edges included: the stretch inside both axes' bands is not empty. */
    private static boolean meets(double[] p, double[] q, double left, double top, double right, double bottom) {
        double[] low = {left, top};
        double[] high = {right, bottom};
        double from = 0;
        double to = 1;
        for (int axis = 0; axis < 2; axis++) {
            double d = q[axis] - p[axis];
            if (d == 0) {
                if (p[axis] < low[axis] || p[axis] > high[axis]) {
                    return false;
                }
                continue;
            }
            double a = (low[axis] - p[axis]) / d;
            double b = (high[axis] - p[axis]) / d;
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        return from <= to;
    }

    private static double boxDistance(double[] p, double left, double top, double right, double bottom) {
        return Math.hypot(Math.max(0, Math.max(left - p[0], p[0] - right)),
                Math.max(0, Math.max(top - p[1], p[1] - bottom)));
    }

    private static double segmentToPoint(double[] p, double[] q, double x, double y) {
        double dx = q[0] - p[0];
        double dy = q[1] - p[1];
        double lengthSquared = dx * dx + dy * dy;
        double t = lengthSquared == 0 ? 0
                : Math.max(0, Math.min(1, ((x - p[0]) * dx + (y - p[1]) * dy) / lengthSquared));
        return Math.hypot(p[0] + t * dx - x, p[1] + t * dy - y);
    }
}

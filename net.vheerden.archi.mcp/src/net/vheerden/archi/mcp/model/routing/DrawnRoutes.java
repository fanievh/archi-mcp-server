package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.List;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.geometry.GeometryUtils;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/** Compares two finished routes the way the layout assessment does; used by passes that may not make one worse. */
final class DrawnRoutes {

    private DrawnRoutes() {
    }

    /** The line as Archi draws it, from face to face. */
    static List<AbsoluteBendpointDto> drawn(List<AbsoluteBendpointDto> path,
            RoutingPipeline.ConnectionEndpoints conn) {
        List<double[]> full = new ArrayList<>();
        full.add(new double[] {conn.source().centerX(), conn.source().centerY()});
        path.forEach(p -> full.add(new double[] {p.x(), p.y()}));
        full.add(new double[] {conn.target().centerX(), conn.target().centerY()});
        return GeometryUtils.clipPathToRectEdges(full, rect(conn.source()), rect(conn.target())).stream()
                .map(p -> new AbsoluteBendpointDto((int) Math.round(p[0]), (int) Math.round(p[1]))).toList();
    }

    private static double[] rect(RoutingRect r) {
        return new double[] {r.x(), r.y(), r.width(), r.height()};
    }

    /** How often the two lines cross; touching or running along each other is no crossing. */
    static int crossings(List<AbsoluteBendpointDto> one, List<AbsoluteBendpointDto> other) {
        int count = 0;
        for (int i = 0; i + 1 < one.size(); i++) {
            for (int j = 0; j + 1 < other.size(); j++) {
                if (RoutingPipeline.segmentsIntersect(one.get(i).x(), one.get(i).y(), one.get(i + 1).x(),
                        one.get(i + 1).y(), other.get(j).x(), other.get(j).y(), other.get(j + 1).x(),
                        other.get(j + 1).y())) {
                    count++;
                }
            }
        }
        return count;
    }

    /** How many pairs of parallel segments run beside each other with less than {@code gap} px between them. */
    static int runsBeside(List<AbsoluteBendpointDto> one, List<AbsoluteBendpointDto> other, int gap) {
        int count = 0;
        for (int i = 0; i + 1 < one.size(); i++) {
            for (int j = 0; j + 1 < other.size(); j++) {
                if (beside(one.get(i), one.get(i + 1), other.get(j), other.get(j + 1), gap)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean beside(AbsoluteBendpointDto a, AbsoluteBendpointDto b, AbsoluteBendpointDto c,
            AbsoluteBendpointDto d, int gap) {
        if (a.x() == b.x() && c.x() == d.x()) {
            return Math.abs(a.x() - c.x()) < gap && overlap(a.y(), b.y(), c.y(), d.y());
        }
        return a.y() == b.y() && c.y() == d.y() && Math.abs(a.y() - c.y()) < gap
                && overlap(a.x(), b.x(), c.x(), d.x());
    }

    private static boolean overlap(int a, int b, int c, int d) {
        return Math.min(Math.max(a, b), Math.max(c, d)) > Math.max(Math.min(a, b), Math.min(c, d));
    }
}

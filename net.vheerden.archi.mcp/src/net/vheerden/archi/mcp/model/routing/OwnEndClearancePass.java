package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.EdgeAttachmentCalculator.Face;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Replaces a finished route that runs through its own source or target.
 *
 * <p>The search finds a way outside both boxes. Attaching the line to a face can undo that: the face is chosen
 * from the distance between the centres, so on a wide box it can be the far end, and the line then turns back
 * through the box. The later stages test a route against the other elements only. The choice of the face stays as
 * it is, because the ports of every line on that box depend on it; only the one route is replaced.</p>
 *
 * <p>The replacement is a straight line between the boxes or a route searched from face to face with both boxes as
 * obstacles. It meets no element. Of those that do not, one that shares no line with another route is
 * taken first, then the one with the fewest crossings. Where there is none, the route stays and the layout
 * assessment reports it. A connection between a box and one that lies in it is left alone: its route has to run
 * inside the outer box.</p>
 *
 * <p>It runs once, on the routes that will be written ({@link WrittenRoutes}), so that it does not change which attempt is
 * chosen.</p>
 */
final class OwnEndClearancePass {

    private static final int OUT = RoutingPipeline.DEFAULT_MARGIN;

    /** How far inside its own box a line has to run to be replaced, in px; less is a touch of the edge. */
    private static final int THROUGH = 5;

    private OwnEndClearancePass() {
    }

    /**
     * Replaces what it can, in the order of {@code connections}; the routes are changed in place.
     *
     * @return the ids of the connections whose route it replaced; none of those meets an element
     */
    static Set<String> run(List<ConnectionEndpoints> connections, Map<String, List<AbsoluteBendpointDto>> routed) {
        RoutingPipeline search = new RoutingPipeline();
        Map<String, ConnectionEndpoints> byId = new HashMap<>();
        connections.forEach(c -> byId.put(c.connectionId(), c));
        Set<String> replaced = new HashSet<>();
        for (ConnectionEndpoints conn : connections) {
            List<AbsoluteBendpointDto> path = routed.get(conn.connectionId());
            if (path == null || !runsThroughOwnEnd(path, conn)) {
                continue;
            }
            List<List<AbsoluteBendpointDto>> others = routed.entrySet().stream()
                    .filter(e -> !e.getKey().equals(conn.connectionId()) && byId.containsKey(e.getKey()))
                    .map(e -> DrawnRoutes.drawn(e.getValue(), byId.get(e.getKey()))).toList();
            List<AbsoluteBendpointDto> better = replacement(conn, others, search);
            if (better != null) {
                path.clear();
                path.addAll(better);
                replaced.add(conn.connectionId());
            }
        }
        return replaced;
    }

    /**
     * As drawn: a line that starts at a corner can pass a box that the same line from the middle would meet. Nothing
     * to do for a connection of a box with itself or with one that lies in it.
     */
    private static boolean runsThroughOwnEnd(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn) {
        return RoutingPipeline.ownEndsToAvoid(conn.source(), conn.target()).size() == 2
                && meetsAnEnd(DrawnRoutes.drawn(path, conn), conn, THROUGH);
    }

    private static List<AbsoluteBendpointDto> replacement(ConnectionEndpoints conn,
            List<List<AbsoluteBendpointDto>> others, RoutingPipeline search) {
        List<List<AbsoluteBendpointDto>> candidates = new ArrayList<>();
        List<AbsoluteBendpointDto> line = FreeStraightLinePass.straightLine(conn.source(), conn.target());
        if (line != null && isClear(line, conn)) {
            candidates.add(line);
        }
        // The ports that lie opposite the other box give the shortest routes; the middles are the second choice.
        for (boolean opposite : new boolean[] {true, false}) {
            if (candidates.stream().anyMatch(c -> beside(c, conn, others) == 0 && crossings(c, conn, others) == 0)) {
                break;
            }
            addSearched(candidates, conn, opposite, search);
        }
        return candidates.stream().min(Comparator
                .comparingInt((List<AbsoluteBendpointDto> c) -> beside(c, conn, others))
                .thenComparingInt(c -> crossings(c, conn, others))
                .thenComparingInt(List::size)
                .thenComparingInt(c -> length(DrawnRoutes.drawn(c, conn)))).orElse(null);
    }

    private static void addSearched(List<List<AbsoluteBendpointDto>> candidates, ConnectionEndpoints conn,
            boolean opposite, RoutingPipeline search) {
        List<RoutingRect> blocked = new ArrayList<>(conn.obstacles());
        blocked.addAll(conn.overhangs());
        blocked.add(conn.source());
        blocked.add(conn.target());
        for (Face from : Face.values()) {
            for (Face to : Face.values()) {
                AbsoluteBendpointDto start = port(conn.source(), conn.target(), from, opposite, OUT);
                AbsoluteBendpointDto end = port(conn.target(), conn.source(), to, opposite, OUT);
                List<AbsoluteBendpointDto> path = new ArrayList<>();
                path.add(port(conn.source(), conn.target(), from, opposite,
                        EdgeAttachmentCalculator.TERMINAL_FACE_MARGIN));
                path.add(start);
                path.addAll(search.routeConnection(at(start), at(end), blocked, conn.groupBoundaries()));
                path.add(end);
                path.add(port(conn.target(), conn.source(), to, opposite,
                        EdgeAttachmentCalculator.TERMINAL_FACE_MARGIN));
                RoutingPipeline.removeDuplicatePoints(path);
                RoutingPipeline.removeCollinearPoints(path);
                if (isClear(path, conn)) {
                    candidates.add(path);
                }
            }
        }
    }

    private static RoutingRect at(AbsoluteBendpointDto point) {
        return new RoutingRect(point.x(), point.y(), 0, 0, null);
    }

    /** The point {@code out} px in front of {@code face}, in its middle or as near the other box's middle as it gets. */
    private static AbsoluteBendpointDto port(RoutingRect box, RoutingRect other, Face face, boolean opposite, int out) {
        int x = opposite ? within(other.centerX(), box.x(), box.width()) : box.centerX();
        int y = opposite ? within(other.centerY(), box.y(), box.height()) : box.centerY();
        return switch (face) {
            case LEFT -> new AbsoluteBendpointDto(box.x() - out, y);
            case RIGHT -> new AbsoluteBendpointDto(box.x() + box.width() + out, y);
            case TOP -> new AbsoluteBendpointDto(x, box.y() - out);
            case BOTTOM -> new AbsoluteBendpointDto(x, box.y() + box.height() + out);
        };
    }

    private static int within(int wanted, int low, int length) {
        int corner = Math.min(EdgeAttachmentCalculator.DEFAULT_CORNER_MARGIN, length / 2);
        return Math.max(low + corner, Math.min(low + length - corner, wanted));
    }

    /** As drawn: every segment upright or level, none inside either box, and none on another element. */
    private static boolean isClear(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn) {
        List<AbsoluteBendpointDto> drawn = DrawnRoutes.drawn(path, conn);
        for (int i = 0; i + 1 < drawn.size(); i++) {
            if (drawn.get(i).x() != drawn.get(i + 1).x() && drawn.get(i).y() != drawn.get(i + 1).y()) {
                return false; // the search found no way and gave the direct line
            }
        }
        return RoutingPipeline.findFirstObstacleViolation(drawn, conn.obstacles()) == null
                && RoutingPipeline.findFirstObstacleViolation(drawn, conn.overhangs()) == null
                && !meetsAnEnd(drawn, conn, 1);
    }

    /** Whether a segment runs more than {@code inset} px inside the source or the target. */
    private static boolean meetsAnEnd(List<AbsoluteBendpointDto> drawn, ConnectionEndpoints conn, int inset) {
        return RoutingPipeline.findFirstObstacleViolation(drawn,
                List.of(inside(conn.source(), inset), inside(conn.target(), inset))) != null;
    }

    private static RoutingRect inside(RoutingRect box, int inset) {
        return new RoutingRect(box.x() + inset, box.y() + inset, box.width() - 2 * inset, box.height() - 2 * inset,
                box.id());
    }

    private static int beside(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn,
            List<List<AbsoluteBendpointDto>> others) {
        List<AbsoluteBendpointDto> line = DrawnRoutes.drawn(path, conn);
        return others.stream()
                .mapToInt(o -> DrawnRoutes.runsBeside(line, o, FreeStraightLinePass.CLEARANCE_PX)).sum();
    }

    private static int crossings(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn,
            List<List<AbsoluteBendpointDto>> others) {
        List<AbsoluteBendpointDto> line = DrawnRoutes.drawn(path, conn);
        return others.stream().mapToInt(o -> DrawnRoutes.crossings(line, o)).sum();
    }

    private static int length(List<AbsoluteBendpointDto> line) {
        int length = 0;
        for (int i = 0; i + 1 < line.size(); i++) {
            length += Math.abs(line.get(i).x() - line.get(i + 1).x()) + Math.abs(line.get(i).y() - line.get(i + 1).y());
        }
        return length;
    }
}

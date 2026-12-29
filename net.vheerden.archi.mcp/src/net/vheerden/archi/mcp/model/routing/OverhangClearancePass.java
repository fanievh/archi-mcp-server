package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.EdgeAttachmentCalculator.Face;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Moves a connection's attachment point along its face when the line would leave along the edge of a
 * child of that element which reaches past the face.
 *
 * <p>An element's own children are not obstacles to its connections, so nothing earlier sees them. Only
 * a route that does run along such an edge is looked at. It changes only where the new line meets no element,
 * crosses no more of the other lines than before, runs beside no more of them, and makes no new zigzag or run
 * along another element's edge. Where no point on the face allows that, the route stays, and the layout
 * assessment reports it.</p>
 *
 * <p>It runs once, on the routes that will be written ({@link WrittenRoutes}). Run inside each attempt it would change which
 * attempt is chosen, and with it routes that have nothing to do with the child.</p>
 */
final class OverhangClearancePass {

    /** Preferred, then least, distance from the child's edge. */
    private static final int[] CLEARANCES = {
        EdgeAttachmentCalculator.VISUAL_DISTINGUISHABILITY_THRESHOLD, 4};

    /** Lines closer than two ports on one face may sit read as one. */
    private static final int APART = EdgeAttachmentCalculator.VISUAL_DISTINGUISHABILITY_THRESHOLD;

    /** Lines this close are drawn on top of each other and assessed as coincident. */
    private static final int MERGED = CoincidentSegmentDetector.DEFAULT_COORDINATE_TOLERANCE + 1;

    private OverhangClearancePass() {}

    /**
     * Moves what it can, in the order of {@code connections}; the routes are changed in place.
     *
     * @return the ids of the connections it moved; none of those meets an element
     */
    static Set<String> run(List<ConnectionEndpoints> connections, Map<String, List<AbsoluteBendpointDto>> routed) {
        Set<String> movedIds = new HashSet<>();
        if (connections.stream().allMatch(c -> c.overhangs().isEmpty())) {
            return movedIds;
        }
        Map<String, ConnectionEndpoints> byId = new HashMap<>();
        connections.forEach(c -> byId.put(c.connectionId(), c));
        for (ConnectionEndpoints conn : connections) {
            List<AbsoluteBendpointDto> path = routed.get(conn.connectionId());
            if (path == null || conn.overhangs().isEmpty()) {
                continue;
            }
            List<List<AbsoluteBendpointDto>> others = routed.entrySet().stream()
                    .filter(e -> !e.getKey().equals(conn.connectionId()) && byId.containsKey(e.getKey()))
                    .map(e -> DrawnRoutes.drawn(e.getValue(), byId.get(e.getKey()))).toList();
            int crossings = crossings(path, conn, others);
            int beside = beside(path, conn, others, APART);
            int merged = beside(path, conn, others, MERGED);
            List<RoutingRect> boxes = new ArrayList<>(conn.obstacles());
            boxes.add(conn.source());
            boxes.add(conn.target());
            boolean hugged = hugs(path, conn, boxes);
            if (clear(path, conn, c -> crossings(c, conn, others) <= crossings
                    && beside(c, conn, others, APART) <= beside
                    && beside(c, conn, others, MERGED) <= merged
                    && RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(c, conn), conn.obstacles()) == null
                    && (hugged || !hugs(c, conn, boxes))
                    && !RoutingPipeline.pathHasZigzag(DrawnRoutes.drawn(c, conn).stream()
                            .map(p -> new double[] {p.x(), p.y()}).toList()))) {
                movedIds.add(conn.connectionId());
            }
        }
        return movedIds;
    }

    private static int crossings(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn,
            List<List<AbsoluteBendpointDto>> others) {
        List<AbsoluteBendpointDto> line = DrawnRoutes.drawn(path, conn);
        return others.stream().mapToInt(other -> DrawnRoutes.crossings(line, other)).sum();
    }

    private static int beside(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn,
            List<List<AbsoluteBendpointDto>> others, int gap) {
        List<AbsoluteBendpointDto> line = DrawnRoutes.drawn(path, conn);
        return others.stream().mapToInt(other -> DrawnRoutes.runsBeside(line, other, gap)).sum();
    }

    /** True when the drawn line runs along an edge of one of {@code rects}. */
    static boolean hugs(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn, List<RoutingRect> rects) {
        return HubPerimeterRoutingStage.computeM4Count(List.of(DrawnRoutes.drawn(path, conn)), rects) > 0;
    }

    /** Tries candidates nearest first, fewest bends first, and applies the first one accepted. */
    private static boolean clear(List<AbsoluteBendpointDto> path, ConnectionEndpoints conn,
            Predicate<List<AbsoluteBendpointDto>> accepts) {
        if (path.size() < 2 || conn.overhangs().isEmpty() || !hugs(path, conn, conn.overhangs())) {
            return false;
        }
        List<List<AbsoluteBendpointDto>> candidates = new ArrayList<>(
                candidates(path, conn.source(), conn.target(), conn.overhangs()));
        List<AbsoluteBendpointDto> back = new ArrayList<>(path);
        Collections.reverse(back);
        for (List<AbsoluteBendpointDto> c : candidates(back, conn.target(), conn.source(), conn.overhangs())) {
            Collections.reverse(c);
            candidates.add(c);
        }
        candidates.sort(Comparator.comparingInt(List::size));
        for (List<AbsoluteBendpointDto> c : candidates) {
            if (!hugs(c, conn, conn.overhangs())
                    && RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(c, conn), conn.overhangs()) == null
                    && accepts.test(c)) {
                path.clear();
                path.addAll(c);
                return true;
            }
        }
        return false;
    }

    /** {@code path} starts at {@code host}; each candidate attaches it elsewhere on the same face. */
    private static List<List<AbsoluteBendpointDto>> candidates(List<AbsoluteBendpointDto> path,
            RoutingRect host, RoutingRect far, List<RoutingRect> overhangs) {
        AbsoluteBendpointDto term = path.get(0);
        AbsoluteBendpointDto next = path.get(1);
        Face face = RoutingPipeline.determineFaceFromTerminal(new int[] {term.x(), term.y()}, host);
        boolean alongY = face == Face.LEFT || face == Face.RIGHT;
        if (face == null || (alongY ? term.y() != next.y() : term.x() != next.x())) {
            return List.of();
        }
        int old = alongY ? term.y() : term.x();
        List<List<AbsoluteBendpointDto>> result = new ArrayList<>();
        for (int clearance : CLEARANCES) {
            List<Integer> slots = new ArrayList<>();
            for (RoutingRect r : overhangs) {
                int low = alongY ? r.y() : r.x();
                slots.add(low - clearance);
                slots.add(low + (alongY ? r.height() : r.width()) + clearance);
            }
            slots.sort(Comparator.comparingInt(s -> Math.abs(s - old)));
            for (int slot : slots) {
                if (!onFace(slot, host, alongY)) {
                    continue;
                }
                AbsoluteBendpointDto moved = at(term, slot, alongY);
                if (path.size() > 2) {
                    List<AbsoluteBendpointDto> c = new ArrayList<>(List.of(moved, at(next, slot, alongY)));
                    c.addAll(path.subList(1, path.size()));
                    result.add(c);
                    continue;
                }
                if (onFace(slot, far, alongY)) {
                    result.add(new ArrayList<>(List.of(moved, at(next, slot, alongY))));
                }
                int bend = alongY ? (term.x() + next.x()) / 2 : (term.y() + next.y()) / 2;
                AbsoluteBendpointDto turn = alongY ? new AbsoluteBendpointDto(bend, old)
                        : new AbsoluteBendpointDto(old, bend);
                result.add(new ArrayList<>(List.of(moved, at(turn, slot, alongY), turn, next)));
            }
        }
        for (List<AbsoluteBendpointDto> c : result) {
            RoutingPipeline.removeDuplicatePoints(c);
            RoutingPipeline.removeCollinearPoints(c);
        }
        return result;
    }

    private static boolean onFace(int slot, RoutingRect element, boolean alongY) {
        int low = alongY ? element.y() : element.x();
        int high = low + (alongY ? element.height() : element.width());
        return slot >= low + EdgeAttachmentCalculator.DEFAULT_CORNER_MARGIN
                && slot <= high - EdgeAttachmentCalculator.DEFAULT_CORNER_MARGIN;
    }

    private static AbsoluteBendpointDto at(AbsoluteBendpointDto p, int slot, boolean alongY) {
        return alongY ? new AbsoluteBendpointDto(p.x(), slot) : new AbsoluteBendpointDto(slot, p.y());
    }
}

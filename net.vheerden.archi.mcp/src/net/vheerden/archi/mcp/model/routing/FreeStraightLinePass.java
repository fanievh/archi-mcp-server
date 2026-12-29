package net.vheerden.archi.mcp.model.routing;

import java.util.List;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Draws a straight line where a finished route hugs its own source or target although the way between the two
 * boxes is free.
 *
 * <p>The search aims at the centre of each box. Where the boxes lie opposite each other but their centres are
 * apart, its route leaves one box, turns at once and runs along that box to the other centre. The boxes share a
 * range on that axis, so one line inside it joins them without a turn. This pass repairs the result instead of
 * changing the search, whose aim every other route depends on.</p>
 *
 * <p>The line goes through the centre of the smaller box, moved into the shared range. It replaces the route only
 * where it passes no element, crosses no more of the other routes than the old route did, and runs beside none of
 * them. Otherwise the route stays as it is, and the hug is reported.</p>
 */
final class FreeStraightLinePass {

    /** A line this close to an element or to a parallel line reads as running on it. */
    static final int CLEARANCE_PX = CoincidentSegmentDetector.MIN_SEPARATION;

    private FreeStraightLinePass() {
    }

    /**
     * Replaces the routes in place.
     *
     * @param obstacles every element on the view, also those the connection's own boxes lie in
     * @return how many routes became a straight line
     */
    static int run(List<ConnectionEndpoints> connections, List<List<AbsoluteBendpointDto>> paths,
            List<RoutingRect> obstacles) {
        int replaced = 0;
        boolean again = true;
        while (again) { // a line that made room can free the next one
            again = false;
            for (int i = 0; i < connections.size(); i++) {
                List<AbsoluteBendpointDto> line = replacement(i, connections, paths, obstacles);
                if (line != null) {
                    paths.get(i).clear();
                    paths.get(i).addAll(line);
                    replaced++;
                    again = true;
                }
            }
        }
        return replaced;
    }

    private static List<AbsoluteBendpointDto> replacement(int index, List<ConnectionEndpoints> connections,
            List<List<AbsoluteBendpointDto>> paths, List<RoutingRect> obstacles) {
        ConnectionEndpoints connection = connections.get(index);
        List<AbsoluteBendpointDto> path = paths.get(index);
        if (connection == null || path == null
                || !TerminalEgressClearancePass.terminalHugs(connection, path, true)
                        && !TerminalEgressClearancePass.terminalHugs(connection, path, false)) {
            return null;
        }
        List<AbsoluteBendpointDto> line = straightLine(connection.source(), connection.target());
        // A one-point line can itself read as a hug beside a long, low box; replacing it by itself would never end.
        if (line == null || line.equals(path)) {
            return null;
        }
        // Tested as drawn, from face to face: across a small gap the line has one bendpoint and no segment.
        List<AbsoluteBendpointDto> whole = betweenFaces(connection.source(), connection.target());
        if (meetsAnElement(whole, connection, obstacles)) {
            return null;
        }
        List<AbsoluteBendpointDto> old = DrawnRoutes.drawn(path, connection);
        int before = 0;
        int after = 0;
        for (int other = 0; other < paths.size(); other++) {
            if (other == index || paths.get(other) == null) {
                continue;
            }
            List<AbsoluteBendpointDto> theirs = DrawnRoutes.drawn(paths.get(other), connections.get(other));
            if (DrawnRoutes.runsBeside(whole, theirs, CLEARANCE_PX) > 0) {
                return null;
            }
            before += DrawnRoutes.crossings(old, theirs);
            after += DrawnRoutes.crossings(whole, theirs);
        }
        return after <= before ? line : null;
    }

    /** The bendpoints of the straight line between two boxes that lie opposite each other, or null. */
    static List<AbsoluteBendpointDto> straightLine(RoutingRect source, RoutingRect target) {
        List<AbsoluteBendpointDto> whole = betweenFaces(source, target);
        if (whole == null) {
            return null;
        }
        AbsoluteBendpointDto a = whole.get(0);
        AbsoluteBendpointDto b = whole.get(1);
        int dx = b.x() - a.x();
        int dy = b.y() - a.y();
        int margin = EdgeAttachmentCalculator.TERMINAL_FACE_MARGIN;
        if (Math.abs(dx + dy) <= 2 * margin) { // one of the two is 0
            return List.of(new AbsoluteBendpointDto((a.x() + b.x()) / 2, (a.y() + b.y()) / 2));
        }
        int stepX = Integer.signum(dx) * margin;
        int stepY = Integer.signum(dy) * margin;
        return List.of(new AbsoluteBendpointDto(a.x() + stepX, a.y() + stepY),
                new AbsoluteBendpointDto(b.x() - stepX, b.y() - stepY));
    }

    /** The line from the source's face to the target's, or null for boxes that do not lie opposite each other. */
    private static List<AbsoluteBendpointDto> betweenFaces(RoutingRect source, RoutingRect target) {
        int[] x = shared(source.x(), source.width(), target.x(), target.width());
        int[] y = shared(source.y(), source.height(), target.y(), target.height());
        if (x == null == (y == null)) {
            return null; // diagonal to each other, or overlapping
        }
        boolean vertical = x != null;
        int at = vertical ? position(x, source.centerX(), source.width(), target.centerX(), target.width())
                : position(y, source.centerY(), source.height(), target.centerY(), target.height());
        int from = vertical ? source.y() : source.x();
        int fromEnd = from + (vertical ? source.height() : source.width());
        int to = vertical ? target.y() : target.x();
        int toEnd = to + (vertical ? target.height() : target.width());
        boolean forward = fromEnd <= to;
        int start = forward ? fromEnd : from;
        int end = forward ? to : toEnd;
        return Math.abs(end - start) < 2 ? null : List.of(point(vertical, at, start), point(vertical, at, end));
    }

    /** The range the two spans share, kept off its ends where there is room for that; null when there is none. */
    private static int[] shared(int a, int aLength, int b, int bLength) {
        int low = Math.max(a, b);
        int high = Math.min(a + aLength, b + bLength);
        if (high <= low) {
            return null;
        }
        int corner = Math.min(EdgeAttachmentCalculator.DEFAULT_CORNER_MARGIN, (high - low) / 2);
        return new int[] {low + corner, high - corner};
    }

    private static int position(int[] range, int sourceCentre, int sourceSize, int targetCentre, int targetSize) {
        int centre = sourceSize <= targetSize ? sourceCentre : targetCentre;
        return Math.max(range[0], Math.min(range[1], centre));
    }

    private static AbsoluteBendpointDto point(boolean vertical, int across, int along) {
        return vertical ? new AbsoluteBendpointDto(across, along) : new AbsoluteBendpointDto(along, across);
    }

    /** A box that holds one of the two ends is no obstacle: the line has to pass its edge. */
    private static boolean meetsAnElement(List<AbsoluteBendpointDto> line, ConnectionEndpoints connection,
            List<RoutingRect> obstacles) {
        AbsoluteBendpointDto a = line.get(0);
        AbsoluteBendpointDto b = line.get(1);
        boolean vertical = a.x() == b.x();
        for (RoutingRect box : obstacles) {
            if (holds(box, connection.source()) || holds(box, connection.target())) {
                continue;
            }
            int sideways = vertical ? CLEARANCE_PX : 0;
            int along = vertical ? 0 : CLEARANCE_PX;
            if (EdgeAttachmentCalculator.lineSegmentIntersectsRect(a.x(), a.y(), b.x(), b.y(),
                    box.x() - sideways, box.y() - along, box.width() + 2 * sideways, box.height() + 2 * along)) {
                return true;
            }
        }
        return false;
    }

    /** True for the box itself as well. */
    private static boolean holds(RoutingRect outer, RoutingRect inner) {
        return outer.x() <= inner.x() && outer.y() <= inner.y()
                && outer.x() + outer.width() >= inner.x() + inner.width()
                && outer.y() + outer.height() >= inner.y() + inner.height();
    }
}

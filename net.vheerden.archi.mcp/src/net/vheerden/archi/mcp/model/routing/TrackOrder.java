package net.vheerden.archi.mcp.model.routing;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.ChannelNudgingPass.Axis;
import net.vheerden.archi.mcp.model.routing.ChannelNudgingPass.RouteSegmentRun;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * The order in which the runs that share a corridor take its tracks, from the low side to the high side.
 *
 * <p>It is read from where each run turns at its two ends, so that runs cross as little as possible: a run that
 * leaves to the low side at both ends goes on a low track, the shorter one inside the longer one, and a run that
 * leaves to the high side the other way round. Between them lie the runs that enter on one side and leave on the
 * other, ordered along the corridor so that neither one's exit cuts the other. It never looks at a connection's
 * id: Archi's ids are random, so an order by id lets chance decide which of two equal views gets the crossings.</p>
 */
final class TrackOrder {

    private TrackOrder() {
    }

    /** Runs that turn alike and span alike compare as equal; the caller settles those by connection order. */
    static Comparator<RouteSegmentRun> byTurns(Map<String, RoutingPipeline.ConnectionEndpoints> connections) {
        return (a, b) -> Arrays.compare(key(a, connections.get(a.connectionId)),
                key(b, connections.get(b.connectionId)));
    }

    private static int[] key(RouteSegmentRun run, RoutingPipeline.ConnectionEndpoints connection) {
        boolean horizontal = run.axis == Axis.H;
        AbsoluteBendpointDto lo = run.path.get(run.bpIdxLo);
        AbsoluteBendpointDto hi = run.path.get(run.bpIdxHi);
        int before = side(run, run.bpIdxLo - 1, connection.source(), horizontal);
        int after = side(run, run.bpIdxHi + 1, connection.target(), horizontal);
        boolean forward = horizontal ? lo.x() <= hi.x() : lo.y() <= hi.y();
        int start = forward ? before : after;
        int turns = before + after;
        int length = run.parEnd - run.parStart;
        int along = start < 0 ? -run.parStart : run.parStart;
        return new int[] {turns, start, turns < 0 ? length : turns > 0 ? -length : along};
    }

    /** -1 where the route goes to the low side of the run at that point, 1 to the high side, 0 straight on. */
    private static int side(RouteSegmentRun run, int index, RoutingRect end, boolean horizontal) {
        List<AbsoluteBendpointDto> path = run.path;
        int across;
        if (index < 0 || index >= path.size()) {
            across = horizontal ? end.centerY() : end.centerX();
        } else {
            across = horizontal ? path.get(index).y() : path.get(index).x();
        }
        return Integer.signum(across - run.currentSharedCoord);
    }
}

package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/** The line leaves the host at y=200, along the top edge of a child that reaches 20 px past the host's right edge. */
public class OverhangClearancePassTest {

    private static final RoutingRect HOST = new RoutingRect(100, 100, 220, 200, "host");
    private static final RoutingRect CHILD = new RoutingRect(240, 200, 100, 60, "child");
    private static final RoutingRect FAR = new RoutingRect(600, 160, 120, 80, "far");

    private final List<ConnectionEndpoints> connections = new ArrayList<>();
    private final Map<String, List<AbsoluteBendpointDto>> routed = new LinkedHashMap<>();

    private void add(String id, RoutingRect source, RoutingRect target, List<RoutingRect> overhangs, int... xy) {
        add(id, source, target, List.of(), overhangs, xy);
    }

    private void add(String id, RoutingRect source, RoutingRect target, List<RoutingRect> obstacles,
            List<RoutingRect> overhangs, int... xy) {
        connections.add(new ConnectionEndpoints(id, source, target, obstacles, "", 1, List.of(), 0, overhangs));
        List<AbsoluteBendpointDto> path = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            path.add(new AbsoluteBendpointDto(xy[i], xy[i + 1]));
        }
        routed.put(id, path);
    }

    private List<AbsoluteBendpointDto> line() {
        OverhangClearancePass.run(connections, routed);
        return routed.get("line");
    }

    @Test
    public void shouldMoveTheLineOffTheChildsEdge() {
        add("line", HOST, FAR, List.of(CHILD), 324, 200, 596, 200);

        assertEquals(List.of(new AbsoluteBendpointDto(324, 188), new AbsoluteBendpointDto(596, 188)), line());
    }

    @Test
    public void shouldLeaveALineWithoutSuchAChildAlone() {
        add("line", HOST, FAR, List.of(), 324, 200, 596, 200);

        assertEquals(List.of(new AbsoluteBendpointDto(324, 200), new AbsoluteBendpointDto(596, 200)), line());
    }

    /** One line ends just above the old route and one just below it: every other way out crosses one of them. */
    @Test
    public void shouldRefuseAMoveThatAddsACrossing() {
        add("line", HOST, FAR, List.of(CHILD), 324, 200, 596, 200);
        add("above", new RoutingRect(390, 20, 20, 40, "a"), new RoutingRect(390, 198, 20, 2, "b"), List.of(),
                400, 100, 400, 150);
        add("below", new RoutingRect(390, 202, 20, 3, "c"), new RoutingRect(390, 400, 20, 40, "d"), List.of(),
                400, 250, 400, 350);

        assertEquals(List.of(new AbsoluteBendpointDto(324, 200), new AbsoluteBendpointDto(596, 200)), line());
    }

    @Test
    public void shouldTakeTheOtherSide_whenOnlyOneSideAddsACrossing() {
        add("line", HOST, FAR, List.of(CHILD), 324, 200, 596, 200);
        add("above", new RoutingRect(390, 20, 20, 40, "a"), new RoutingRect(390, 198, 20, 2, "b"), List.of(),
                400, 100, 400, 150);

        assertTrue("leaves below the child: " + line(), line().get(0).y() > CHILD.y() + CHILD.height());
    }

    @Test
    public void shouldPassOverTheNearestPlace_whenAnotherLineRunsBesideIt() {
        add("line", HOST, FAR, List.of(CHILD), 324, 200, 596, 200);
        add("parallel", new RoutingRect(400, 170, 10, 30, "p"), new RoutingRect(560, 170, 10, 30, "q"), List.of(),
                414, 185, 556, 185);

        List<AbsoluteBendpointDto> line = line();

        assertTrue("it moves: " + line, line.get(0).y() != 200);
        assertTrue("clear of the line at 185: " + line, Math.abs(line.get(0).y() - 185) >= 10);
    }

    @Test
    public void shouldPassOverTheNearestPlace_whenAnElementIsThere() {
        RoutingRect element = new RoutingRect(400, 150, 60, 46, "element"); // from 150 to 196
        add("line", HOST, FAR, List.of(element), List.of(CHILD), 324, 200, 596, 200);

        List<AbsoluteBendpointDto> line = line();

        assertTrue("it moves: " + line, line.get(0).y() != 200);
        assertNull("it meets no element: " + line, RoutingPipeline.findFirstObstacleViolation(
                DrawnRoutes.drawn(line, connections.get(0)), List.of(element, CHILD)));
    }

    // ---- What is written: the pass, the labels and the egress outcome on the same routes

    private RoutingResult attempt(EgressOutcome egress, String... violated) {
        Map<String, List<AbsoluteBendpointDto>> clear = new LinkedHashMap<>(routed);
        Map<String, List<AbsoluteBendpointDto>> broken = new LinkedHashMap<>();
        List<FailedConnection> failed = new ArrayList<>();
        for (String id : violated) {
            broken.put(id, clear.remove(id));
            failed.add(new FailedConnection(id, "s", "t", "element_crossing"));
        }
        return new RoutingResult(clear, failed, List.of(), broken, 0, Map.of(), 0, 0, Set.of(), egress, Map.of());
    }

    private RoutingResult written(RoutingResult attempt, boolean force) {
        return WrittenRoutes.of(attempt, force, connections, List.of(), Map.of(), Set.of());
    }

    /** The forced line runs at the place the pass takes first. */
    @Test
    public void shouldSeeTheRoutesWrittenByForce_andOnlyThen() {
        add("line", HOST, FAR, List.of(CHILD), 324, 200, 596, 200);
        add("forced", new RoutingRect(400, 170, 10, 30, "p"), new RoutingRect(560, 170, 10, 30, "q"), List.of(),
                414, 185, 556, 185);

        List<AbsoluteBendpointDto> beside = written(attempt(EgressOutcome.NONE, "forced"), false).routed().get("line");
        RoutingResult forced = written(attempt(EgressOutcome.NONE, "forced"), true);

        assertEquals("not written, so not in the way", 188, beside.get(0).y());
        assertTrue("clear of the forced line: " + forced.routed(),
                Math.abs(forced.routed().get("line").get(0).y() - 185) >= 10);
        assertEquals(Set.of("line", "forced"), forced.routed().keySet());
        assertEquals("the forced line still fails", 1, forced.failed().size());
    }

    @Test
    public void shouldMoveARouteWrittenByForce_andNoLongerReportItAsFailed() {
        RoutingRect low = new RoutingRect(400, 196, 60, 40, "low");
        add("line", HOST, FAR, List.of(low), List.of(CHILD), 324, 200, 596, 200);

        RoutingResult forced = written(attempt(EgressOutcome.NONE, "line"), true);

        assertEquals(188, forced.routed().get("line").get(0).y());
        assertEquals(List.of(), forced.failed());
    }

    @Test
    public void shouldKeepTheAttemptsLabels_whenNoLineMoved() {
        add("line", HOST, FAR, List.of(), 324, 200, 596, 200);
        RoutingResult attempt = new RoutingResult(routed, List.of(), List.of(), Map.of(), 1, Map.of("line", 0), 0, 0,
                Set.of("line"), EgressOutcome.NONE, Map.of("line", 2));

        assertEquals(attempt, written(attempt, false));
    }
}

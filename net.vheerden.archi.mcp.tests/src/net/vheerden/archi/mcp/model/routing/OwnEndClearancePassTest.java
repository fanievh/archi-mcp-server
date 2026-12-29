package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/** What is written to the view: no line through its own source or target where there is a way round. */
public class OwnEndClearancePassTest {

    private static final RoutingRect WIDE = new RoutingRect(0, 500, 1500, 110, "wide");
    private static final RoutingRect BELOW = new RoutingRect(1300, 700, 240, 200, "below");

    private static ConnectionEndpoints connection(String id, RoutingRect source, RoutingRect target,
            List<RoutingRect> all) {
        return new ConnectionEndpoints(id, source, target,
                all.stream().filter(o -> o != source && o != target).toList(), "", 1);
    }

    private static RoutingResult written(RoutingResult attempt, List<ConnectionEndpoints> connections,
            List<RoutingRect> all, boolean force) {
        return WrittenRoutes.of(attempt, force, connections, all, Map.of(), Set.of());
    }

    /** Judged without the pass: whether a drawn segment runs more than 5 px inside the box. */
    private static boolean through(RoutingRect box, List<AbsoluteBendpointDto> path, ConnectionEndpoints connection) {
        return RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(path, connection), List.of(
                new RoutingRect(box.x() + 5, box.y() + 5, box.width() - 10, box.height() - 10, "inside"))) != null;
    }

    private static boolean throughOwnEnd(List<AbsoluteBendpointDto> path, ConnectionEndpoints connection) {
        return through(connection.source(), path, connection) || through(connection.target(), path, connection);
    }

    /** One route as a finished attempt. */
    private static RoutingResult attempt(String id, int... xy) {
        List<AbsoluteBendpointDto> path = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            path.add(new AbsoluteBendpointDto(xy[i], xy[i + 1]));
        }
        return new RoutingResult(Map.of(id, path), List.of(), List.of(), Map.of(), 0, Map.of(), 0, 0, Set.of(),
                EgressOutcome.NONE, Map.of());
    }

    /** A wide platform box with a row of systems below it; the line to the last one ran back through the box. */
    @Test
    public void shouldKeepEveryLineOutOfItsOwnBox_onAWideHub() {
        RoutingRect es = new RoutingRect(340, 1140, 1520, 110, "es");
        RoutingRect los = new RoutingRect(340, 670, 240, 250, "los");
        RoutingRect cd = new RoutingRect(1620, 670, 240, 250, "cd");
        RoutingRect crm = new RoutingRect(660, 1330, 240, 155, "crm");
        RoutingRect aml = new RoutingRect(980, 1330, 240, 155, "aml");
        RoutingRect nh = new RoutingRect(1300, 1330, 240, 155, "nh");
        RoutingRect lh = new RoutingRect(1620, 1330, 240, 200, "lh");
        RoutingRect cm = new RoutingRect(340, 1330, 240, 155, "cm");
        List<RoutingRect> all = List.of(es, los, cd, crm, aml, nh, lh, cm);
        List<ConnectionEndpoints> connections = List.of(connection("los-es", los, es, all),
                connection("cd-es", cd, es, all), connection("es-crm", es, crm, all),
                connection("es-aml", es, aml, all), connection("es-nh", es, nh, all),
                connection("es-lh", es, lh, all));
        RoutingResult attempt = new RoutingPipeline().routeAllConnections(connections, all);

        Map<String, List<AbsoluteBendpointDto>> routes = written(attempt, connections, all, true).routed();

        for (ConnectionEndpoints connection : connections) {
            List<AbsoluteBendpointDto> route = routes.get(connection.connectionId());
            assertFalse(connection.connectionId() + " " + route, throughOwnEnd(route, connection));
            if (!connection.connectionId().equals("es-lh")) {
                assertEquals(attempt.routed().get(connection.connectionId()), route);
            }
        }
        assertEquals("a straight line down: " + routes.get("es-lh"), 1,
                routes.get("es-lh").stream().map(AbsoluteBendpointDto::x).distinct().count());
    }

    @Test
    public void shouldSearchARouteOutsideBothBoxes_whenAnElementStandsBetweenThem() {
        RoutingRect between = new RoutingRect(1250, 640, 300, 30, "between");
        List<RoutingRect> all = List.of(WIDE, BELOW, between);
        ConnectionEndpoints line = connection("line", WIDE, BELOW, all);

        List<AbsoluteBendpointDto> route =
                written(attempt("line", 1504, 555, 1200, 555, 1200, 800, 1296, 800), List.of(line), all, false)
                        .routed().get("line");

        assertFalse(route.toString(), throughOwnEnd(route, line));
        assertNull(route.toString(), RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(route, line),
                List.of(between)));
        List<AbsoluteBendpointDto> drawn = DrawnRoutes.drawn(route, line);
        for (int i = 0; i + 1 < drawn.size(); i++) {
            assertTrue("no slant: " + drawn, drawn.get(i).x() == drawn.get(i + 1).x()
                    || drawn.get(i).y() == drawn.get(i + 1).y());
        }
    }

    /** The target is walled in, so nothing better can be written; the assessment reports the line. */
    @Test
    public void shouldKeepTheRoute_whenThereIsNoWayRound() {
        List<RoutingRect> all = List.of(WIDE, BELOW, new RoutingRect(1200, 650, 450, 30, "top"),
                new RoutingRect(1200, 920, 450, 30, "bottom"), new RoutingRect(1200, 660, 50, 280, "left"),
                new RoutingRect(1600, 660, 50, 280, "right"));
        ConnectionEndpoints line = connection("line", WIDE, BELOW, all);
        RoutingResult attempt = attempt("line", 1504, 555, 1400, 555, 1400, 696);

        assertEquals(attempt.routed(), written(attempt, List.of(line), all, false).routed());
    }

    @Test
    public void shouldKeepTheRoute_whenOneEndLiesInTheOther() {
        RoutingRect inner = new RoutingRect(200, 530, 120, 55, "inner");
        List<RoutingRect> all = List.of(WIDE, inner);
        for (ConnectionEndpoints line : List.of(connection("line", WIDE, inner, all),
                connection("line", inner, WIDE, all))) {
            RoutingResult attempt = attempt("line", 700, 540, 400, 540, 400, 557);

            assertEquals(attempt.routed(), written(attempt, List.of(line), all, false).routed());
        }
    }

    /** Two places are free; at the nearer one another line already runs down. */
    @Test
    public void shouldNotShareALine_whenAnotherRouteOutsideIsFree() {
        List<RoutingRect> all = List.of(WIDE, BELOW);
        ConnectionEndpoints line = connection("line", WIDE, BELOW, all);
        ConnectionEndpoints other = new ConnectionEndpoints("other", new RoutingRect(1395, 612, 10, 10, "a"),
                new RoutingRect(1395, 690, 10, 9, "b"), List.of(), "", 1);
        Map<String, List<AbsoluteBendpointDto>> routes = new LinkedHashMap<>();
        routes.put("line", attempt("line", 1504, 555, 1200, 555, 1200, 800, 1296, 800).routed().get("line"));
        routes.put("other", List.of(new AbsoluteBendpointDto(1400, 626), new AbsoluteBendpointDto(1400, 686)));
        RoutingResult attempt = new RoutingResult(routes, List.of(), List.of(), Map.of(), 0, Map.of(), 0, 0,
                Set.of(), EgressOutcome.NONE, Map.of());

        List<AbsoluteBendpointDto> route =
                written(attempt, List.of(line, other), all, false).routed().get("line");

        assertFalse(route.toString(), throughOwnEnd(route, line));
        assertEquals(route.toString(), 0, DrawnRoutes.runsBeside(DrawnRoutes.drawn(route, line),
                DrawnRoutes.drawn(routes.get("other"), other), FreeStraightLinePass.CLEARANCE_PX));
    }

    /** The straight line is free but crosses another route; the way round crosses nothing. */
    @Test
    public void shouldGoRound_whenTheStraightLineCrossesAnotherRoute() {
        RoutingRect top = new RoutingRect(0, 0, 200, 100, "top");
        RoutingRect bottom = new RoutingRect(0, 300, 200, 100, "bottom");
        ConnectionEndpoints line = connection("line", top, bottom, List.of());
        ConnectionEndpoints other = new ConnectionEndpoints("other", new RoutingRect(40, 190, 10, 20, "a"),
                new RoutingRect(150, 190, 10, 20, "b"), List.of(), "", 1);
        Map<String, List<AbsoluteBendpointDto>> routes = new LinkedHashMap<>();
        routes.put("line", attempt("line", 204, 50, 60, 50, 60, 296).routed().get("line"));
        routes.put("other", List.of(new AbsoluteBendpointDto(54, 200), new AbsoluteBendpointDto(146, 200)));
        List<AbsoluteBendpointDto> crossed = DrawnRoutes.drawn(routes.get("other"), other);
        assertEquals("precondition", 1, DrawnRoutes.crossings(
                DrawnRoutes.drawn(FreeStraightLinePass.straightLine(top, bottom), line), crossed));
        RoutingResult attempt = new RoutingResult(routes, List.of(), List.of(), Map.of(), 0, Map.of(), 0, 0,
                Set.of(), EgressOutcome.NONE, Map.of());

        List<AbsoluteBendpointDto> route =
                written(attempt, List.of(line, other), List.of(top, bottom), false).routed().get("line");

        assertFalse(route.toString(), throughOwnEnd(route, line));
        assertEquals(route.toString(), 0, DrawnRoutes.crossings(DrawnRoutes.drawn(route, line), crossed));
    }

    /** A child of the source reaches past its lower edge, where the straight line would run. */
    @Test
    public void shouldNotMeetAChildThatReachesPastItsParent() {
        RoutingRect child = new RoutingRect(1380, 560, 80, 90, "child");
        ConnectionEndpoints line = new ConnectionEndpoints("line", WIDE, BELOW, List.of(), "", 1, List.of(), 0,
                List.of(child));

        List<AbsoluteBendpointDto> route =
                written(attempt("line", 1504, 555, 1200, 555, 1200, 800, 1296, 800), List.of(line),
                        List.of(WIDE, BELOW), false).routed().get("line");

        assertFalse(route.toString(), throughOwnEnd(route, line));
        assertNull(route.toString(),
                RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(route, line), List.of(child)));
    }

    /** Archi starts this line at the corner of the box, so it meets neither box; from its middle it would meet the target. */
    @Test
    public void shouldKeepALineThatStartsAtACorner_andPassesTheTarget() {
        RoutingRect source = new RoutingRect(830, 280, 1450, 100, "source");
        RoutingRect target = new RoutingRect(890, 690, 220, 135, "target");
        RoutingResult attempt = attempt("line", 826, 757, 886, 757);

        assertEquals(attempt.routed(), written(attempt, List.of(connection("line", source, target, List.of())),
                List.of(source, target), false).routed());
    }

    /** Only a route through its own box changes, and what replaces it meets nothing. */
    @Test
    public void shouldChangeOnlySuchRoutes_onRandomLayouts() {
        int through = 0;
        int left = 0;
        for (int seed = 0; seed < 250; seed++) {
            Random random = new Random(seed);
            List<RoutingRect> all = boxes(random);
            List<ConnectionEndpoints> connections = new ArrayList<>();
            for (int i = 0; i < all.size() + 3; i++) {
                RoutingRect source = all.get(random.nextInt(3) == 0 ? 0 : random.nextInt(all.size()));
                RoutingRect target = all.get(random.nextInt(all.size()));
                if (source != target) {
                    connections.add(connection("c" + i, source, target, all));
                }
            }
            RoutingResult attempt = new RoutingPipeline().routeAllConnections(connections, all);
            RoutingResult written = written(attempt, connections, all, true);
            for (ConnectionEndpoints c : connections) {
                String id = c.connectionId();
                List<AbsoluteBendpointDto> before =
                        attempt.routed().getOrDefault(id, attempt.violatedRoutes().get(id));
                List<AbsoluteBendpointDto> after = written.routed().get(id);
                String where = "seed " + seed + " " + c.source() + " " + c.target() + " " + before + " -> " + after;
                through += throughOwnEnd(before, c) ? 1 : 0;
                left += throughOwnEnd(after, c) ? 1 : 0;
                if (!throughOwnEnd(before, c)) {
                    assertEquals(where, before, after);
                } else if (!before.equals(after)) {
                    assertFalse(where, throughOwnEnd(after, c));
                    assertNull(where, RoutingPipeline.findFirstObstacleViolation(DrawnRoutes.drawn(after, c),
                            c.obstacles()));
                    assertTrue(where, written.failed().stream().noneMatch(f -> f.connectionId().equals(id)));
                }
            }
        }
        assertTrue(through + " ran through an own box", through >= 10);
        assertEquals("still run through an own box", 0, left);
    }

    private static List<RoutingRect> boxes(Random random) {
        List<RoutingRect> boxes = new ArrayList<>();
        int count = 6 + random.nextInt(8);
        for (int tries = 0; tries < 400 && boxes.size() < count; tries++) {
            boolean wide = random.nextInt(4) == 0;
            RoutingRect box = new RoutingRect(random.nextInt(120) * 10, random.nextInt(100) * 10,
                    wide ? 500 + random.nextInt(100) * 10 : 120 + random.nextInt(12) * 10,
                    wide ? 60 + random.nextInt(6) * 10 : 55 + random.nextInt(15) * 10, "e" + boxes.size());
            if (boxes.stream().noneMatch(o -> near(box, o))) {
                boxes.add(box);
            }
        }
        return boxes;
    }

    private static boolean near(RoutingRect a, RoutingRect b) {
        return a.x() < b.x() + b.width() + 30 && b.x() < a.x() + a.width() + 30
                && a.y() < b.y() + b.height() + 30 && b.y() < a.y() + a.height() + 30;
    }
}

package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.TerminalEgressClearancePass.EgressMetrics;
import net.vheerden.archi.mcp.model.routing.TerminalEgressClearancePass.EgressProposal;
import net.vheerden.archi.mcp.model.routing.TerminalEgressClearancePass.Result;
import net.vheerden.archi.mcp.model.routing.TerminalEgressClearancePass.Snapshot;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Unit tests for {@link TerminalEgressClearancePass} (the egress-lift successor).
 *
 * <p>Pure-geometry tests, mirroring {@code TerminalSegmentCorridorMigratorTest}. The first
 * three are the validated v1 core transform (push-off-face, no-room-no-op,
 * already-perpendicular). The remaining tests pin the three successor behaviours:
 * the connection-gap-aware room search, the cheap view-level pre-gate, and the
 * final-state net-improve rollback. The end-to-end M4 drop on D/G is verified by
 * live integration testing; these pins lock the geometry.
 */
public class TerminalEgressClearancePassTest {

    private final TerminalEgressClearancePass pass = new TerminalEgressClearancePass();

    private static AbsoluteBendpointDto bp(int x, int y) {
        return new AbsoluteBendpointDto(x, y);
    }

    private static List<AbsoluteBendpointDto> path(AbsoluteBendpointDto... bps) {
        return new ArrayList<>(List.of(bps));
    }

    @SafeVarargs
    private static List<List<AbsoluteBendpointDto>> paths(List<AbsoluteBendpointDto>... ps) {
        List<List<AbsoluteBendpointDto>> list = new ArrayList<>();
        for (List<AbsoluteBendpointDto> p : ps) list.add(p);
        return list;
    }

    private static RoutingPipeline.ConnectionEndpoints conn(String id, RoutingRect src, RoutingRect tgt) {
        return new RoutingPipeline.ConnectionEndpoints(id, src, tgt, List.of(), null, 0);
    }

    /**
     * G-successor overload: supply the per-connection HIERARCHY-EXCLUDED obstacle set
     * ({@code conn.obstacles()}) distinct from the {@code allObstacles} run-param, so the
     * separation (Tier-1 passthrough uses {@code conn.obstacles()}; own-face hug detection uses
     * {@code allObstacles}) can be exercised.
     */
    private static RoutingPipeline.ConnectionEndpoints conn(
            String id, RoutingRect src, RoutingRect tgt, List<RoutingRect> connObstacles) {
        return new RoutingPipeline.ConnectionEndpoints(id, src, tgt, connObstacles, null, 0);
    }

    private static List<RoutingPipeline.ConnectionEndpoints> conns(RoutingPipeline.ConnectionEndpoints... cs) {
        List<RoutingPipeline.ConnectionEndpoints> list = new ArrayList<>();
        for (RoutingPipeline.ConnectionEndpoints c : cs) list.add(c);
        return list;
    }

    // Source S: bottom edge y=160, centre x=140; its BOTTOM face line is derived.

    /** The face-line coordinate, read from production; its value is pinned by
     * {@code EdgeAttachmentCalculatorTest}. */
    private static int faceLine(RoutingRect r, EdgeAttachmentCalculator.Face f) {
        return EdgeAttachmentCalculator.faceLineCoordinate(r, f);
    }

    private static final RoutingRect S = new RoutingRect(100, 100, 80, 60, "S");
    private static final RoutingRect T = new RoutingRect(340, 300, 80, 50, "T");

    // ===================================================================
    // 1-3 — the validated v1 core transform (restored from the .reference)
    // ===================================================================

    /**
     * The View-D shape: terminal on S's BOTTOM face line, an immediate horizontal parallel
     * run at the same y (just under the edge — the M4 hug), then down to the target. Expect: one
     * proposal lengthening the perpendicular egress to clearance (y=168), the terminal
     * bendpoint UNCHANGED (terminal anchoring preserved), and an inserted A' producing a clean L.
     */
    @Test
    public void egressClearance_pushesParallelHugOffOwnFace() {
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<List<AbsoluteBendpointDto>> paths = paths(p);
        List<AbsoluteBendpointDto> original = new ArrayList<>(p);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, T));
        List<RoutingRect> obstacles = List.of(S, T);

        List<EgressProposal> proposals = pass.evaluate(connections, paths, obstacles);
        assertEquals("one egress proposal expected", 1, proposals.size());

        EgressProposal pr = proposals.get(0);
        // geomEdge=160, away=+1, smallest clearance k=8 -> newOrth=168.
        assertEquals("egress pushed to y=168 (8px clearance from the edge)",
                List.of(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 168), bp(360, 168), bp(360, 300)),
                pr.newPath());

        Snapshot snap = pass.apply(pr, paths);
        assertEquals("terminal anchor unchanged", bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), paths.get(0).get(0));
        assertTrue("parallel run cleared the edge", Math.abs(paths.get(0).get(2).y() - 160) > 3);

        pass.restore(snap, paths);
        assertEquals("restore reverts to the original path", original, paths.get(0));
    }

    /**
     * A foreign element directly below S spans the whole push range, so any cleared orthogonal
     * slot would route the parallel run through that element's interior. The Tier-1 self-check
     * rejects it: degrade to a no-op (no proposal), never a passthrough.
     */
    @Test
    public void egressClearance_noRoom_degradesToNoOp() {
        RoutingRect blocker = new RoutingRect(120, 162, 200, 120, "E"); // y=[162,282], x=[120,320]
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<List<AbsoluteBendpointDto>> paths = paths(p);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, T));
        List<RoutingRect> obstacles = List.of(S, T, blocker);

        List<EgressProposal> proposals = pass.evaluate(connections, paths, obstacles);
        assertEquals("blocked push -> no proposal (no-op, not a passthrough)", 0, proposals.size());
    }

    /**
     * When the terminal already has a real perpendicular egress stub (the first segment runs
     * perpendicular to the face, not parallel), there is no hug to fix.
     */
    @Test
    public void egressClearance_alreadyPerpendicular_noProposal() {
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 250), bp(360, 250));
        List<List<AbsoluteBendpointDto>> paths = paths(p);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, T));
        List<RoutingRect> obstacles = List.of(S, T);

        List<EgressProposal> proposals = pass.evaluate(connections, paths, obstacles);
        assertEquals("perpendicular egress -> no hug -> no proposal", 0, proposals.size());
    }

    // ===================================================================
    // Connection-gap-aware room search
    // ===================================================================

    /**
     * A neighbouring connection has a horizontal parallel run at y=170 — 2px below the naive
     * 8px push target (y=168). With the element-edge-only v1 search the egress would land at
     * y=168, 2px from that neighbour. Option B requires {@code HEALTHY_PARALLEL_GAP_PX=15}px to
     * the neighbour, so the push is moved out to y=185 (exactly 15px from the neighbour). Control:
     * without the neighbour the push lands at y=168.
     */
    @Test
    public void egressClearance_connectionGapAware_pushesPastNeighbour() {
        // Control: single connection, no neighbour -> naive 8px push to y=168.
        List<AbsoluteBendpointDto> solo = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<EgressProposal> soloProposals =
                pass.evaluate(conns(conn("c1", S, T)), paths(solo), List.of(S, T));
        assertEquals(1, soloProposals.size());
        assertEquals("no neighbour -> 8px push to y=168", 168, soloProposals.get(0).newPath().get(2).y());

        // With a neighbouring horizontal connection run at y=170 (only 2px below y=168).
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> neighbour = path(bp(150, 170), bp(355, 170));
        List<List<AbsoluteBendpointDto>> withNeighbour = paths(hug, neighbour);
        List<EgressProposal> proposals = pass.evaluate(
                conns(conn("c1", S, T), conn("c2", S, T)), withNeighbour, List.of(S, T));

        assertEquals("only the size-3 hug yields a proposal", 1, proposals.size());
        EgressProposal pr = proposals.get(0);
        assertEquals("egress pushed PAST the neighbour to y=185 (15px healthy gap)", 185,
                pr.newPath().get(2).y());
        assertEquals("inserted A' rides the same out-pushed coordinate", 185,
                pr.newPath().get(1).y());
        assertTrue("the cleared run keeps >= HEALTHY gap from the neighbour run at y=170",
                Math.abs(pr.newPath().get(2).y() - 170) >= TerminalEgressClearancePass.HEALTHY_PARALLEL_GAP_PX);
    }

    /**
     * Option B (replaces the old "inflated V_p10 → wholesale no-op" pin): the connection-gap floor
     * is the FLAT {@code HEALTHY_PARALLEL_GAP_PX=15}, no longer {@code ceil(V_p10)}. Two vertical
     * runs 30px apart (which previously inflated {@code requiredConnGap} to 30 and rejected every
     * candidate) no longer block: a neighbouring horizontal run at y=196 blocks only candidates
     * within 15px of it ([181,211]), so the push routes to the first free coordinate (y=168, the
     * 8px egress target, 28px clear of the neighbour) and the hug IS fixed — the exact
     * over-declining Option B was written to remove. The cleared run still keeps the healthy gap.
     */
    @Test
    public void egressClearance_connectionGapAware_healthyFloorNotInflatedByVp10() {
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> vPairPartner = path(bp(390, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(390, 300)); // V_p10 = 30
        List<AbsoluteBendpointDto> midNeighbour = path(bp(150, 196), bp(370, 196));  // 28px from y=168

        List<EgressProposal> proposals = pass.evaluate(
                conns(conn("c1", S, T), conn("c2", S, T), conn("c3", S, T)),
                paths(hug, vPairPartner, midNeighbour), List.of(S, T));
        assertEquals("inflated V_p10 no longer blocks: the hug is fixed", 1, proposals.size());
        int pushedY = proposals.get(0).newPath().get(2).y();
        assertTrue("cleared run keeps >= HEALTHY gap from the neighbour at y=196",
                Math.abs(pushedY - 196) >= TerminalEgressClearancePass.HEALTHY_PARALLEL_GAP_PX);
    }

    // ===================================================================
    // Cheap view-level pre-gate
    // ===================================================================

    /**
     * Two vertical connection runs 5px apart give a view V_p10 of 5 (&lt; the pre-gate
     * threshold of 8) — the tight-hub signature. {@link TerminalEgressClearancePass#run}
     * skips the whole pass: nothing is applied and every path is byte-identical.
     */
    @Test
    public void egressClearance_preGate_skipsTightVp10View() {
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> tightNeighbour = path(bp(365, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(365, 300)); // gap 5 -> V_p10=5
        List<AbsoluteBendpointDto> hugOriginal = new ArrayList<>(hug);
        List<AbsoluteBendpointDto> neighbourOriginal = new ArrayList<>(tightNeighbour);
        List<List<AbsoluteBendpointDto>> paths = paths(hug, tightNeighbour);

        Result result = pass.run(conns(conn("c1", S, T), conn("c2", S, T)), paths, List.of(S, T));

        assertTrue("pre-gate fired on the tight-V_p10 view", result.skippedByPreGate());
        assertEquals("nothing applied", 0, result.applied());
        assertEquals("nothing rolled", 0, result.rolled());
        // Skipped WHOLESALE: every path byte-identical, not just the hug.
        assertEquals("the hug path is byte-identical", hugOriginal, paths.get(0));
        assertEquals("the neighbour path is byte-identical", neighbourOriginal, paths.get(1));
    }

    /**
     * Pre-gate boundary: the gate is strict {@code prePassVp10 < PRE_GATE_VP10_PX}. At EXACTLY
     * 8.0 (two vertical runs 8px apart) the pass is NOT skipped (it runs, gap-protected);
     * just below 8 (7px apart) it IS skipped. Pins the off-by-one boundary.
     */
    @Test
    public void egressClearance_preGate_boundaryAtExactly8_doesNotSkip() {
        // V_p10 == 8.0 exactly (x=360 vs x=368 vertical runs, full y-overlap) -> NOT skipped.
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> partner8 = path(bp(368, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(368, 300));
        Result atEight = pass.run(conns(conn("c1", S, T), conn("c2", S, T)),
                paths(hug, partner8), List.of(S, T));
        assertFalse("V_p10 == 8.0 is NOT < 8.0 -> pass runs", atEight.skippedByPreGate());

        // V_p10 == 7.0 (x=360 vs x=367) -> skipped.
        List<AbsoluteBendpointDto> hug2 = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> partner7 = path(bp(367, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(367, 300));
        Result belowEight = pass.run(conns(conn("c1", S, T), conn("c2", S, T)),
                paths(hug2, partner7), List.of(S, T));
        assertTrue("V_p10 == 7.0 < 8.0 -> pass skipped", belowEight.skippedByPreGate());
    }

    // ===================================================================
    // Pre-gate outcome: what a skip reports to the caller
    // ===================================================================

    /**
     * A skip reports the p10 the gate compared (7.0 here, built so) and the connections still
     * hugging by the router's own predicate. Both preconditions are asserted first: the gate
     * really measures 7.0, and the hug really exists (the un-gated control proposes a lift for
     * it), so the report is read off a real skip of a real hug.
     */
    @Test
    public void preGateSkip_reportsTheComparedGapAndTheHuggingConnections() {
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)),
                bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> partner7 = path(bp(367, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(367, 300));
        List<List<AbsoluteBendpointDto>> paths = paths(hug, partner7);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, T), conn("c2", S, T));
        assertEquals("precondition: the gate measures 7.0", 7.0,
                HubPerimeterRoutingStage.computeVAxisParallelGapP10(paths), 1e-9);
        assertEquals("precondition: c1 hugs (a lift is proposed for it when un-gated)", "c1",
                pass.evaluate(connections, paths, List.of(S, T)).get(0).connectionId());

        Result result = pass.run(connections, paths, List.of(S, T));

        assertTrue(result.skippedByPreGate());
        EgressOutcome outcome = result.outcome();
        assertTrue(outcome.preGated());
        assertEquals("the p10 the gate compared", 7.0, outcome.preGateGapP10(), 1e-9);
        assertEquals("only c1 hugs; c2 leaves its faces perpendicularly", List.of("c1"),
                outcome.huggingConnectionIds());
        assertEquals("a skip never rolls a lift back", 0, outcome.rolledBack());
    }

    /**
     * The router's predicate is per terminal; the report is per connection. A connection hugging
     * at BOTH ends is named once, and ids keep routing order.
     */
    @Test
    public void preGateSkip_namesAConnectionHuggingAtBothEndsOnce_inRoutingOrder() {
        // c0: plain vertical, no hug. c1: hugs S's BOTTOM face at the source AND TT's TOP face at
        // the target (last segment runs along y=300). c2: the 7px partner run that trips the gate.
        RoutingRect src = new RoutingRect(100, 100, 80, 60, "SRC");
        List<AbsoluteBendpointDto> clean = path(bp(500, 100), bp(500, 400));
        List<AbsoluteBendpointDto> both = path(bp(140, faceLine(src, EdgeAttachmentCalculator.Face.BOTTOM)),
                bp(250, faceLine(src, EdgeAttachmentCalculator.Face.BOTTOM)), bp(250, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)),
                bp(340, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)));
        List<AbsoluteBendpointDto> partner = path(bp(257, faceLine(src, EdgeAttachmentCalculator.Face.BOTTOM)),
                bp(257, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)));
        RoutingRect far = new RoutingRect(480, 40, 40, 40, "F");
        List<List<AbsoluteBendpointDto>> paths = paths(clean, both, partner);

        Result result = pass.run(conns(conn("c0", far, far), conn("c1", src, TT), conn("c2", far, far)),
                paths, List.of(src, TT, far));

        assertTrue("precondition: the gate fired", result.skippedByPreGate());
        assertEquals(List.of("c1"), result.outcome().huggingConnectionIds());
    }

    /**
     * A connection whose source exit is clean and whose TARGET end hugs is named: the target half
     * of the per-terminal predicate is read, not only the source half.
     */
    @Test
    public void preGateSkip_namesAConnectionHuggingOnlyAtItsTarget() {
        // c1 leaves SRC's bottom face perpendicular (clean), then arrives along TT's TOP face line
        // (a hug at the target only). c2 is the 7px partner run that trips the gate.
        RoutingRect src = new RoutingRect(100, 100, 80, 60, "SRC");
        int bottom = faceLine(src, EdgeAttachmentCalculator.Face.BOTTOM);
        int top = faceLine(TT, EdgeAttachmentCalculator.Face.TOP);
        List<AbsoluteBendpointDto> targetHug = path(bp(140, bottom), bp(140, top), bp(340, top));
        List<AbsoluteBendpointDto> partner = path(bp(147, bottom), bp(147, top));
        RoutingRect far = new RoutingRect(480, 40, 40, 40, "F");

        Result result = pass.run(conns(conn("c1", src, TT), conn("c2", far, far)),
                paths(targetHug, partner), List.of(src, TT, far));

        assertTrue("precondition: the gate fired", result.skippedByPreGate());
        assertEquals(List.of("c1"), result.outcome().huggingConnectionIds());
    }

    /**
     * A caller that forces violated routes onto the view judges them too: the pipeline names hugs
     * only among its clear routes, and {@code force} writes the violated ones as well.
     */
    @Test
    public void judgedOn_namesAHuggingRouteTheCallerWrites_thatThePipelineDidNotJudge() {
        int bottom = faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM);
        List<AbsoluteBendpointDto> forcedHug = path(bp(140, bottom), bp(360, bottom), bp(360, 300));
        List<AbsoluteBendpointDto> clear = path(bp(500, 100), bp(500, 400));
        RoutingRect far = new RoutingRect(480, 40, 40, 40, "F");
        EgressOutcome clearOnly = new EgressOutcome(0, 7.0, List.of());

        EgressOutcome judged = clearOnly.judgedOn(conns(conn("c0", far, far), conn("c1", S, T)),
                java.util.Map.of("c0", clear, "c1", forcedHug));

        assertEquals(List.of("c1"), judged.huggingConnectionIds());
        assertEquals("the gap is the one the gate compared", 7.0, judged.preGateGapP10(), 1e-9);
        EgressOutcome ran = new EgressOutcome(3, null, List.of());
        assertTrue("an outcome where the pass ran is kept as it is",
                ran == ran.judgedOn(conns(conn("c1", S, T)), java.util.Map.of("c1", forcedHug)));
    }

    /** A skip on a view with no hug reports the gap and NO connection (so nothing is emitted). */
    @Test
    public void preGateSkip_withNoHug_reportsNoConnection() {
        List<AbsoluteBendpointDto> a = path(bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> b = path(bp(365, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(365, 300));
        Result result = pass.run(conns(conn("c1", S, T), conn("c2", S, T)), paths(a, b), List.of(S, T));
        assertTrue("precondition: the gate fired", result.skippedByPreGate());
        assertTrue(result.outcome().preGated());
        assertEquals(5.0, result.outcome().preGateGapP10(), 1e-9);
        assertTrue(result.outcome().huggingConnectionIds().isEmpty());
    }

    /** Exactly 8.0 is not a skip: the outcome carries no pre-gate report even with a hug present. */
    @Test
    public void preGateNotFired_outcomeCarriesNoPreGateReport() {
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)),
                bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> partner8 = path(bp(368, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(368, 300));
        Result result = pass.run(conns(conn("c1", S, T), conn("c2", S, T)), paths(hug, partner8), List.of(S, T));
        assertFalse("precondition: the gate did not fire", result.skippedByPreGate());
        assertFalse(result.outcome().preGated());
        assertNull(result.outcome().preGateGapP10());
        assertTrue(result.outcome().huggingConnectionIds().isEmpty());
    }

    /**
     * The hugging connections are those in the routes the call WRITES. On this captured view the
     * coincident-port spread, which runs after the egress pass, moves terminals along their faces
     * and leaves connections hugging that the pass never saw; the report must name all of them.
     * 21 in the written routes: 20 by the router's former exact-face-line rule, plus one whose
     * target terminal sits 2 px off the target's right face (not on the face line the router
     * places terminals on) with a vertical trunk running up beside that face — a hug a reader sees,
     * and one the shared {@link OffFaceHug} predicate counts as the assessor does.
     */
    @Test
    public void preGateSkip_namesTheConnectionsHuggingInTheWrittenRoutes_notOnlyThoseThePassSaw()
            throws Exception {
        ViewFixture fx = ViewFixture.load("testdata/st-source-clone-fixture.json");
        List<RoutingPipeline.ConnectionEndpoints> connections = fx.buildConnectionEndpoints();

        RoutingResult result = new RoutingPipeline().routeAllConnections(connections, fx.buildAllObstacles(), null);

        assertTrue("precondition: the pre-gate fired on this view", result.egress().preGated());
        List<List<AbsoluteBendpointDto>> written = new ArrayList<>();
        for (RoutingPipeline.ConnectionEndpoints c : connections) {
            written.add(result.routed().get(c.connectionId()));
        }
        List<String> hugging = TerminalEgressClearancePass.huggingConnectionIds(connections, written);
        assertEquals("precondition: the written routes hold the measured 21 hugging connections", 21, hugging.size());
        assertEquals(hugging, result.egress().huggingConnectionIds());
    }

    /** A skip that rolled something back is impossible by construction; the outcome refuses it. */
    @Test(expected = IllegalArgumentException.class)
    public void egressOutcome_refusesAPreGateSkipThatRolledBack() {
        new EgressOutcome(1, 5.0, List.of("c1"));
    }

    /** Hugging ids without a skip would be a report of a skip that did not happen. */
    @Test(expected = IllegalArgumentException.class)
    public void egressOutcome_refusesANonFiniteGap() {
        new EgressOutcome(0, Double.NaN, List.of("c1"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void egressOutcome_refusesAnInfiniteGap() {
        new EgressOutcome(0, Double.POSITIVE_INFINITY, List.of("c1"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void result_refusesASkipWithoutTheGapItCompared() {
        new Result(0, 0, true, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void egressOutcome_refusesHuggingIdsWithoutASkip() {
        new EgressOutcome(0, null, List.of("c1"));
    }

    // ===================================================================
    // Target-side egress (sourceSide=false) — the reversal + index branch
    // ===================================================================

    // Target TT: top edge y=300, centre x=340; its TOP face line is derived.
    private static final RoutingRect TT = new RoutingRect(300, 300, 80, 60, "TT");

    /**
     * The hug is on the TARGET face (TT's TOP face line), and the source side has a clean
     * perpendicular egress (no source hug) — so the proposal must come from the target-side
     * branch (`sourceSide=false`): A' inserted at lastIdx-1, the target terminal unchanged at
     * lastIdx (terminal anchoring via the reversed-path predicate), pushed up to y=292 (8px above the edge).
     */
    @Test
    public void egressClearance_targetSide_pushesHugOffTargetFace() {
        // src on S's BOTTOM face line, perpendicular stub down to TT's TOP face line -> no
        // source hug; then a horizontal run along that line hugging TT's TOP edge -> target hug.
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)), bp(340, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)));
        List<List<AbsoluteBendpointDto>> paths = paths(p);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, TT));
        List<RoutingRect> obstacles = List.of(S, TT);

        List<EgressProposal> proposals = pass.evaluate(connections, paths, obstacles);
        assertEquals("one target-side egress proposal expected", 1, proposals.size());

        EgressProposal pr = proposals.get(0);
        // geomEdge=300, away=-1 (TOP), k=8 -> newOrth=292. A' at (term.x, 292) inserted at lastIdx-1.
        assertEquals("target-side egress pushed to y=292 (8px above the top edge)",
                List.of(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 292), bp(340, 292), bp(340, faceLine(TT, EdgeAttachmentCalculator.Face.TOP))),
                pr.newPath());
        // Terminal anchoring: the target terminal (last bendpoint) is unchanged.
        assertEquals("target terminal anchor unchanged", bp(340, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)),
                pr.newPath().get(pr.newPath().size() - 1));
    }

    /**
     * Target-side already perpendicular (the last segment runs perpendicular into the target
     * face, not parallel) AND no source hug -> no proposal from either side.
     */
    @Test
    public void egressClearance_targetSide_alreadyPerpendicular_noProposal() {
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 250), bp(340, 250), bp(340, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)));
        List<List<AbsoluteBendpointDto>> paths = paths(p);
        List<RoutingPipeline.ConnectionEndpoints> connections = conns(conn("c1", S, TT));
        List<RoutingRect> obstacles = List.of(S, TT);

        List<EgressProposal> proposals = pass.evaluate(connections, paths, obstacles);
        assertEquals("perpendicular egress on both terminals -> no proposal", 0, proposals.size());
    }

    // ===================================================================
    // Final-state net-improve rollback
    // ===================================================================

    /**
     * Sub-M4 keep-signal (router-egress-shortrun-microhug story). A connection hugs at its source
     * face (a genuine off-face stub) AND has a SECOND, independent hug on an interior horizontal
     * segment (against element F's top edge). The source-side egress clears ONLY the source stub,
     * so the per-connection M4 stays flagged by the interior graze — <b>M4 does NOT drop</b>. Under
     * the pre-story strict-M4-drop rule this rolled back byte-identical. The sub-M4 keep-signal now
     * COMMITS it: the off-face parallel-terminal stub count strictly drops (1&rarr;0), a monotonic
     * improvement (one fewer off-face hug, no new M4, floors/HPQ held). The interior F-graze tail is
     * untouched (the fix is a real partial improvement, not a no-op). Companion to the whole-view
     * {@code EgressClearanceView12RegressionTest}; rollback is still anchored by
     * {@link #egressClearance_run_rollsBackWhenPushNarrowsVp10BelowHealthyFloor}.
     */
    @Test
    public void egressClearance_run_commitsOnStubDropEvenWhenM4StaysFlat() {
        RoutingRect f = new RoutingRect(360, 300, 110, 60, "F"); // top edge y=300, x=[360,470]
        List<AbsoluteBendpointDto> p = path(
                bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300), bp(500, 300), bp(500, 400));
        List<List<AbsoluteBendpointDto>> paths = paths(p);

        Result result = pass.run(conns(conn("c1", S, f)), paths, List.of(S, f));

        assertFalse("not a pre-gate skip", result.skippedByPreGate());
        assertEquals("a proposal was evaluated", 1, result.proposalsEvaluated());
        assertEquals("committed: the source off-face stub was cleared (stub count 1 -> 0)", 1, result.applied());
        assertEquals("nothing rolled back", 0, result.rolled());
        // Terminal byte-identical (perimeter-immutable); source stub lifted to y=168 (8px off S's
        // bottom edge y=160), the inserted A' making a clean perpendicular L. The interior F-graze
        // tail is UNTOUCHED — M4 stayed flat, so this commit is driven solely by the stub-count drop.
        assertEquals("terminal byte-identical", bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), paths.get(0).get(0));
        assertEquals("source stub lifted off the face (perpendicular A')", bp(140, 168), paths.get(0).get(1));
        assertEquals("interior F-graze preserved", bp(360, 300), paths.get(0).get(3));
        assertEquals("interior F-graze preserved", bp(500, 300), paths.get(0).get(4));
    }

    /**
     * Positive path: a single clean hug with room. {@link TerminalEgressClearancePass#run}
     * applies the egress (M4 1 -&gt; 0), pushing the parallel run to y=168 and keeping the
     * terminal byte-identical.
     */
    @Test
    public void egressClearance_run_appliesWhenM4Drops() {
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<List<AbsoluteBendpointDto>> paths = paths(p);

        Result result = pass.run(conns(conn("c1", S, T)), paths, List.of(S, T));

        assertFalse("not a pre-gate skip", result.skippedByPreGate());
        assertEquals("the egress was committed", 1, result.applied());
        assertEquals("nothing rolled back", 0, result.rolled());
        assertEquals("terminal anchor unchanged (B71)", bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), paths.get(0).get(0));
        assertEquals("parallel run pushed to 8px clearance", 168, paths.get(0).get(2).y());
    }

    /**
     * Option B netImproves FLOOR (red-on-revert anchor for {@code regressesBelowHealthyFloor}).
     * The SAME hug as {@link #egressClearance_run_appliesWhenM4Drops} (which proves it applies in
     * isolation, so M4 strictly drops and HPQ holds), but a vertical neighbour at x=150 sits 10px
     * from the inserted egress stub at x=140. The push therefore drops the view's V-axis
     * parallel-gap p10 to 10 (&lt; {@link TerminalEgressClearancePass#HEALTHY_PARALLEL_GAP_PX}=15),
     * so {@link TerminalEgressClearancePass#netImproves} rolls it back byte-identical — the exact
     * final-state safety the floor provides. (The proposal is still EMITTED: the proposal-time
     * {@code requiredConnGap} gates only CO-AXIAL — here horizontal — neighbours, so the vertical
     * crowding is caught only at the whole-view netImproves stage.) The neighbour uses distinct
     * rects (N1/N2) so it does not perturb S/T hub-port quality.
     */
    @Test
    public void egressClearance_run_rollsBackWhenPushNarrowsVp10BelowHealthyFloor() {
        RoutingRect n1 = new RoutingRect(0, 500, 20, 20, "N1");
        RoutingRect n2 = new RoutingRect(0, 600, 20, 20, "N2");
        List<AbsoluteBendpointDto> hug = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300));
        List<AbsoluteBendpointDto> original = new ArrayList<>(hug);
        List<AbsoluteBendpointDto> vNeighbour = path(bp(150, 155), bp(150, 175)); // x=150, overlaps the stub's y[161,168]
        List<List<AbsoluteBendpointDto>> paths = paths(hug, vNeighbour);

        Result result = pass.run(conns(conn("c1", S, T), conn("c2", n1, n2)), paths, List.of(S, T));

        assertFalse("not a pre-gate skip (pre-pass V_p10 = 210 >= 8)", result.skippedByPreGate());
        assertEquals("a proposal was evaluated", 1, result.proposalsEvaluated());
        assertEquals("rolled back: the egress stub would narrow V_p10 to 10 (< 15)", 0, result.applied());
        assertEquals("exactly one proposal rolled back", 1, result.rolled());
        assertEquals("hug byte-identical after rollback", original, paths.get(0));
    }

    // ===================================================================
    // Short-run story — sub-10px own-face micro-hug detection + keep
    // ===================================================================

    /**
     * Unit anchor: a SHORT (7px) parallel run on the source's OWN BOTTOM face. The run is
     * below the 10px overlap floor, so {@code collectOverlappingEdges} surfaces no edge and M4 never
     * counts it — pre-story this produced NO proposal at all. The own-face detection short-circuit
     * now detects it (terminal on the face line), and the sub-M4 stub-count drop (1&rarr;0) keeps the
     * lift: the stub is pushed to 8px clearance (y=168), terminal byte-identical.
     */
    @Test
    public void egressClearance_shortRun_ownFaceMicroHug_isDetectedAndCleared() {
        // term on S's BOTTOM face line, a 7px horizontal parallel run, then down.
        List<AbsoluteBendpointDto> p = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(147, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(147, 250));
        List<List<AbsoluteBendpointDto>> paths = paths(p);

        Result result = pass.run(conns(conn("c1", S, T)), paths, List.of(S, T));

        assertFalse("not a pre-gate skip", result.skippedByPreGate());
        assertEquals("the short own-face micro-hug is detected", 1, result.proposalsEvaluated());
        assertEquals("committed via the sub-M4 stub-count drop", 1, result.applied());
        assertEquals("nothing rolled back", 0, result.rolled());
        assertEquals("terminal byte-identical (perimeter-immutable)", bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), paths.get(0).get(0));
        assertEquals("stub lifted to 8px clearance (perpendicular A')", bp(140, 168), paths.get(0).get(1));
    }

    /**
     * Guard: a short (7px) co-axial parallel run that is NOT terminal-incident (it is an
     * interior segment between two clean perpendicular terminals) is never a candidate — the
     * own-face relaxation is strictly terminal-on-own-face, so no proposal is emitted and nothing is
     * pushed. Proves the short-run detection did not loosen into arbitrary short parallel runs.
     */
    @Test
    public void egressClearance_shortRun_interiorParallelNotTerminalIncident_noProposal() {
        // c1: clean perpendicular exit off S's BOTTOM face (vertical first segment), then a
        // horizontal interior run at y=250. c2: clean perpendicular exit off T's TOP face, with a
        // horizontal interior run at y=257 (7px co-axial overlap with c1's run) — neither terminal
        // is a parallel-on-own-face hug.
        List<AbsoluteBendpointDto> p1 = path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 250), bp(300, 250), bp(300, 280));
        List<AbsoluteBendpointDto> p2 = path(bp(360, faceLine(TT, EdgeAttachmentCalculator.Face.TOP)), bp(360, 257), bp(220, 257), bp(220, 200));
        List<List<AbsoluteBendpointDto>> paths = paths(p1, p2);
        List<AbsoluteBendpointDto> o1 = new ArrayList<>(p1);
        List<AbsoluteBendpointDto> o2 = new ArrayList<>(p2);

        Result result = pass.run(conns(conn("c1", S, T), conn("c2", T, S)), paths, List.of(S, T));

        assertEquals("no terminal hug → no proposal", 0, result.proposalsEvaluated());
        assertEquals("nothing committed", 0, result.applied());
        assertEquals("c1 byte-identical", o1, paths.get(0));
        assertEquals("c2 byte-identical", o2, paths.get(1));
    }

    /**
     * Direct truth-table pin for {@link TerminalEgressClearancePass#netImproves} — the keep gate.
     * Anchors that the predicate is the intended (m4Drops OR (stubDrops AND M4-non-regress)) AND
     * floors AND hpq, in particular the {@code post.m4Count() <= pre.m4Count()} conjunct on the
     * stub path (a stub-clearing push that ALSO introduces a new M4 hug must be rolled back). That
     * conjunct is otherwise unanchored — the geometric transform cannot normally introduce same-span
     * M4, so only this synthetic test red-on-reverts it. {@code vP10/hP10 = null} → the floor guard
     * is vacuous (no prior field to protect), isolating the M4/stub/HPQ logic.
     */
    @Test
    public void netImproves_keepGate_truthTable() {
        // (m4, stub, vP10, hP10, hpq)
        EgressMetrics base = new EgressMetrics(2, 1, null, null, 1.0);

        // m4 strictly drops (the original trigger) → keep.
        assertTrue("m4 drop keeps", TerminalEgressClearancePass.netImproves(
                base, new EgressMetrics(1, 1, null, null, 1.0)));
        // M4 flat, stub strictly drops → keep (the sub-M4 signal).
        assertTrue("stub drop with M4 flat keeps", TerminalEgressClearancePass.netImproves(
                base, new EgressMetrics(2, 0, null, null, 1.0)));
        // Stub drops BUT M4 increases → roll back (the M4-non-regress conjunct).
        assertFalse("stub drop is void when M4 regresses", TerminalEgressClearancePass.netImproves(
                base, new EgressMetrics(3, 0, null, null, 1.0)));
        // Neither M4 nor stub improves → roll back.
        assertFalse("no improvement rolls back", TerminalEgressClearancePass.netImproves(
                base, new EgressMetrics(2, 1, null, null, 1.0)));
        // m4 drops but HPQ regresses → roll back.
        assertFalse("HPQ regression rolls back", TerminalEgressClearancePass.netImproves(
                base, new EgressMetrics(1, 1, null, null, 0.9)));
        // Stub drops but a parallel-gap axis falls below the healthy floor → roll back.
        assertFalse("floor regression rolls back", TerminalEgressClearancePass.netImproves(
                new EgressMetrics(2, 1, 20.0, null, 1.0),
                new EgressMetrics(2, 0, 10.0, null, 1.0)));
    }

    // ===================================================================
    // G successor — hierarchy-aware Tier-1 + retry past tier1-rejected
    //
    // Geometry mirrors pin #1 (S BOTTOM face, source-side, push DOWN y=160+k). The container /
    // foreign elements live in `allObstacles`; `conn.obstacles()` is supplied DISTINCTLY (the
    // ancestor- and descendant-excluded set) so the obstacle-set separation is exercised. The
    // cleared coordinate (y=168,
    // 8px off S's bottom edge) lies INSIDE the ancestor container's band — the predecessor's
    // dominant blocker.
    // ===================================================================

    /** Ancestor container enclosing S, extending below far enough that the WHOLE [8,64] push range
     *  (y 168..224) lies inside its interior (y 90..290). */
    private static final RoutingRect CONTAINER = new RoutingRect(80, 90, 400, 200, "C");
    /** A genuine foreign element well clear of the hug span (x 600..640) — used only to make
     *  conn.obstacles() non-empty (so the empty-set fallback does not fire). */
    private static final RoutingRect FAR = new RoutingRect(600, 400, 40, 40, "FAR");

    /**
     * Container-nested hub. The only clean approach (y=168) lies inside the target's
     * ancestor container CONTAINER. With the ancestor EXCLUDED from conn.obstacles() the pass now
     * clears it; with the ancestor present in the passthrough set (the predecessor's behaviour) every
     * candidate in [8,64] pierces the container interior → sound no-op.
     */
    @Test
    public void egressClearance_containerNestedHub_clearsWhenAncestorExcluded() {
        List<RoutingRect> allObstacles = List.of(S, CONTAINER, FAR);

        // Ancestor EXCLUDED (conn.obstacles() = the genuine-foreign FAR only) → clears at y=168
        // even though y=168 is inside CONTAINER's band.
        List<EgressProposal> cleared = pass.evaluate(
                conns(conn("c1", S, T, List.of(FAR))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                allObstacles);
        assertEquals("ancestor excluded → the container-nested hug clears", 1, cleared.size());
        assertEquals("pushed to y=168 (8px off the face, inside the container band)",
                List.of(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(140, 168), bp(360, 168), bp(360, 300)),
                cleared.get(0).newPath());
        assertEquals("terminal unchanged (B71)", bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), cleared.get(0).newPath().get(0));

        // Ancestor PRESENT in the passthrough set → predecessor behaviour: every candidate pierces
        // the container interior → sound no-op.
        List<EgressProposal> noop = pass.evaluate(
                conns(conn("c1", S, T, List.of(FAR, CONTAINER))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                allObstacles);
        assertTrue("ancestor in the passthrough set → sound no-op (predecessor)", noop.isEmpty());
    }

    /**
     * Tier-1 retry. A GENUINE foreign element F (y 162..186) sits between the face and the
     * corridor: the naive candidate y=168 (8px off the S BOTTOM face at y=160) clears element edges +
     * connection gaps but is Tier-1-rejected (pierces F's interior). The search advances past F to the
     * smallest clean coordinate within the 64px cap: y=191, which clears F's bottom edge (y=186) by
     * edgeRequired = EDGE_COINCIDENCE_TOLERANCE_PX(3) + CLEAR_SAFETY_MARGIN_PX(2) = 5px. Control: drop F
     * and the push lands at the naive y=168 — proving the further push is the Tier-1 retry, not absence
     * of room.
     */
    @Test
    public void egressClearance_retriesPastTier1RejectedForeignElement() {
        RoutingRect f = new RoutingRect(150, 162, 200, 24, "F"); // y[162,186], spans the hug X

        // Control: no F → naive 8px push to y=168.
        List<EgressProposal> control = pass.evaluate(
                conns(conn("c1", S, T, List.of(FAR))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                List.of(S, FAR));
        assertEquals(1, control.size());
        assertEquals("no foreign blocker → 8px push to y=168", 168, control.get(0).newPath().get(2).y());

        // With F (genuine foreign, in conn.obstacles()): y=168 pierces F → retry to y=191.
        List<EgressProposal> retried = pass.evaluate(
                conns(conn("c1", S, T, List.of(f))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                List.of(S, f));
        assertEquals("a clean coordinate exists past F within the cap", 1, retried.size());
        assertEquals("retried past F to y=191 (clears F's bottom edge y=186 by edgeRequired=5 = 3+2)",
                191, retried.get(0).newPath().get(2).y());
        assertTrue("the retry pushed FURTHER than the naive 8px candidate",
                retried.get(0).newPath().get(2).y() > 168);
    }

    /**
     * Over-exclusion negative guard. A GENUINE foreign element (y 162..230) spans the whole
     * [8,64] push range and is present in conn.obstacles() (it is NOT an ancestor). It must NOT
     * exclude it: every candidate pierces its interior → sound no-op (a real passthrough is still
     * rejected). Proves the ancestor-exclusion does not leak into genuine foreign elements.
     */
    @Test
    public void egressClearance_genuineForeignPassthrough_stillRejected() {
        RoutingRect foreign = new RoutingRect(150, 162, 200, 68, "FOREIGN"); // y[162,230] spans 168..224

        List<EgressProposal> proposals = pass.evaluate(
                conns(conn("c1", S, T, List.of(foreign))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                List.of(S, foreign));
        assertTrue("genuine foreign element spanning the range → still rejected (no over-exclusion)",
                proposals.isEmpty());
    }

    /**
     * Ancestor excluded but a genuine SIBLING blocks → sound no-op (the deferred-relocation
     * case). The ancestor CONTAINER is correctly excluded (control: with no sibling it clears),
     * but a genuine sibling element packed against the face spans the whole [8,64] range, so no clean
     * coordinate exists within the 64px cap. Relocation beyond the cap is OUT OF SCOPE (a future
     * lever) → the pass soundly no-ops rather than forcing a long detour.
     */
    @Test
    public void egressClearance_ancestorExcludedButSiblingBlocks_soundNoOp() {
        RoutingRect sibling = new RoutingRect(150, 162, 200, 68, "SIB"); // y[162,230] spans 168..224

        // Control: ancestor excluded, NO sibling → clears at y=168 (proves the container exclusion works).
        List<EgressProposal> control = pass.evaluate(
                conns(conn("c1", S, T, List.of(FAR))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                List.of(S, CONTAINER, FAR));
        assertEquals("ancestor excluded, no sibling → clears", 1, control.size());
        assertEquals(168, control.get(0).newPath().get(2).y());

        // Ancestor excluded, but a genuine sibling spans the range → no clean coordinate in [8,64]
        // → sound no-op (deferred relocation).
        List<EgressProposal> noop = pass.evaluate(
                conns(conn("c1", S, T, List.of(sibling))),
                paths(path(bp(140, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, faceLine(S, EdgeAttachmentCalculator.Face.BOTTOM)), bp(360, 300))),
                List.of(S, CONTAINER, sibling));
        assertTrue("ancestor excluded but sibling blocks → sound no-op (deferred relocation)",
                noop.isEmpty());
    }
}

package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.routing.LabelPositionOptimizer;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline;
import net.vheerden.archi.mcp.model.routing.ViewFixture;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelBendpoint;

import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Measures, per view, what reading a connection's path in the right frame does to the label metric
 * the rating is computed from.
 *
 * <p>The label optimiser picks where each connection's label sits. It used to be handed a path built
 * by reading each bendpoint's source-anchored offset as though it were a canvas coordinate, which
 * displaces the whole path by the source centre — hundreds of pixels for any element away from the
 * origin. It chose positions against that phantom path; the assessor then scored those positions
 * against the real one.
 *
 * <p>Both halves of that are reproduced here and compared with everything else held fixed. The
 * optimiser is run twice over identical geometry, identical obstacles and an identically seeded
 * trial order — once on the displaced path, once on the reconstructed one — and the two resulting
 * position sets are scored by the same assessor over the same unchanged polyline. The only variable
 * is the frame the optimiser read, so the difference is attributable to it and to nothing else.
 *
 * <p>That is the measurement, and it does not need the routing pass that normally invokes the
 * optimiser: re-routing would replace the very geometry the metric is computed over and make the
 * comparison meaningless. Nothing here needs a model or a display — the optimiser is pure geometry,
 * and the assessor's label box is arithmetic on the label's character count, not a text measurement.
 */
public class LabelFrameRatingImpactTest {

    /** Every fixture, so the per-view report has no gaps to hide a regression in. */
    private static final List<String> VIEWS = List.of(
            "retail-bank-application-collaboration",
            "retail-bank-drifted-anchors",
            "app-architecture-view",
            "hh-source-clone",
            "st-source-clone",
            "v4-integration-architecture-oracle",
            "retail-bank-business-architecture");

    /**
     * A connection label placed at the middle of its path. Deliberately not borrowed from
     * {@code AssessmentNode}'s text-position constants: those name an ELEMENT's vertical text
     * placement (top / centre / bottom), whereas a connection's value selects a fraction ALONG the
     * path — 0 near the source, 1 the middle, 2 near the target. The numbers coincide; the meanings
     * do not, and reusing the element name here would mislead.
     */
    private static final int LABEL_AT_MIDDLE_OF_PATH = 1;

    /** Quality levels, worst first, so a rating move can be compared rather than only detected. */
    private static final List<String> RATING_ORDER =
            List.of("poor", "fair", "good", "excellent");

    /**
     * Coverage levels, weakest first. A dimension reports {@code partial} when it could not judge
     * everything it was asked to — for label overlaps, when a label had to be hosted on a segment
     * too short to carry it. That is a weaker claim than {@code checked}, so a move in either
     * direction is meaningful and has to be compared rather than merely detected.
     */
    private static final List<String> COVERAGE_ORDER =
            List.of("not-checked", "partial", "checked");

    private record ViewOutcome(int labelOverlapCount, String rating, String labelCoverage) {}

    private record Measurement(ViewOutcome beforeFix, ViewOutcome afterFix,
                               int labelledConnections, int labelledAndBent, boolean picksDiffer) {}

    // ---------------------------------------------------------------- the two frames

    /**
     * What the optimiser is handed now — obtained by calling the production method, not by
     * restating it, so this measurement moves if that method ever does.
     *
     * <p>Only the bendpoint list is read off the connection, so the EMF object needs nothing else:
     * no relationship, no endpoints, and deliberately no name, since a named connection is the one
     * thing that could reach text measurement and text measurement is not headless-safe.
     */
    private static List<AbsoluteBendpointDto> reconstructedPath(
            ViewFixture.FixtureConnection conn, ViewFixture.FixtureElement src,
            ViewFixture.FixtureElement tgt) {
        IDiagramModelArchimateConnection emf =
                IArchimateFactory.eINSTANCE.createDiagramModelArchimateConnection();
        for (ViewFixture.FixtureBendpoint bp : conn.bendpoints()) {
            IDiagramModelBendpoint b = IArchimateFactory.eINSTANCE.createDiagramModelBendpoint();
            b.setStartX(bp.startX());
            b.setStartY(bp.startY());
            b.setEndX(bp.endX());
            b.setEndY(bp.endY());
            emf.getBendpoints().add(b);
        }
        AssessmentNode srcNode = new AssessmentNode(src.id(), src.x(), src.y(), src.w(), src.h(),
                null, false, false, src.name(), 0.0, null, null, 0.0, 0.0, 0.0);
        AssessmentNode tgtNode = new AssessmentNode(tgt.id(), tgt.x(), tgt.y(), tgt.w(), tgt.h(),
                null, false, false, tgt.name(), 0.0, null, null, 0.0, 0.0, 0.0);
        return LabelOptimizationPass.absolutePathOf(emf, srcNode, tgtNode);
    }

    /** What it used to be handed: the raw source-anchored offset, read as if it were absolute. */
    private static List<AbsoluteBendpointDto> displacedPath(ViewFixture.FixtureConnection conn) {
        List<AbsoluteBendpointDto> path = new ArrayList<>();
        for (ViewFixture.FixtureBendpoint bp : conn.bendpoints()) {
            path.add(new AbsoluteBendpointDto(bp.startX(), bp.startY()));
        }
        return path;
    }

    /** The polyline the assessor measures over — unchanged between the two runs, by construction. */
    private static List<double[]> assessedPath(ViewFixture.FixtureConnection conn,
                                               ViewFixture.FixtureElement src,
                                               ViewFixture.FixtureElement tgt) {
        double srcCx = src.x() + src.w() / 2.0;
        double srcCy = src.y() + src.h() / 2.0;
        double tgtCx = tgt.x() + tgt.w() / 2.0;
        double tgtCy = tgt.y() + tgt.h() / 2.0;

        List<double[]> path = new ArrayList<>();
        path.add(new double[]{srcCx, srcCy});
        int count = conn.bendpoints().size();
        int index = 0;
        for (ViewFixture.FixtureBendpoint bp : conn.bendpoints()) {
            double weight = (index + 1.0) / (count + 1.0);
            index++;
            path.add(new double[]{
                    (bp.startX() + srcCx) * (1.0 - weight) + (bp.endX() + tgtCx) * weight,
                    (bp.startY() + srcCy) * (1.0 - weight) + (bp.endY() + tgtCy) * weight});
        }
        path.add(new double[]{tgtCx, tgtCy});
        return path;
    }

    // ---------------------------------------------------------------- the measurement

    private static Measurement measure(String view) throws IOException {
        ViewFixture fixture = ViewFixture.load("testdata/" + view + "-fixture.json");
        Map<String, ViewFixture.FixtureElement> byId = new LinkedHashMap<>();
        for (ViewFixture.FixtureElement e : fixture.getElements()) {
            byId.put(e.id(), e);
        }

        List<AssessmentNode> nodes = new ArrayList<>();
        List<RoutingRect> obstacles = new ArrayList<>();
        for (ViewFixture.FixtureElement e : fixture.getElements()) {
            nodes.add(new AssessmentNode(e.id(), e.x(), e.y(), e.w(), e.h(), e.parentId(),
                    false, false, e.name(), 0.0, null, null, 0.0, 0.0, 0.0));
            obstacles.add(new RoutingRect(e.x(), e.y(), e.w(), e.h(), e.id()));
        }

        List<RoutingPipeline.ConnectionEndpoints> endpoints = new ArrayList<>();
        List<List<AbsoluteBendpointDto>> pathsAfterFix = new ArrayList<>();
        List<List<AbsoluteBendpointDto>> pathsBeforeFix = new ArrayList<>();
        List<ViewFixture.FixtureConnection> labelled = new ArrayList<>();
        int labelledAndBent = 0;

        for (ViewFixture.FixtureConnection conn : fixture.getConnections()) {
            if (conn.label() == null || conn.label().isEmpty()) continue;
            ViewFixture.FixtureElement src = byId.get(conn.sourceId());
            ViewFixture.FixtureElement tgt = byId.get(conn.targetId());
            if (src == null || tgt == null) continue;
            if (!conn.bendpoints().isEmpty()) labelledAndBent++;

            endpoints.add(new RoutingPipeline.ConnectionEndpoints(conn.id(),
                    new RoutingRect(src.x(), src.y(), src.w(), src.h(), src.id()),
                    new RoutingRect(tgt.x(), tgt.y(), tgt.w(), tgt.h(), tgt.id()),
                    List.of(), conn.label(), LABEL_AT_MIDDLE_OF_PATH));
            pathsAfterFix.add(reconstructedPath(conn, src, tgt));
            pathsBeforeFix.add(displacedPath(conn));
            labelled.add(conn);
        }

        if (endpoints.isEmpty()) {
            return new Measurement(null, null, 0, 0, false);
        }

        Map<String, Set<String>> excludeSets = new LinkedHashMap<>();
        for (RoutingPipeline.ConnectionEndpoints e : endpoints) {
            excludeSets.put(e.connectionId(), Set.of());
        }

        // Same optimiser, same obstacles, same seed — so the trial ORDER is identical and the only
        // thing that differs between the two runs is the path each trial reads.
        long seed = endpoints.size() * 31L + obstacles.size();
        LabelPositionOptimizer optimizer = new LabelPositionOptimizer();
        Map<String, Integer> chosenAfter = optimizer.optimizeMultiTrial(
                endpoints, pathsAfterFix, obstacles, excludeSets, 10, new Random(seed))
                .allPositions();
        Map<String, Integer> chosenBefore = optimizer.optimizeMultiTrial(
                endpoints, pathsBeforeFix, obstacles, excludeSets, 10, new Random(seed))
                .allPositions();

        return new Measurement(
                score(view, nodes, labelled, byId, chosenBefore),
                score(view, nodes, labelled, byId, chosenAfter),
                labelled.size(), labelledAndBent, !chosenBefore.equals(chosenAfter));
    }

    /** Scores one set of chosen label positions over the unchanged assessed polyline. */
    private static ViewOutcome score(String view, List<AssessmentNode> nodes,
                                     List<ViewFixture.FixtureConnection> labelled,
                                     Map<String, ViewFixture.FixtureElement> byId,
                                     Map<String, Integer> chosen) {
        List<AssessmentConnection> connections = new ArrayList<>();
        for (ViewFixture.FixtureConnection conn : labelled) {
            ViewFixture.FixtureElement src = byId.get(conn.sourceId());
            ViewFixture.FixtureElement tgt = byId.get(conn.targetId());
            connections.add(new AssessmentConnection(conn.id(), conn.sourceId(), conn.targetId(),
                    assessedPath(conn, src, tgt), conn.label(),
                    chosen.getOrDefault(conn.id(), LABEL_AT_MIDDLE_OF_PATH)));
        }
        LayoutAssessmentResult result = new LayoutQualityAssessor().assess(nodes, connections, true);
        return new ViewOutcome(result.labelOverlapCount(), result.overallRating(),
                result.coverage().get("labelOverlaps"));
    }

    // ---------------------------------------------------------------- the acceptance report

    /**
     * The per-view report: label overlaps and rating, before and after, on every fixture.
     *
     * <p>Reported per view and never aggregated, because a total can hide one view degrading while
     * another improves. None gets worse — on any of the three things worth watching: the count, the
     * rating, and the coverage level the count is declared at.
     *
     * <p>Re-measured when Source and Target labels were scored where Archi draws them (draw2d's
     * {@code ConnectionEndpointLocator}: just beyond that end of the line, not 15% or 85% along it).
     * Reading the displaced path, the optimiser still puts labels at their source end, but Archi draws a
     * Source label outside its own box, so on these fixtures those labels no longer collide: the two
     * views that used to improve (two overlaps to none) measured none either way, and all six were
     * unchanged.
     *
     * <p>Re-measured when a label lying on another connection's line was scored. Reading the displaced
     * path, the optimiser steers one label of retail-bank-application-collaboration off a line that is not
     * where Archi draws it, and onto a real overlap: that view improves again (one overlap to none), the
     * other five are unchanged.
     *
     * <p>Re-measured when a label with another line close by was moved to a slot with room: on the displaced path the
     * label that landed on an overlap is moved again, off it. All six measure the same either way, so what the frame
     * changes is pinned on the picks ({@link #shouldHaveNoLabelOverlap_onTheTwoViewsCarryingBentLabelledConnections}).
     */
    @Test
    public void shouldDegradeNoView() throws IOException {
        Map<String, Measurement> report = new LinkedHashMap<>();
        for (String view : VIEWS) {
            report.put(view, measure(view));
        }

        int improved = 0;
        int unchanged = 0;
        for (Map.Entry<String, Measurement> entry : report.entrySet()) {
            String view = entry.getKey();
            Measurement m = entry.getValue();
            if (m.beforeFix() == null) continue;          // no labelled connection to place

            assertTrue(view + ": label overlaps must not increase — "
                            + m.beforeFix().labelOverlapCount() + " -> "
                            + m.afterFix().labelOverlapCount(),
                    m.afterFix().labelOverlapCount() <= m.beforeFix().labelOverlapCount());

            assertTrue(view + ": the rating must not drop — "
                            + m.beforeFix().rating() + " -> " + m.afterFix().rating(),
                    RATING_ORDER.indexOf(m.afterFix().rating())
                            >= RATING_ORDER.indexOf(m.beforeFix().rating()));

            assertTrue(view + ": the label dimension must not fall to a weaker coverage level — "
                            + m.beforeFix().labelCoverage() + " -> " + m.afterFix().labelCoverage(),
                    COVERAGE_ORDER.indexOf(m.afterFix().labelCoverage())
                            >= COVERAGE_ORDER.indexOf(m.beforeFix().labelCoverage()));

            if (m.afterFix().labelOverlapCount() < m.beforeFix().labelOverlapCount()) improved++;
            else unchanged++;
        }

        assertEquals("views whose label overlaps improve", 0, improved);
        assertEquals("views left unchanged", 6, unchanged);
    }

    /**
     * The two views carrying bent labelled connections, named, with their numbers.
     *
     * <p>They used to show the fix: reading the displaced path, the optimiser put two labels at their
     * source end, and the assessor — scoring against the real polyline — found them colliding.
     *
     * <p>Re-measured when a Middle label was scored where Archi draws it (the index midpoint of the
     * drawn line, not the point half way along it). That change alone moved the numbers before the fix:
     * overlaps four to two, the rating fair to good, the label coverage partial to checked. Re-measured
     * again when Source and Target labels were scored where Archi draws them: the two labels at their
     * source end now sit just beyond the source's face, clear, so before the fix measures two to none and
     * the rating good to excellent. The numbers after the fix did not move.
     *
     * <p>Re-measured when a label lying on another connection's line was scored: on the displaced path
     * one label of retail-bank-application-collaboration is moved off a phantom line onto a real overlap, so
     * that view measures, before the fix, one overlap, a good rating and partial label coverage (that label
     * lands on a segment too short to carry it). retail-bank-drifted-anchors and every number after the fix
     * did not move.
     *
     * <p>Re-measured when the label box was sized as Archi draws it, about half as wide: that overlap was with
     * the estimate's empty tail, so before the fix that view measures none and an excellent rating, its label
     * coverage still partial. On retail-bank-drifted-anchors the narrower label is put, on the displaced path, on
     * a real overlap, which the fix removes. The numbers after the fix did not move.
     *
     * <p>Re-measured when a label with another line close by was moved to a slot with room: on the displaced path both
     * views then measure none, excellent and checked, as after the fix. The frame still decides where the labels go,
     * so the picks themselves are compared.
     */
    @Test
    public void shouldHaveNoLabelOverlap_onTheTwoViewsCarryingBentLabelledConnections()
            throws IOException {
        Map<String, ViewOutcome> before = Map.of(
                "retail-bank-application-collaboration", new ViewOutcome(0, "excellent", "checked"),
                "retail-bank-drifted-anchors", new ViewOutcome(0, "excellent", "checked"));
        for (String view : List.of("retail-bank-application-collaboration",
                                   "retail-bank-drifted-anchors")) {
            Measurement m = measure(view);
            assertEquals(view + ": before the fix", before.get(view), m.beforeFix());
            assertTrue(view + ": the frame still changes a pick", m.picksDiffer());
            assertEquals(view + ": overlaps after the fix", 0, m.afterFix().labelOverlapCount());
            // With the overlaps gone nothing else holds these labelled connections down: their
            // bent ends sit level with their element faces, where Archi draws a perpendicular stub,
            // so M1 counts none of them and the subset rates excellent.
            assertEquals(view + ": rating after", "excellent", m.afterFix().rating());

            // After the fix the coverage the dimension claims is checked: with each Middle label hosted
            // on the segment Archi draws it on, no label lands on a segment too short to carry it.
            assertEquals(view + ": coverage after", "checked", m.afterFix().labelCoverage());
        }
    }

    /**
     * The pass itself, over one bent labelled line far from the canvas origin, with a box where its label is
     * drawn. The label has to leave the box, which the pass sees only when it reads the line where Archi draws
     * it: the raw offsets put the line thousands of pixels away, where nothing is in its way. Everything above
     * calls the reconstruction itself, so none of it notices a pass that stopped calling it.
     */
    @Test
    public void shouldMoveALabelOffTheBoxOnIt_whenTheViewIsFarFromTheOrigin() {
        CapturedViewHarness.Ctx c = CapturedViewHarness.newView();
        CapturedViewHarness.addBox(c, "source", "ApplicationComponent", null, 3000, 3000, 120, 55);
        CapturedViewHarness.addBox(c, "target", "ApplicationComponent", null, 4000, 3000, 120, 55);
        CapturedViewHarness.addBox(c, "on-the-label", "ApplicationComponent", null, 3460, 3360, 200, 80);
        CapturedViewHarness.connect(c, "line", "source", "target");
        IDiagramModelArchimateConnection line = (IDiagramModelArchimateConnection)
                CapturedViewHarness.object(c, "source").getSourceConnections().get(0);
        line.getArchimateRelationship().setName("serves");
        line.setTextPosition(LABEL_AT_MIDDLE_OF_PATH);
        List<AbsoluteBendpointDto> drawn =
                List.of(new AbsoluteBendpointDto(3060, 3400), new AbsoluteBendpointDto(4060, 3400));
        ConnectionResponseBuilder.applyBendpointsToConnection(line,
                ConnectionResponseBuilder.convertAbsoluteToRelative(drawn, 3060, 3027, 4060, 3027));

        assertEquals("the pass reads the line where Archi draws it", List.of(drawn),
                LabelOptimizationPass.buildInput(c.view, null).batchPaths());
        assertNotNull("the label leaves the box it is drawn on", LabelOptimizationPass.compute(c.view, 10, null));
    }

    /**
     * The four unchanged views are unchanged for a stated reason, not by luck.
     *
     * <p>The optimiser closes its label rectangle with source centre → path → target centre, so a
     * connection with no bendpoints contributes an empty path and cannot be displaced by a frame
     * error at all. Every one of these views carries labelled connections, and not one of those
     * connections is bent — so there was nothing for the fix to change. Asserting the reason, and
     * not merely the sameness, is what stops "four of six unchanged" being read as weak evidence.
     *
     * <p>Since Source and Target labels are scored where Archi draws them, the two bent views do not move
     * either (see {@link #shouldDegradeNoView}), so only this direction is still asserted: no bent labelled
     * connection, no move.
     */
    @Test
    public void shouldLeaveAViewUntouched_whenNoLabelledConnectionIsBent() throws IOException {
        for (String view : VIEWS) {
            Measurement m = measure(view);
            if (m.beforeFix() == null) {
                assertEquals(view + ": a view with no labelled connection has nothing to place",
                        0, m.labelledConnections());
                continue;
            }
            boolean moved = m.afterFix().labelOverlapCount() != m.beforeFix().labelOverlapCount();
            if (m.labelledAndBent() == 0) {
                assertEquals(view + ": a view with no bent labelled connection does not move", false, moved);
                assertEquals(view + ": nor does any pick", false, m.picksDiffer());
            }
        }
    }
}

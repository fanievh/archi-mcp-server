package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelBendpoint;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.model.routing.LabelLineClearance;
import net.vheerden.archi.mcp.model.routing.ViewFixture;

/**
 * {@code auto-route-connections mode: "labels-only"} never makes a view worse by the label optimizer's own measure,
 * on every reference view in the test data: the labels as they stand after a run score no higher than before it,
 * Label Offsets included ({@link LabelOptimizationPass#labelsAsTheyStandScore}). Where that score falls, the
 * assessor's {@code labelOverlapCount} does not rise, and a second run changes nothing.
 *
 * <p>Each view is loaded from its fixture with every label at Middle and no Label Offset, then run as stored, again,
 * and once more after a full route. After the first run the drawn line nearest each label that lies on no
 * other line is its own, but for the labels listed by name. Every mismatch is collected, so one failing view does not hide the rest.</p>
 */
public class LabelsOnlyNeverWorseCorpusTest {

    private static final List<String> VIEWS = List.of(
            "retail-bank-application-collaboration-fixture", "retail-bank-drifted-anchors-fixture",
            "app-architecture-view-fixture", "hh-source-clone-fixture", "st-source-clone-fixture",
            "v4-integration-architecture-oracle-fixture", "retail-bank-business-architecture-fixture",
            "estate-interaction-topology-typed-fixture",
            "meridian-a-typed-fixture", "meridian-b-typed-fixture", "meridian-c-typed-fixture",
            "meridian-d-typed-fixture", "meridian-e-typed-fixture", "meridian-f-typed-fixture",
            "meridian-g-typed-fixture", "meridian-h-typed-fixture", "meridian-i-typed-fixture",
            "meridian-j-typed-fixture", "meridian-k-typed-fixture");

    /**
     * What room alone leaves. The four under 6 px are reported as cramped. The other two, one label on two captures of
     * one view, run beside a diagonal: 7.2 px is room enough, yet its own line is further off still.
     */
    private static final List<String> NEAREST_LINE_EXCEPTIONS = List.of(
            "app-architecture-view-fixture c22 own 4.5 other 4.5",
            "hh-source-clone-fixture id-9bacf6518e1b4887bbe31fbc572102b7 own 8.9 other 7.2",
            "st-source-clone-fixture id-2c79c6bf85d34e48aefe5d47d997bfd1 own 10.4 other 3.7",
            "v4-integration-architecture-oracle-fixture id-9bacf6518e1b4887bbe31fbc572102b7 own 8.9 other 7.2",
            "estate-interaction-topology-typed-fixture id-7ad6ad3a4cf743b0bd979c4bc3cab13a own 4.5 other 4.5",
            "estate-interaction-topology-typed-fixture id-9fe9063c0b0f49eba944911b1ad8d2f4 own 5.0 other 5.0");

    @Test
    public void labelsOnly_neverScoresWorse_andARerunChangesNothing() throws Exception {
        List<String> mismatches = new ArrayList<>();
        List<String> nearerAnotherLine = new ArrayList<>();
        for (String view : VIEWS) {
            CapturedViewHarness.Ctx c = load(view);
            AutoRouteArmFixture.StubEditorModelManager manager = new AutoRouteArmFixture.StubEditorModelManager();
            manager.setModels(List.of(c.model));
            MutationDispatcher dispatcher = AutoRouteArmFixture.newDispatcher(c.model);
            dispatcher.setApprovalModeProvider(() -> false);
            ArchiModelAccessorImpl accessor = new ArchiModelAccessorImpl(manager, dispatcher);
            try {
                double before = score(c);
                int crampedBefore = accessor.assessLayout(CapturedViewHarness.VIEW_ID).crampedLabelCount();
                int overlapsBefore = accessor.assessLayout(CapturedViewHarness.VIEW_ID).labelOverlapCount();
                labelsOnly(accessor);
                double after = score(c);
                int overlapsAfter = accessor.assessLayout(CapturedViewHarness.VIEW_ID).labelOverlapCount();
                for (String id : notNearestItsOwnLine(c)) {
                    nearerAnotherLine.add(view + " " + id);
                }
                int crampedAfter = accessor.assessLayout(CapturedViewHarness.VIEW_ID).crampedLabelCount();
                if (after == before && crampedAfter > crampedBefore) {
                    mismatches.add(view + ": the same score but crampedLabelCount rose " + crampedBefore + " → "
                            + crampedAfter);
                }
                if (after > before) {
                    mismatches.add(view + ": the score rose " + before + " → " + after);
                }
                if (after < before && overlapsAfter > overlapsBefore) {
                    mismatches.add(view + ": the score fell but labelOverlapCount rose " + overlapsBefore
                            + " → " + overlapsAfter);
                }

                String placed = labels(c);
                labelsOnly(accessor);
                if (!placed.equals(labels(c))) {
                    mismatches.add(view + ": a second run changed a label");
                }

                accessor.autoRouteConnections("corpus", CapturedViewHarness.VIEW_ID, null, "orthogonal", false,
                        false, 0, 0, null);
                double routed = score(c);
                labelsOnly(accessor);
                if (score(c) > routed) {
                    mismatches.add(view + ": after a full route the score rose " + routed + " → " + score(c));
                }
            } finally {
                dispatcher.endCall();
                accessor.dispose();
            }
        }
        assertEquals(List.of(), mismatches);
        assertEquals(NEAREST_LINE_EXCEPTIONS, nearerAnotherLine);
    }

    /** The room beside each label reaches the served result, under the names the documentation gives. */
    @Test
    public void theRoomBesideEachLabel_isServed() throws Exception {
        CapturedViewHarness.Ctx c = load("app-architecture-view-fixture");
        AutoRouteArmFixture.StubEditorModelManager manager = new AutoRouteArmFixture.StubEditorModelManager();
        manager.setModels(List.of(c.model));
        MutationDispatcher dispatcher = AutoRouteArmFixture.newDispatcher(c.model);
        dispatcher.setApprovalModeProvider(() -> false);
        ArchiModelAccessorImpl accessor = new ArchiModelAccessorImpl(manager, dispatcher);
        try {
            labelsOnly(accessor);
            JsonNode served = new ObjectMapper()
                    .valueToTree(accessor.assessLayout(CapturedViewHarness.VIEW_ID, true));

            assertEquals(1, served.path("crampedLabelCount").asInt());
            assertEquals(1, served.path("crampedLabelDescriptions").size());
            assertEquals("[\"c22\"]", served.path("violatorIds").path("crampedLabels").toString());
            assertEquals(7, served.path("labelLineClearances").size());
            assertEquals(5.0, served.path("labelLineClearances").path("c22").asDouble(), 0.0);
            assertEquals("one label lies on a line", 0.0, served.path("labelLineClearanceMin").asDouble(-1), 0.0);
        } finally {
            dispatcher.endCall();
            accessor.dispose();
        }
    }

    private static void labelsOnly(ArchiModelAccessorImpl accessor) {
        accessor.autoRouteConnections("corpus", CapturedViewHarness.VIEW_ID, null, "orthogonal", false, false, 0, 0,
                "labels-only");
    }

    /** Labels off every other line, so not counted as on one, but with another line as near as their own or nearer. */
    private static List<String> notNearestItsOwnLine(CapturedViewHarness.Ctx c) {
        List<AssessmentNode> nodes = AssessmentCollector.collectAssessmentNodes(c.view);
        List<AssessmentConnection> connections = AssessmentCollector.collectAssessmentConnections(c.view, nodes);
        Map<String, AssessmentNode> byId = nodes.stream()
                .collect(Collectors.toMap(AssessmentNode::id, Function.identity()));
        LayoutQualityAssessor assessor = new LayoutQualityAssessor();
        List<String> out = new ArrayList<>();
        for (AssessmentConnection conn : connections) {
            LayoutQualityAssessor.LabelBounds box = assessor.drawnLabelBounds(conn, byId);
            if (box == null) {
                continue;
            }
            double own = 0;
            double other = Double.POSITIVE_INFINITY;
            for (AssessmentConnection line : connections) {
                double d = LabelLineClearance.distance(box.x(), box.y(), box.width(), box.height(),
                        assessor.clipPathToVisualEdges(line.pathPoints(), byId.get(line.sourceNodeId()),
                                byId.get(line.targetNodeId())));
                if (line == conn) {
                    own = d;
                } else {
                    other = Math.min(other, d);
                }
            }
            if (other > 0 && other <= own) {
                out.add(conn.id() + String.format(java.util.Locale.ROOT, " own %.1f other %.1f", own, other));
            }
        }
        return out;
    }

    private static double score(CapturedViewHarness.Ctx c) {
        Double score = LabelOptimizationPass.labelsAsTheyStandScore(c.view, null);
        return score == null ? 0.0 : score;
    }

    /** Every connection's text position and Label Offset, in a fixed order. */
    private static String labels(CapturedViewHarness.Ctx c) {
        StringBuilder sb = new StringBuilder();
        for (String id : c.connectionIds) {
            IDiagramModelConnection conn = find(c, id);
            sb.append(id).append('=').append(conn.getTextPosition()).append('/')
                    .append(RelativePositionFeature.get(conn)).append(';');
        }
        return sb.toString();
    }

    /** The fixture's view with its stored bendpoints and labels, every label at Middle with no Label Offset. */
    private static CapturedViewHarness.Ctx load(String view) throws Exception {
        ViewFixture fixture = ViewFixture.load("testdata/" + view + ".json");
        CapturedViewHarness.Ctx c = CapturedViewHarness.fromFixture(fixture);
        for (ViewFixture.FixtureConnection fc : fixture.getConnections()) {
            IDiagramModelArchimateConnection conn = (IDiagramModelArchimateConnection) find(c, fc.id());
            if (fc.label() != null && !fc.label().isEmpty()) {
                conn.getArchimateRelationship().setName(fc.label());
            }
            conn.setTextPosition(1);
            for (ViewFixture.FixtureBendpoint bp : fc.bendpoints()) {
                IDiagramModelBendpoint b = IArchimateFactory.eINSTANCE.createDiagramModelBendpoint();
                b.setStartX(bp.startX());
                b.setStartY(bp.startY());
                b.setEndX(bp.endX());
                b.setEndY(bp.endY());
                conn.getBendpoints().add(b);
            }
        }
        return c;
    }

    private static IDiagramModelConnection find(CapturedViewHarness.Ctx c, String id) {
        for (IDiagramModelObject o : c.objects.values()) {
            for (IDiagramModelConnection conn : o.getSourceConnections()) {
                if (conn.getId().equals(id)) {
                    return conn;
                }
            }
        }
        throw new AssertionError("no connection " + id);
    }
}

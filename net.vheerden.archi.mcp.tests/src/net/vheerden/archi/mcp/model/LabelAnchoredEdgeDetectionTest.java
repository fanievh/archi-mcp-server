package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.Test;

import net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture;
import net.vheerden.archi.mcp.model.routing.LabelPairFixture;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * The layout-quality assessor sees a line or a box inside the strip along a Source or Target label's anchored edges,
 * where the text starts, on the measured view geometry ({@link LabelOwnershipFixture}): the label the optimizer
 * scores there is the label the assessor reports.
 */
public class LabelAnchoredEdgeDetectionTest {

    private final LayoutQualityAssessor assessor = new LayoutQualityAssessor();

    @Test
    public void theTargetLabelOnTheFirewallLine_isReported() {
        LayoutAssessmentResult result = assessor.assess(nodes(List.of()), connections(), true);

        assertTrue(result.labelOnForeignLineDescriptions().toString(), result.labelOnForeignLineDescriptions()
                .contains("Label on connection '" + LabelOwnershipFixture.LOOPBACK_CLOSES
                        + "' lies on the line of connection '" + LabelOwnershipFixture.FIREWALL_CLOSES + "'"));
        assertTrue(result.violatorIds().get("labelOnForeignLine").contains(LabelOwnershipFixture.LOOPBACK_CLOSES));
    }

    @Test
    public void aBoxInsideTheAnchoredStrip_overlapsTheLabel() {
        // Right edge at x 2933, 1 px into the Target box from its anchored left edge (x 2932), rows 628..640. Were
        // that edge inset by its 1 px like the far ones, the two would only touch.
        LayoutAssessmentResult result = assessor.assess(nodes(List.of(node("strip", 2900, 600, 33, 40))),
                connections(), true);

        assertTrue(result.labelOverlaps().toString(), result.labelOverlaps().contains(
                "Label on connection '" + LabelOwnershipFixture.LOOPBACK_CLOSES + "' overlaps element 'strip'"));
    }

    /** The note detector has no near miss, so a note in the strip is seen only because the edge is anchored. */
    @Test
    public void aNoteInsideTheAnchoredStrip_isCounted() {
        // Right edge at x 2933, 1 px into the Target box; its rows cover the whole label.
        AssessmentNode note = new AssessmentNode("strip", 2900, 600, 33, 60, null, false, true, "", 0.0, null, null,
                0.0, 0.0, 0.0);

        assertEquals(1, assessor.countLabelOnNote(targetLabel(), List.of(note), true, byId(nodes(List.of()))).count());
    }

    /** As for a note: the group title detector has no near miss either. */
    @Test
    public void aGroupTitleBandInsideTheAnchoredStrip_isCounted() {
        // Right edge at x 2933; the 20 px title band is rows 615..635, through the middle of the label (y 628..643).
        AssessmentNode group = new AssessmentNode("strip", 2900, 615, 33, 100, null, true, false, "Zone", 0.0, null,
                null, 0.0, 0.0, 0.0);

        assertEquals(1, assessor.countLabelOnGroup(targetLabel(), List.of(group), true, byId(nodes(List.of())))
                .count());
    }

    /** The firewall line is 5 px in, past any inset; this line is in the strip, so only the anchored edge shows it. */
    @Test
    public void aLineInsideTheAnchoredStrip_isCounted() {
        // x 2933: 1 px into the Target box, where an inset left edge would lie. A line on an edge is not in the box.
        List<AssessmentConnection> connections = new ArrayList<>(targetLabel());
        connections.add(new AssessmentConnection("strip", "strip-source", "strip-target",
                List.of(new double[]{2933, 560}, new double[]{2933, 900}), "", 1, 2, 0.0, 0.0));

        assertEquals(1, assessor.countLabelOnForeignLine(connections, true, byId(nodes(List.of()))).count());
    }

    /** The measured Target label's connection alone. */
    private static List<AssessmentConnection> targetLabel() {
        return connections().stream().filter(c -> c.id().equals(LabelOwnershipFixture.LOOPBACK_CLOSES)).toList();
    }

    @Test
    public void aBoxInsideTheSlackStrip_isStillOnlyTooClose() {
        // Left edge 1 px inside the estimated far edge of the Target box (x 2932 + 176 = 3108), the inset there.
        LayoutAssessmentResult result = assessor.assess(nodes(List.of(node("strip", 3107, 600, 40, 60))),
                connections(), true);

        assertTrue(result.labelOverlaps().toString(), result.labelOverlaps().contains(
                "Label on connection '" + LabelOwnershipFixture.LOOPBACK_CLOSES + "' is too close to element 'strip'"));
    }

    @Test
    public void theMiddleLabelBetweenTrunks_isNotOnAForeignLine() {
        LayoutAssessmentResult result = assessor.assess(nodes(List.of()), connections(), true);

        Set<String> on = result.violatorIds().getOrDefault("labelOnForeignLine", Set.of());
        assertEquals(false, on.contains(LabelOwnershipFixture.MITIGATES));
    }

    /**
     * A label's own line is excluded by which connection it is, not by where it lies: the Source label hangs below
     * a's EAST face and the route turns down straight through it, and the Target label is the same with the ends
     * swapped. The connections on either side of it miss the label and the last one crosses it, so skipping any
     * connection but its own changes the answer.
     */
    @Test
    public void theOwnLineInsideAnEndpointLabel_isNotReported_andACrossingOneIs() {
        List<AssessmentNode> nodes = List.of(node("a", 0, 100, 100, 60), node("b", 400, 400, 100, 60));
        List<double[]> down = List.of(new double[]{50, 130}, new double[]{160, 130}, new double[]{160, 430},
                new double[]{450, 430});
        List<double[]> up = new ArrayList<>(down);
        Collections.reverse(up);
        for (AssessmentConnection l : List.of(
                new AssessmentConnection("l", "a", "b", down, "sends orders", 0, 2, 0.0, 0.0),
                new AssessmentConnection("l", "b", "a", up, "sends orders", 2, 2, 0.0, 0.0))) {
            LayoutQualityAssessor.LabelBounds label = assessor.drawnLabelBounds(l, byId(nodes));
            assertTrue("fixture: the own line runs through the label " + label,
                    label.x() < 160 && label.x() + label.width() > 170 && label.y() + label.height() < 430);

            LayoutQualityAssessor.LabelOnForeignLineResult result = assessor.countLabelOnForeignLine(
                    List.of(verticalLine("before", 900), l, verticalLine("after", 1000), verticalLine("crossing", 180)),
                    true, byId(nodes));

            assertEquals("text position " + l.textPosition(),
                    List.of("Label on connection 'l' lies on the line of connection 'crossing'"),
                    result.descriptions());
            assertEquals("text position " + l.textPosition(), 1, result.count());
        }
    }

    // ==================== label pairs ====================

    /** The label pair the optimizer is scored on: an overlap, whichever of the two the view lists first. */
    @Test
    public void aMiddleLabelInTheAnchoredStripOfASourceLabel_overlaps_inBothOrders() {
        // The Source label "uses" goes out from its element's SOUTH face: its text starts at x 354, on rows 74..89. The
        // Middle label "abcde" (35 px) is centred on the corner (337, 82), so it ends at x 354.5: half a pixel in,
        // less than its own 1 px inset. They overlap only because the Source label's left edge is not inset.
        LabelPairFixture.Conn endpoint = new LabelPairFixture.Conn("endpoint", new RoutingRect(300, 0, 100, 60, "es"),
                new RoutingRect(300, 600, 100, 60, "et"), List.of(), "uses", 0);
        LabelPairFixture.Conn centred = new LabelPairFixture.Conn("centred", new RoutingRect(0, 52, 100, 60, "ms"),
                new RoutingRect(287, -130, 100, 60, "mt"), List.of(new AbsoluteBendpointDto(337, 82)), "abcde", 1);
        List<LabelPairFixture.Conn> pair = List.of(endpoint, centred);

        assertEquals(List.of("Label on connection 'endpoint' overlaps label on connection 'centred'"), pairs(pair));
        assertEquals(List.of("Label on connection 'centred' overlaps label on connection 'endpoint'"),
                pairs(LabelPairFixture.reversed(pair)));
    }

    /** Two Middle labels have no anchored edge: each box is inset by 1 px on every side. */
    @Test
    public void twoMiddleLabels_overlapOnlyPastTheInset_inBothOrders() {
        List<LabelPairFixture.Conn> onePixel = bothMiddle(1);
        List<LabelPairFixture.Conn> twoPixels = bothMiddle(2);

        assertEquals(List.of("Label on connection 'first' is too close to label on connection 'second'"),
                pairs(onePixel));
        assertEquals(List.of("Label on connection 'second' is too close to label on connection 'first'"),
                pairs(LabelPairFixture.reversed(onePixel)));
        assertEquals(List.of("Label on connection 'first' overlaps label on connection 'second'"), pairs(twoPixels));
        assertEquals(List.of("Label on connection 'second' overlaps label on connection 'first'"),
                pairs(LabelPairFixture.reversed(twoPixels)));
    }

    /** Two Middle labels, each 35 px wide on a vertical line, whose boxes overlap by {@code overlap} px across. */
    private static List<LabelPairFixture.Conn> bothMiddle(int overlap) {
        return List.of(vertical("first", 200), vertical("second", 235 - overlap));
    }

    private static LabelPairFixture.Conn vertical(String id, int x) {
        return new LabelPairFixture.Conn(id, new RoutingRect(x - 20, -300, 40, 60, id + "-source"),
                new RoutingRect(x - 20, 240, 40, 60, id + "-target"), List.of(), "abcde", 1);
    }

    /** The label-on-label findings for {@code pair}, whose endpoint boxes place the lines and are not scored. */
    private List<String> pairs(List<LabelPairFixture.Conn> pair) {
        List<AssessmentNode> nodes = new ArrayList<>();
        List<AssessmentConnection> connections = new ArrayList<>();
        for (LabelPairFixture.Conn c : pair) {
            for (RoutingRect r : List.of(c.source(), c.target())) {
                nodes.add(node(r.id(), r.x(), r.y(), r.width(), r.height()));
            }
            connections.add(new AssessmentConnection(c.id(), c.source().id(), c.target().id(),
                    LabelPairFixture.centrePath(c), c.label(), c.position(), 2, 0.0, 0.0));
        }
        LayoutQualityAssessor.LabelOverlapResult result = assessor.countLabelOverlaps(connections, List.of(),
                byId(nodes));
        assertEquals(result.descriptions().toString(), 1, result.count());
        return result.descriptions().stream().filter(d -> d.contains("label on connection")).toList();
    }

    // ==================== helpers ====================

    /** An unlabelled straight line down {@code x} from y -170 to y 630. */
    private static AssessmentConnection verticalLine(String id, double x) {
        return new AssessmentConnection(id, id + "-source", id + "-target",
                List.of(new double[]{x, -170}, new double[]{x, 630}), "", 1, 2, 0.0, 0.0);
    }

    private static Map<String, AssessmentNode> byId(List<AssessmentNode> nodes) {
        return nodes.stream().collect(Collectors.toMap(AssessmentNode::id, n -> n));
    }

    private static List<AssessmentNode> nodes(List<AssessmentNode> extra) {
        List<AssessmentNode> nodes = new ArrayList<>();
        for (LabelOwnershipFixture.Box b : LabelOwnershipFixture.BOXES) {
            nodes.add(node(b.id(), b.x(), b.y(), b.width(), b.height()));
        }
        nodes.addAll(extra);
        return nodes;
    }

    private static List<AssessmentConnection> connections() {
        List<AssessmentConnection> out = new ArrayList<>();
        for (LabelOwnershipFixture.Line l : LabelOwnershipFixture.LINES) {
            out.add(new AssessmentConnection(l.id(), l.source(), l.target(), LabelOwnershipFixture.centrePath(l),
                    l.label(), l.textPosition(), 2, 0.0, 0.0));
        }
        return out;
    }

    private static AssessmentNode node(String id, double x, double y, double w, double h) {
        return new AssessmentNode(id, x, y, w, h, null, false, false, "", 0.0, null, null, 0.0, 0.0, 0.0);
    }
}

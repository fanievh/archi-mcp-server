package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture;

/**
 * {@code assess-layout} says how much room each connection label has to the nearest other connection's line, and names
 * the labels with too little. Judged on the measured view ({@link LabelOwnershipFixture}) and on a label "sends
 * orders" (77 x 15) at Middle of a line along y 130: x 262..339, y 123..138 in whole pixels.
 */
public class CrampedLabelDetectionTest {

    private static final int MIDDLE = 1;

    private final LayoutQualityAssessor assessor = new LayoutQualityAssessor();

    @Test
    public void theMeasuredView_namesTheLabelBetweenTheTrunks() {
        LayoutAssessmentResult result = assessor.assess(measuredNodes(), measuredConnections(), true);

        Map<String, Double> room = result.labelLineClearances();
        assertEquals("every label is measured", 8, room.size());
        assertEquals("the render showed about 3 px", 2.0, room.get(LabelOwnershipFixture.MITIGATES), 0.0);
        assertEquals("on a line", 0.0, room.get(LabelOwnershipFixture.LOOPBACK_CLOSES), 0.0);
        assertEquals(0.0, result.labelLineClearanceMin(), 0.0);
        // Labels on a line are the other count's: cramped is close, not touching.
        assertEquals(Set.of(LabelOwnershipFixture.MITIGATES, "owns-firewall", "banner"),
                result.violatorIds().get("crampedLabels"));
        assertEquals(3, result.crampedLabelCount());
    }

    @Test
    public void aLineThreePixelsBelow_isCramped_andExplained() {
        LayoutAssessmentResult result = view(141, true);

        assertEquals(3.0, result.labelLineClearanceMin(), 0.0);
        assertEquals(1, result.crampedLabelCount());
        assertEquals(List.of("Label on connection 'l' is 3 px from the line of connection 'f'"),
                result.crampedLabelDescriptions());
        assertEquals(Map.of("l", 3.0), result.labelLineClearances());
        assertEquals("checked", result.coverage().get("crampedLabels"));
        List<String> said = result.suggestions().stream().filter(s -> s.contains("closer than 6 px")).toList();
        assertEquals(result.suggestions().toString(), 1, said.size());
        assertTrue("it names the cause", said.get(0).contains("how close together the lines are routed"));
    }

    @Test
    public void aLineSixPixelsBelow_isMeasuredAndNotCramped() {
        LayoutAssessmentResult result = view(144, true);

        assertEquals(6.0, result.labelLineClearanceMin(), 0.0);
        assertEquals(0, result.crampedLabelCount());
        assertEquals(List.of(), result.crampedLabelDescriptions());
        assertFalse(result.violatorIds().containsKey("crampedLabels"));
        assertFalse(result.suggestions().toString().contains("closer than 6 px"));
    }

    /** Just under the limit is cramped, and is not described as being at it. */
    @Test
    public void aLineJustUnderSixPixelsBelow_readsAsLessThanSix() {
        LayoutAssessmentResult result = assessor.assess(nodes(144), List.of(label(),
                conn("f", "c", "d", "", 215, 144, 250, 143.96, 350, 143.96, 385, 144)), true);

        assertEquals(5.96, result.labelLineClearanceMin(), 0.0);
        assertEquals(List.of("Label on connection 'l' is 5.9 px from the line of connection 'f'"),
                result.crampedLabelDescriptions());
    }

    @Test
    public void perLabelDistances_comeOnlyWithTheViolatorIds() {
        LayoutAssessmentResult result = view(141, false);

        assertEquals(3.0, result.labelLineClearanceMin(), 0.0);
        assertEquals(1, result.crampedLabelCount());
        assertNull(result.labelLineClearances());
    }

    @Test
    public void withNoOtherLine_nothingIsMeasured() {
        LayoutAssessmentResult result = assessor.assess(nodes(141), List.of(label()), true);

        assertNull(result.labelLineClearanceMin());
        assertEquals(0, result.crampedLabelCount());
        assertEquals(Map.of(), result.labelLineClearances());
    }

    @Test
    public void aHiddenLabel_isNotMeasured() {
        AssessmentConnection unlabelled = conn("l", "a", "b", "", 50, 130, 550, 130);

        LayoutAssessmentResult result = assessor.assess(nodes(141), List.of(unlabelled, line(141)), true);

        assertNull(result.labelLineClearanceMin());
    }

    /** Only the line's height differs, by 3 px. */
    @Test
    public void noRatingMoves() {
        LayoutAssessmentResult cramped = view(141, true);
        LayoutAssessmentResult clear = view(144, true);

        assertEquals(clear.overallRating(), cramped.overallRating());
        assertEquals(clear.layoutRating(), cramped.layoutRating());
        assertEquals(clear.routingRating(), cramped.routingRating());
        assertEquals(clear.ratingBreakdown(), cramped.ratingBreakdown());
        assertEquals(clear.labelOverlapCount(), cramped.labelOverlapCount());
        assertEquals("only the one line of prose differs", clear.suggestions().size() + 1,
                cramped.suggestions().size());
    }

    // ==================== fixtures ====================

    private LayoutAssessmentResult view(double y, boolean ids) {
        return assessor.assess(nodes(y), List.of(label(), line(y)), ids);
    }

    private static AssessmentConnection label() {
        return conn("l", "a", "b", "sends orders", 50, 130, 550, 130);
    }

    private static AssessmentConnection line(double y) {
        return conn("f", "c", "d", "", 215, y, 385, y);
    }

    private static List<AssessmentNode> nodes(double y) {
        return List.of(node("a", 0, 100, 100, 60), node("b", 500, 100, 100, 60),
                node("c", 200, y - 2, 30, 5), node("d", 370, y - 2, 30, 5));
    }

    private static AssessmentConnection conn(String id, String source, String target, String label, double... xy) {
        List<double[]> path = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            path.add(new double[]{xy[i], xy[i + 1]});
        }
        return new AssessmentConnection(id, source, target, path, label, MIDDLE, RelativePositionFeature.CENTER);
    }

    private static List<AssessmentNode> measuredNodes() {
        return LabelOwnershipFixture.BOXES.stream().map(b -> node(b.id(), b.x(), b.y(), b.width(), b.height()))
                .toList();
    }

    private static List<AssessmentConnection> measuredConnections() {
        Map<String, AssessmentConnection> out = new LinkedHashMap<>();
        for (LabelOwnershipFixture.Line l : LabelOwnershipFixture.LINES) {
            out.put(l.id(), new AssessmentConnection(l.id(), l.source(), l.target(),
                    LabelOwnershipFixture.centrePath(l), l.label(), l.textPosition(), RelativePositionFeature.CENTER));
        }
        return List.copyOf(out.values());
    }

    private static AssessmentNode node(String id, double x, double y, double w, double h) {
        return new AssessmentNode(id, x, y, w, h, null, false, false, null, 0.0, null, null, 0.0, 0.0, 0.0);
    }
}

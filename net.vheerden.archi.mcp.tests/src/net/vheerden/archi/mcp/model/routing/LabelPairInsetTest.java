package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Whether two labels overlap does not depend on which of them is tested first. Each label has its own anchored edges,
 * so shrinking one box and testing it against the other's whole box can answer differently from the reverse; a pair
 * overlaps when either of those tests does. The optimizer places labels in line-length order and the layout-quality
 * assessor walks them in view order, so a rule that depends on the order lets the two disagree.
 */
public class LabelPairInsetTest {

    private static final int SOURCE = 0;
    private static final int MIDDLE = 1;
    private static final int TARGET = 2;

    private final LabelPositionOptimizer optimizer = new LabelPositionOptimizer();

    // ==================== the rule ====================

    @Test
    public void aPairOverlaps_whenEitherLabelsShrunkBoxReachesTheOther_inBothOrders() {
        int[] masks = {LabelInset.NONE, LabelInset.LEFT | LabelInset.TOP, LabelInset.RIGHT | LabelInset.TOP,
                LabelInset.LEFT | LabelInset.BOTTOM};
        List<String> mismatches = new ArrayList<>();
        // 4 px is the narrowest one-character label: it is inset by the same 1 px an edge as any other. The steps are
        // 1 px because the inset is: a coarser grid can miss the one row or column the order would decide.
        for (double width : new double[]{4, 64, 150}) {
            for (int ea : masks) {
                for (int eb : masks) {
                    for (int dx = -160; dx <= 70; dx++) {
                        for (int dy = -17; dy <= 17; dy++) {
                            pair(mismatches, width, ea, eb, dx, dy);
                        }
                    }
                }
            }
        }
        assertEquals(mismatches.size() + " pairs disagree, first: "
                + mismatches.subList(0, Math.min(5, mismatches.size())), 0, mismatches.size());
    }

    /** The label (0, 0, 64 x 15) against one at (dx, dy): the hand-written either-way rule, in both orders. */
    private static void pair(List<String> mismatches, double width, int ea, int eb, int dx, int dy) {
        boolean expected = reaches(0, 0, 64, ea, dx, dy, width) || reaches(dx, dy, width, eb, 0, 0, 64);
        boolean ab = LabelInset.labelsOverlap(0, 0, 64, 15, ea, dx, dy, width, 15, eb);
        boolean ba = LabelInset.labelsOverlap(dx, dy, width, 15, eb, 0, 0, 64, 15, ea);
        if (ab != expected || ba != expected) {
            mismatches.add("w " + width + " edges " + ea + "/" + eb + " at " + dx + "," + dy + ": expected " + expected
                    + " but was " + ab + " and, reversed, " + ba);
        }
    }

    /** The 15 px high label a, shrunk 1 px on its edges not anchored, shares an area with the whole box of b. */
    private static boolean reaches(double ax, double ay, double aw, int edges, double bx, double by, double bw) {
        double left = (edges & LabelInset.LEFT) != 0 ? ax : ax + 1;
        double right = (edges & LabelInset.RIGHT) != 0 ? ax + aw : ax + aw - 1;
        double top = (edges & LabelInset.TOP) != 0 ? ay : ay + 1;
        double bottom = (edges & LabelInset.BOTTOM) != 0 ? ay + 15 : ay + 15 - 1;
        return left < bx + bw && right > bx && top < by + 15 && bottom > by;
    }

    // ==================== the optimizer's total score ====================

    @Test
    public void fixture_theMiddleLabelReachesFivePixelsIntoTheSourceLabel() {
        List<LabelPairFixture.Conn> pair = LabelPairFixture.mixed(false);

        assertEquals(new RoutingRect(354, 74, 28, 15, null), rect(pair.get(0), SOURCE));
        assertEquals("bottom edge at y 79", new RoutingRect(358, 64, 64, 15, null), rect(pair.get(1), MIDDLE));
        assertEquals("reach 1: bottom edge at y 75", new RoutingRect(358, 60, 64, 15, null),
                rect(LabelPairFixture.mixed(false, 1).get(1), MIDDLE));
        assertEquals(LabelInset.LEFT | LabelInset.TOP, LabelAnchor.endpointAnchoredEdges(
                LabelAnchor.drawnPoints(LabelPairFixture.centrePath(pair.get(0)), LabelClearance.rect(
                        pair.get(0).source()), LabelClearance.rect(pair.get(0).target())), false,
                LabelClearance.rect(pair.get(0).source())));
    }

    @Test
    public void totalScore_countsTheOverlap_inBothOrders() {
        // A reach of 1 px is an overlap only because the Source label's top edge is not inset; touching is a near miss.
        for (int reach : new int[]{5, 1}) {
            List<LabelPairFixture.Conn> pair = LabelPairFixture.mixed(false, reach);
            assertEquals("Source label first, reach " + reach, 2.0, total(pair), 0.0);
            assertEquals("Middle label first, reach " + reach, 2.0, total(LabelPairFixture.reversed(pair)), 0.0);
        }
        List<LabelPairFixture.Conn> touching = LabelPairFixture.mixed(false, 0);
        assertEquals("Source label first, touching", 1.0, total(touching), 0.0);
        assertEquals("Middle label first, touching", 1.0, total(LabelPairFixture.reversed(touching)), 0.0);
    }

    /** Two Middle labels have no anchored edge: 1 px of each box is inset, so 1 px of overlap is not yet one. */
    @Test
    public void twoMiddleLabels_overlapOnlyPastTheInset_inBothOrders() {
        for (boolean reversed : new boolean[]{false, true}) {
            List<LabelPairFixture.Conn> one = LabelPairFixture.bothMiddle(1);
            List<LabelPairFixture.Conn> two = LabelPairFixture.bothMiddle(2);
            assertEquals("1 px: a near miss, reversed " + reversed, 1.0,
                    total(reversed ? LabelPairFixture.reversed(one) : one), 0.0);
            assertEquals("2 px: an overlap, reversed " + reversed, 2.0,
                    total(reversed ? LabelPairFixture.reversed(two) : two), 0.0);
        }
    }

    // ==================== the greedy pass: a label placed against one already placed ====================

    /**
     * The label placed second is held on a spot that overlaps the first label; its other end is within 5 px of a box
     * (half a point) and the remaining spot is on one. An overlap costs a whole point, so it moves to the near miss.
     * Scored as a mere near miss the two would tie, and a tie keeps the spot held. The overlap is the 1 px one that
     * only the anchored edge makes.
     */
    @Test
    public void theLabelPlacedSecond_movesOffTheFirst_whicheverItIs() {
        assertEquals("the Middle label placed second", Integer.valueOf(SOURCE),
                placeSecond(LabelPairFixture.mixed(false, 1), 1, SOURCE, TARGET));
        assertEquals("the Source label placed second", Integer.valueOf(MIDDLE),
                placeSecond(LabelPairFixture.mixed(true, 1), 0, MIDDLE, TARGET));
    }

    /** With a box on both its other spots, the label placed second has no spot free of a collision. */
    @Test
    public void theLabelPlacedSecond_isUnplaceable_whenItsOnlyOtherSpotsAreOnBoxes() {
        List<LabelPairFixture.Conn> endpointFirst = LabelPairFixture.mixed(false, 1);
        assertEquals("the Middle label placed second", Set.of(LabelPairFixture.CENTRED),
                run(endpointFirst, List.of(on(endpointFirst.get(1), SOURCE), on(endpointFirst.get(1), TARGET)))
                        .unresolvableLabels());
        List<LabelPairFixture.Conn> centredFirst = LabelPairFixture.mixed(true, 1);
        assertEquals("the Source label placed second", Set.of(LabelPairFixture.ENDPOINT),
                run(centredFirst, List.of(on(centredFirst.get(0), MIDDLE), on(centredFirst.get(0), TARGET)))
                        .unresolvableLabels());
    }

    /**
     * The anchor search at fixed positions scores the Middle label against the Source label by the same rule. The
     * northern anchors draw the label clear above the Source label and the eastern ones clear right of it; a box 3 px
     * beyond each makes every one of them a near miss, and the other anchors stay on the Source label. So Centre is
     * left only if its 1 px overlap costs more than a near miss.
     */
    @Test
    public void theAnchorSearch_liftsTheMiddleLabelOffTheSourceLabel() {
        List<LabelPairFixture.Conn> pair = LabelPairFixture.mixed(false, 1);
        RoutingRect north = LabelOffsetDirection.NORTH.drawn(rect(pair.get(1), MIDDLE));
        RoutingRect east = LabelOffsetDirection.EAST.drawn(rect(pair.get(1), MIDDLE));
        RoutingRect above = new RoutingRect(300, north.y() - 43, 170, 40, "above");
        RoutingRect right = new RoutingRect(east.x() + east.width() + 3, 0, 40, 140, "right");
        Map<String, List<AbsoluteBendpointDto>> paths = new LinkedHashMap<>();
        pair.forEach(c -> paths.put(c.id(), c.path()));

        Map<String, Integer> offsets = optimizer.computeOffsetsForPositions(LabelPairFixture.entries(pair), paths,
                List.of(above, right), LabelPairFixture.excludes(pair), LabelPairFixture.held(pair));

        assertEquals(Set.of(LabelPairFixture.CENTRED), offsets.keySet());
    }

    // ==================== helpers ====================

    private double total(List<LabelPairFixture.Conn> pair) {
        return optimizer.scoreAssignment(LabelPairFixture.entries(pair), LabelPairFixture.paths(pair), List.of(),
                LabelPairFixture.excludes(pair), LabelPairFixture.held(pair));
    }

    private Integer placeSecond(List<LabelPairFixture.Conn> pair, int second, int nearMissAt, int blockedAt) {
        LabelPairFixture.Conn conn = pair.get(second);
        RoutingRect near = rect(conn, nearMissAt);
        // 3 px below the box: within the 5 px near-miss distance, touching nothing.
        RoutingRect nearMiss = new RoutingRect(near.x(), near.y() + near.height() + 3, near.width(), 10, "near");
        LabelPositionOptimizer.LabelOptimizationResult result = run(pair, List.of(nearMiss, on(conn, blockedAt)));
        LabelPairFixture.Conn first = pair.get(1 - second);
        assertFalse("fixture: the first label stays where it is held",
                result.changedPositions().containsKey(first.id()));
        return result.changedPositions().getOrDefault(conn.id(), conn.position());
    }

    private LabelPositionOptimizer.LabelOptimizationResult run(List<LabelPairFixture.Conn> pair,
            List<RoutingRect> boxes) {
        return optimizer.optimizeWithResidual(LabelPairFixture.entries(pair), LabelPairFixture.paths(pair), boxes,
                LabelPairFixture.excludes(pair), Set.of());
    }

    private static RoutingRect on(LabelPairFixture.Conn c, int position) {
        RoutingRect r = rect(c, position);
        return new RoutingRect(r.x(), r.y(), r.width(), r.height(), "on-" + position);
    }

    private static RoutingRect rect(LabelPairFixture.Conn c, int position) {
        return LabelPositionOptimizer.scoredLabelRect(c.path(), c.source(), c.target(), c.label(), position);
    }
}

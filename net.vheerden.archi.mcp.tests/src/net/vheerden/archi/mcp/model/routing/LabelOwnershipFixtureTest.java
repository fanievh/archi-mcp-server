package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/**
 * The hand-coded view geometry in {@link LabelOwnershipFixture} agrees with what the render showed, so a test built on
 * it is judged against the render. These pins hold on the code as it stands: they check the fixture, not a fix.
 */
public class LabelOwnershipFixtureTest {

    private static final double EPS = 1e-9;

    @Test
    public void theFirewallLine_isDrawnStraightDownAtX2937() {
        List<double[]> drawn = LabelOwnershipFixture.drawn(LabelOwnershipFixture.line(LabelOwnershipFixture.FIREWALL_CLOSES));

        assertEquals(2, drawn.size());
        assertArrayEquals(new double[]{2937, 364}, drawn.get(0), EPS);
        assertArrayEquals(new double[]{2937, 657}, drawn.get(1), EPS);
    }

    @Test
    public void theTargetLabelsModelledBox_startsWhereTheRenderedTextStarts() {
        LabelOwnershipFixture.Line l = LabelOwnershipFixture.line(LabelOwnershipFixture.LOOPBACK_CLOSES);
        List<double[]> drawn = LabelOwnershipFixture.drawn(l);
        assertArrayEquals(new double[]{2928, 657}, drawn.get(drawn.size() - 1), EPS);

        LabelOwnershipFixture.Box lan = LabelOwnershipFixture.box("lan-host");
        double width = LabelBoxEstimate.renderedWidth(l.label());
        double[] box = LabelAnchor.endpointLabelBox(drawn, true,
                new double[]{lan.x(), lan.y(), lan.width(), lan.height()}, width, LabelBoxEstimate.RENDERED_HEIGHT);

        assertArrayEquals(new double[]{2932, 628, 176, 15}, box, EPS);
        // The rendered text starts on the box's left edge and lies inside its top and bottom edges; the far edge is
        // estimated (176 px modelled, 170 px rendered).
        assertEquals(LabelOwnershipFixture.LOOPBACK_INK_LEFT, box[0], EPS);
        assertTrue(LabelOwnershipFixture.LOOPBACK_INK_TOP >= box[1]);
        assertTrue(LabelOwnershipFixture.LOOPBACK_INK_BOTTOM < box[1] + box[3]);
        assertTrue(LabelOwnershipFixture.LOOPBACK_INK_RIGHT - LabelOwnershipFixture.LOOPBACK_INK_LEFT + 1 < width);
        // The firewall line runs through the rendered text.
        assertTrue(2937 > LabelOwnershipFixture.LOOPBACK_INK_LEFT && 2937 < LabelOwnershipFixture.LOOPBACK_INK_RIGHT);
    }

    @Test
    public void theScoredBox_isTheModelledBoxRounded() {
        int i = LabelOwnershipFixture.index(LabelOwnershipFixture.LOOPBACK_CLOSES);
        LabelOwnershipFixture.Line l = LabelOwnershipFixture.LINES.get(i);

        assertEquals(new net.vheerden.archi.mcp.model.RoutingRect(2932, 628, 176, 15, null),
                LabelPositionOptimizer.scoredLabelRect(LabelOwnershipFixture.paths().get(i),
                        LabelOwnershipFixture.box(l.source()).rect(), LabelOwnershipFixture.box(l.target()).rect(),
                        l.label(), LabelOwnershipFixture.TARGET));
    }

    @Test
    public void theMiddleLabel_sitsOnItsTrunkBetweenTrunksAtA10PixelPitch() {
        List<double[]> own = LabelOwnershipFixture.drawn(LabelOwnershipFixture.line(LabelOwnershipFixture.MITIGATES));
        assertArrayEquals(new double[]{2647, 587}, LabelAnchor.middlePoint(own), EPS);

        // The horizontal runs that pass over the label's text (x 2621..2671), by y.
        List<Integer> trunks = new java.util.ArrayList<>();
        for (LabelOwnershipFixture.Line l : LabelOwnershipFixture.LINES) {
            List<double[]> d = LabelOwnershipFixture.drawn(l);
            for (int k = 0; k < d.size() - 1; k++) {
                double[] a = d.get(k);
                double[] b = d.get(k + 1);
                if (a[1] == b[1] && Math.min(a[0], b[0]) < 2621 && Math.max(a[0], b[0]) > 2671
                        && Math.abs(a[1] - 587) <= 20) {
                    trunks.add((int) a[1]);
                }
            }
        }
        trunks.sort(null);
        assertEquals(List.of(567, 577, 587, 597, 607), trunks);
    }
}

package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * A Source or Target label's text starts at the box edges that do not depend on the label's size (its anchored
 * edges), so a line just inside such an edge runs through real glyphs. The 1 px inset applies
 * only to the edges whose place depends on the estimated size.
 *
 * <p>The Target label measured in {@link LabelOwnershipFixture} is the main case: its NORTH-face box is x 2932,
 * y 628, 176 x 15, and its rendered text is x 2932..3101, y 630..641. The firewall line at x 2937 runs through the
 * first glyph, 5 px inside the box's left edge.</p>
 */
public class ForeignLineHitsAnchoredEdgeTest {

    private static final int LEFT = LabelInset.LEFT;
    private static final int TOP = LabelInset.TOP;
    private static final int RIGHT = LabelInset.RIGHT;
    private static final int BOTTOM = LabelInset.BOTTOM;

    private static final double[] OWNER = {0, 0, 100, 60};

    // ==================== which edges are anchored ====================

    @Test
    public void anchoredEdges_perFace() {
        List<String> mismatches = new ArrayList<>();
        // Owner box (0, 0, 100 x 60), centre (50, 30). Source labels: the end is the first drawn point.
        face(mismatches, "EAST", line(100, 30, 300, 30), LEFT | TOP);
        face(mismatches, "WEST", line(0, 30, -200, 30), RIGHT | TOP);
        face(mismatches, "NORTH", line(50, 0, 50, -200), LEFT | BOTTOM);
        face(mismatches, "SOUTH", line(50, 60, 50, 300), LEFT | TOP);
        assertEquals("faces that disagree: " + mismatches, List.of(), mismatches);
    }

    /**
     * The property behind the table: an anchored edge is one that stays put when the estimated size changes, and
     * every other edge moves. Checked on the box {@link LabelAnchor#endpointLabelBox} draws, at two sizes.
     */
    @Test
    public void anchoredEdges_areExactlyTheEdgesTheSizeDoesNotMove() {
        List<String> mismatches = new ArrayList<>();
        List<List<double[]>> ends = List.of(line(100, 30, 300, 30), line(0, 30, -200, 30), line(50, 0, 50, -200),
                line(50, 60, 50, 300), line(100, 50, 300, 140), line(0, 10, -200, -60));
        for (List<double[]> drawn : ends) {
            for (boolean targetEnd : new boolean[]{false, true}) {
                List<double[]> d = targetEnd ? reversed(drawn) : drawn;
                double[] small = LabelAnchor.endpointLabelBox(d, targetEnd, OWNER, 100, 15);
                double[] large = LabelAnchor.endpointLabelBox(d, targetEnd, OWNER, 230, 37);
                int expected = (small[0] == large[0] ? LEFT : 0) | (small[1] == large[1] ? TOP : 0)
                        | (small[0] + small[2] == large[0] + large[2] ? RIGHT : 0)
                        | (small[1] + small[3] == large[1] + large[3] ? BOTTOM : 0);
                int actual = LabelAnchor.endpointAnchoredEdges(d, targetEnd, OWNER);
                if (expected != actual) {
                    mismatches.add(java.util.Arrays.toString(d.get(0)) + (targetEnd ? " target" : " source")
                            + ": expected " + expected + " but was " + actual);
                }
            }
        }
        assertEquals(List.of(), mismatches);
    }

    @Test
    public void theMeasuredTargetLabel_isAnchoredOnItsLeftAndBottomEdges() {
        LabelOwnershipFixture.Box lan = LabelOwnershipFixture.box("lan-host");
        assertEquals(LEFT | BOTTOM, LabelAnchor.endpointAnchoredEdges(
                LabelOwnershipFixture.drawn(LabelOwnershipFixture.line(LabelOwnershipFixture.LOOPBACK_CLOSES)), true,
                new double[]{lan.x(), lan.y(), lan.width(), lan.height()}));
    }

    // ==================== the measured label ====================

    /**
     * The firewall line through the first glyph is a hit at the estimated width (176 px) and at the rendered one
     * (170 px), and a vertical line is judged by the same boundary rule at every offset from the anchored left edge
     * and the slack right edge.
     */
    @Test
    public void theFirewallLineThroughTheFirstGlyph_isAHit_atBothWidths() {
        List<String> mismatches = new ArrayList<>();
        for (double width : new double[]{176, 170}) {
            double right = 2932 + width;
            vertical(mismatches, width, "the firewall line at x 2937, through the first glyph", 2937, true);
            vertical(mismatches, width, "on the anchored left edge: touches, the open-box rule", 2932, false);
            vertical(mismatches, width, "1 px inside the anchored left edge, where an inset edge would be", 2933, true);
            vertical(mismatches, width, "half a pixel inside the anchored left edge", 2932.5, true);
            vertical(mismatches, width, "half a pixel inside the slack right edge: in its inset", right - 0.5, false);
            vertical(mismatches, width, "1 px inside the slack right edge: on its inset edge", right - 1, false);
            vertical(mismatches, width, "on the slack right edge", right, false);
            vertical(mismatches, width, "1 px outside the slack right edge", right + 1, false);
            vertical(mismatches, width, "2 px inside the slack right edge: past its inset", right - 2, true);
        }
        assertEquals("arms that disagree: " + mismatches, List.of(), mismatches);
    }

    /**
     * A horizontal line through the lower glyph rows (y 638) runs through the text. The bottom edge (y 643) is anchored
     * on a NORTH-face label and is not inset; the top edge (y 628) is placed by the label's height and is.
     */
    @Test
    public void aHorizontalLineThroughTheLowerGlyphRows_isAHit() {
        List<String> mismatches = new ArrayList<>();
        horizontal(mismatches, "through the lower glyph rows, y 638", LabelOwnershipFixture.LOOPBACK_GLYPH_ROW, true);
        horizontal(mismatches, "1 px inside the anchored bottom edge, where an inset edge would be, y 642", 642, true);
        horizontal(mismatches, "on the anchored bottom edge, y 643", 643, false);
        horizontal(mismatches, "in the slack top inset, y 628.5", 628.5, false);
        horizontal(mismatches, "on the slack top inset edge, y 629", 629, false);
        horizontal(mismatches, "past the slack top inset, the first glyph row, y 630", 630, true);
        assertEquals("arms that disagree: " + mismatches, List.of(), mismatches);
    }

    /** A Middle label has no anchored edge: its box is the symmetric-inset box. */
    @Test
    public void noAnchoredEdge_isTheSymmetricInset() {
        // 1 px inside the left edge and 1 px above the bottom edge: hits where those edges are anchored, above.
        assertEquals(false, ForeignLineHits.crosses(2932, 628, 176, 15, LabelInset.NONE, line(2933, 364, 2933, 657)));
        assertEquals(false, ForeignLineHits.crosses(2932, 628, 176, 15, LabelInset.NONE, line(2800, 642, 3400, 642)));
        assertEquals(true, ForeignLineHits.crosses(2932, 628, 176, 15, LabelInset.NONE, line(2934, 364, 2934, 657)));
        assertEquals(true, ForeignLineHits.crosses(2932, 628, 176, 15, LabelInset.NONE, line(2800, 641, 3400, 641)));
    }

    // ==================== helpers ====================

    private static void face(List<String> mismatches, String name, List<double[]> drawn, int expected) {
        int actual = LabelAnchor.endpointAnchoredEdges(drawn, false, OWNER);
        if (actual != expected) {
            mismatches.add(name + ": expected " + expected + " but was " + actual);
        }
    }

    private static void vertical(List<String> mismatches, double width, String name, double x, boolean expected) {
        boolean actual = ForeignLineHits.crosses(2932, 628, width, 15, LEFT | BOTTOM, line(x, 364, x, 657));
        if (actual != expected) {
            mismatches.add("w " + width + ", x " + x + " (" + name + "): expected " + expected + " but was " + actual);
        }
    }

    private static void horizontal(List<String> mismatches, String name, double y, boolean expected) {
        boolean actual = ForeignLineHits.crosses(2932, 628, 176, 15, LEFT | BOTTOM, line(2800, y, 3400, y));
        if (actual != expected) {
            mismatches.add(name + ": expected " + expected + " but was " + actual);
        }
    }

    private static List<double[]> line(double x1, double y1, double x2, double y2) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{x1, y1});
        pts.add(new double[]{x2, y2});
        return pts;
    }

    private static List<double[]> reversed(List<double[]> pts) {
        List<double[]> out = new ArrayList<>(pts);
        java.util.Collections.reverse(out);
        return out;
    }
}

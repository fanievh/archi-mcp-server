package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * The foreign-line test both the label optimizer and the layout-quality assessor read: a line crosses a label when
 * it has a point strictly inside the label box shrunk by 1 px on each side, whatever its size.
 * Every row here is a box with no anchored edge (a Middle label), shrunk on all four sides; the anchored edges of a
 * Source or Target label are {@link ForeignLineHitsAnchoredEdgeTest}'s.
 *
 * <p>The main box is {@code (100, 200, 90 x 15)}: its open inset box runs x 101..189 and y 201..214. Every
 * row is checked and each disagreeing row is named, so one wrong row does not hide the others.</p>
 */
public class ForeignLineHitsTest {

    private record Row(String name, double[] box, List<double[]> line, boolean expected) {}

    private static final double[] BOX = {100, 200, 90, 15};

    @Test
    public void table_everyRowAgreesWithTheInsetRule() {
        List<Row> rows = List.of(
                new Row("horizontal through the middle", BOX, line(0, 207, 300, 207), true),
                // In the 1 px inset strip: the raw box would count it.
                new Row("horizontal in the top inset, y 200.5", BOX, line(0, 200.5, 300, 200.5), false),
                new Row("horizontal in the bottom inset, y 214.5", BOX, line(0, 214.5, 300, 214.5), false),
                // Boundary rule: the inset box is open. y 201 and 214 are its top and bottom edges exactly.
                new Row("horizontal on the inset top edge, y 201", BOX, line(0, 201, 300, 201), false),
                new Row("horizontal just inside the inset top edge, y 201.5", BOX, line(0, 201.5, 300, 201.5), true),
                new Row("horizontal on the inset bottom edge, y 214", BOX, line(0, 214, 300, 214), false),
                new Row("horizontal just inside the inset bottom edge, y 213.5", BOX, line(0, 213.5, 300, 213.5),
                        true),
                new Row("vertical through it", BOX, line(150, 0, 150, 400), true),
                // The same rule across: x 101 and 189 are its left and right edges exactly.
                new Row("vertical on the inset left edge, x 101", BOX, line(101, 0, 101, 400), false),
                new Row("vertical just inside the inset left edge, x 101.5", BOX, line(101.5, 0, 101.5, 400), true),
                new Row("vertical in the left inset, x 100.5", BOX, line(100.5, 0, 100.5, 400), false),
                new Row("vertical on the inset right edge, x 189", BOX, line(189, 0, 189, 400), false),
                new Row("vertical just inside the inset right edge, x 188.5", BOX, line(188.5, 0, 188.5, 400), true),
                // x + y = 303 enters the inset box at its top-left corner (101, 201); x + y = 301 passes
                // outside that corner while still crossing the raw box.
                new Row("diagonal across the inset corner", BOX, line(90, 213, 110, 193), true),
                new Row("diagonal outside the inset corner", BOX, line(90, 211, 110, 191), false),
                new Row("stub ending inside", BOX, line(150, 400, 150, 207), true),
                new Row("stub ending in the inset", BOX, line(150, 400, 150, 214.5), false),
                new Row("line running round the box", BOX,
                        points(90, 190, 200, 190, 200, 230, 90, 230), false),
                new Row("second segment crosses", BOX, points(0, 100, 150, 100, 150, 400), true),
                // A self-connection with no bendpoints: both drawn ends on one point. Archi draws no segment.
                new Row("draws no segment, point inside", BOX, points(150, 207, 150, 207), false),
                new Row("single point", BOX, List.of(new double[]{150, 207}), false),
                // Odd and negative: box (-71, -33, 61 x 15), inset to x -70..-11, y -32..-19.
                new Row("negative, horizontal through", new double[]{-71, -33, 61, 15}, line(-200, -24, 0, -24), true),
                new Row("negative, horizontal in the top inset", new double[]{-71, -33, 61, 15},
                        line(-200, -32.5, 0, -32.5), false),
                new Row("negative, vertical on the inset edge", new double[]{-71, -33, 61, 15},
                        line(-70, -100, -70, 100), false),
                new Row("negative, vertical just inside", new double[]{-71, -33, 61, 15},
                        line(-69.5, -100, -69.5, 100), true),
                // A one-character label, 4 px wide: inset by the same 1 px as a wide one, to x 1..3.
                new Row("narrow box, vertical through the centre", new double[]{0, 0, 4, 15}, line(2, -50, 2, 50),
                        true),
                new Row("narrow box, vertical on the inset edge", new double[]{0, 0, 4, 15}, line(1, -50, 1, 50), false),
                new Row("narrow box, vertical just inside the inset edge", new double[]{0, 0, 4, 15},
                        line(1.25, -50, 1.25, 50), true),
                new Row("all inset, nothing inside", new double[]{0, 0, 2, 15}, line(1, -50, 1, 50), false),
                new Row("no width", new double[]{0, 0, 0, 15}, line(0, -50, 0, 50), false));

        List<String> mismatches = new ArrayList<>();
        for (Row r : rows) {
            boolean actual = ForeignLineHits.crosses(r.box[0], r.box[1], r.box[2], r.box[3], LabelInset.NONE, r.line);
            if (actual != r.expected) {
                mismatches.add(r.name + ": expected " + r.expected + " but was " + actual);
            }
        }
        assertEquals("rows that disagree: " + mismatches, List.of(), mismatches);
    }

    /** The optimizer's foreign-line box is the box its label-overlap test shrinks, so the two move together. */
    @Test
    public void insetIsTheOptimizersLabelOverlapInset() {
        assertEquals(LabelPositionOptimizer.LABEL_OVERLAP_INSET, ForeignLineHits.LABEL_INSET, 0.0);
    }

    @Test
    public void zeroLengthSegment_isTestedAsItsPoint_strictlyInsideTheInsetBox() {
        // Not reachable through crosses() on its own (any line through this point has a segment with length that
        // reaches it too), so the segment test is pinned directly.
        assertTrue(ForeignLineHits.segmentEntersOpenBox(new double[]{150, 207}, new double[]{150, 207},
                101, 201, 189, 214));
        assertFalse("in the inset", ForeignLineHits.segmentEntersOpenBox(new double[]{150, 200.5},
                new double[]{150, 200.5}, 101, 201, 189, 214));
        assertFalse("on the edge", ForeignLineHits.segmentEntersOpenBox(new double[]{101, 207},
                new double[]{101, 207}, 101, 201, 189, 214));
    }

    private static List<double[]> line(double x1, double y1, double x2, double y2) {
        return points(x1, y1, x2, y2);
    }

    private static List<double[]> points(double... xy) {
        List<double[]> pts = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            pts.add(new double[]{xy[i], xy[i + 1]});
        }
        return pts;
    }
}

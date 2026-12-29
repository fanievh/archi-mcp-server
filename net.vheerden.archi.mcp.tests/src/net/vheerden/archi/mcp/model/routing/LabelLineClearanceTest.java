package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

/** The distance from a label box (x 100..180, y 50..65) to a drawn line. */
public class LabelLineClearanceTest {

    @Test
    public void aParallelLine_isItsDistanceFromTheNearerSide() {
        assertEquals("above", 2.5, to(p(0, 47.5), p(300, 47.5)), 1e-9);
        assertEquals("below", 7, to(p(0, 72), p(300, 72)), 1e-9);
        assertEquals("right", 20, to(p(200, 0), p(200, 300)), 1e-9);
    }

    @Test
    public void aLineThroughOrTouchingTheBox_isZero() {
        assertEquals("through, with both ends outside", 0, to(p(140, 0), p(140, 300)), 0.0);
        assertEquals("ending inside", 0, to(p(0, 55), p(120, 55)), 0.0);
        assertEquals("along an edge", 0, to(p(0, 65), p(300, 65)), 0.0);
        assertEquals("a diagonal across a corner", 0, to(p(90, 60), p(110, 40)), 0.0);
    }

    @Test
    public void aLinePastACorner_isTheStraightDistance() {
        assertEquals("ending 3 right and 4 below the corner", 5, to(p(183, 69), p(300, 69)), 1e-9);
        assertEquals("a diagonal past the bottom right corner", Math.sqrt(50), to(p(180, 75), p(190, 65)), 1e-9);
    }

    @Test
    public void everySegmentCounts_andTheNearestWins() {
        assertEquals(3, to(p(0, 0), p(0, 68), p(300, 68), p(300, 0)), 1e-9);
    }

    @Test
    public void aLineWithNoSegment_isNowhereNear() {
        assertEquals(Double.POSITIVE_INFINITY, to(p(140, 55)), 0.0);
        assertEquals(Double.POSITIVE_INFINITY, to(), 0.0);
    }

    private static double to(double[]... line) {
        return LabelLineClearance.distance(100, 50, 80, 15, List.of(line));
    }

    private static double[] p(double x, double y) {
        return new double[]{x, y};
    }
}

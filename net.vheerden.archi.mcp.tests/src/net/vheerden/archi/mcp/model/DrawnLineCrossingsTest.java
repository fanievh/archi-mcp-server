package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;

import net.vheerden.archi.mcp.response.dto.AutoRouteResultDto;

/**
 * A stored route runs from box centre to box centre, but Archi draws it from edge to edge. A crossing inside
 * an end box is therefore on no line a reader sees, and neither {@code assess-layout} nor
 * {@code auto-route-connections} may count it.
 */
public class DrawnLineCrossingsTest {

    private final AccessorViewFixture fx = new AccessorViewFixture();

    @After
    public void tearDown() {
        fx.dispose();
    }

    /** One line ends on the outer box, the other passes its left half on the way to a box nested in it. */
    private void nested(int firstX, int outerY) {
        IDiagramModelArchimateObject outer = fx.box("Outer", 300, outerY, 400, 300, null);
        IDiagramModelArchimateObject inner = fx.box("Inner", 40, 200, 80, 50, outer);
        IDiagramModelArchimateObject left = fx.box("Left", firstX, outerY + 125, 100, 50, null);
        IDiagramModelArchimateObject above = fx.box("Above", 340, 0, 80, 50, null);
        fx.connect(left, outer);
        fx.connect(above, inner);
    }

    @Test
    public void shouldNotCountACrossingInsideAnEndBox() {
        nested(50, 200);

        assertEquals(0, fx.accessor.assessLayout(fx.viewId(), false).edgeCrossingCount());
    }

    @Test
    public void shouldNotCountACrossingInsideAnEndBox_whenRouting() {
        nested(50, 200);

        AutoRouteResultDto reply = fx.accessor.autoRouteConnections(
                AccessorViewFixture.SESSION, fx.viewId(), null, "orthogonal", false, false, 0, 50, null).entity();

        assertEquals("before", 0, reply.crossingsBefore());
        assertEquals("after", 0, reply.crossingsAfter());
    }

    @Test
    public void shouldCountACrossingInTheOpen() {
        IDiagramModelArchimateObject left = fx.box("Left", 0, 200, 100, 50, null);
        IDiagramModelArchimateObject right = fx.box("Right", 600, 200, 100, 50, null);
        IDiagramModelArchimateObject above = fx.box("Above", 300, 0, 100, 50, null);
        IDiagramModelArchimateObject below = fx.box("Below", 300, 400, 100, 50, null);
        fx.connect(left, right);
        fx.connect(above, below);

        assertEquals(1, fx.accessor.assessLayout(fx.viewId(), false).edgeCrossingCount());
    }

    @Test
    public void shouldUseTheStoredPath_whenAnEndBoxCannotBeFound() {
        AssessmentConnection first = new AssessmentConnection("c1", "gone", "gone too",
                List.of(new double[] {0, 100}, new double[] {200, 100}), "", 1);
        AssessmentConnection second = new AssessmentConnection("c2", "gone", "gone too",
                List.of(new double[] {100, 0}, new double[] {100, 200}), "", 1);

        assertEquals(1, new LayoutQualityAssessor().assess(List.of(), List.of(first, second), false)
                .edgeCrossingCount());
    }
}

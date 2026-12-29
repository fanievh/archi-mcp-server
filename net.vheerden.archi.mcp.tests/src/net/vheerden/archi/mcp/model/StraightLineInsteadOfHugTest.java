package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelBendpoint;
import com.archimatetool.model.IDiagramModelConnection;

/**
 * Small boxes under one wide box, off its centre: the router used to leave each small box, turn at once and run
 * along the wide box to its middle. Where a straight line between the two boxes is free, that is the route.
 */
public class StraightLineInsteadOfHugTest {

    private final AccessorViewFixture fx = new AccessorViewFixture();

    @After
    public void tearDown() {
        fx.dispose();
    }

    private void route() {
        fx.accessor.autoRouteConnections(AccessorViewFixture.SESSION, fx.viewId(), null, "orthogonal", false,
                false, 0, 50, null);
    }

    /** Two services under a wide one, each in a component of its own, as many times as asked. */
    private void columns(int count) {
        for (int i = 0; i < count; i++) {
            int x = 20 + i * 440;
            IDiagramModelArchimateObject wide = fx.box("Wide" + i, x, 40, 400, 60, null);
            for (int side = 0; side < 2; side++) {
                String name = i + (side == 0 ? "left" : "right");
                IDiagramModelArchimateObject component = fx.box(fx.factory.createApplicationComponent(),
                        "Component" + name, x + side * 210, 250, 190, 140, null);
                fx.connect(fx.box("Service" + name, 10, 42, 170, 55, component), wide);
            }
        }
    }

    private int hugs() {
        return fx.accessor.assessLayout(fx.viewId(), false).offFaceParallelTerminalCount();
    }

    /** The route's points on the canvas, from the source-relative halves of its bendpoints. */
    private List<int[]> points(IDiagramModelConnection connection) {
        int[] s = fx.absolute((com.archimatetool.model.IDiagramModelObject) connection.getSource());
        List<int[]> points = new ArrayList<>();
        for (IDiagramModelBendpoint b : connection.getBendpoints()) {
            points.add(new int[] {s[0] + s[2] / 2 + b.getStartX(), s[1] + s[3] / 2 + b.getStartY()});
        }
        return points;
    }

    private boolean straightAt(IDiagramModelConnection connection, int x) {
        return points(connection).stream().allMatch(p -> p[0] == x);
    }

    @Test
    public void shouldDrawStraightLines_whenTheWayIsFree() {
        columns(6);

        route();

        assertEquals("ends that hug a box", 0, hugs());
        for (int i = 0; i < 6; i++) {
            for (int side = 0; side < 2; side++) {
                IDiagramModelArchimateObject service = (IDiagramModelArchimateObject) fx.object(
                        "vo-Service" + i + (side == 0 ? "left" : "right"));
                assertTrue("one straight line through the middle of the smaller box",
                        straightAt(service.getSourceConnections().get(0), 20 + i * 440 + side * 210 + 95));
            }
        }
    }

    /** What stands in the way, and the route must then be the one it is without the pass. */
    @Test
    public void shouldKeepTheRoute_whenAnElementIsInTheWay() {
        IDiagramModelArchimateObject wide = fx.box("Wide", 20, 40, 400, 60, null);
        IDiagramModelArchimateObject small = fx.box("Small", 30, 300, 170, 55, null);
        fx.box("Between", 100, 180, 30, 30, null);
        fx.connect(small, wide);

        route();

        assertTrue("not straight through the box between", !straightAt(small.getSourceConnections().get(0), 115));
        assertEquals(0, fx.accessor.assessLayout(fx.viewId(), false).crossElementPassThroughCount());
    }
}

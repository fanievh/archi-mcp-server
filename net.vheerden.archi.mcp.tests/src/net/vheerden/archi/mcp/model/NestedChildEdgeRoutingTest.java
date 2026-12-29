package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * {@code auto-route-connections} keeps more than 3 px away from the edges of the children nested in an
 * element it connects, wherever in the element the child sits: against a face, short of it, or level
 * with the centre the connection leaves from.
 *
 * <p>A child that reaches past its host is not covered. An element's own children are not obstacles to
 * its connections, so a route may leave along the part that sticks out; {@code assess-layout} counts
 * it.</p>
 *
 * <p>Display lane: the call assesses the view, which measures text.</p>
 */
public class NestedChildEdgeRoutingTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    /** The host is at 100,100 and 220x200, so its centre is 110,100 in the children's coordinates. */
    @Test
    public void shouldKeepClear_whereverTheChildSitsInItsHost() {
        int[][] children = {
            // against the right face, lower then upper edge level with the centre, or 2 px off it
            {120, 40, 100, 60}, {120, 38, 100, 60}, {120, 100, 100, 60}, {120, 102, 100, 60},
            // against the left face, and 2 px short of the right one
            {0, 40, 100, 60}, {118, 40, 100, 60},
            // against the lower and the upper face, right or left edge level with the centre
            {10, 140, 100, 60}, {110, 140, 100, 60}, {10, 0, 100, 60}, {110, 0, 100, 60},
        };
        int[][] others = {{600, 160}, {600, 175}, {600, 400}, {600, 20}, {150, 500}, {170, 500}, {400, 500}};
        List<String> hugs = new ArrayList<>();
        for (int[] at : children) {
            for (int[] other : others) {
                for (boolean outgoing : new boolean[] {true, false}) {
                    tearDown();
                    setUp();
                    IDiagramModelArchimateObject host = box("Host", 100, 100, 220, 200);
                    fixture.box(fixture.factory.createApplicationFunction(), "Child", at[0], at[1], at[2],
                            at[3], host);
                    IDiagramModelArchimateObject far = box("Far", other[0], other[1], 120, 80);
                    fixture.connect(outgoing ? host : far, outgoing ? far : host);

                    var routed = fixture.accessor.autoRouteConnections(SESSION, fixture.viewId(), null,
                            "orthogonal", false, false, 20, 50, "full").entity();

                    assertEquals(1, routed.connectionsRouted());
                    var seen = fixture.accessor.assessLayout(fixture.viewId(), true);
                    if (seen.connectionEdgeCoincidenceCount() > 0) {
                        hugs.add(Arrays.toString(at) + " to " + Arrays.toString(other) + ": "
                                + seen.edgeCoincidenceDescriptions());
                    }
                }
            }
        }
        assertEquals(List.of(), hugs);
    }

    private IDiagramModelArchimateObject box(String name, int x, int y, int w, int h) {
        return fixture.box(fixture.factory.createApplicationComponent(), name, x, y, w, h, fixture.view);
    }
}

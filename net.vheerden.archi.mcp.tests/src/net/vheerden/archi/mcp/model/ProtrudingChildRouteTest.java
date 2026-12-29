package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;

import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * A line that leaves an element keeps off the edges of a child that reaches past that element's own edge. The
 * child is no obstacle to its parent's connections, so the search itself never sees it.
 */
public class ProtrudingChildRouteTest {

    /** The parent is 100,100 220x200; the child reaches 20, 40 or 80 px past its right edge. */
    @Test
    public void noRouteShouldRunAlongTheChildsEdge_in72Layouts() {
        int layouts = 0;
        List<String> along = new ArrayList<>();
        for (int right : new int[] {240, 260, 300}) {
            for (int childY : new int[] {40, 38, 100, 102}) {
                for (int[] far : new int[][] {{600, 160}, {600, 175}, {600, 400}, {600, 20}, {170, 500}, {400, 500}}) {
                    layouts++;
                    AssessLayoutResultDto result = routed(right - 100, childY, far, 200);
                    if (result.connectionEdgeCoincidenceCount() > 0) {
                        along.add(right + "/" + childY + " to " + far[0] + "," + far[1]);
                    }
                }
            }
        }
        assertEquals("fixture", 72, layouts);
        assertEquals(List.of(), along);
    }

    /** The parent is 16 px high and the child's top edge is at its middle: no point on the face is clear of it. */
    @Test
    public void aLineWithNoRoomToMove_shouldStayAndBeReported() {
        AssessLayoutResultDto result = routed(140, 8, new int[] {600, 68}, 16);

        assertTrue("the child's edge is reported", result.connectionEdgeCoincidenceCount() > 0);
    }

    private static AssessLayoutResultDto routed(int childX, int childY, int[] far, int height) {
        AccessorViewFixture fx = new AccessorViewFixture();
        try {
            IDiagramModelArchimateObject parent = fx.box(fx.factory.createApplicationComponent(), "Parent",
                    100, 100, 220, height, fx.view);
            fx.box(fx.factory.createApplicationComponent(), "Child", childX, childY, 100, 60, parent);
            IDiagramModelArchimateObject other = fx.box(fx.factory.createApplicationComponent(), "Far",
                    far[0], far[1], 120, 80, fx.view);
            fx.connect(parent, other);
            fx.accessor.autoRouteConnections(AccessorViewFixture.SESSION, fx.viewId(), null, "orthogonal", false,
                    false, 20, 50, "full");
            return fx.accessor.assessLayout(fx.viewId(), true);
        } finally {
            fx.dispose();
        }
    }

    /** The old route's label is clear of the note above it; on the moved line the same place is not. */
    @Test
    public void aMovedLinesLabel_shouldBePlacedOnTheMovedLine() {
        AccessorViewFixture fx = new AccessorViewFixture();
        try {
            IDiagramModelArchimateObject parent = fx.box(fx.factory.createApplicationComponent(), "Parent",
                    100, 100, 220, 200, fx.view);
            fx.box(fx.factory.createApplicationComponent(), "Child", 140, 100, 100, 60, parent);
            IDiagramModelArchimateObject other = fx.box(fx.factory.createApplicationComponent(), "Far",
                    900, 160, 120, 80, fx.view);
            fx.note("Remark", null, null, 0, 0).setBounds(560, 130, 100, 56);
            fx.connect(parent, other);
            IDiagramModelConnection line = parent.getSourceConnections().get(0);
            line.setName("sends");
            fx.accessor.autoRouteConnections(AccessorViewFixture.SESSION, fx.viewId(), null, "orthogonal", false,
                    false, 20, 50, "full");

            assertEquals("fixture: the line moved up", -12, line.getBendpoints().get(0).getStartY());
            assertEquals("the middle of the moved line is on the note, so the label goes to an end",
                    IDiagramModelConnection.CONNECTION_TEXT_POSITION_SOURCE, line.getTextPosition());
        } finally {
            fx.dispose();
        }
    }
}

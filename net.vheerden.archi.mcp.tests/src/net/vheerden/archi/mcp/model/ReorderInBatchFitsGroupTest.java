package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;


/**
 * A group that grew in a batch because its children were moved past its edge is fitted to them again when
 * {@code optimize-group-order} lines them up, as it is outside a batch. A size the caller gave the group stays
 * the least it gets.
 */
public class ReorderInBatchFitsGroupTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fx;

    @After
    public void tearDown() {
        if (fx != null) {
            fx.dispose();
        }
    }

    /** Four children in a column, each joined to one in another group. */
    private void start(boolean batch) {
        tearDown();
        fx = new AccessorViewFixture();
        IDiagramModelGroup left = fx.group("Left", 20, 20, 420, 440, null);
        IDiagramModelGroup right = fx.group("Right", 20, 900, 600, 200, null);
        for (int i = 0; i < 4; i++) {
            IDiagramModelArchimateObject from = fx.box("L" + i, 10, 34 + i * 95, 120, 55, left);
            IDiagramModelArchimateObject to = fx.box("R" + i, 400 - i * 130, 40, 120, 55, right);
            fx.connect(from, to);
        }
        if (batch) {
            fx.dispatcher.beginBatch(SESSION, "move and reorder");
        }
    }

    private void size(Integer width, Integer height) {
        fx.accessor.updateViewObject(SESSION, "vo-Left", null, null, width, height, null, null, null, null, null, null,
                null, null, null);
    }

    private void spreadChildren() {
        for (int i = 0; i < 4; i++) {
            fx.accessor.updateViewObject(SESSION, "vo-L" + i, 10 + i * 130, 40, null, null, null, null, null,
                    null, null, null, null, null, null);
        }
    }

    private String reorder(boolean batch) {
        fx.accessor.optimizeGroupOrder(SESSION, fx.viewId(), "column", null, null, null, null, false, null, null);
        if (batch) {
            fx.dispatcher.endBatch(SESSION, true);
        }
        return fx.boxes().get("vo-Left");
    }

    @Test
    public void shouldFitTheGroupToItsChildren_asWhenTheMovesAreAppliedFirst() {
        start(false);
        spreadChildren();
        String applied = reorder(false);
        Map<String, String> all = new LinkedHashMap<>(fx.boxes());

        start(true);
        spreadChildren();

        assertEquals("fixture", "20,20 140x384", applied);
        assertEquals(applied, reorder(true));
        assertEquals("every box", all, fx.boxes());
    }

    @Test
    public void shouldKeepTheSizeTheCallerGave_whateverTheOrderOfTheCalls() {
        for (boolean sizedFirst : new boolean[] {true, false}) {
            start(true);
            if (sizedFirst) {
                size(500, 700);
            }
            spreadChildren();
            if (!sizedFirst) {
                size(500, 700);
            }
            assertEquals("sized first: " + sizedFirst, "20,20 500x700", reorder(true));
        }
    }

    @Test
    public void shouldKeepOnlyTheSideTheCallerGave() {
        start(false);
        spreadChildren();
        String fittedHeight = reorder(false).split("x")[1];

        start(true);
        size(500, null);
        spreadChildren();

        assertEquals("20,20 500x" + fittedHeight, reorder(true));
    }

    /** The layout sized the group for its own arrangement; nobody asked for that size. */
    @Test
    public void shouldNotTakeASizeALayoutWorkedOutForOneTheCallerGave() {
        start(false);
        layOut();
        spreadChildren();
        String applied = reorder(false);

        start(true);
        layOut();
        String laidOut = java.util.Arrays.toString(fx.dispatcher.queuedBounds(SESSION).get("vo-Left"));
        spreadChildren();

        assertEquals("laid out at " + laidOut, applied, reorder(true));
    }

    private void layOut() {
        fx.accessor.autoLayoutAndRoute(SESSION, fx.viewId(), "auto", "DOWN", 60, null, null, null);
    }

    /** The tool sized the Grouping around its children as they stood; nobody asked for that size. */
    @Test
    public void shouldNotTakeASizeResizeToFitWorkedOutForOneTheCallerGave() {
        String[] ends = new String[2];
        for (int batch = 0; batch < 2; batch++) {
            tearDown();
            fx = new AccessorViewFixture();
            IDiagramModelArchimateObject left = fx.box(fx.factory.createGrouping(), "Left", 20, 20, 200, 100, null);
            IDiagramModelArchimateObject right = fx.box(fx.factory.createGrouping(), "Right", 20, 900, 600, 200, null);
            for (int i = 0; i < 4; i++) {
                fx.connect(fx.box("L" + i, 10 + i * 130, 40, 120, 55, left),
                        fx.box("R" + i, 400 - i * 130, 40, 120, 55, right));
            }
            if (batch == 1) {
                fx.dispatcher.beginBatch(SESSION, "resize and reorder");
            }
            fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null, false);
            if (batch == 1) {
                int[] sized = fx.dispatcher.queuedBounds(SESSION).get("vo-Left");
                assertTrue("fixture: the Grouping is sized around the row", sized[2] > 500);
            }
            ends[batch] = reorder(batch == 1);
        }
        assertEquals(ends[0], ends[1]);
    }
}

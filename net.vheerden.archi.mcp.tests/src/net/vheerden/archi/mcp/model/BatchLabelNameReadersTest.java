package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Inside a batch, every label reader of a mutating call sizes a label by the relationship name the
 * batch will commit. {@link BatchLabelVisibilityReadersTest} holds the same readers to the visibility
 * the batch will commit.
 *
 * <p>Every batch case is compared with the same reading taken outside a batch, once with each name in
 * the model, and the two must differ.</p>
 *
 * <p>Display lane: the collector measures the label's text.</p>
 */
public class BatchLabelNameReadersTest {

    private static final String SESSION = AutoRouteArmFixture.SESSION;
    private static final String VIEW_ID = AutoRouteArmFixture.VIEW_ID;
    private static final String CONN = "conn-a";
    private static final String REL = "rel-a";

    /** Wide enough at Middle to reach box c, which {@link #SHORT} does not. */
    private static final String LONG = "reads the shared ledger";
    private static final String SHORT = "a";

    private static final int MIDDLE = 1;

    /** The vertical line from a to b passes c on its left; d and e block the label's other two positions. */
    private static final int[][] BOXES = {
        {300, 0, 120, 55}, {300, 600, 120, 55}, {430, 30, 150, 70}, {150, 290, 150, 75}, {430, 555, 150, 70},
    };
    private static final String[] HOSTS = {"a", "b", "d", "c", "e"};

    private interface Reading<T> {
        T of(Harness harness) throws Exception;
    }

    @Test
    public void assessmentInACall_judgesTheNameTheBatchWillCommit() throws Exception {
        assertReadsTheQueuedName(Harness::labelOverlaps);
    }

    @Test
    public void layoutEdges_reserveTheNameTheBatchWillCommit() throws Exception {
        assertReadsTheQueuedName(Harness::edgeLabelWidth);
    }

    @Test
    public void hubSizing_reservesTheNameTheBatchWillCommit() throws Exception {
        assertReadsTheQueuedName(Harness::hubLabelWidth);
    }

    /** The label optimizer and the router read the same text: the route is queued after the rename. */
    @Test
    public void route_clearsTheNameTheBatchWillCommit() throws Exception {
        assertReadsTheQueuedName(harness -> {
            harness.accessor.autoRouteConnections(SESSION, VIEW_ID, null, "orthogonal", false, false, 0, 0, null);
            if (harness.batched) {
                harness.dispatcher.endBatch(SESSION, true);
            }
            IDiagramModelArchimateConnection conn = harness.connection();
            return conn.getTextPosition() + " " + RelativePositionFeature.get(conn);
        });
    }

    @Test
    public void labelsOnlyRoute_placesTheNameTheBatchWillCommit() throws Exception {
        assertReadsTheQueuedName(harness -> LabelOptimizationPass
                .buildInput(harness.view, harness.dispatcher.queuedLabelsOfCall()).batchInput().get(0).labelText());
    }

    @Test
    public void hiddenLabel_hasNoBox_whateverTheBatchNamesIt() throws Exception {
        assertEquals(0, read(SHORT, false, Harness::labelOverlaps, LONG).intValue());
        assertEquals(0, read(SHORT, false, Harness::edgeLabelWidth, LONG).intValue());
    }

    @Test
    public void assessmentOutsideAnAdmittedCall_readsTheModel() throws Exception {
        assertEquals(read(SHORT, true, Harness::labelOverlaps), read(SHORT, true, harness -> {
            harness.dispatcher.endCall();
            return harness.labelOverlaps();
        }, LONG));
    }

    private <T> void assertReadsTheQueuedName(Reading<T> reading) throws Exception {
        T asLong = read(LONG, true, reading);
        T asShort = read(SHORT, true, reading);
        assertNotEquals("control: the two names read differently", asLong, asShort);

        assertEquals("queued long name", asLong, read(SHORT, true, reading, LONG));
        assertEquals("queued short name", asShort, read(LONG, true, reading, SHORT));
        assertEquals("the last queued name decides", asLong, read(SHORT, true, reading, SHORT, LONG));
        assertEquals("a queued change that keeps the name", asLong, read(LONG, true, reading, (String) null));
    }

    /** Reads the view inside an admitted call, after queueing one rename per entry of {@code renames}. */
    private static <T> T read(String modelName, boolean shown, Reading<T> reading, String... renames)
            throws Exception {
        Harness harness = new Harness(modelName, shown, renames.length > 0);
        try {
            for (String name : renames) {
                harness.accessor.updateRelationship(SESSION, REL, name, name == null ? "documented" : null, null, null);
            }
            harness.dispatcher.endCall();
            harness.dispatcher.admit(SESSION, "auto-layout-and-route", harness.view.getArchimateModel());
            return reading.of(harness);
        } finally {
            harness.dispatcher.endCall();
            harness.accessor.dispose();
        }
    }

    private static final class Harness {
        final IArchimateDiagramModel view;
        final MutationDispatcher dispatcher;
        final ArchiModelAccessorImpl accessor;
        final boolean batched;

        Harness(String modelName, boolean shown, boolean batched) {
            AutoRouteArmFixture.Ctx c = AutoRouteArmFixture.newView();
            for (int i = 0; i < BOXES.length; i++) {
                AutoRouteArmFixture.addHost(c, HOSTS[i], BOXES[i][0], BOXES[i][1], BOXES[i][2], BOXES[i][3]);
            }
            AutoRouteArmFixture.connect(c, CONN, REL, "obj-a-n", "obj-b-n");
            view = c.view;
            connection().getArchimateRelationship().setName(modelName);
            connection().setNameVisible(shown);
            connection().setTextPosition(MIDDLE);
            AutoRouteArmFixture.StubEditorModelManager manager = new AutoRouteArmFixture.StubEditorModelManager();
            manager.setModels(List.of(c.model));
            dispatcher = AutoRouteArmFixture.newDispatcher(c.model);
            dispatcher.setApprovalModeProvider(() -> false);
            accessor = new ArchiModelAccessorImpl(manager, dispatcher);
            this.batched = batched;
            if (batched) {
                dispatcher.beginBatch(SESSION, "rename then read");
            }
        }

        int labelOverlaps() {
            return accessor.assessLayout(view, VIEW_ID, false).labelOverlapCount();
        }

        int hubLabelWidth() {
            return accessor.detectHubElements(VIEW_ID).elements().stream()
                    .mapToInt(element -> element.maxLabelWidth()).max().orElseThrow();
        }

        int edgeLabelWidth() throws Exception {
            List<LayoutNode> nodes = new ArrayList<>();
            for (IDiagramModelObject child : view.getChildren()) {
                nodes.add(new LayoutNode(child.getId(), 0, 0, 0, 0, null));
            }
            Method collect = ArchiModelAccessorImpl.class.getDeclaredMethod("collectLayoutEdgesRecursive",
                    IArchimateDiagramModel.class, List.class);
            collect.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<LayoutEdge> edges = (List<LayoutEdge>) collect.invoke(accessor, view, nodes);
            assertTrue("one edge", edges.size() == 1);
            return edges.get(0).labelWidth();
        }

        IDiagramModelArchimateConnection connection() {
            for (IDiagramModelObject child : view.getChildren()) {
                for (IDiagramModelConnection conn : ((IDiagramModelArchimateObject) child).getSourceConnections()) {
                    return (IDiagramModelArchimateConnection) conn;
                }
            }
            throw new AssertionError("no connection");
        }
    }
}

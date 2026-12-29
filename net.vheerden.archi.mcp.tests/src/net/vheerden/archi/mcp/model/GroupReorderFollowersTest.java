package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.OptimizeGroupOrderResultDto;

/**
 * {@code optimize-group-order} takes with it what is anchored to the boxes it reorders and to a group it
 * re-fits, in the same undo entry, and says where each of them landed. In a batch it decides from the
 * positions the batch has queued.
 */
public class GroupReorderFollowersTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;
    private IDiagramModelGroup left;
    private IDiagramModelArchimateObject[] boxes;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        left = fixture.group("Left", 0, 0, 700, 700, null);
        IDiagramModelGroup right = fixture.group("Right", 900, 0, 700, 700, null);
        boxes = new IDiagramModelArchimateObject[3];
        IDiagramModelArchimateObject[] others = new IDiagramModelArchimateObject[3];
        for (int i = 0; i < 3; i++) {
            boxes[i] = fixture.box("L" + i, 20, 40 + i * 100, 120, 55, left);
            others[i] = fixture.box("R" + i, 20, 40 + i * 100, 120, 55, right);
        }
        for (int i = 0; i < 3; i++) {
            fixture.connect(boxes[i], others[2 - i]);
        }
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void reorder_shouldMoveWhatIsAnchored_reportIt_andUndoBothAtOnce() {
        IDiagramModelNote[] onBoxes = new IDiagramModelNote[3];
        for (int i = 0; i < 3; i++) {
            onBoxes[i] = note("OnL" + i, left, boxes[i], 300, 5);
        }
        IDiagramModelNote onGroup = note("OnGroup", null, left, 30, 10);
        IDiagramModelNote free = note("Free", left, null, 0, 0);
        Map<String, String> before = fixture.boxes();

        OptimizeGroupOrderResultDto reply = reorder();

        assertNotEquals("fixture: the first box moved", before.get(boxes[0].getId()),
                fixture.boxes().get(boxes[0].getId()));
        assertNotEquals("fixture: the group was re-fitted", before.get(left.getId()),
                fixture.boxes().get(left.getId()));
        for (int i = 0; i < 3; i++) {
            assertArrayEquals("beside L" + i, rightOf(boxes[i], 300, 5), rect(onBoxes[i]));
        }
        assertArrayEquals(rightOf(left, 30, 10), rect(onGroup));
        assertEquals("what nothing anchors stays", before.get(free.getId()), fixture.boxes().get(free.getId()));
        List<IDiagramModelNote> moved = java.util.stream.Stream.of(onBoxes[0], onBoxes[1], onBoxes[2], onGroup)
                .filter(each -> !before.get(each.getId()).equals(fixture.boxes().get(each.getId()))).toList();
        assertTrue("fixture: several followers moved", moved.size() >= 3);
        assertEquals("exactly the followers that moved are named",
                moved.stream().map(IDiagramModelObject::getId).sorted().toList(),
                reply.movedObjects().stream().map(MovedViewObjectDto::viewObjectId).sorted().toList());
        for (IDiagramModelNote each : moved) {
            MovedViewObjectDto row = reply.movedObjects().stream()
                    .filter(m -> m.viewObjectId().equals(each.getId())).findFirst().orElseThrow();
            assertArrayEquals(rect(each), new int[] {row.newX(), row.newY(), row.newWidth(), row.newHeight()});
        }

        fixture.stack.undo();
        assertEquals("one undo restores the boxes and the notes", before, fixture.boxes());
        assertFalse("and nothing is left to undo", fixture.stack.canUndo());
    }

    @Test
    public void reorder_withNothingAnchored_shouldReplyAsBefore() throws Exception {
        String json = new ObjectMapper().writeValueAsString(reorder());

        assertFalse(json, json.contains("movedObjects"));
    }

    @Test
    public void batchedReorder_shouldFollowAQueuedAnchor() {
        IDiagramModelNote note = note("Note", left, null, 0, 0);
        fixture.dispatcher.beginBatch(SESSION, "queued anchor");
        fixture.accessor.updateViewObject(SESSION, note.getId(), null, null, null, null, null, null, null, null,
                boxes[0].getId(), "right", 300, 5, null);
        OptimizeGroupOrderResultDto reply = reorder();
        fixture.dispatcher.endBatch(SESSION, true);

        assertArrayEquals(rightOf(boxes[0], 300, 5), rect(note));
        assertEquals(List.of(note.getId()),
                reply.movedObjects().stream().map(MovedViewObjectDto::viewObjectId).toList());
    }

    /** The order, the detected arrangements and the crossing counts all come from where the batch puts the boxes. */
    @Test
    public void batchedReorder_shouldJudgeTheChildrensQueuedPositions() {
        assertReorderedAsWhenAppliedFirst(this::setUp, () -> { // the left column becomes a row, in another order
            place(boxes[0].getId(), 280, 40);
            place(boxes[1].getId(), 20, 40);
            place(boxes[2].getId(), 150, 40);
        });
    }

    @Test
    public void batchedReorder_shouldJudgeAGroupsQueuedPosition() {
        assertReorderedAsWhenAppliedFirst(() -> {
            fixture = new AccessorViewFixture();
            IDiagramModelGroup column = fixture.group("Column", 0, 0, 200, 260, null);
            IDiagramModelGroup row = fixture.group("Row", 130, -600, 420, 140, null); // above: no lines cross
            for (int i = 0; i < 2; i++) {
                fixture.connect(fixture.box("C" + i, 10, 40 + i * 130, 120, 55, column),
                        fixture.box("R" + i, 10 + i * 260, 40, 120, 55, row));
            }
        }, () -> place("vo-Row", 130, 500));
    }

    @Test
    public void batchedReorder_withNothingQueued_shouldReorderAsOutsideABatch() {
        for (String arrangement : new String[] {null, "column", "grid"}) {
            restart(this::setUp);
            List<Object> outside = facts(reorder(arrangement));
            Map<String, String> landed = fixture.boxes();

            restart(this::setUp);
            fixture.dispatcher.beginBatch(SESSION, "reorder");
            assertEquals(arrangement, outside, facts(reorder(arrangement)));
            fixture.dispatcher.endBatch(SESSION, true);
            assertEquals(arrangement, landed, fixture.boxes());
        }
    }

    private void assertReorderedAsWhenAppliedFirst(Runnable view, Runnable move) {
        for (String arrangement : new String[] {null, "column", "grid"}) {
            restart(view);
            List<Object> stored = facts(reorder(arrangement));

            restart(view);
            move.run();
            List<Object> applied = facts(reorder(arrangement));
            Map<String, String> landed = fixture.boxes();
            assertNotEquals(arrangement + ": fixture: the move changes the outcome", stored, applied);

            restart(view);
            fixture.dispatcher.beginBatch(SESSION, "move and reorder");
            move.run();
            List<Object> queued = facts(reorder(arrangement));
            fixture.dispatcher.endBatch(SESSION, true);

            assertEquals(arrangement, applied, queued);
            assertEquals(arrangement, landed, fixture.boxes());
        }
    }

    /** What the reply says was decided: the crossings before and after, and each group's order and arrangement. */
    private static List<Object> facts(OptimizeGroupOrderResultDto reply) {
        return List.of(reply.crossingsBefore(), reply.crossingsAfter(), reply.groupsOptimized(),
                reply.elementsReordered(), reply.groupDetails());
    }

    private void restart(Runnable view) {
        tearDown();
        view.run();
    }

    private void place(String id, int x, int y) {
        fixture.accessor.updateViewObject(SESSION, id, x, y, null, null, null, null, null, null, null, null, null, null,
                null);
    }

    private OptimizeGroupOrderResultDto reorder() {
        return reorder("column");
    }

    private OptimizeGroupOrderResultDto reorder(String arrangement) {
        return fixture.accessor.optimizeGroupOrder(SESSION, fixture.viewId(), arrangement, null, null, null, null,
                false, null, null).entity();
    }

    private IDiagramModelNote note(String name, IDiagramModelContainer parent, IDiagramModelObject target, int dx,
            int dy) {
        IDiagramModelNote note = fixture.factory.createDiagramModelNote();
        note.setId("vo-" + name);
        note.setContent(name);
        note.setBounds(1700, 40, 100, 60);
        (parent == null ? fixture.view : parent).getChildren().add(note);
        if (target != null) {
            note.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, target.getId());
            note.getFeatures().putString(AnchorResolver.ANCHOR_EDGE_FEATURE, "right");
            note.getFeatures().putString(AnchorResolver.ANCHOR_DX_FEATURE, String.valueOf(dx));
            note.getFeatures().putString(AnchorResolver.ANCHOR_DY_FEATURE, String.valueOf(dy));
            int[] place = rightOf(target, dx, dy);
            note.setBounds(place[0], place[1], place[2], place[3]);
        }
        return note;
    }

    private static int[] rightOf(IDiagramModelObject target, int dx, int dy) {
        IBounds t = target.getBounds();
        return new int[] {t.getX() + t.getWidth() + dx, t.getY() + dy, 100, 60};
    }

    private static int[] rect(IDiagramModelObject object) {
        IBounds b = object.getBounds();
        return new int[] {b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }
}

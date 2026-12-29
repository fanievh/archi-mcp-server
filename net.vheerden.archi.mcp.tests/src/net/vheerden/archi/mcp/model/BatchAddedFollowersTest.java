package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.BulkOperation;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.ViewPositionSpec;

/**
 * An object added and anchored in an open batch follows its target when a later operation of that batch
 * moves the target, although neither the object nor its anchor is in the model until the commit. Only the
 * operations that move an existing follower are covered.
 *
 * <p>Display lane: a note is fitted to its text and the layouts measure labels.</p>
 */
public class BatchAddedFollowersTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final int DX = 30;
    private static final int DY = 10;

    private AccessorViewFixture fixture;
    private IDiagramModelGroup first;
    private IDiagramModelGroup second;
    private IDiagramModelArchimateObject a;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        first = fixture.group("First", 700, 300, 600, 400, null);
        second = fixture.group("Second", 90, 900, 300, 200, null);
        a = fixture.box("A", 90, 70, 120, 55, first);
        fixture.connect(a, fixture.box("B", 90, 70, 120, 55, second));
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void moveOfTheTarget_shouldTakeTheAddedNoteAlong_andReportIt() {
        Map<String, String> before = fixture.boxes();
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        List<MovedViewObjectDto> moved = move(first.getId(), 40, 60);
        commit();

        assertBeside(note, first.getId());
        assertReported(moved, note);
        fixture.stack.undo();
        assertEquals("the batch is one undo entry", before, fixture.boxes());
    }

    /** The view does not hold the follower yet, so its name comes from the object the batch adds. */
    @Test
    public void aNamedFollowerTheBatchAdds_shouldBeReportedByItsName_andANamelessOneByItsId() {
        begin();
        String group = fixture.accessor.addGroupToView(SESSION, fixture.viewId(), "Follower", 1500, 100, 200, 100,
                null, null, null).entity().viewObjectId();
        String note = addNote(null);
        anchor(group, first.getId());
        anchor(note, first.getId());
        Map<String, String> names = move(first.getId(), 40, 60).stream()
                .collect(Collectors.toMap(MovedViewObjectDto::viewObjectId, MovedViewObjectDto::name));
        commit();

        assertEquals(Map.of(group, "Follower", note, note), names);
    }

    @Test
    public void bulkMutate_shouldTakeTheAddedNoteAlong() {
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        fixture.accessor.executeBulk(SESSION, List.of(new BulkOperation("update-view-object",
                Map.of("viewObjectId", first.getId(), "x", 40, "y", 60))), "move", false);
        commit();

        assertEquals("fixture: the target moved", 40, first.getBounds().getX());
        assertBeside(note, first.getId());
    }

    @Test
    public void optimizeGroupOrder_shouldTakeTheAddedNoteAlong() {
        crossTheLines();
        String was = Arrays.toString(rect(a));
        begin();
        String note = addNote(first.getId());
        anchor(note, a.getId());
        List<MovedViewObjectDto> moved = reorder();
        commit();

        assertNotEquals("fixture: the target moved", was, Arrays.toString(rect(a)));
        assertBeside(note, a.getId());
        assertReported(moved, note);
    }

    /**
     * The note is queued exactly where the pass ends up wanting it, but its anchor's own command takes it to
     * where the target stands at that point of the batch, so the pass has to move it all the same.
     */
    @Test
    public void optimizeGroupOrder_shouldMoveTheNote_evenWhenItsQueuedRectangleIsAlreadyBesideTheTarget() {
        crossTheLines();
        int[] before = rect(a);
        reorder();
        int[] after = rect(a);
        assertNotEquals("fixture: the target moved", before[1], after[1]);
        tearDown();
        setUp();
        crossTheLines();

        begin();
        String note = fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Note", null, null,
                after[0] + after[2] + DX, after[1] + DY, 100, 60, first.getId(), null, null).entity().viewObjectId();
        anchor(note, a.getId());
        reorder();
        commit();

        assertArrayEquals("fixture: the target landed as before", after, rect(a));
        assertBeside(note, a.getId());
    }

    @Test
    public void moveOfANestedTarget_shouldTakeTheNoteAddedBesideItAlong() {
        begin();
        String note = addNote(first.getId());
        anchor(note, a.getId());
        move(a.getId(), 20, 200);
        commit();

        assertBeside(note, a.getId());
    }

    @Test
    public void moveOfATargetTheBatchAdded_shouldTakeItsFollowersAlong() {
        String live = existingNote();
        begin();
        String target = fixture.accessor.addGroupToView(SESSION, fixture.viewId(), "Added", 1500, 100, 200, 100,
                null, null, null).entity().viewObjectId();
        String note = addNote(null);
        anchor(note, target);
        anchor(live, target);
        List<MovedViewObjectDto> moved = move(target, 1700, 700);
        commit();

        assertBeside(note, target);
        assertBeside(live, target);
        assertReported(moved, live, note);
    }

    @Test
    public void moveInsideAGroupTheBatchAdded_shouldTakeTheNoteAlong() {
        begin();
        String group = fixture.accessor.addGroupToView(SESSION, fixture.viewId(), "Added", 1500, 100, 900, 700,
                null, null, null).entity().viewObjectId();
        String target = fixture.accessor.addGroupToView(SESSION, fixture.viewId(), "Inner", 20, 40, 200, 100,
                group, null, null).entity().viewObjectId();
        String note = addNote(group);
        anchor(note, target);
        move(target, 60, 300);
        commit();

        assertBeside(note, target);
    }

    @Test
    public void applyPositions_shouldTakeTheAddedNoteAlong() {
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        fixture.accessor.applyViewLayout(SESSION, fixture.viewId(),
                List.of(new ViewPositionSpec(first.getId(), 40, 60, null, null)), null, "place");
        commit();

        assertBeside(note, first.getId());
    }

    @Test
    public void resizeToFit_shouldTakeTheAddedNoteAlong_andKeepItInItsGroup() {
        a.getArchimateElement().setName("Reconciles The Shared Settlement Ledger Against Every Correspondent "
                + "Account And Publishes The Differences Before The Overnight Cut Off");
        first.setBounds(700, 300, 420, 150);
        begin();
        String note = addNote(first.getId());
        anchor(note, a.getId());
        List<MovedViewObjectDto> moved = fixture.accessor.resizeElementsToFit(SESSION, fixture.viewId(),
                List.of(a.getId()), false).entity().movedObjects();
        commit();

        assertBeside(note, a.getId());
        assertReported(moved, note);
        IBounds landed = object(note).getBounds();
        assertTrue("the group holds the note where it landed",
                first.getBounds().getWidth() >= landed.getX() + landed.getWidth()
                        && first.getBounds().getHeight() >= landed.getY() + landed.getHeight());
    }

    @Test
    public void layout_shouldTakeTheAddedNoteAlong() {
        for (String mode : new String[] {"grouped", "auto"}) {
            assertLaidOut(mode, () -> fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), mode, "DOWN",
                    40, null, null, null).entity().movedObjects());
        }
    }

    private void assertLaidOut(String mode, Supplier<List<MovedViewObjectDto>> layout) {
        tearDown();
        setUp();
        String was = Arrays.toString(rect(first));
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        String outer = addNote(null);
        anchor(outer, note);
        List<MovedViewObjectDto> moved = layout.get();
        commit();

        assertNotEquals(mode + ": the layout must move the target", was, Arrays.toString(rect(first)));
        assertBeside(note, first.getId());
        assertTrue(mode + ": the reply names it", moved.stream().anyMatch(m -> m.viewObjectId().equals(note)));
        if ("grouped".equals(mode)) {
            assertBeside(outer, note);
        }
    }

    /** The anchor's own command settles the note when it runs, so its queued rectangle is not where it stands. */
    @Test
    public void moveBackToWhereTheTargetWas_shouldStillLeaveTheNoteBesideIt() {
        begin();
        String note = addNote(null);
        move(first.getId(), 40, 60);
        anchor(note, first.getId());
        move(first.getId(), 700, 300);
        commit();

        assertBeside(note, first.getId());
    }

    @Test
    public void noteTheBatchTakesOffAgain_shouldNotBeMoved() {
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        fixture.accessor.clearView(SESSION, fixture.viewId());
        List<MovedViewObjectDto> moved = move(first.getId(), 40, 60);

        assertTrue(String.valueOf(moved), moved == null || moved.isEmpty());
        fixture.dispatcher.endBatch(SESSION, false);
    }

    @Test
    public void noteWhoseAnchorTheBatchClearsAgain_shouldStay() {
        begin();
        String note = addNote(null);
        anchor(note, first.getId());
        fixture.accessor.updateViewObject(SESSION, note, 5, 6, null, null, null, null, null, null, "", null, null,
                null, null);
        move(first.getId(), 40, 60);
        commit();

        assertEquals(5, object(note).getBounds().getX());
        assertEquals(6, object(note).getBounds().getY());
    }

    // ---- helpers --------------------------------------------------------------------------------------

    /** Gives each group a second box, connected so that the lines cross until the first group is reordered. */
    private void crossTheLines() {
        for (int i = 0; i < 2; i++) {
            fixture.connect(fixture.box("A" + i, 90, 150 + i * 80, 120, 55, first),
                    fixture.box("B" + i, 90, 5 - i * 60, 120, 55, second));
        }
    }

    private List<MovedViewObjectDto> reorder() {
        return fixture.accessor.optimizeGroupOrder(SESSION, fixture.viewId(), "column", null, null, null, null,
                false, null, null).entity().movedObjects();
    }

    private void begin() {
        fixture.dispatcher.beginBatch(SESSION, "added followers");
    }

    private void commit() {
        fixture.dispatcher.endBatch(SESSION, true);
    }

    private String addNote(String parent) {
        return fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Note", null, null, 5, 45, 100, 60, parent,
                null, null).entity().viewObjectId();
    }

    private String existingNote() {
        var note = fixture.factory.createDiagramModelNote();
        note.setId("vo-live-note");
        note.setContent("Live");
        note.setBounds(5, 5, 100, 60);
        fixture.view.getChildren().add(note);
        return note.getId();
    }

    private void anchor(String object, String target) {
        fixture.accessor.updateViewObject(SESSION, object, null, null, null, null, null, null, null, null, target,
                "right", DX, DY, null);
    }

    private List<MovedViewObjectDto> move(String object, int x, int y) {
        return fixture.accessor.updateViewObject(SESSION, object, x, y, null, null, null, null, null, null)
                .entity().movedObjects();
    }

    private void assertBeside(String follower, String target) {
        IBounds t = object(target).getBounds();
        IBounds f = object(follower).getBounds();
        assertEquals("beside its target", (t.getX() + t.getWidth() + DX) + "," + (t.getY() + DY),
                f.getX() + "," + f.getY());
    }

    private void assertReported(List<MovedViewObjectDto> moved, String... followers) {
        assertEquals(Arrays.stream(followers).sorted().toList(),
                moved.stream().map(MovedViewObjectDto::viewObjectId).sorted().toList());
        for (MovedViewObjectDto row : moved) {
            assertArrayEquals("reported where it lands", rect(object(row.viewObjectId())),
                    new int[] {row.newX(), row.newY(), row.newWidth(), row.newHeight()});
        }
    }

    private IDiagramModelObject object(String id) {
        IDiagramModelObject found = find(fixture.view, id);
        assertTrue("on the view: " + id, found != null);
        return found;
    }

    private static IDiagramModelObject find(IDiagramModelContainer container, String id) {
        for (IDiagramModelObject child : container.getChildren()) {
            IDiagramModelObject found = child.getId().equals(id) ? child
                    : child instanceof IDiagramModelContainer nested ? find(nested, id) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static int[] rect(IDiagramModelObject object) {
        IBounds b = object.getBounds();
        return new int[] {b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }
}

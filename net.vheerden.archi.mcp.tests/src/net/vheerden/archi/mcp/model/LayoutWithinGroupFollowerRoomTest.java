package net.vheerden.archi.mcp.model;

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

import net.vheerden.archi.mcp.response.dto.LayoutWithinGroupResultDto;

/**
 * {@code layout-within-group} fits a group around what is anchored to the objects it arranges, with the same
 * padding as around the objects themselves: the group, each group nested in it, and the groups around it.
 *
 * <p>Display lane: a batched note measures its text.</p>
 */
public class LayoutWithinGroupFollowerRoomTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final int PADDING = 10;

    private AccessorViewFixture fixture;
    private IDiagramModelGroup group;
    private IDiagramModelArchimateObject last;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        group = fixture.group("Group", 300, 200, 700, 400, null);
        for (int i = 0; i < 3; i++) {
            last = fixture.box("Box" + i, 300 - i * 20, 200 - i * 60, 120, 55, group);
        }
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    private void restart() {
        tearDown();
        setUp();
    }

    @Test
    public void notesRightAndBelow_shouldEndInsideTheGroup_andASecondCallShouldChangeNothing() {
        for (String arrangement : new String[] {"row", "column", "grid"}) {
            restart();
            IDiagramModelNote right = note("Right", group, last, "right", 30, 5);
            IDiagramModelNote below = note("Below", group, last, "below", 0, 25);
            Map<String, String> before = fixture.boxes();

            LayoutWithinGroupResultDto reply = layout(group, arrangement, true, false, false);

            assertEquals(arrangement, "30,5", AccessorViewFixture.offset(right, last));
            assertEquals(arrangement, bottom(last) + 25, below.getBounds().getY());
            assertFits(arrangement, group);
            assertEquals(arrangement, group.getBounds().getWidth(), (int) reply.newGroupWidth());
            assertEquals(arrangement, group.getBounds().getHeight(), (int) reply.newGroupHeight());
            assertFalse(arrangement, reply.overflow());

            Map<String, String> after = fixture.boxes();
            layout(group, arrangement, true, false, false);
            assertEquals(arrangement + ": the same call again changes nothing", after, fixture.boxes());
            fixture.stack.undo();
            fixture.stack.undo();
            assertEquals(arrangement + ": one undo each", before, fixture.boxes());
            assertFalse(arrangement, fixture.stack.canUndo());
        }
    }

    /** Room for a note must not read, on the next call, as room for one more column. */
    @Test
    public void aGridWhoseColumnsFollowTheWidth_shouldKeepThemOnTheNextCall() {
        for (int width : new int[] {300, 340, 500, 700}) {
            restart();
            for (int i = 3; i < 7; i++) {
                last = fixture.box("Box" + i, 20, 300, 120, 55, group);
            }
            group.setBounds(300, 200, width, 400);
            note("Right", group, last, "right", 400, 5);
            LayoutWithinGroupResultDto first = layout(group, "grid", true, false, false);
            Map<String, String> after = fixture.boxes();
            LayoutWithinGroupResultDto second = layout(group, "grid", true, false, false);
            assertEquals("width " + width, first.columnsUsed(), second.columnsUsed());
            assertEquals("width " + width, after, fixture.boxes());
        }
    }

    @Test
    public void nestedGroups_shouldEachHoldTheirNotes_andWithoutAutoResizeTheNestedOnesStillDo() {
        for (String arrangement : new String[] {"row", "column", "grid"}) {
            for (boolean autoResize : new boolean[] {true, false}) {
                String context = arrangement + ", autoResize " + autoResize;
                restart();
                IDiagramModelGroup inner = fixture.group("Inner", 400, 300, 200, 150, group);
                IDiagramModelArchimateObject deep = fixture.box("Deep", 40, 80, 120, 55, inner);
                note("OnDeep", inner, deep, "right", 30, 5);
                note("UnderDeep", inner, deep, "below", 0, 25);
                note("OnInner", group, inner, "right", 30, 5);
                Map<String, String> before = fixture.boxes();

                LayoutWithinGroupResultDto reply = layout(group, arrangement, autoResize, false, true);

                assertFits(context, inner);
                if (autoResize) {
                    assertFits(context, group);
                } else {
                    assertEquals(context, "700x400", size(group));
                }
                assertEquals(context, size(inner), reply.nestedContainersFitted().get(0).newWidth() + "x"
                        + reply.nestedContainersFitted().get(0).newHeight());
                Map<String, String> after = fixture.boxes();
                layout(group, arrangement, autoResize, false, true);
                assertEquals(context, after, fixture.boxes());
                fixture.stack.undo();
                fixture.stack.undo();
                assertEquals(context, before, fixture.boxes());
            }
        }
    }

    /** What overflows is the arranged children, as it was: a note outside the group is not one. */
    @Test
    public void overflow_shouldStillSpeakOfTheChildrenOnly() {
        for (boolean recursiveChildren : new boolean[] {false, true}) {
            restart();
            note("Right", group, last, "right", 2000, 5);
            assertFalse("" + recursiveChildren, layout(group, "row", false, false, recursiveChildren).overflow());
            assertEquals("700x400", size(group));
        }
    }

    @Test
    public void theGroupsAroundIt_shouldHoldWhatIsAnchoredToTheGroupThatGrew() {
        for (boolean recursiveChildren : new boolean[] {false, true}) {
            restart();
            IDiagramModelGroup outermost = fixture.group("Outermost", 1500, 40, 260, 260, null);
            IDiagramModelGroup outer = fixture.group("Outer", 10, 30, 200, 200, outermost);
            IDiagramModelGroup inner = fixture.group("Inner", 10, 30, 140, 100, outer);
            for (int i = 0; i < 3; i++) {
                fixture.box("Deep" + i, 10, 30, 120, 90, inner);
            }
            note("OnInner", outer, inner, "right", 30, 5);
            note("UnderInner", outer, inner, "below", 0, 25);
            note("OnOuter", outermost, outer, "right", 30, 5);
            Map<String, String> before = fixture.boxes();

            LayoutWithinGroupResultDto reply = layout(inner, "column", true, true, recursiveChildren);

            assertEquals(2, reply.ancestorsResized());
            for (IDiagramModelGroup each : List.of(inner, outer, outermost)) {
                assertHoldsEverything(each);
            }
            Map<String, String> after = fixture.boxes();
            layout(inner, "column", true, true, recursiveChildren);
            assertEquals(after, fixture.boxes());
            fixture.stack.undo();
            fixture.stack.undo();
            assertEquals(before, fixture.boxes());
        }
    }

    /** The note is counted where it comes to stand, not also where it was. */
    @Test
    public void aGroupAroundOneThatShrinks_shouldFitTheNoteWhereItLands() {
        for (boolean recursiveChildren : new boolean[] {false, true}) {
            restart();
            IDiagramModelGroup outer = fixture.group("Outer", 1500, 40, 1200, 1000, null);
            IDiagramModelGroup inner = fixture.group("Inner", 10, 34, 900, 800, outer);
            fixture.box("Deep", 10, 34, 120, 55, inner);
            IDiagramModelNote right = note("OnInner", outer, inner, "right", 30, 5);
            note("UnderInner", outer, inner, "below", 0, 25);

            layout(inner, "column", true, true, recursiveChildren);

            assertTrue("fixture: the inner group shrank: " + size(inner), inner.getBounds().getWidth() < 900);
            assertEquals("30,5", AccessorViewFixture.offset(right, inner));
            assertFits("recursiveChildren " + recursiveChildren, outer);
            Map<String, String> after = fixture.boxes();
            layout(inner, "column", true, true, recursiveChildren);
            assertEquals("the same call again changes nothing", after, fixture.boxes());
        }
    }

    @Test
    public void aNoteOnANote_shouldBeHeldToo_andTwoAnchoredToEachOtherShouldNotBe() {
        IDiagramModelNote outer = note("Outer", group, null, null, 0, 0);
        IDiagramModelNote inner = note("Inner", group, last, "right", 30, 5);
        anchor(outer, inner, "right", 40, 5);
        IDiagramModelNote one = note("One", group, null, null, 0, 0);
        IDiagramModelNote two = note("Two", group, one, "right", 3000, 5);
        anchor(one, two, "right", 10, 5);

        layout(group, "row", true, false, false);

        assertEquals("40,5", AccessorViewFixture.offset(outer, inner));
        assertEquals(right(outer) + PADDING, group.getBounds().getWidth());
    }

    /** An object beside the arranged ones that nothing anchors is no reason to grow, as before. */
    @Test
    public void aNoteNothingAnchors_shouldNotCount() {
        layout(group, "row", true, false, false);
        String fitted = size(group);
        restart();
        note("Free", group, null, null, 0, 0);
        layout(group, "row", true, false, false);
        assertEquals(fitted, size(group));
    }

    /** Groups grow right and down only: what is arranged keeps the usual padding. */
    @Test
    public void aNotePastTheLeftOrTopEdge_shouldNotShiftTheChildren() {
        layout(group, "row", true, false, false);
        Map<String, String> plain = fixture.boxes();
        for (String edge : new String[] {"left", "above"}) {
            restart();
            IDiagramModelNote note = note("Note", group, (IDiagramModelObject) group.getChildren().get(0), edge, 0, 40);
            layout(group, "row", true, false, false);
            Map<String, String> now = fixture.boxes();
            for (int i = 0; i < 3; i++) {
                assertEquals(edge, plain.get("vo-Box" + i), now.get("vo-Box" + i));
            }
            assertTrue(edge, note.getBounds().getX() < 0 || note.getBounds().getY() < 0);
        }
    }

    /** In a batch the note, its anchor or its size can be queued only; the group is sized for them. */
    @Test
    public void inABatch_shouldHoldANoteTheBatchAdded_andOneItReSized() {
        IDiagramModelNote live = note("Live", group, null, null, 0, 0);
        fixture.dispatcher.beginBatch(SESSION, "added");
        String added = fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Added", null, null, 5, 45, 100, 60,
                group.getId(), null, null).entity().viewObjectId();
        update(added, null, null, "right");
        update(live.getId(), 420, 310, "below");
        layout(group, "row", true, false, false);
        fixture.dispatcher.endBatch(SESSION, true);

        assertEquals("420x310", size(live));
        assertHoldsEverything(group);
    }

    @Test
    public void underApproval_shouldGrowTheGroupInTheOneStep() throws Exception {
        note("Right", group, last, "right", 30, 5);
        note("Below", group, last, "below", 0, 25);
        Map<String, String> before = fixture.boxes();
        fixture.dispatcher.setApprovalModeProvider(() -> true);
        MutationResult<?> card = fixture.accessor.layoutWithinGroup(SESSION, fixture.viewId(), group.getId(), "row",
                null, null, null, null, true, false, null, false, false);
        assertEquals(before, fixture.boxes());
        fixture.dispatcher.approveProposal(SESSION, card.proposalContext().proposalId());
        assertFits("approved", group);
        assertNotEquals(before, fixture.boxes());
        fixture.stack.undo();
        assertEquals(before, fixture.boxes());
    }

    private void update(String id, Integer width, Integer height, String edge) {
        fixture.accessor.updateViewObject(SESSION, id, null, null, width, height, null, null, null, null, last.getId(),
                edge, 30, 25, null);
    }

    private LayoutWithinGroupResultDto layout(IDiagramModelGroup container, String arrangement, boolean autoResize,
            boolean recursive, boolean recursiveChildren) {
        return fixture.accessor.layoutWithinGroup(SESSION, fixture.viewId(), container.getId(), arrangement, null,
                null, null, null, autoResize, false, null, recursive, recursiveChildren).entity();
    }

    private IDiagramModelNote note(String name, IDiagramModelContainer parent, IDiagramModelObject target, String edge,
            int dx, int dy) {
        IDiagramModelNote note = fixture.note(name, parent, null, 0, 0);
        if (target != null) {
            anchor(note, target, edge, dx, dy);
        }
        return note;
    }

    private void anchor(IDiagramModelObject follower, IDiagramModelObject target, String edge, int dx, int dy) {
        fixture.anchor(follower, target, dx, dy);
        follower.getFeatures().putString(AnchorResolver.ANCHOR_EDGE_FEATURE, edge);
        IBounds t = target.getBounds();
        IBounds f = follower.getBounds();
        int[] at = AnchorResolver.resolveByEdge(edge, t.getX(), t.getY(), t.getWidth(), t.getHeight(), f.getWidth(),
                f.getHeight(), dx, dy);
        follower.setBounds(at[0], at[1], f.getWidth(), f.getHeight());
    }

    /** The group ends exactly the padding past whatever in it reaches furthest right, and furthest down. */
    private void assertFits(String context, IDiagramModelGroup container) {
        int right = container.getChildren().stream().mapToInt(LayoutWithinGroupFollowerRoomTest::right).max()
                .getAsInt();
        int bottom = container.getChildren().stream().mapToInt(LayoutWithinGroupFollowerRoomTest::bottom).max()
                .getAsInt();
        assertEquals(context + ": " + fixture.boxes(), (right + PADDING) + "x" + (bottom + PADDING), size(container));
    }

    private void assertHoldsEverything(IDiagramModelGroup container) {
        for (IDiagramModelObject child : container.getChildren()) {
            assertTrue(container.getName() + " holds " + child.getName() + ": " + fixture.boxes(),
                    right(child) + PADDING <= container.getBounds().getWidth()
                            && bottom(child) + PADDING <= container.getBounds().getHeight());
        }
    }

    private static int right(IDiagramModelObject object) {
        return object.getBounds().getX() + object.getBounds().getWidth();
    }

    private static int bottom(IDiagramModelObject object) {
        return object.getBounds().getY() + object.getBounds().getHeight();
    }

    private static String size(IDiagramModelObject object) {
        return object.getBounds().getWidth() + "x" + object.getBounds().getHeight();
    }
}

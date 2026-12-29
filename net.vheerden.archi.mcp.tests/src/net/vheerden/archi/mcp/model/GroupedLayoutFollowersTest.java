package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.AutoLayoutAndRouteResultDto;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;

/**
 * A grouped layout takes with it what is anchored to the groups and boxes it moves: each follower ends
 * at its anchored place, is moved by one command, is named in {@code movedObjects}, and is restored by
 * the same undo as the layout.
 *
 * <p>Display lane: the layout sizes elements by their text.</p>
 */
public class GroupedLayoutFollowersTest {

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

    @Test
    public void groupedLayout_shouldKeepEachFollowerBesideItsTarget_andMoveItOnce() {
        for (String target : new String[] {null, "good", "excellent"}) {
            tearDown();
            setUp();
            IDiagramModelGroup first = fixture.group("First", 700, 300, 300, 200, null);
            IDiagramModelGroup second = fixture.group("Second", 90, 900, 300, 200, null);
            IDiagramModelArchimateObject a = fixture.box("A", 90, 70, 120, 55, first);
            fixture.connect(a, fixture.box("B", 90, 70, 120, 55, second));
            IDiagramModelNote onGroup = note("OnGroup", null, first, "right", 30, 10);
            IDiagramModelNote onBox = note("OnBox", first, a, "right", 400, 5);
            IDiagramModelNote free = note("Free", null, null, null, 0, 0);
            Map<String, String> before = fixture.boxes();

            AutoLayoutAndRouteResultDto reply = layout(target);

            String context = "target " + target;
            assertNotEquals(context + ": the layout must move the group", before.get(first.getId()),
                    fixture.boxes().get(first.getId()));
            assertArrayEquals(context, rightOf(first, 30, 10, onGroup), rect(onGroup));
            assertArrayEquals(context + ": beside its box even outside the group", rightOf(a, 400, 5, onBox), rect(onBox));
            assertEquals(context + ": the note nothing anchors stays", before.get(free.getId()),
                    fixture.boxes().get(free.getId()));
            assertEquals(context, 1, placementsOf(onGroup));
            assertEquals(context, 1, placementsOf(onBox));
            assertEquals(context, 0, placementsOf(free));
            assertReported(context, reply, onGroup, onBox);

            fixture.stack.undo();
            assertEquals(context + ": one undo restores the view", before, fixture.boxes());
            fixture.stack.redo();
            assertArrayEquals(context + ": redo", rightOf(first, 30, 10, onGroup), rect(onGroup));
        }
    }

    /**
     * A reorder makes First taller, which pushes everything below its old bottom edge: Second with its
     * note, and the note of a box standing beside First, which itself stays put.
     */
    @Test
    public void groupReorder_shouldLeaveEachFollowerAtItsAnchoredPlace_whenAGrownGroupPushesIt() {
        for (String target : new String[] {null, "good"}) {
            tearDown();
            setUp();
            IDiagramModelGroup first = fixture.group("First", 20, 20, 420, 440, null);
            IDiagramModelGroup second = fixture.group("Second", 20, 600, 420, 240, null);
            List<IDiagramModelArchimateObject> top = new ArrayList<>();
            List<IDiagramModelArchimateObject> bottom = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                top.add(fixture.box("F" + i, 10 + i % 2 * 135, 40 + i / 2 * 300, 120, i == 0 ? 280 : 55, first));
                bottom.add(fixture.box("S" + i, 10 + i % 2 * 135, 40 + i / 2 * 80, 120, 55, second));
            }
            for (int i = 0; i < 4; i++) {
                fixture.connect(top.get(i), bottom.get(3 - i));
            }
            IDiagramModelArchimateObject beside = fixture.box("Beside", 1200, 20, 120, 55, null);
            IDiagramModelNote pushed = note("Pushed", null, beside, "below", 0, 1500);
            IDiagramModelNote onSecond = note("OnSecond", null, second, "right", 25, 0);
            IDiagramModelNote onTall = note("OnTall", first, top.get(0), "right", 500, 0);
            Map<String, String> before = fixture.boxes();
            pushed.getFeatures().remove(AnchorResolver.ANCHOR_TARGET_FEATURE);
            AutoLayoutAndRouteResultDto unanchored = layout(target);
            assertNotEquals("fixture: unanchored, the note is pushed", before.get(pushed.getId()),
                    fixture.boxes().get(pushed.getId()));
            fixture.stack.undo();
            anchor(pushed, beside, "below", 0, 1500);

            AutoLayoutAndRouteResultDto reply = layout(target);

            String context = "target " + target;
            assertEquals(context + ": the note put back is not counted as repositioned",
                    unanchored.elementsRepositioned() - 1, reply.elementsRepositioned());
            assertTrue(context + ": the reorder this is about happened",
                    top.get(0).getBounds().getY() > top.get(3).getBounds().getY());
            assertEquals(context + ": its target did not move", before.get(beside.getId()),
                    fixture.boxes().get(beside.getId()));
            assertEquals(context + ": so the pushed note is where it started", before.get(pushed.getId()),
                    fixture.boxes().get(pushed.getId()));
            assertArrayEquals(context, rightOf(second, 25, 0, onSecond), rect(onSecond));
            assertArrayEquals(context, rightOf(top.get(0), 500, 0, onTall), rect(onTall));
            assertEquals(context, 1, placementsOf(onSecond));
            assertEquals(context, 1, placementsOf(onTall));
            assertReported(context, reply, onSecond, onTall);

            fixture.stack.undo();
            assertEquals(context + ": one undo restores the view", before, fixture.boxes());
        }
    }

    /** An object the layout arranges itself stays where it was arranged, whatever it is anchored to. */
    @Test
    public void groupedLayout_shouldArrangeAGroupItLaysOut_ratherThanFollowItsAnchor() {
        IDiagramModelGroup first = fixture.group("First", 700, 300, 300, 200, null);
        IDiagramModelGroup second = fixture.group("Second", 90, 900, 300, 200, null);
        fixture.connect(fixture.box("A", 90, 70, 120, 55, first), fixture.box("B", 90, 70, 120, 55, second));
        layout(null);
        int[] arranged = rect(second);
        fixture.stack.undo();
        anchor(second, first, "right", 1000, 0);

        AutoLayoutAndRouteResultDto reply = layout(null);

        assertArrayEquals(arranged, rect(second));
        assertReported("no follower", reply);
    }

    /** The outer note comes first on the view, so it is reached before the note it depends on. */
    @Test
    public void groupedLayout_shouldMoveANoteAnchoredToAFollower_afterThatFollower() {
        IDiagramModelNote outer = note("Outer", null, null, null, 0, 0);
        IDiagramModelGroup first = twoGroups();
        IDiagramModelNote inner = note("Inner", null, first, "right", 30, 10);
        anchor(outer, inner, "right", 15, 5);
        Map<String, String> before = fixture.boxes();

        AutoLayoutAndRouteResultDto reply = layout(null);

        assertArrayEquals(rightOf(first, 30, 10, inner), rect(inner));
        assertArrayEquals(rightOf(inner, 15, 5, outer), rect(outer));
        assertReported("a chain", reply, inner, outer);
        fixture.stack.undo();
        assertEquals(before, fixture.boxes());
    }

    // ---- inside an open batch, where the anchor or the size is still queued -----------------------------

    @Test
    public void batchedLayout_shouldFollowAQueuedAnchor() {
        IDiagramModelGroup first = twoGroups();
        IDiagramModelNote note = note("Note", null, null, null, 0, 0);

        inBatch(() -> update(note, null, first.getId(), "right", 30, 10));

        assertArrayEquals(rightOf(first, 30, 10, note), rect(note));
    }

    @Test
    public void batchedLayout_shouldLeaveANoteWhoseAnchorIsQueuedToBeCleared() {
        IDiagramModelGroup first = twoGroups();
        IDiagramModelNote note = note("Note", null, first, "right", 30, 10);
        int[] before = rect(note);

        inBatch(() -> update(note, null, "", null, null, null));

        assertArrayEquals(before, rect(note));
    }

    @Test
    public void batchedLayout_shouldKeepAFollowersQueuedSize() {
        IDiagramModelGroup first = twoGroups();
        IDiagramModelNote note = note("Note", null, first, "right", 30, 10);

        inBatch(() -> update(note, 180, null, null, null, null));

        IBounds t = first.getBounds();
        assertArrayEquals(new int[] {t.getX() + t.getWidth() + 30, t.getY() + 10, 180, 60}, rect(note));
    }

    // ---- the flat layout --------------------------------------------------------------------------------

    @Test
    public void flatLayout_shouldReportExactlyTheAnchoredNote() {
        for (String target : new String[] {null, "good"}) {
            tearDown();
            setUp();
            IDiagramModelArchimateObject a = fixture.box("A", 700, 500, 120, 55, null);
            fixture.connect(a, fixture.box("B", 90, 900, 120, 55, null));
            IDiagramModelNote anchored = note("Anchored", null, a, "right", 30, 10);
            note("Free", null, null, null, 0, 0);
            int[] before = rect(a);

            AutoLayoutAndRouteResultDto reply = layout("auto", target);

            String context = "target " + target;
            assertNotEquals(context + ": the layout must move the target", Arrays.toString(before),
                    Arrays.toString(rect(a)));
            assertArrayEquals(context, rightOf(a, 30, 10, anchored), rect(anchored));
            assertReported(context, reply, anchored);
        }
    }

    /** Two connected groups that a grouped layout moves; answers the first. */
    private IDiagramModelGroup twoGroups() {
        IDiagramModelGroup first = fixture.group("First", 700, 300, 300, 200, null);
        IDiagramModelGroup second = fixture.group("Second", 90, 900, 300, 200, null);
        fixture.connect(fixture.box("A", 90, 70, 120, 55, first), fixture.box("B", 90, 70, 120, 55, second));
        return first;
    }

    /** Queues {@code change} and then the layout, checks that neither has run, and commits. */
    private void inBatch(Runnable change) {
        IDiagramModelObject first = fixture.view.getChildren().get(0);
        Map<String, String> before = fixture.boxes();
        fixture.dispatcher.beginBatch(SESSION, "followers");
        change.run();
        layout(null);
        assertEquals("nothing runs before the commit", before, fixture.boxes());
        fixture.dispatcher.endBatch(SESSION, true);
        assertNotEquals("the layout must move the group", before.get(first.getId()),
                fixture.boxes().get(first.getId()));
    }

    private void update(IDiagramModelObject object, Integer width, String target, String edge, Integer dx, Integer dy) {
        fixture.accessor.updateViewObject(SESSION, object.getId(), null, null, width, null, null, null, null, null,
                target, edge, dx, dy, null);
    }

    private AutoLayoutAndRouteResultDto layout(String target) {
        return layout("grouped", target);
    }

    private AutoLayoutAndRouteResultDto layout(String mode, String target) {
        return fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), mode, "DOWN", 40, target, null, null)
                .entity();
    }

    /** A note, standing at its anchored place when it has a target. */
    private IDiagramModelNote note(String name, IDiagramModelContainer parent, IDiagramModelObject target,
            String edge, int dx, int dy) {
        IDiagramModelNote note = fixture.factory.createDiagramModelNote();
        note.setId("vo-" + name);
        note.setContent(name);
        note.setBounds(1500, 40, 100, 60);
        (parent == null ? fixture.view : parent).getChildren().add(note);
        if (target != null) {
            anchor(note, target, edge, dx, dy);
            IBounds t = target.getBounds();
            int[] place = AnchorResolver.resolveByEdge(edge, t.getX(), t.getY(), t.getWidth(), t.getHeight(), 100, 60,
                    dx, dy);
            note.setBounds(place[0], place[1], 100, 60);
        }
        return note;
    }

    private static void anchor(IDiagramModelObject object, IDiagramModelObject target, String edge, int dx, int dy) {
        object.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, target.getId());
        object.getFeatures().putString(AnchorResolver.ANCHOR_EDGE_FEATURE, edge);
        object.getFeatures().putString(AnchorResolver.ANCHOR_DX_FEATURE, String.valueOf(dx));
        object.getFeatures().putString(AnchorResolver.ANCHOR_DY_FEATURE, String.valueOf(dy));
    }

    private static int[] rightOf(IDiagramModelObject target, int dx, int dy, IDiagramModelObject follower) {
        IBounds t = target.getBounds();
        return new int[] {t.getX() + t.getWidth() + dx, t.getY() + dy, 100, 60};
    }

    private static int[] rect(IDiagramModelObject object) {
        IBounds b = object.getBounds();
        return new int[] {b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }

    /** How many commands of the entry now on the stack place {@code object}. */
    private int placementsOf(IDiagramModelObject object) {
        return count(fixture.stack.getUndoCommand(), object);
    }

    private static int count(Command command, IDiagramModelObject object) {
        if (command instanceof CompoundCommand compound) {
            int count = 0;
            for (Object child : compound.getCommands()) {
                count += count((Command) child, object);
            }
            return count;
        }
        return command instanceof UpdateViewObjectCommand update && update.getDiagramObject() == object ? 1 : 0;
    }

    private static void assertReported(String context, AutoLayoutAndRouteResultDto reply,
            IDiagramModelObject... followers) {
        List<MovedViewObjectDto> moved = reply.movedObjects() == null ? List.of() : reply.movedObjects();
        assertEquals(context + ": movedObjects names the followers",
                Arrays.stream(followers).map(IDiagramModelObject::getId).sorted().toList(),
                moved.stream().map(MovedViewObjectDto::viewObjectId).sorted().toList());
        for (IDiagramModelObject follower : followers) {
            MovedViewObjectDto row = moved.stream().filter(m -> m.viewObjectId().equals(follower.getId())).findFirst()
                    .orElseThrow();
            assertArrayEquals(context + ": at the rectangle it lands at", rect(follower),
                    new int[] {row.newX(), row.newY(), row.newWidth(), row.newHeight()});
        }
    }
}

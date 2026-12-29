package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.AutoLayoutAndRouteResultDto;

/**
 * A size queued earlier in a batch is the size a grouped auto-layout-and-route works with later in that batch.
 * What the layout sizes itself stays its own: an element's width follows its label, and a group that holds
 * something is fitted to its contents.
 *
 * <p>Display lane: the layout sizes elements by their text.</p>
 */
public class GroupedLayoutQueuedSizeTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final String[] TARGETS = {null, "good", "excellent"};

    private AccessorViewFixture fixture;

    @After
    public void tearDown() {
        if (fixture != null) {
            fixture.dispose();
        }
    }

    @Test
    public void anElementPlacedBetweenGroups_shouldKeepTheQueuedSize_andTheGroupsShouldClearIt() {
        for (String target : TARGETS) {
            for (String direction : new String[] {"DOWN", "RIGHT"}) {
                String context = "target " + target + ", " + direction;
                Map<String, String> applied = applied(f -> between(f, true), "vo-Between", 260, 340, direction, target);
                queued(f -> between(f, true), "vo-Between", 260, 340, direction, target);

                assertSize(context, "vo-Between", 260, 340);
                assertClear(context, "vo-Between", "vo-A");
                assertClear(context, "vo-Between", "vo-B");
                assertEquals(context, applied, fixture.boxes());
            }
        }
    }

    /** The element is not one the lane takes by its type: it joins because the groups would cover it. */
    @Test
    public void anElementCoveredOnlyAtItsQueuedSize_shouldBeCleared() {
        for (String target : TARGETS) {
            String context = "target " + target;
            Consumer<AccessorViewFixture> view = f -> between(f, false);
            start(view);
            layout("DOWN", target);
            assertEquals("fixture: at its stored size nothing covers it", "60,-80 120x55",
                    fixture.boxes().get("vo-Between"));

            Map<String, String> applied = applied(view, "vo-Between", 260, 240, "DOWN", target);
            queued(view, "vo-Between", 260, 240, "DOWN", target);

            assertSize(context, "vo-Between", 260, 240);
            assertClear(context, "vo-Between", "vo-A");
            assertClear(context, "vo-Between", "vo-B");
            assertEquals(context, applied, fixture.boxes());
        }
    }

    @Test
    public void anEmptyGroup_shouldKeepTheQueuedSize_andTheOthersShouldClearIt() {
        for (String target : TARGETS) {
            for (String direction : new String[] {"DOWN", "RIGHT"}) {
                String context = "target " + target + ", " + direction;
                Consumer<AccessorViewFixture> view = f -> {
                    between(f, true);
                    f.group("Empty", 900, 900, 200, 150, null);
                };
                Map<String, String> applied = applied(view, "vo-Empty", 480, 390, direction, target);
                queued(view, "vo-Empty", 480, 390, direction, target);

                assertSize(context, "vo-Empty", 480, 390);
                assertClear(context, "vo-Empty", "vo-A");
                assertClear(context, "vo-Empty", "vo-B");
                assertEquals(context, applied, fixture.boxes());
            }
        }
    }

    @Test
    public void insideAPopulatedGroup_shouldKeepAnElementsQueuedHeight_andAnEmptyGroupsQueuedSize() {
        for (String target : TARGETS) {
            for (int extra : new int[] {0, 3}) { // a column, and a grid
                String context = "target " + target + ", extra " + extra;
                start(f -> nested(f, extra));
                layout("DOWN", target);
                int labelWidth = fixture.object("vo-InA").getBounds().getWidth();

                start(f -> nested(f, extra));
                fixture.dispatcher.beginBatch(SESSION, "resize and lay out");
                resize("vo-InA", 700, 210);
                resize("vo-Hollow", 333, 222);
                AutoLayoutAndRouteResultDto reply = layout("DOWN", target);
                fixture.dispatcher.endBatch(SESSION, true);

                assertEquals(context, 210, fixture.object("vo-InA").getBounds().getHeight());
                assertTrue(context + ": the width follows the label",
                        fixture.object("vo-InA").getBounds().getWidth() < 700 && labelWidth < 700);
                assertSize(context, "vo-Hollow", 333, 222);
                assertHolds(context, "vo-A", "vo-InA");
                assertHolds(context, "vo-A", "vo-Hollow");
                assertClear(context, "vo-InA", "vo-Hollow");
                assertTrue(context + ": it keeps its queued size, so it is not re-sized",
                        reply.resizedElements().stream().noneMatch(e -> e.viewObjectId().equals("vo-Hollow")));
                assertEquals(context, List.of(210), reply.resizedElements().stream()
                        .filter(e -> e.viewObjectId().equals("vo-InA")).map(e -> e.newHeight()).toList());
            }
        }
    }

    /** One level deeper, where the group around them is itself fitted. */
    @Test
    public void insideANestedGroup_shouldKeepTheQueuedSizes_andFitEveryGroupAroundThem() {
        for (String target : TARGETS) {
            start(f -> {
                IDiagramModelGroup outer = f.group("Outer", 40, 40, 600, 500, null);
                nested(f, 0);
                IDiagramModelObject a = f.object("vo-A");
                f.view.getChildren().remove(a);
                outer.getChildren().add(a);
            });
            fixture.dispatcher.beginBatch(SESSION, "resize and lay out");
            resize("vo-InA", 120, 210);
            resize("vo-Hollow", 333, 222);
            resize("vo-A", 900, 900);
            layout("DOWN", target);
            fixture.dispatcher.endBatch(SESSION, true);

            assertEquals(210, fixture.object("vo-InA").getBounds().getHeight());
            assertSize("target " + target, "vo-Hollow", 333, 222);
            assertHolds("nested", "vo-A", "vo-InA");
            assertHolds("nested", "vo-A", "vo-Hollow");
            assertHolds("outer", "vo-Outer", "vo-A");
            assertTrue("a populated group is fitted to its contents, not to its queued size",
                    fixture.object("vo-A").getBounds().getHeight() < 900);
        }
    }

    /** A batch that only moves the empty group has queued no size for it. */
    @Test
    public void anEmptyNestedGroupTheBatchOnlyMoved_shouldBeSizedAsBefore() {
        start(f -> nested(f, 0));
        layout("DOWN", null);
        Map<String, String> applied = fixture.boxes();

        start(f -> nested(f, 0));
        fixture.dispatcher.beginBatch(SESSION, "move and lay out");
        fixture.accessor.updateViewObject(SESSION, "vo-Hollow", 300, 300, null, null, null, null, null, null, null,
                null, null, null, null);
        layout("DOWN", null);
        fixture.dispatcher.endBatch(SESSION, true);

        assertEquals(applied, fixture.boxes());
    }

    /** The reorder that follows the layout writes full rectangles again. */
    @Test
    public void aReorderAfterTheLayout_shouldKeepTheQueuedSizesToo() {
        for (String target : TARGETS) {
            start(this::crossing);
            fixture.dispatcher.beginBatch(SESSION, "resize and lay out");
            resize("vo-One0", 120, 280);
            resize("vo-Hollow", 333, 222);
            layout("DOWN", target);
            fixture.dispatcher.endBatch(SESSION, true);

            String context = "target " + target;
            assertTrue(context + ": fixture: reordered " + fixture.boxes(), reordered());
            assertEquals(context, 280, fixture.object("vo-One0").getBounds().getHeight());
            assertSize(context, "vo-Hollow", 333, 222);
            assertHolds(context, "vo-First", "vo-One0");
            assertHolds(context, "vo-First", "vo-Hollow");
        }
    }

    /** What the layout does not place still stands where the batch put it when the reorder grows a group. */
    @Test
    public void whatTheLayoutDoesNotPlace_shouldBePushedFromItsQueuedRectangle() {
        Consumer<AccessorViewFixture> view = f -> {
            crossing(f);
            f.object("vo-One0").getBounds().setHeight(280); // the reorder moves it to a lower row, which adds height
            f.note("Free", null, null, 0, 0);
            f.box("Loose", 1500, 900, 120, 55, null);
        };
        for (String target : TARGETS) {
            String context = "target " + target;
            start(view);
            place("vo-Free", 60, 3000, 240, 150);
            place("vo-Loose", 900, 3200, 210, 130);
            layout("DOWN", target);
            Map<String, String> applied = fixture.boxes();

            start(view);
            fixture.dispatcher.beginBatch(SESSION, "place and lay out");
            place("vo-Free", 60, 3000, 240, 150);
            place("vo-Loose", 900, 3200, 210, 130);
            layout("DOWN", target);
            fixture.dispatcher.endBatch(SESSION, true);

            assertTrue(context + ": fixture: reordered", reordered());
            assertSize(context, "vo-Free", 240, 150);
            assertSize(context, "vo-Loose", 210, 130);
            int push = fixture.object("vo-Free").getBounds().getY() - 3000;
            assertTrue(context + ": fixture: a group grew " + fixture.boxes(), push > 0);
            assertEquals(context, 60, fixture.object("vo-Free").getBounds().getX());
            assertEquals(context, 3200 + push, fixture.object("vo-Loose").getBounds().getY());
            assertEquals(context + ": as outside a batch", applied, fixture.boxes());
        }
    }

    /** That a layout ran is told by its commands: one that moved no anchored object is a layout all the same. */
    @Test
    public void aReorderAfterALayoutWithoutFollowers_shouldKeepWhatTheLayoutWrote() {
        start(this::crossing);
        fixture.note("Free", null, null, 0, 0);
        fixture.dispatcher.beginBatch(SESSION, "resize and reorder");
        for (String id : List.of("vo-One0", "vo-Two0")) {
            resize(id, 120, 280);
        }
        place("vo-Free", 60, 3000, 240, 150);
        fixture.dispatcher.admit(SESSION, "auto-layout-and-route", fixture.model);
        CompoundCommand layout = new CompoundCommand();
        for (String id : List.of("vo-One0", "vo-Two0")) {
            IBounds at = fixture.object(id).getBounds();
            layout.add(new UpdateViewObjectCommand(fixture.object(id), at.getX(), at.getY(), 120, 410));
        }
        layout.execute();

        var pass = fixture.accessor.computeOptimizeGroupOrderPass(fixture.view, fixture.model, "DOWN", false,
                KeptArrangements.NONE, layout, AnchoredFollowers.NONE);

        assertNotNull("fixture: the pass reorders", pass);
        Map<String, Command> landed = AnchorResolver.lastPlacements(pass.compound);
        UpdateViewObjectCommand element = (UpdateViewObjectCommand) landed
                .get(landed.containsKey("vo-One0") ? "vo-One0" : "vo-Two0");
        assertEquals("the layout's size, not the queued one", 410, element.getNewHeight());
        UpdateViewObjectCommand free = (UpdateViewObjectCommand) landed.get("vo-Free");
        assertNotNull("fixture: a group grew", free);
        assertEquals("240x150", free.getNewWidth() + "x" + free.getNewHeight());
        assertTrue("" + free.getNewY(), free.getNewY() > 3000);
        fixture.dispatcher.endBatch(SESSION, false);
    }

    /** A quality iteration can reorder the view without laying it out first, so nothing has written the sizes. */
    @Test
    public void aReorderWithoutALayout_shouldStartFromTheQueuedRectangles() {
        start(this::crossing);
        fixture.dispatcher.beginBatch(SESSION, "resize and reorder");
        for (String id : List.of("vo-One0", "vo-Two0")) {
            resize(id, 120, 280);
        }
        for (String id : List.of("vo-Hollow", "vo-Other")) {
            resize(id, 333, 222);
        }
        fixture.accessor.updateViewObject(SESSION, "vo-Second", 60, 1400, null, null, null, null, null, null, null,
                null, null, null, null);
        fixture.dispatcher.admit(SESSION, "auto-layout-and-route", fixture.model);

        var pass = fixture.accessor.computeOptimizeGroupOrderPass(fixture.view, fixture.model, "DOWN", true,
                KeptArrangements.NONE, null, AnchoredFollowers.NONE);

        assertNotNull("fixture: the pass reorders", pass);
        Map<String, Command> landed = AnchorResolver.lastPlacements(pass.compound);
        String element = landed.containsKey("vo-One0") ? "vo-One0" : "vo-Two0";
        String empty = landed.containsKey("vo-One0") ? "vo-Hollow" : "vo-Other";
        assertEquals(280, ((UpdateViewObjectCommand) landed.get(element)).getNewHeight());
        UpdateViewObjectCommand kept = (UpdateViewObjectCommand) landed.get(empty);
        assertEquals("333x222", kept.getNewWidth() + "x" + kept.getNewHeight());
        UpdateViewObjectCommand second = (UpdateViewObjectCommand) landed.get("vo-Second");
        assertEquals("the group stays where the batch put it", 60, second.getNewX());
        assertTrue("" + second.getNewY(), second.getNewY() >= 1400);
        fixture.dispatcher.endBatch(SESSION, false);
    }

    /** Which order crosses least depends on where the boxes stand, and in a batch that is where it leaves them. */
    @Test
    public void aReorderWithoutALayout_shouldChooseTheOrderFromTheChildrensQueuedPositions() {
        assertOrderedAsWhenAppliedFirst("another order", this::crossing, () -> {
            place("vo-One0", 145, 40, 120, 55);
            place("vo-One1", 10, 40, 120, 55);
        });
        assertOrderedAsWhenAppliedFirst("nothing crosses any more", this::crossing, () -> {
            for (int i = 0; i < 4; i++) {
                place("vo-One" + i, i % 2 == 0 ? 145 : 10, i < 2 ? 140 : 40, 120, 55);
            }
        });
    }

    @Test
    public void aReorderWithoutALayout_shouldChooseTheOrderFromAGroupsQueuedPosition() {
        assertOrderedAsWhenAppliedFirst("group moved below", f -> {
            IDiagramModelGroup column = f.group("Column", 0, 0, 200, 260, null);
            IDiagramModelGroup row = f.group("Row", 130, -600, 420, 140, null); // above: the lines do not cross
            for (int i = 0; i < 2; i++) {
                f.connect(f.box("C" + i, 10, 40 + i * 130, 120, 55, column),
                        f.box("R" + i, 10 + i * 260, 40, 120, 55, row));
            }
        }, () -> place("vo-Row", 130, 500, 420, 140));
    }

    /** The layout's placements are newer than the queued moves, so the order is chosen from the layout's. */
    @Test
    public void aReorderAfterALayout_shouldChooseTheOrderFromWhereTheLayoutPutTheChildren() {
        start(this::crossing);
        Map<String, String> unmoved = planned(layoutOfTheFirstGroup());
        assertFalse("fixture: the pass reorders", unmoved.isEmpty());

        start(this::crossing);
        fixture.dispatcher.beginBatch(SESSION, "move, lay out and reorder");
        for (int i = 0; i < 4; i++) { // where nothing crosses
            place("vo-One" + i, i % 2 == 0 ? 145 : 10, i < 2 ? 140 : 40, 120, 55);
        }
        assertNotEquals("fixture: the moves alone change what is best", unmoved, planned());
        Map<String, String> afterLayout = planned(layoutOfTheFirstGroup());
        fixture.dispatcher.endBatch(SESSION, false);

        assertEquals(unmoved, afterLayout);
    }

    /** A layout, applied to the view, that puts the first group's boxes where the lines cross. */
    private Command layoutOfTheFirstGroup() {
        CompoundCommand layout = new CompoundCommand();
        for (int i = 0; i < 4; i++) {
            layout.add(new UpdateViewObjectCommand(fixture.object("vo-One" + i), 10 + i % 2 * 135, 40 + i / 2 * 100,
                    120, 55));
        }
        layout.execute();
        return layout;
    }

    private void assertOrderedAsWhenAppliedFirst(String context, Consumer<AccessorViewFixture> view, Runnable move) {
        start(view);
        Map<String, String> stored = planned();
        start(view);
        move.run();
        Map<String, String> applied = planned();
        assertNotEquals(context + ": fixture: the move changes what is best", stored, applied);

        start(view);
        fixture.dispatcher.beginBatch(SESSION, "move and reorder");
        move.run();
        Map<String, String> queued = planned();
        fixture.dispatcher.endBatch(SESSION, false);
        assertEquals(context, applied, queued);
    }

    private Map<String, String> planned() {
        return planned(null);
    }

    /** What the reorder would write, each box with its rectangle, and the crossings it counted. */
    private Map<String, String> planned(Command layout) {
        fixture.dispatcher.admit(SESSION, "auto-layout-and-route", fixture.model);
        var pass = fixture.accessor.computeOptimizeGroupOrderPass(fixture.view, fixture.model, "DOWN", true,
                KeptArrangements.NONE, layout, AnchoredFollowers.NONE);
        Map<String, String> planned = new TreeMap<>();
        if (pass != null) {
            planned.put("label", pass.compound.getLabel());
            AnchorResolver.lastPlacements(pass.compound).forEach((id, command) -> {
                UpdateViewObjectCommand to = (UpdateViewObjectCommand) command;
                planned.put(id, to.getNewX() + "," + to.getNewY() + " " + to.getNewWidth() + "x" + to.getNewHeight());
            });
        }
        return planned;
    }

    @Test
    public void aBatchThatQueuedNothing_shouldLayOutAsOutsideOne() {
        for (String target : TARGETS) {
            start(this::crossing);
            layout("DOWN", target);
            Map<String, String> applied = fixture.snapshot();
            start(this::crossing);
            fixture.dispatcher.beginBatch(SESSION, "lay out");
            layout("DOWN", target);
            fixture.dispatcher.endBatch(SESSION, true);
            assertEquals(applied, fixture.snapshot());
        }
    }

    /** Without a reorder the boxes stand row by row in the order they were drawn. */
    private boolean reordered() {
        return fixture.object("vo-One0").getBounds().getY() > fixture.object("vo-One3").getBounds().getY();
    }

    private Map<String, String> applied(Consumer<AccessorViewFixture> view, String id, int width, int height,
            String direction, String target) {
        start(view);
        resize(id, width, height);
        layout(direction, target);
        return fixture.boxes();
    }

    private void queued(Consumer<AccessorViewFixture> view, String id, int width, int height, String direction,
            String target) {
        start(view);
        Map<String, String> before = fixture.boxes();
        fixture.dispatcher.beginBatch(SESSION, "resize and lay out");
        resize(id, width, height);
        layout(direction, target);
        assertEquals("nothing moves before the commit", before, fixture.boxes());
        fixture.dispatcher.endBatch(SESSION, true);
    }

    private void start(Consumer<AccessorViewFixture> view) {
        tearDown();
        fixture = new AccessorViewFixture();
        view.accept(fixture);
    }

    private void resize(String id, int width, int height) {
        fixture.accessor.updateViewObject(SESSION, id, null, null, width, height, null, null, null, null, null, null,
                null, null, null);
    }

    private void place(String id, int x, int y, int width, int height) {
        fixture.accessor.updateViewObject(SESSION, id, x, y, width, height, null, null, null, null, null, null,
                null, null, null);
    }

    private AutoLayoutAndRouteResultDto layout(String direction, String target) {
        return fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), "grouped", direction, 40, target, null,
                null).entity();
    }

    private void assertSize(String context, String id, int width, int height) {
        IBounds b = fixture.object(id).getBounds();
        assertEquals(context + ": " + id, width + "x" + height, b.getWidth() + "x" + b.getHeight());
    }

    private void assertClear(String context, String one, String other) {
        int[] a = fixture.absolute(fixture.object(one));
        int[] b = fixture.absolute(fixture.object(other));
        assertFalse(context + ": " + one + " and " + other + " overlap: " + fixture.boxes(),
                a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3]);
    }

    private void assertHolds(String context, String container, String child) {
        IBounds outer = fixture.object(container).getBounds();
        IBounds inner = fixture.object(child).getBounds();
        assertTrue(context + ": " + container + " holds " + child + ": " + fixture.boxes(),
                inner.getX() >= 0 && inner.getY() >= 0 && inner.getX() + inner.getWidth() <= outer.getWidth()
                        && inner.getY() + inner.getHeight() <= outer.getHeight());
    }

    /** @param lane of a type the lane between the groups takes, or one it takes only when covered */
    private void between(AccessorViewFixture f, boolean lane) {
        IDiagramModelGroup a = f.group("A", 100, 100, 200, 150, null);
        IDiagramModelGroup b = f.group("B", 100, 700, 200, 150, null);
        IDiagramModelArchimateObject inA = f.box("InA", 20, 40, 120, 55, a);
        IDiagramModelArchimateObject inB = f.box("InB", 20, 40, 120, 55, b);
        IDiagramModelArchimateObject between = lane
                ? f.box(IArchimateFactory.eINSTANCE.createNode(), "Between", 500, 400, 120, 55, null)
                : f.box("Between", 60, -80, 120, 55, null); // ends above the groups at this size
        f.connect(between, inA);
        f.connect(between, inB);
    }

    private void nested(AccessorViewFixture f, int extra) {
        IDiagramModelGroup a = f.group("A", 100, 100, 400, 300, null);
        IDiagramModelGroup b = f.group("B", 100, 700, 200, 150, null);
        IDiagramModelArchimateObject inA = f.box("InA", 20, 40, 120, 55, a);
        f.group("Hollow", 20, 140, 160, 100, a);
        for (int i = 0; i < extra; i++) {
            f.box("Extra element with a longer name " + i, 20 + i * 130, 300, 120, 55, a);
        }
        f.connect(inA, f.box("InB", 20, 40, 120, 55, b));
    }

    /** Two groups whose connections cross, so that the reorder pass has something to improve. */
    private void crossing(AccessorViewFixture f) {
        IDiagramModelGroup first = f.group("First", 20, 20, 420, 440, null);
        IDiagramModelGroup second = f.group("Second", 20, 600, 420, 240, null);
        for (int i = 0; i < 4; i++) {
            f.box("One" + i, 10 + i % 2 * 135, 40 + i / 2 * 100, 120, 55, first);
            f.box("Two" + i, 10 + i % 2 * 135, 40 + i / 2 * 80, 120, 55, second);
        }
        f.group("Hollow", 10, 300, 160, 100, first);
        f.group("Other", 10, 200, 160, 30, second);
        for (int i = 0; i < 4; i++) {
            f.connect((IDiagramModelArchimateObject) f.object("vo-One" + i),
                    (IDiagramModelArchimateObject) f.object("vo-Two" + (3 - i)));
        }
    }
}

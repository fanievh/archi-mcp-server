package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.ArrangeGroupsResultDto;
import net.vheerden.archi.mcp.response.dto.SkippedContainerDto;

/**
 * A size queued earlier in a batch is the size arrange-groups works with later in that batch: the view the
 * commit leaves is the one the same two calls leave when each is applied on its own.
 */
public class ArrangeGroupsQueuedSizeTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;
    private String direction;

    @After
    public void tearDown() {
        if (fixture != null) {
            fixture.dispose();
        }
    }

    @Test
    public void containers_shouldKeepTheQueuedSize_andTheNeighboursShouldClearIt() {
        for (String arrangement : new String[] {"row", "column", "grid"}) {
            assertSameAsApplied(this::threeGroups, "vo-A", 500, 350, arrangement);
            assertStored("vo-A", 500, 350);
        }
        assertSameAsApplied(this::threeGroups, "vo-A", 500, 350, "row");
        IBounds a = fixture.object("vo-A").getBounds();
        assertEquals("the neighbour clears the queued width", a.getX() + 500 + 50,
                fixture.object("vo-B").getBounds().getX());
    }

    @Test
    public void aNoteAnchoredToTheResizedGroup_shouldKeepItsOffset() {
        ArrangeGroupsResultDto reply = assertSameAsApplied(f -> {
            threeGroups(f);
            f.note("Note", null, f.object("vo-A"), 40, 10);
        }, "vo-A", 500, 350, "column");

        assertStored("vo-A", 500, 350);
        assertEquals("40,10", AccessorViewFixture.offset(fixture.object("vo-Note"), fixture.object("vo-A")));
        IBounds note = fixture.object("vo-Note").getBounds();
        assertEquals(1, reply.movedObjects().size());
        assertEquals(note.getX() + "," + note.getY(),
                reply.movedObjects().get(0).newX() + "," + reply.movedObjects().get(0).newY());
    }

    @Test
    public void zonesInsideAHost_shouldKeepTheQueuedSize() {
        assertSameAsApplied(f -> host(f, 1200), "vo-Z1", 300, 180, "row");
        assertStored("vo-Z1", 300, 180);
    }

    /** The zones fit only in the host as the batch leaves it. */
    @Test
    public void aHostTheBatchEnlarged_shouldBeMeasuredAtItsQueuedSize() {
        assertSameAsApplied(f -> host(f, 330), "vo-Host", 1200, 600, "row");
    }

    /** The zones fit at the sizes the view holds, but not at the one the batch gives the first of them. */
    @Test
    public void aZoneTheBatchEnlargedPastItsHost_shouldLeaveTheZonesAlone_andReportTheHostAsDeclined() {
        ArrangeGroupsResultDto reply = assertSameAsApplied(f -> host(f, 1200), "vo-Z1", 1300, 180, "row");

        assertEquals("30,300 1300x180", fixture.boxes().get("vo-Z1"));
        assertEquals("30,100 150x100", fixture.boxes().get("vo-Z2"));
        assertEquals(List.of("vo-Host"),
                reply.skippedContainers().stream().map(SkippedContainerDto::viewObjectId).toList());
        String reason = reply.skippedContainers().get(0).reason();
        assertTrue(reason, reason.contains("would not fit"));
    }

    @Test
    public void anElementPlacedBetweenGroups_shouldKeepTheQueuedSize() {
        ArrangeGroupsResultDto reply =
                assertSameAsApplied(this::elementBetweenGroups, "vo-Between", 260, 140, "topology");
        assertEquals("fixture: the element is placed", 1, reply.standaloneElementsPlaced());
        assertStored("vo-Between", 260, 140);
        // And beside a group the batch re-sized.
        assertSameAsApplied(this::elementBetweenGroups, "vo-A", 500, 350, "topology");
    }

    @Test
    public void anElementPlacedBetweenGroupsInARow_shouldKeepTheQueuedSize() {
        direction = "horizontal";
        ArrangeGroupsResultDto reply =
                assertSameAsApplied(this::elementBetweenGroups, "vo-Between", 260, 140, "topology");
        assertEquals("fixture: the element is placed", 1, reply.standaloneElementsPlaced());
        assertEquals("fixture: the groups stand in a row", fixture.object("vo-A").getBounds().getY(),
                fixture.object("vo-B").getBounds().getY());
        assertStored("vo-Between", 260, 140);
        reply = assertSameAsApplied(this::elementBetweenGroups, "vo-A", 500, 350, "topology");
        assertEquals("fixture: the element is placed", 1, reply.standaloneElementsPlaced());
        assertStored("vo-A", 500, 350);
    }

    @Test
    public void aBatchThatQueuedNothing_shouldArrangeAsOutsideOne() {
        start(this::threeGroups);
        arrange("row");
        Map<String, String> applied = fixture.boxes();
        start(this::threeGroups);
        fixture.dispatcher.beginBatch(SESSION, "arrange");
        arrange("row");
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals(applied, fixture.boxes());
    }

    private ArrangeGroupsResultDto assertSameAsApplied(Consumer<AccessorViewFixture> view, String id, int width,
            int height, String arrangement) {
        start(view);
        Map<String, String> before = fixture.boxes();
        resize(id, width, height);
        arrange(arrangement);
        Map<String, String> applied = fixture.boxes();
        assertFalse("fixture: the view changed", before.equals(applied));

        start(view);
        fixture.dispatcher.beginBatch(SESSION, "resize and arrange");
        resize(id, width, height);
        ArrangeGroupsResultDto queued = arrange(arrangement);
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals(arrangement, applied, fixture.boxes());
        return queued;
    }

    private void start(Consumer<AccessorViewFixture> view) {
        tearDown();
        fixture = new AccessorViewFixture();
        view.accept(fixture);
    }

    private void resize(String id, int width, int height) {
        fixture.accessor.updateViewObject(SESSION, id, null, null, width, height, null, null, null, null, null,
                null, null, null, null);
    }

    private ArrangeGroupsResultDto arrange(String arrangement) {
        return fixture.accessor.arrangeGroups(SESSION, fixture.viewId(), arrangement, null, 50, null, direction).entity();
    }

    private void assertStored(String id, int width, int height) {
        IDiagramModelObject object = fixture.object(id);
        assertEquals(id, width + "x" + height, object.getBounds().getWidth() + "x" + object.getBounds().getHeight());
    }

    private void threeGroups(AccessorViewFixture f) {
        f.group("A", 100, 100, 200, 150, null);
        f.group("B", 700, 100, 200, 150, null);
        f.group("C", 100, 700, 200, 150, null);
    }

    private void host(AccessorViewFixture f, int width) {
        IDiagramModelArchimateObject host = f.box(IArchimateFactory.eINSTANCE.createNode(), "Host", 40, 40, width,
                600, null);
        IDiagramModelGroup first = f.group("Z1", 30, 300, 150, 100, host);
        IDiagramModelGroup second = f.group("Z2", 30, 100, 150, 100, host);
        f.box("InZ1", 20, 30, 100, 50, first);
        f.box("InZ2", 20, 30, 100, 50, second);
    }

    private void elementBetweenGroups(AccessorViewFixture f) {
        IDiagramModelGroup a = f.group("A", 100, 100, 200, 150, null);
        IDiagramModelGroup b = f.group("B", 700, 100, 200, 150, null);
        IDiagramModelArchimateObject inA = f.box("InA", 20, 40, 120, 55, a);
        IDiagramModelArchimateObject inB = f.box("InB", 20, 40, 120, 55, b);
        IDiagramModelArchimateObject between = f.box(IArchimateFactory.eINSTANCE.createNode(), "Between", 500, 600,
                120, 55, null);
        f.connect(between, inA);
        f.connect(between, inB);
    }
}

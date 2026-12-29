package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.fasterxml.jackson.databind.ObjectMapper;

import net.vheerden.archi.mcp.response.dto.ArrangeGroupsResultDto;
import net.vheerden.archi.mcp.response.dto.LayoutFlatViewResultDto;
import net.vheerden.archi.mcp.response.dto.LayoutWithinGroupResultDto;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;

/**
 * The three tools that lay out a group, the groups or a flat view take with them what is anchored to an
 * object they move or re-size, in the same undo entry, and say where each of them landed.
 */
public class LayoutToolsFollowersTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private interface Call {
        MutationResult<?> on(LayoutToolsFollowersTest test);
    }

    private static final Map<String, Call> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("layout-within-group", t -> t.fixture.accessor.layoutWithinGroup(SESSION, t.fixture.viewId(),
                t.group.getId(), "column", 60, null, null, null, true, false, null, false, false));
        TOOLS.put("arrange-groups", t -> t.fixture.accessor.arrangeGroups(SESSION, t.fixture.viewId(), "row", null,
                50, null, null));
        TOOLS.put("layout-flat-view", t -> t.fixture.accessor.layoutFlatView(SESSION, t.fixture.viewId(), "row",
                null, null, null, null, null, true));
    }

    private AccessorViewFixture fixture;
    private IDiagramModelGroup group;
    private IDiagramModelGroup other;
    private IDiagramModelArchimateObject box;
    /** Each follower with the object it is anchored to. */
    private Map<IDiagramModelNote, IDiagramModelObject> followers;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        group = fixture.group("Group", 300, 200, 400, 200, null);
        other = fixture.group("Other", 90, 900, 300, 200, null);
        box = fixture.box("Box", 200, 90, 120, 55, group);
        fixture.box("Tall", 60, 60, 120, 300, group);
        fixture.box("Lone", 20, 40, 120, 55, other);
        followers = new LinkedHashMap<>();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    private void restart(boolean anchored) {
        tearDown();
        setUp();
        if (anchored) {
            followers.put(fixture.note("OnBox", group, box, 30, 5), box);
            followers.put(fixture.note("OnGroup", null, group, 40, 10), group);
        }
        fixture.note("Free", null, null, 0, 0);
    }

    @Test
    public void applied_shouldKeepEachOffset_reportIt_andUndoAtOnce() {
        TOOLS.forEach((tool, call) -> {
            restart(true);
            Map<String, String> before = fixture.boxes();

            Object reply = call.on(this).entity();

            assertNotEquals(tool + ": fixture: the group moved or was re-sized", before.get(group.getId()),
                    fixture.boxes().get(group.getId()));
            assertFollowed(tool, before, reply);
            fixture.stack.undo();
            assertEquals(tool + ": one undo restores all", before, fixture.boxes());
            assertFalse(tool, fixture.stack.canUndo());
        });
    }

    @Test
    public void queued_shouldReportWhereTheCommitLeavesEachFollower() {
        TOOLS.forEach((tool, call) -> {
            restart(true);
            Map<String, String> before = fixture.boxes();
            fixture.dispatcher.beginBatch(SESSION, "layout");
            MutationResult<?> queued = call.on(this);
            assertTrue(tool, queued.isBatched());
            assertEquals(tool + ": nothing moves before the commit", before, fixture.boxes());
            fixture.dispatcher.endBatch(SESSION, true);

            assertFollowed(tool, before, queued.entity());
        });
    }

    @Test
    public void proposed_shouldMoveNothing_andApprovedShouldMoveTheFollowersToo() throws Exception {
        for (var each : TOOLS.entrySet()) {
            String tool = each.getKey();
            restart(true);
            fixture.dispatcher.setApprovalModeProvider(() -> true);
            Map<String, String> before = fixture.boxes();

            MutationResult<?> proposed = each.getValue().on(this);
            assertTrue(tool, proposed.isProposal());
            assertEquals(tool + ": nothing moves before the approval", before, fixture.boxes());
            Object approved = fixture.dispatcher
                    .approveProposal(SESSION, proposed.proposalContext().proposalId()).entity();

            assertFollowed(tool + " preview", before, proposed.entity());
            assertFollowed(tool + " approved", before, approved);
            fixture.stack.undo();
            assertEquals(tool, before, fixture.boxes());
        }
    }

    @Test
    public void withNothingAnchored_shouldReplyAsBefore() throws Exception {
        for (var each : TOOLS.entrySet()) {
            restart(false);
            Object reply = each.getValue().on(this).entity();
            if (reply instanceof LayoutFlatViewResultDto flat) {
                assertEquals("only what it placed", flat.elementsRepositioned() + flat.childrenRepositioned(),
                        flat.movedObjects().size());
            } else {
                String json = new ObjectMapper().writeValueAsString(reply);
                assertFalse(each.getKey() + ": " + json, json.contains("movedObjects"));
            }
        }
    }

    /** The anchor of a box the layout places itself does not move it a second time. */
    @Test
    public void flatView_shouldPlaceATargetAndAnAnchoredBoxOnceEach() {
        restart(false);
        call("layout-flat-view");
        Map<String, String> unanchored = fixture.boxes();
        restart(false);
        fixture.anchor(other, group, 30, 5);

        LayoutFlatViewResultDto reply = (LayoutFlatViewResultDto) call("layout-flat-view");

        assertEquals("both where the layout puts them", unanchored, fixture.boxes());
        for (IDiagramModelObject placed : List.of(group, other)) {
            assertEquals("named once", 1, reply.movedObjects().stream()
                    .filter(m -> m.viewObjectId().equals(placed.getId())).count());
        }
    }

    /** A follower is not arranged, so it keeps its place in the bucket of what the call left alone. */
    @Test
    public void arrangeGroups_shouldStillAccountForEveryChildOnce() {
        restart(true);
        ArrangeGroupsResultDto reply = (ArrangeGroupsResultDto) call("arrange-groups");

        assertEquals(reply.topLevelObjects(), reply.groupsPositioned() + reply.standaloneElementsPlaced()
                + reply.skippedContainers().size() + reply.unhandled().size());
        assertTrue(reply.unhandled().stream().anyMatch(u -> u.viewObjectId().equals("vo-OnGroup")));
        assertEquals(List.of("vo-OnGroup"),
                reply.movedObjects().stream().map(MovedViewObjectDto::viewObjectId).toList());
    }

    /** The batch adds one note and anchors both, so neither anchor is in the model when the layout runs. */
    @Test
    public void queued_shouldTakeAlongANoteTheBatchAdded_andOneItAnchored() {
        for (String tool : TOOLS.keySet()) {
            restart(false);
            boolean within = tool.equals("layout-within-group");
            IDiagramModelObject target = within ? box : group;
            IDiagramModelNote live = fixture.note("Live", within ? group : null, null, 0, 0);
            Map<String, String> before = fixture.boxes();
            fixture.dispatcher.beginBatch(SESSION, "queued followers");
            String added = fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Added", null, null, 5, 45, 100,
                    60, within ? group.getId() : null, null, null).entity().viewObjectId();
            List<String> anchored = List.of(added, live.getId());
            for (String id : anchored) {
                fixture.accessor.updateViewObject(SESSION, id, null, null, null, null, null, null, null, null,
                        target.getId(), "right", 30, 5, null);
            }
            Object reply = call(tool);
            fixture.dispatcher.endBatch(SESSION, true);

            assertNotEquals(tool + ": fixture: the target moved", before.get(target.getId()),
                    fixture.boxes().get(target.getId()));
            assertEquals(tool, "30,5", AccessorViewFixture.offset(fixture.object(added), target));
            assertEquals(tool, "30,5", AccessorViewFixture.offset(live, target));
            // layout-flat-view also names what it placed itself.
            List<String> named = moved(reply).stream().map(MovedViewObjectDto::viewObjectId)
                    .filter(id -> !tool.equals("layout-flat-view") || anchored.contains(id)).sorted().toList();
            assertEquals(tool, anchored.stream().sorted().toList(), named);
            moved(reply).forEach(this::assertStored);
        }
    }

    /** The arranged group outgrows the group around it, which is re-sized last. */
    @Test
    public void withinGroup_shouldTakeAlongANoteOnAnAncestorItResized() {
        IDiagramModelGroup outer = fixture.group("Outer", 1000, 40, 140, 200, null);
        IDiagramModelGroup inner = fixture.group("Inner", 10, 30, 130, 120, outer);
        for (int i = 0; i < 3; i++) {
            fixture.box("Deep" + i, 10, 30, 120, 90, inner);
        }
        IDiagramModelNote note = fixture.note("OnOuter", null, outer, 30, 5);

        assertCarried(note, outer, () -> layoutWithin(inner, true, false));
    }

    @Test
    public void withinGroup_shouldTakeAlongANoteInsideADescendantItArranged() {
        IDiagramModelGroup outer = fixture.group("Outer", 1000, 40, 600, 600, null);
        IDiagramModelGroup inner = fixture.group("Inner", 10, 30, 400, 400, outer);
        fixture.box("First", 10, 30, 120, 55, inner);
        IDiagramModelObject second = fixture.box("Second", 200, 300, 120, 55, inner);
        IDiagramModelNote note = fixture.note("OnSecond", inner, second, 30, 5);

        assertCarried(note, second, () -> layoutWithin(outer, false, true));
    }

    @Test
    public void arrangeGroups_shouldTakeAlongANoteOnAZoneInsideAHost() {
        IDiagramModelArchimateObject host = fixture.box(fixture.factory.createNode(), "Host", 1000, 40, 1200, 600,
                null);
        IDiagramModelGroup zone = fixture.group("Zone", 30, 300, 150, 100, host);
        fixture.box("InZone", 20, 30, 100, 50, zone);
        fixture.box("InSecond", 20, 30, 100, 50, fixture.group("Second", 30, 100, 150, 100, host));
        IDiagramModelNote note = fixture.note("OnZone", host, zone, 30, 5);

        assertCarried(note, zone, () -> call("arrange-groups"));
    }

    private Object layoutWithin(IDiagramModelGroup container, boolean recursive, boolean recursiveChildren) {
        return fixture.accessor.layoutWithinGroup(SESSION, fixture.viewId(), container.getId(), "column", 60, null,
                null, null, true, false, null, recursive, recursiveChildren).entity();
    }

    /** {@code note} keeps its offset of 30,5, is the one follower named, and goes back in the same undo. */
    private void assertCarried(IDiagramModelNote note, IDiagramModelObject target, Supplier<Object> layout) {
        Map<String, String> before = fixture.boxes();
        Object reply = layout.get();
        assertNotEquals("fixture: the target changed", before.get(target.getId()),
                fixture.boxes().get(target.getId()));
        assertNotEquals("the note moved", before.get(note.getId()), fixture.boxes().get(note.getId()));
        assertEquals("30,5", AccessorViewFixture.offset(note, target));
        assertEquals(List.of(note.getId()), moved(reply).stream().map(MovedViewObjectDto::viewObjectId).toList());
        moved(reply).forEach(this::assertStored);
        fixture.stack.undo();
        assertEquals(before, fixture.boxes());
        assertFalse(fixture.stack.canUndo());
    }

    private Object call(String tool) {
        return TOOLS.get(tool).on(this).entity();
    }

    /** Offsets kept, and the reply names exactly the followers that moved, each at its stored rectangle. */
    private void assertFollowed(String tool, Map<String, String> before, Object reply) {
        assertEquals(tool + ": beside the box", "30,5", AccessorViewFixture.offset(note("OnBox"), box));
        assertEquals(tool + ": beside the group", "40,10", AccessorViewFixture.offset(note("OnGroup"), group));
        Map<String, String> now = fixture.boxes();
        assertEquals(tool + ": what nothing anchors stays", before.get("vo-Free"), now.get("vo-Free"));
        List<String> moved = followers.keySet().stream().map(IDiagramModelObject::getId)
                .filter(id -> !before.get(id).equals(now.get(id))).sorted().toList();
        assertFalse(tool + ": fixture: a follower moved", moved.isEmpty());
        List<MovedViewObjectDto> rows = moved(reply);
        rows.forEach(this::assertStored);
        List<String> named = rows.stream().map(MovedViewObjectDto::viewObjectId).toList();
        assertEquals(tool + ": each named once", named.stream().distinct().count(), named.size());
        assertEquals(tool + ": the followers that moved are named", moved, named.stream()
                .filter(id -> followers.keySet().stream().anyMatch(f -> f.getId().equals(id))).sorted()
                .collect(Collectors.toList()));
        if (!(reply instanceof LayoutFlatViewResultDto)) {
            assertEquals(tool + ": and nothing else", moved, named.stream().sorted().toList());
        }
    }

    private IDiagramModelObject note(String name) {
        return fixture.object("vo-" + name);
    }

    private void assertStored(MovedViewObjectDto row) {
        IBounds b = fixture.object(row.viewObjectId()).getBounds();
        assertEquals(row.name(), b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight(),
                row.newX() + "," + row.newY() + " " + row.newWidth() + "x" + row.newHeight());
    }

    private static List<MovedViewObjectDto> moved(Object reply) {
        return switch (reply) {
            case LayoutWithinGroupResultDto d -> d.movedObjects();
            case ArrangeGroupsResultDto d -> d.movedObjects();
            case LayoutFlatViewResultDto d -> d.movedObjects();
            default -> throw new AssertionError(reply);
        };
    }
}

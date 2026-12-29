package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.editor.model.commands.NonNotifyingCompoundCommand;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.AdjustViewSpacingResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyElementSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyGroupSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplySpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;

/**
 * The four spacing tools take with them what is anchored to an object they move or grow: in every step
 * they try, so the rating is of the view with it moved, and in the one undo entry of the steps they keep.
 *
 * <p>Display lane: the tools assess the view, which measures its text.</p>
 */
public class SpacingToolsFollowersTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private interface Call {
        MutationResult<?> on(ArchiModelAccessorImpl accessor, String viewId);
    }

    private static final Map<String, Call> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("adjust-view-spacing", (a, v) -> a.adjustViewSpacing(SESSION, v, 40, null, 30, true));
        TOOLS.put("apply-element-spacing-recommendations",
                (a, v) -> a.applyElementSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("apply-group-spacing-recommendations",
                (a, v) -> a.applyGroupSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("apply-spacing-recommendations",
                (a, v) -> a.applySpacingRecommendations(SESSION, v, "both", false, null, null, null));
    }

    private AccessorViewFixture fixture;
    /** Each follower with the object it is anchored to. */
    private Map<IDiagramModelNote, IDiagramModelObject> followers;
    /** Called for each assessment, with the view as it is assessed. */
    private Runnable assessing;
    private int keptSize;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture((manager, dispatcher) -> new ArchiModelAccessorImpl(manager, dispatcher) {
            @Override
            Command loopCommand(Command merged) {
                keptSize = ((CompoundCommand) merged).size();
                return AccessorViewFixture.plain(merged);
            }
            @Override
            public AssessLayoutResultDto assessLayout(String viewId, boolean includeViolatorIds) {
                assessing.run();
                return super.assessLayout(viewId, includeViolatorIds);
            }
        });
        followers = new LinkedHashMap<>();
        assessing = () -> { };
        keptSize = 0;
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    private void bands(String tool) {
        tearDown();
        setUp();
        IDiagramModelGroup lower = fixture.twoBands(tool.equals("apply-group-spacing-recommendations"));
        follow(fixture.object("vo-Under3"), lower);
        follow(lower, null);
        follow(fixture.object("vo-Upper"), null);
    }

    private IDiagramModelNote follow(IDiagramModelObject target, IDiagramModelGroup parent) {
        IDiagramModelNote note = fixture.note("On" + target.getName(), parent, target, 15, 25);
        followers.put(note, target);
        return note;
    }

    @Test
    public void applied_shouldKeepEachOffset_inEveryRatedStep_reportIt_andUndoAtOnce() {
        for (String tool : TOOLS.keySet()) {
            bands(tool);
            Map<String, String> before = fixture.snapshot();
            assessing = () -> assertBeside(tool + ": as rated");

            Object reply = call(tool).entity();

            assertFollowed(tool, before, reply);
            fixture.stack.undo();
            assertEquals(tool + ": one undo restores all", before, fixture.snapshot());
            assertFalse(tool, fixture.stack.canUndo());
        }
    }

    @Test
    public void proposed_shouldMoveNothing_andTheApprovedReplyShouldNameTheFollowers() throws Exception {
        for (String tool : TOOLS.keySet()) {
            bands(tool);
            fixture.dispatcher.setApprovalModeProvider(() -> true);
            Map<String, String> before = fixture.snapshot();

            MutationResult<?> proposed = call(tool);
            assertTrue(tool, proposed.isProposal());
            assertEquals(tool + ": nothing moves before the approval", before, fixture.snapshot());
            Object approved = fixture.dispatcher
                    .approveProposal(SESSION, proposed.proposalContext().proposalId()).entity();

            assertFollowed(tool + " preview", before, proposed.entity());
            assertFollowed(tool + " approved", before, approved);
            fixture.stack.undo();
            assertEquals(tool, before, fixture.snapshot());
        }
    }

    @Test
    public void queued_shouldTakeAlongWhatTheBatchAddedOrAnchored_andLeaveNothingBehindInATrial() {
        for (String tool : TOOLS.keySet()) {
            bands(tool);
            IDiagramModelObject lower = fixture.object("vo-Lower");
            IDiagramModelNote live = fixture.note("Live", null, null, 0, 0);
            Map<String, String> before = fixture.snapshot();
            fixture.dispatcher.beginBatch(SESSION, "queued followers");
            String added = fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Added", null, null, 1800, 700,
                    100, 60, null, null, null).entity().viewObjectId();
            for (String id : List.of(added, live.getId())) {
                fixture.accessor.updateViewObject(SESSION, id, null, null, null, null, null, null, null, null,
                        lower.getId(), "right", 15, 200, null);
            }
            List<Command> queued = List.copyOf(fixture.dispatcher.queuedLeafCommands(SESSION));
            List<String> rectangles = rectangles(queued);
            assertFalse(tool + ": fixture: a rectangle is queued", rectangles.isEmpty());

            MutationResult<?> result = call(tool);

            assertTrue(tool, result.isBatched());
            assertEquals(tool + ": nothing moves before the commit", before, fixture.snapshot());
            List<Command> after = fixture.dispatcher.queuedLeafCommands(SESSION);
            assertTrue(tool, after.size() > queued.size());
            assertEquals(tool + ": what was queued stays queued", queued, after.subList(0, queued.size()));
            assertEquals(tool + ": at the same rectangles", rectangles, rectangles(queued));
            fixture.dispatcher.endBatch(SESSION, true);

            assertNotEquals(tool + ": fixture: the target changed", before.get(lower.getId()),
                    fixture.boxes().get(lower.getId()));
            assertBeside(tool);
            for (String id : List.of(added, live.getId())) {
                assertEquals(tool, "15,200", AccessorViewFixture.offset(fixture.object(id), lower));
                assertEquals(tool + ": named once", 1,
                        moved(result.entity()).stream().filter(r -> r.viewObjectId().equals(id)).count());
            }
            moved(result.entity()).forEach(this::assertStored);
        }
    }

    /** Every kept step moves the notes again; in the batch, one of them is anchored by the batch itself. */
    @Test
    public void severalKeptSteps_shouldLeaveEachFollowerBesideTheFinalRectangle() {
        for (boolean batch : new boolean[] {false, true}) {
            tearDown();
            setUp();
            IDiagramModelGroup lower = fixture.twoBands(true);
            for (int i = 0; i < 4; i++) { // 20 px higher, so that both arms keep several steps
                IBounds under = fixture.object("vo-Under" + i).getBounds();
                fixture.object("vo-Under" + i).setBounds(under.getX(), 40, under.getWidth(), under.getHeight());
            }
            follow(fixture.object("vo-Under3"), lower);
            follow(lower, null);
            IDiagramModelNote queued = fixture.note("Queued", null, null, 0, 0);
            Map<String, String> before = fixture.snapshot();
            if (batch) {
                fixture.dispatcher.beginBatch(SESSION, "steps");
                fixture.accessor.updateViewObject(SESSION, queued.getId(), null, null, null, null, null, null, null,
                        null, fixture.object("vo-Upper").getId(), "right", 15, 25, null);
                followers.put(queued, fixture.object("vo-Upper"));
            }
            var reply = (ApplySpacingRecommendationsResultDto) call("apply-spacing-recommendations").entity();
            assertTrue("fixture: several steps are kept, not " + reply.elementAppliedDeltas(),
                    reply.elementAppliedDeltas().size() > 1);
            if (batch) {
                assertEquals("the steps are undone", before, fixture.snapshot());
                fixture.dispatcher.endBatch(SESSION, true);
            }
            assertFollowed("batch " + batch, before, reply);
            fixture.stack.undo();
            assertEquals("batch " + batch, before, fixture.snapshot());
        }
    }

    /** The composed tool tries steps on this view, moves the notes with each, and keeps none of them. */
    @Test
    public void aRunThatKeepsNothing_shouldLeaveTheFollowersToo() {
        IDiagramModelGroup lower = fixture.twoBands(true);
        lower.setBounds(20, 260, 1700, 560);
        follow(fixture.object("vo-Under3"), lower);
        follow(lower, null);
        Map<String, String> before = fixture.snapshot();
        boolean[] tried = new boolean[1];
        assessing = () -> tried[0] |= !fixture.boxes().get("vo-OnLower").equals(before.get("vo-OnLower"));

        var reply = (ApplySpacingRecommendationsResultDto) call("apply-spacing-recommendations").entity();

        assertTrue("fixture: a step moved the note", tried[0]);
        assertEquals("fixture: nothing is kept", null, reply.adjustResult());
        assertEquals(before, fixture.snapshot());
        assertFalse(fixture.stack.canUndo());
    }

    /**
     * The batch's rectangle for the follower is the same in every step. A later step that ends where that
     * rectangle already is must still move the follower, which an earlier step has put somewhere else.
     */
    @Test
    public void aStepThatEndsAtTheQueuedPlace_shouldStillMoveAFollowerAnEarlierStepMoved() {
        IDiagramModelGroup target = fixture.group("Target", 0, 0, 100, 100, null);
        IDiagramModelNote note = follow(target, null);
        Map<String, int[]> queued = Map.of(note.getId(), new int[] {415, 25, 100, 60});
        note.setBounds(265, 25, 100, 60); // where an earlier step left it
        for (boolean step : new boolean[] {false, true}) {
            NonNotifyingCompoundCommand compound = new NonNotifyingCompoundCommand("step");
            compound.add(new UpdateViewObjectCommand(target, 300, 0, 100, 100));

            AnchoredFollowers moved = step
                    ? AnchoredFollowers.appendStep(compound, fixture.view, AnchoredFollowers.NONE, queued, null)
                    : AnchoredFollowers.append(compound, fixture.view, null, AnchoredFollowers.NONE, queued, null);

            assertEquals("step " + step, step ? 1 : 0, moved.count());
            if (step) {
                assertEquals("fixture: the note is placed", 1,
                        AnchoredFollowers.movedBy(compound, fixture.view).size());
                assertEquals("it ends where the batch already had it, so it is not reported as moved", List.of(),
                        AnchoredFollowers.movedBy(compound, fixture.view, queued, null));
            }
        }
    }

    /** The assessment of the moved view throws, once the trial has moved the followers. */
    @Test
    public void aTrialThatThrows_shouldPutTheFollowersBack() {
        for (String tool : TOOLS.keySet()) {
            bands(tool);
            Map<String, String> before = fixture.snapshot();
            boolean[] thrown = new boolean[1];
            assessing = () -> {
                if (!fixture.boxes().get("vo-OnLower").equals(before.get("vo-OnLower"))) {
                    thrown[0] = true;
                    throw new IllegalStateException("boom");
                }
            };
            try {
                call(tool);
                if (tool.equals("adjust-view-spacing")) {
                    fail("the failure must reach the caller");
                }
            } catch (RuntimeException expected) {
                assertTrue(tool, thrown[0]);
            }
            assertTrue(tool + ": a trial moved the follower", thrown[0]);
            assertEquals(tool, before, fixture.snapshot());
            assertFalse(tool, fixture.stack.canUndo());
        }
    }

    /** The one-off enlargement of the hub is a kept command of its own, and the note goes with it. */
    @Test
    public void aNoteOnAnEnlargedHub_shouldFollowIt() {
        IDiagramModelGroup band = fixture.group("HubBand", 20, 20, 2200, 200, null);
        IDiagramModelArchimateObject hub = fixture.box("Hub", 20, 60, 120, 55, band);
        IDiagramModelGroup leaves = fixture.group("Leaves", 20, 452, 2200, 900, null);
        for (int i = 0; i < 8; i++) {
            fixture.connect(fixture.box("Leaf" + i, 20 + i % 3 * 186, 60 + i / 3 * 121, 120, 55, leaves), hub);
        }
        follow(hub, band);
        fixture.dispatcher.setApprovalModeProvider(() -> true);
        var card = (ApplySpacingRecommendationsResultDto) call("apply-spacing-recommendations").entity();
        assertTrue("fixture: a hub resize is kept beside the steps",
                keptSize > card.elementAppliedDeltas().size() + card.groupAppliedDeltas().size());
        fixture.dispatcher.setApprovalModeProvider(() -> false);
        Map<String, String> before = fixture.snapshot();

        Object reply = call("apply-spacing-recommendations").entity();

        assertTrue("fixture: the hub grew", hub.getBounds().getWidth() > 120);
        assertFollowed("hub", before, reply);
        fixture.stack.undo();
        assertEquals(before, fixture.snapshot());
    }

    /** The note is not on the view during the trial, and its group must have room for it all the same. */
    @Test
    public void aNoteTheBatchAddsToAGroup_shouldHaveRoomInIt() {
        IDiagramModelGroup lower = fixture.twoBands(false);
        IDiagramModelObject last = fixture.object("vo-Under3");
        fixture.dispatcher.beginBatch(SESSION, "added");
        String added = fixture.accessor.addNoteToView(SESSION, fixture.viewId(), "Added", null, null, 1560, 200, 100,
                60, lower.getId(), null, null).entity().viewObjectId();
        fixture.accessor.updateViewObject(SESSION, added, null, null, null, null, null, null, null, null, last.getId(),
                "right", 15, 25, null);
        call("adjust-view-spacing");
        fixture.dispatcher.endBatch(SESSION, true);

        IBounds n = fixture.object(added).getBounds();
        assertEquals("15,25", AccessorViewFixture.offset(fixture.object(added), last));
        assertTrue("inside: " + fixture.boxes(), n.getX() + n.getWidth() <= lower.getBounds().getWidth());
    }

    /** What the group around a grown child becomes is known only after the trial, and its own note follows that. */
    @Test
    public void aNoteOnAGroupThatGrewAroundItsContents_shouldFollowIt_upTheNesting() {
        IDiagramModelGroup outermost = fixture.group("Outermost", 0, 0, 500, 340, null);
        IDiagramModelGroup outer = fixture.group("Outer", 10, 30, 300, 300, outermost);
        IDiagramModelGroup inner = fixture.group("Inner", 10, 10, 260, 200, outer);
        for (int i = 0; i < 3; i++) {
            fixture.box("Nested" + i, 10 + i * 80, 30, 60, 30, inner);
        }
        follow(inner, outer);
        follow(outer, outermost);
        follow(outermost, null);
        Map<String, String> before = fixture.snapshot();
        List<Map<String, String>> assessed = new ArrayList<>();
        assessing = () -> {
            assertBeside("as assessed");
            assessed.add(fixture.snapshot());
        };

        AdjustViewSpacingResultDto reply = (AdjustViewSpacingResultDto) call("adjust-view-spacing").entity();

        // The last assessment is of the view as it was left; the one before it is the step's own rating.
        assertEquals("the step is rated with the groups grown and the notes beside them", fixture.snapshot(),
                assessed.get(assessed.size() - 2));
        assertFollowed("nested", before, reply);
        for (IDiagramModelNote note : followers.keySet()) {
            if (note.eContainer() instanceof IDiagramModelGroup group) {
                IBounds n = note.getBounds();
                assertTrue(note.getName() + " stays inside " + group.getName() + ": " + fixture.boxes(),
                        n.getX() + n.getWidth() <= group.getBounds().getWidth()
                                && n.getY() + n.getHeight() <= group.getBounds().getHeight());
            }
        }
        fixture.stack.undo();
        assertEquals(before, fixture.snapshot());
    }

    /** A second assessment would rate the grown groups too, which an unanchored view's rating never did. */
    @Test
    public void groupsThatGrewWithNothingAnchored_shouldBeAssessedAsBefore() {
        IDiagramModelGroup outer = fixture.group("Outer", 10, 30, 300, 300, null);
        IDiagramModelGroup inner = fixture.group("Inner", 10, 10, 260, 200, outer);
        for (int i = 0; i < 3; i++) {
            fixture.box("Nested" + i, 10 + i * 80, 30, 60, 30, inner);
        }
        Map<String, String> before = fixture.boxes();
        int[] assessments = new int[1];
        assessing = () -> assessments[0]++;

        call("adjust-view-spacing");

        assertNotEquals("fixture: the outer group grew", before.get("vo-Outer"), fixture.boxes().get("vo-Outer"));
        assertEquals("before the step, the step, and the view as it was left", 3, assessments[0]);
    }

    @Test
    public void withNothingAnchored_shouldNotNameAMovedObject() {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp();
            fixture.twoBands(tool.equals("apply-group-spacing-recommendations"));
            fixture.note("Free", null, null, 0, 0);
            assertEquals(tool, List.of(), moved(call(tool).entity()));
        }
    }

    private static List<String> rectangles(List<Command> commands) {
        return commands.stream().filter(UpdateViewObjectCommand.class::isInstance)
                .map(UpdateViewObjectCommand.class::cast)
                .map(c -> c.getDiagramObject().getId() + " " + c.getNewX() + "," + c.getNewY() + " "
                        + c.getNewWidth() + "x" + c.getNewHeight())
                .toList();
    }

    private MutationResult<?> call(String tool) {
        return TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
    }

    private void assertBeside(String when) {
        followers.forEach((note, target) -> assertEquals(when + ": " + note.getName(), "15,25",
                AccessorViewFixture.offset(note, target)));
    }

    /** Offsets kept, and the reply names exactly the followers that moved, each at its stored rectangle. */
    private void assertFollowed(String tool, Map<String, String> before, Object reply) {
        assertBeside(tool);
        Map<String, String> now = fixture.boxes();
        List<String> movedNow = followers.keySet().stream().map(IDiagramModelObject::getId)
                .filter(id -> !before.get(id).equals(now.get(id))).sorted().toList();
        assertFalse(tool + ": fixture: a follower moved", movedNow.isEmpty());
        assertEquals(tool + ": exactly the followers that moved", movedNow,
                moved(reply).stream().map(MovedViewObjectDto::viewObjectId).sorted().toList());
        moved(reply).forEach(this::assertStored);
    }

    private void assertStored(MovedViewObjectDto row) {
        IBounds b = fixture.object(row.viewObjectId()).getBounds();
        assertEquals(row.name(), b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight(),
                row.newX() + "," + row.newY() + " " + row.newWidth() + "x" + row.newHeight());
    }

    private static List<MovedViewObjectDto> moved(Object entity) {
        AdjustViewSpacingResultDto adjusted = switch (entity) {
            case ApplyElementSpacingRecommendationsResultDto d -> d.adjustResult();
            case ApplyGroupSpacingRecommendationsResultDto d -> d.adjustResult();
            case ApplySpacingRecommendationsResultDto d -> d.adjustResult();
            default -> (AdjustViewSpacingResultDto) entity;
        };
        return adjusted.movedObjects();
    }
}

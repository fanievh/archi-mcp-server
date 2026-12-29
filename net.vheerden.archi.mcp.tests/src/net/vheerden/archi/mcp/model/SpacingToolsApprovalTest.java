package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.util.ArchimateModelUtils;

import io.modelcontextprotocol.spec.McpSchema;
import net.vheerden.archi.mcp.handlers.ViewPlacementHandler;
import net.vheerden.archi.mcp.model.exceptions.ProposalStaleException;
import net.vheerden.archi.mcp.response.dto.AdjustViewSpacingResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyElementSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplyGroupSpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.ApplySpacingRecommendationsResultDto;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;
import net.vheerden.archi.mcp.registry.CommandRegistry;
import net.vheerden.archi.mcp.response.ResponseFormatter;

/**
 * The four tools that change a view's spacing wait for approval like every other change: the trial run
 * is measured and taken back, a card holds what it kept, and only approving the card moves anything.
 *
 * <p>Display lane: the tools assess the view, which measures its text.</p>
 */
public class SpacingToolsApprovalTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    /** One call of a spacing tool with settings that keep at least one step on the fixture. */
    private interface Call {
        MutationResult<?> on(ArchiModelAccessorImpl accessor, String viewId);
    }

    private static final Map<String, Call> TOOLS = new LinkedHashMap<>();
    static {
        TOOLS.put("adjust-view-spacing", (a, v) -> a.adjustViewSpacing(SESSION, v, 40, null, null, true));
        TOOLS.put("apply-element-spacing-recommendations",
                (a, v) -> a.applyElementSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("apply-group-spacing-recommendations",
                (a, v) -> a.applyGroupSpacingRecommendations(SESSION, v, false, null, null));
        TOOLS.put("apply-spacing-recommendations",
                (a, v) -> a.applySpacingRecommendations(SESSION, v, "both", false, null, null, null));
    }

    private AccessorViewFixture fixture;
    private IDiagramModelGroup lower;
    private boolean approval;
    /** Set once the kept steps are run for the card. */
    private boolean measuring;
    /** How many commands the kept steps are. */
    private int keptSize;
    private Map<String, String> start = Map.of();
    /** Thrown by the last child of the kept steps, when set. */
    private RuntimeException childFailure;
    /** Thrown by the assessment of the moved view, when set. */
    private RuntimeException assessmentFailure;
    /** What the moved view is said to rate, when set. */
    private AssessLayoutResultDto worse;

    @Before
    public void setUp() {
        setUp("");
    }

    private void setUp(String tool) {
        fixture = new AccessorViewFixture((manager, dispatcher) ->
                new ArchiModelAccessorImpl(manager, dispatcher) {
                    @Override
                    Command loopCommand(Command merged) {
                        Command plain = AccessorViewFixture.plain(merged);
                        // The kept steps as one entry, as opposed to one step the loop tries.
                        measuring |= merged.getLabel().startsWith("Apply") || tool.equals("adjust-view-spacing");
                        keptSize = ((CompoundCommand) merged).size();
                        if (measuring && childFailure != null) {
                            ((CompoundCommand) plain).add(failing());
                        }
                        return plain;
                    }
                    @Override
                    public AssessLayoutResultDto assessLayout(String viewId, boolean includeViolatorIds) {
                        if (measuring && !fixture.snapshot().equals(start)) {
                            if (assessmentFailure != null) {
                                throw assessmentFailure;
                            }
                            if (worse != null) {
                                return worse;
                            }
                        }
                        return super.assessLayout(viewId, includeViolatorIds);
                    }
                });
        approval = true;
        measuring = false;
        childFailure = null;
        assessmentFailure = null;
        worse = null;
        fixture.dispatcher.setApprovalModeProvider(() -> approval);
        boolean group = tool.equals("apply-group-spacing-recommendations");
        lower = fixture.twoBands(group);
        start = fixture.snapshot();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    private MutationResult<?> call(String tool) {
        return TOOLS.get(tool).on(fixture.accessor, fixture.viewId());
    }

    @Test
    public void everySpacingTool_shouldLeaveTheModelAloneAndStoreACard_whileApprovalIsOn() {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp(tool);
            Map<String, String> before = fixture.snapshot();

            MutationResult<?> result = call(tool);

            assertTrue(tool + ": the reply is a proposal", result.isProposal());
            assertEquals(tool + ": the model is as it was", before, fixture.snapshot());
            assertFalse(tool + ": no undo entry", fixture.stack.canUndo());
            assertEquals(tool + ": one card", 1, fixture.dispatcher.getPendingProposals(SESSION).size());
            PendingProposal card = fixture.dispatcher.getPendingProposals(SESSION).get(0);
            assertEquals(tool, card.tool());
            assertTrue(tool + ": the card says how the view rates now and after: " + card.proposedChanges(),
                    card.proposedChanges().containsKey("ratingBefore")
                            && card.proposedChanges().containsKey("achievedRating"));
            assertFalse(tool + ": nothing on the card says it was applied: " + card.proposedChanges(),
                    card.proposedChanges().toString().contains("applied anyway"));
        }
    }

    /** What the card measured is what approving gives, and the reply is read from the model by then. */
    @Test
    public void approving_shouldApplyExactlyWhatTheCardMeasured_andReplyWithAFreshRead() throws Exception {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp(tool);
            approval = false;
            call(tool);
            Map<String, String> applied = fixture.snapshot();
            tearDown();
            setUp(tool);
            Map<String, String> before = fixture.snapshot();

            MutationResult<?> result = call(tool);
            AssessLayoutResultDto card = after(result.entity());
            ApprovalResult approved = fixture.dispatcher.approveProposal(SESSION,
                    result.proposalContext().proposalId());

            assertNotEquals(tool + ": something moved", before, fixture.snapshot());
            assertEquals(tool + ": the moves the same call makes without approval", applied, fixture.snapshot());
            AssessLayoutResultDto fresh = fixture.accessor.assessLayout(fixture.viewId());
            if (card != null) {
                assertEquals(tool + ": the reply's assessment", fresh, after(approved.entity()));
                assertEquals(tool + ": and the card's", fresh, card);
            }
            assertEquals(tool, fresh.overallRating(), adjusted(approved.entity()).overallRating());
            assertEquals(tool, fresh.edgeCrossingCount(), adjusted(approved.entity()).crossingsAfter());
            List<MovedViewObjectDto> resized = adjusted(approved.entity()).resizedElements();
            assertFalse(tool + ": the fixture resizes a group", resized.isEmpty());
            for (MovedViewObjectDto r : resized) {
                IDiagramModelObject live = (IDiagramModelObject) ArchimateModelUtils.getObjectByID(fixture.model,
                        r.viewObjectId());
                assertEquals(tool + " " + r.name(), live.getBounds().getX() + "," + live.getBounds().getY() + " "
                        + live.getBounds().getWidth() + "x" + live.getBounds().getHeight(),
                        r.newX() + "," + r.newY() + " " + r.newWidth() + "x" + r.newHeight());
            }

            fixture.stack.undo();
            assertEquals(tool + ": one undo takes it all back", before, fixture.snapshot());
            assertFalse(tool, fixture.stack.canUndo());
        }
    }

    @Test
    public void approving_shouldRefuseTheCard_whenSomethingItMovesWasMovedSince() throws Exception {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp(tool);
            fixture.dispatcher.onModelActive(fixture.model); // watch the stack for the human's edits
            String proposalId = call(tool).proposalContext().proposalId();
            fixture.stack.execute(new UpdateViewObjectCommand(lower, 20, 300, 1700, 560)); // a drag in Archi
            Map<String, String> edited = fixture.snapshot();

            try {
                fixture.dispatcher.approveProposal(SESSION, proposalId);
                fail(tool + ": a stale card must be refused");
            } catch (ProposalStaleException expected) {
                assertEquals(tool, edited, fixture.snapshot());
                assertEquals(tool + ": the card stays", 1, fixture.dispatcher.getPendingProposals(SESSION).size());
            }
        }
    }

    /** With a batch open the call still proposes, and approving puts the moves into the batch. */
    @Test
    public void approving_shouldQueueTheMoves_whileABatchIsOpen() throws Exception {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp(tool);
            Map<String, String> before = fixture.snapshot();
            fixture.dispatcher.beginBatch(SESSION, "spacing");

            MutationResult<?> result = call(tool);
            assertTrue(tool, result.isProposal());
            assertNull(tool + ": not queued yet", result.batchSequenceNumber());
            ApprovalResult approved = fixture.dispatcher.approveProposal(SESSION,
                    result.proposalContext().proposalId());

            assertTrue(tool + ": queued by the approval", approved.batchSequenceNumber() != null);
            assertEquals(tool + ": nothing applied yet", before, fixture.snapshot());
            fixture.dispatcher.endBatch(SESSION, true);
            assertNotEquals(tool + ": the commit applies it", before, fixture.snapshot());
        }
    }

    @Test
    public void aCallThatKeepsNothing_shouldReplyPlainly_withNoCard() {
        MutationResult<AdjustViewSpacingResultDto> zero = fixture.accessor.adjustViewSpacing(SESSION,
                fixture.viewId(), 0, 0, 0, true);
        MutationResult<ApplyElementSpacingRecommendationsResultDto> dry = fixture.accessor
                .applyElementSpacingRecommendations(SESSION, fixture.viewId(), true, null, null);
        MutationResult<ApplyElementSpacingRecommendationsResultDto> met = fixture.accessor
                .applyElementSpacingRecommendations(SESSION, fixture.viewId(), false, 1, null);
        MutationResult<ApplyGroupSpacingRecommendationsResultDto> groupMet = fixture.accessor
                .applyGroupSpacingRecommendations(SESSION, fixture.viewId(), false, 1, null);
        MutationResult<ApplySpacingRecommendationsResultDto> bothMet = fixture.accessor
                .applySpacingRecommendations(SESSION, fixture.viewId(), "both", false, 1, 1, null);

        for (MutationResult<?> result : List.of(zero, dry, met, groupMet, bothMet)) {
            assertFalse(result.isProposal());
        }
        assertTrue(fixture.dispatcher.getPendingProposals(SESSION).isEmpty());
        assertFalse(fixture.stack.canUndo());
    }

    /** The served reply: the comparison the trial measured, no undo offered, no claim that it was applied. */
    @Test
    public void theServedReply_shouldCarryTheMeasurement_andOfferNoUndo() {
        for (String tool : TOOLS.keySet()) {
            tearDown();
            setUp(tool);
            Map<String, Object> args = tool.equals("adjust-view-spacing")
                    ? Map.of("viewId", fixture.viewId(), "interElementDelta", 40)
                    : Map.of("viewId", fixture.viewId());
            String text = serve(tool, args);

            assertTrue(text, text.contains("\"proposal\"") && text.contains("\"preview\""));
            assertTrue(text, text.contains("measured on a trial run that was undone"));
            assertFalse(text, text.contains("Use undo") || text.contains("applied anyway"));
            if (!tool.equals("adjust-view-spacing")) {
                assertTrue(text, text.contains("with this change. Coincident segments: "));
            }
        }
    }

    /** A run that would rate the view worse says so before anyone approves it, and names no undo. */
    @Test
    public void aRegressionOnTheCard_shouldNotClaimItWasApplied() {
        AssessLayoutResultDto now = fixture.accessor.assessLayout(fixture.viewId());
        lower.setBounds(20, 100, 1700, 560);
        AssessLayoutResultDto worse = fixture.accessor.assessLayout(fixture.viewId());
        assertTrue("the fixture must regress", RatingRegressionDisclosure.hasRegressed(now, worse));

        var warnings = SpacingQualityDisclosure.warningsForProposal(SpacingQualityDisclosure.ELEMENT_TOOL, now, worse);

        assertEquals(1, warnings.size());
        assertEquals(StructuredWarningCodes.SPACING_RATING_REGRESSED, warnings.get(0).code());
        assertTrue(warnings.get(0).message(), warnings.get(0).message().contains("Nothing has been applied"));
        assertEquals("no tool of the agent's recovers it", "", warnings.get(0).remediationTool());
    }

    /** The same run end to end: on the card, in the served reply, and in the reply to the approval. */
    @Test
    public void aRunThatRatesTheViewWorse_shouldSayItOnTheCard_inTheReply_andWhenApproved() throws Exception {
        for (String tool : TOOLS.keySet()) {
            if (tool.equals("adjust-view-spacing")) {
                continue; // it compares no ratings
            }
            tearDown();
            setUp(tool);
            lower.setBounds(20, 100, 1700, 560);
            AssessLayoutResultDto overlapping = fixture.accessor.assessLayout(fixture.viewId());
            tearDown();
            setUp(tool);
            worse = overlapping;

            String text = serve(tool, Map.of("viewId", fixture.viewId()));

            assertTrue(text, text.contains("SPACING_RATING_REGRESSED") && text.contains("Nothing has been applied"));
            assertTrue(text, text.contains("Approving this change would leave the view worse"));
            measuring = false;
            call(tool); // the served call runs in a session of its own
            PendingProposal card = fixture.dispatcher.getPendingProposals(SESSION).get(0);
            assertTrue(tool + ": " + card.proposedChanges(), String.valueOf(card.proposedChanges()
                    .get("ratingRegression")).contains("Nothing has been applied"));

            ApprovalResult approved = fixture.dispatcher.approveProposal(SESSION, card.proposalId());
            List<StructuredWarningDto> warnings = switch (approved.entity()) {
                case ApplyElementSpacingRecommendationsResultDto d -> d.structuredWarnings();
                case ApplyGroupSpacingRecommendationsResultDto d -> d.structuredWarnings();
                case ApplySpacingRecommendationsResultDto d -> d.structuredWarnings();
                default -> List.of();
            };
            assertEquals(tool, 1, warnings.size());
            assertEquals(tool, StructuredWarningCodes.SPACING_RATING_REGRESSED, warnings.get(0).code());
            assertFalse(tool + ": it is applied by now", warnings.get(0).message().contains("Nothing has been"));
        }
    }

    /** A step that fails part-way leaves neither what ran before it nor an undo entry, and is what is reported. */
    @Test
    public void aTrialThatFails_shouldPutTheViewBack_andReportTheFirstFailure() {
        for (boolean inTheMoves : new boolean[] {true, false}) {
            for (String tool : TOOLS.keySet()) {
                tearDown();
                setUp(tool);
                RuntimeException boom = new IllegalStateException("boom");
                if (inTheMoves) {
                    childFailure = boom;
                } else {
                    assessmentFailure = boom;
                }

                try {
                    call(tool);
                    fail(tool + ": the failure must reach the caller");
                } catch (RuntimeException thrown) {
                    Throwable at = thrown;
                    while (at != null && at != boom) {
                        at = at.getCause();
                    }
                    assertSame(tool + ": the original failure, not " + thrown, boom, at);
                }
                assertEquals(tool + ": in the moves " + inTheMoves, start, fixture.snapshot());
                assertFalse(tool, fixture.stack.canUndo());
                assertTrue(tool, fixture.dispatcher.getPendingProposals(SESSION).isEmpty());
            }
        }
    }

    @Test
    public void aTrialWhoseUndoFailsToo_shouldKeepTheFirstFailure_withTheSecondSuppressed() {
        RuntimeException boom = new IllegalStateException("boom");
        Command stuck = new Command() {
            @Override
            public void undo() {
                throw new IllegalStateException("undo");
            }
        };
        try {
            SpacingTrial.measure(List.of(stuck), Runnable::run, () -> {
                throw boom;
            });
            fail("the failure must reach the caller");
        } catch (RuntimeException thrown) {
            assertSame(boom, thrown);
            assertEquals(1, thrown.getSuppressed().length);
        }
    }

    /** The hub the run also enlarges is no step of its own: the card counts the steps the reply counts. */
    @Test
    public void theComposedToolsCard_shouldCountIterations() {
        fixture.view.getChildren().clear();
        IDiagramModelArchimateObject hub = fixture.box("Hub", 20, 60, 120, 55,
                fixture.group("HubBand", 20, 20, 2200, 200, null));
        IDiagramModelGroup leaves = fixture.group("Leaves", 20, 452, 2200, 900, null);
        for (int i = 0; i < 8; i++) {
            fixture.connect(fixture.box("Leaf" + i, 20 + i % 3 * 186, 60 + i / 3 * 121, 120, 55, leaves), hub);
        }

        var dto = (ApplySpacingRecommendationsResultDto) call("apply-spacing-recommendations").entity();

        int steps = dto.elementAppliedDeltas().size() + dto.groupAppliedDeltas().size();
        assertTrue("the fixture keeps a hub resize beside its steps", keptSize > steps && steps > 0);
        assertEquals(steps,
                fixture.dispatcher.getPendingProposals(SESSION).get(0).proposedChanges().get("stepsKept"));
    }

    /** The approve reply of adjust-view-spacing names the group the overflow grew and what it now covers. */
    @Test
    public void approvingAdjust_shouldNameTheGrownAncestor_andTheSiblingItNowOverlaps() throws Exception {
        tearDown();
        setUp("adjust-view-spacing");
        fixture.view.getChildren().clear();
        IDiagramModelGroup outer = fixture.group("Outer", 0, 0, 300, 300, null);
        IDiagramModelGroup inner = fixture.group("Inner", 10, 10, 260, 200, outer);
        for (int i = 0; i < 3; i++) {
            fixture.box("Nested" + i, 10 + i * 80, 30, 60, 30, inner);
        }
        IDiagramModelGroup neighbour = fixture.group("Neighbour", 305, 0, 200, 100, null);

        String proposalId = call("adjust-view-spacing").proposalContext().proposalId();
        AdjustViewSpacingResultDto reply = (AdjustViewSpacingResultDto) fixture.dispatcher
                .approveProposal(SESSION, proposalId).entity();

        assertTrue("the fixture grows the outer group", outer.getBounds().getWidth() > 305);
        MovedViewObjectDto grown = reply.resizedAncestors().stream()
                .filter(r -> r.viewObjectId().equals(outer.getId())).findFirst().orElseThrow();
        assertEquals(outer.getBounds().getWidth() + "x" + outer.getBounds().getHeight(),
                grown.newWidth() + "x" + grown.newHeight());
        assertEquals(1, reply.structuredWarnings().size());
        StructuredWarningDto overlap = reply.structuredWarnings().get(0);
        assertEquals("CASCADE_GROWN_INTO_SIBLING", overlap.code());
        assertEquals(List.of(neighbour.getId()), overlap.remediationViolatorIds());
    }

    private Command failing() {
        return new Command() {
            @Override
            public void execute() {
                throw childFailure;
            }
        };
    }

    private String serve(String tool, Map<String, Object> args) {
        CommandRegistry registry = new CommandRegistry();
        new ViewPlacementHandler(fixture.accessor, new ResponseFormatter(), registry, null).registerTools();
        return ((McpSchema.TextContent) registry.getToolSpecifications().stream()
                .filter(s -> s.tool().name().equals(tool)).findFirst().orElseThrow().callHandler()
                .apply(null, new McpSchema.CallToolRequest(tool, args)).content().get(0)).text();
    }

    // ---- the assessment each tool's reply carries --------------------------------------------------

    /** The assessment in a reply; adjust-view-spacing carries its figures one by one instead. */
    private static AssessLayoutResultDto after(Object entity) {
        return switch (entity) {
            case ApplyElementSpacingRecommendationsResultDto d -> d.after();
            case ApplyGroupSpacingRecommendationsResultDto d -> d.after();
            case ApplySpacingRecommendationsResultDto d -> d.after();
            default -> null;
        };
    }

    private static AdjustViewSpacingResultDto adjusted(Object entity) {
        return switch (entity) {
            case ApplyElementSpacingRecommendationsResultDto d -> d.adjustResult();
            case ApplyGroupSpacingRecommendationsResultDto d -> d.adjustResult();
            case ApplySpacingRecommendationsResultDto d -> d.adjustResult();
            default -> (AdjustViewSpacingResultDto) entity;
        };
    }
}

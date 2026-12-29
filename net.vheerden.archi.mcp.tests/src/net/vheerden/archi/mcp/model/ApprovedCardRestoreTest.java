package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;

import net.vheerden.archi.mcp.model.exceptions.MutationException;
import net.vheerden.archi.mcp.response.dto.ProposalDto;

/**
 * Pins that an approved card is never lost when what it approved did not happen.
 *
 * <p>A card approved while its session has a batch open is queued into the batch and taken off the
 * queue of cards. When the batch then ends without applying it — every queued operation declined at
 * commit, the batch was rolled back, or the commit failed — the card used to be gone for good, though
 * nothing it described was ever written. It goes back on the queue, under its own id.</p>
 *
 * <p>Proposal ids are never reissued. They were counted per session context, which is dropped when its
 * batch ends with no cards left, so a card stored after that took an id a card being approved still
 * held; when that approval was then refused, the card it put back clashed with the new one and was
 * silently dropped.</p>
 */
public class ApprovedCardRestoreTest {

    private static final String SESSION = "approved-card-restore";

    private IArchimateModel model;
    private CommandStack stack;
    private MutationDispatcher dispatcher;

    /** A command that declines as it runs, vouching it wrote nothing. */
    private static final class Declining extends Command implements CommitSkippableCommand {
        private String skipReason;

        Declining(String label) {
            super(label);
        }

        @Override
        public void execute() {
            skipReason = "its target was gone";
        }

        @Override
        public String getSkipReason() {
            return skipReason;
        }

        @Override
        public boolean changedNothing() {
            return skipReason != null;
        }
    }

    /** A command that applies, recording that it ran. */
    private final List<String> applied = new ArrayList<>();

    private Command applying(String label) {
        return new Command(label) {
            @Override
            public void execute() {
                applied.add(label);
            }

            @Override
            public void undo() {
                applied.remove(label);
            }
        };
    }

    private static Command throwing(String label) {
        return new Command(label) {
            @Override
            public void execute() {
                throw new IllegalStateException("boom");
            }
        };
    }

    private AgentAuthoredCompoundCommand.Notices archi;

    @Before
    public void setUp() {
        archi = AgentAuthoredCompoundCommand.notices;
        AgentAuthoredCompoundCommand.notices = (source, property) -> { }; // no editor model manager headless
        model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setId("model-approved-card-restore");
        model.setDefaults();
        stack = new CommandStack();
        model.setAdapter(CommandStack.class, stack);
        dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                executeEntry(stack, agentEntry(command));
            }

            @Override
            protected void dispatchCommand(Command command) {
                executeEntry(stack, agentEntry(command));
            }
        };
        dispatcher.setApprovalModeProvider(() -> true);
        dispatcher.onModelActive(model);
    }

    @After
    public void tearDown() {
        AgentAuthoredCompoundCommand.notices = archi;
    }

    private static PendingProposal card(String description, Command command) {
        return new PendingProposal(null, "create-element", description,
                () -> new PreparedMutation<>(command, null, null),
                StalenessCapture.EMPTY, null, null, null, "ok", Instant.now(), null, null);
    }

    private List<String> pendingIds() {
        List<String> ids = new ArrayList<>();
        for (ProposalDto dto : dispatcher.getPendingProposalDtos(SESSION)) {
            ids.add(dto.proposalId());
        }
        return ids;
    }

    private String approveIntoBatch(Command command) {
        String id = dispatcher.storeProposal(SESSION, card("Card", command));
        dispatcher.beginBatch(SESSION, "work");
        assertNotNull("fixture check: the approval is queued into the batch",
                dispatcher.approveProposal(SESSION, id).batchSequenceNumber());
        assertTrue("fixture check: the card left the queue", pendingIds().isEmpty());
        return id;
    }

    // ---- a card approved into a batch that did not apply it -------------------------------------------

    @Test
    public void shouldPutTheCardBack_underItsOwnId_whenEveryQueuedOperationDeclinedAtCommit() {
        String id = approveIntoBatch(new Declining("approved"));

        dispatcher.endBatch(SESSION, true);

        assertEquals("the card the commit did not apply is pending again", List.of(id), pendingIds());
    }

    @Test
    public void shouldPutTheCardBack_whenOnlyTheApprovedOperationDeclinedAtCommit() {
        String id = approveIntoBatch(new Declining("approved"));
        dispatcher.queueForBatch(SESSION, applying("other"), "Other");

        dispatcher.endBatch(SESSION, true);

        assertEquals(List.of("other"), applied);
        assertEquals(List.of(id), pendingIds());
    }

    @Test
    public void shouldNotPutTheCardBack_whenTheApprovedOperationApplied() {
        approveIntoBatch(applying("approved"));

        dispatcher.endBatch(SESSION, true);

        assertEquals(List.of("approved"), applied);
        assertTrue("an applied card stays approved", pendingIds().isEmpty());
    }

    @Test
    public void shouldPutTheCardBack_whenTheBatchIsRolledBack() {
        String id = approveIntoBatch(applying("approved"));

        dispatcher.endBatch(SESSION, false);

        assertTrue(applied.isEmpty());
        assertEquals(List.of(id), pendingIds());
    }

    @Test
    public void shouldPutTheCardBack_whenTheCommitFails() {
        String id = approveIntoBatch(applying("approved"));
        dispatcher.queueForBatch(SESSION, throwing("failing"), "Failing");

        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to fail");
        } catch (MutationException expected) {
            // the batch ends, and what ran before the failure was put back
        }

        assertTrue("fixture check: the approved operation was put back", applied.isEmpty());
        assertEquals(List.of(id), pendingIds());
    }

    @Test
    public void shouldNotPutBackTheFailedOperationsCard_butPutBackTheOther_whenTheCommitFails() {
        String kept = approveIntoBatch(applying("approved"));
        String failedCard = dispatcher.storeProposal(SESSION, card("Failing card", throwing("failing")));
        assertNotNull("fixture check: the second approval is queued into the batch",
                dispatcher.approveProposal(SESSION, failedCard).batchSequenceNumber());

        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to fail");
        } catch (MutationException expected) {
            // the batch ends; what ran before the failure was put back
        }

        assertEquals("only the card whose operation never stayed applied comes back; the failed one may have "
                + "left part of its change", List.of(kept), pendingIds());
    }

    @Test
    public void shouldTellTheQueueListeners_whenTheBatchPutsACardBack() {
        String id = approveIntoBatch(new Declining("approved"));
        int[] fired = {0};
        dispatcher.addQueueListener(() -> fired[0]++);

        dispatcher.endBatch(SESSION, true);

        assertEquals(List.of(id), pendingIds());
        assertTrue("the queue's watchers hear that the card is back", fired[0] > 0);
    }

    @Test
    public void shouldNotCarryAnApprovalIntoTheNextBatch() {
        approveIntoBatch(applying("approved"));
        dispatcher.endBatch(SESSION, true);
        dispatcher.beginBatch(SESSION, "next");
        dispatcher.queueForBatch(SESSION, new Declining("next"), "Next");

        dispatcher.endBatch(SESSION, true);

        assertTrue("a card from an earlier batch is not put back by a later one", pendingIds().isEmpty());
    }

    // ---- a failing version callback does not hide the failure it follows ----------------------------

    @Test
    public void shouldNameTheFailedOperation_andEndTheBatch_whenTheVersionCallbackAlsoFails() {
        RuntimeException callbackFailure = new IllegalStateException("callback failed");
        dispatcher.setOnImmediateDispatchCallback(() -> {
            throw callbackFailure;
        });
        dispatcher.beginBatch(SESSION, "work");
        dispatcher.queueForBatch(SESSION, throwing("failing"), "Failing operation");

        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to fail");
        } catch (MutationException ended) {
            assertTrue(ended.getMessage(), ended.getMessage().startsWith("Failing operation failed unexpectedly."));
            assertTrue("the callback's failure rides along",
                    java.util.Arrays.asList(ended.getSuppressed()).contains(callbackFailure));
        }
        assertEquals("the batch has ended", OperationalMode.GUI_ATTACHED, dispatcher.getMode(SESSION));
    }

    @Test
    public void shouldReportTheApprovalsOwnFailure_whenTheVersionCallbackAlsoFails() {
        RuntimeException callbackFailure = new IllegalStateException("callback failed");
        String id = dispatcher.storeProposal(SESSION, card("Card", throwing("approved")));
        dispatcher.setOnImmediateDispatchCallback(() -> {
            throw callbackFailure;
        });

        try {
            dispatcher.approveProposal(SESSION, id);
            fail("the approval was expected to fail");
        } catch (MutationException failed) {
            assertTrue(failed.getMessage(), failed.getMessage().startsWith("This change failed unexpectedly."));
            assertTrue("the callback's failure rides along",
                    java.util.Arrays.asList(failed.getSuppressed()).contains(callbackFailure));
        }
    }

    // ---- proposal ids are never reissued ------------------------------------------------------------

    @Test
    public void shouldNotReissueAnId_afterTheSessionsContextWasDropped() {
        String first = dispatcher.storeProposal(SESSION, card("First", applying("first")));
        dispatcher.removeProposal(SESSION, first);
        dispatcher.beginBatch(SESSION, "drops the context when it ends");
        dispatcher.endBatch(SESSION, false);

        String second = dispatcher.storeProposal(SESSION, card("Second", applying("second")));

        assertNotEquals("an id still held by a card being approved must not be handed out again", first, second);
    }

    @Test
    public void shouldKeepBothCards_withDistinctIds_whenARestoredIdIsAlreadyTaken() {
        MutationContext context = new MutationContext();
        String taken = context.storeProposal(card("New", applying("new")));
        PendingProposal restored = card("Restored", applying("restored")).withProposalId(taken);

        context.restoreProposal(restored);

        List<PendingProposal> pending = context.getPendingProposals();
        assertEquals("neither card is dropped", 2, pending.size());
        assertNotEquals("the two cards keep distinct ids", pending.get(0).proposalId(),
                pending.get(1).proposalId());
        assertNull("the restored card is not lost under another card's id",
                pending.stream().filter(p -> p.description().equals("Restored")).findFirst()
                        .filter(p -> p.proposalId().equals(taken)).orElse(null));
    }
}

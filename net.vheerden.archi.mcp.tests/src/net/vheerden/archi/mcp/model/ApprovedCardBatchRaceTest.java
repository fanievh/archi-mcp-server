package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;

import net.vheerden.archi.mcp.model.exceptions.MutationException;
import net.vheerden.archi.mcp.response.dto.BatchSummaryDto;

/**
 * An approval and the end of the batch it is queued into run on different threads: a person clicks in
 * Archi while the agent calls {@code end-batch}. Wherever the end falls, the card is either recorded with
 * its own operation, and that operation ran, or it is pending again and nothing it describes was written.
 *
 * <p>{@link ApprovedCardRestoreTest} covers the same rule with nothing racing.</p>
 */
public class ApprovedCardBatchRaceTest {

    private static final String SESSION = "approved-card-race";

    private MutationDispatcher dispatcher;
    private final List<String> applied = new CopyOnWriteArrayList<>();
    /** Run once, in the middle of the next commit's dispatch. */
    private Runnable duringCommit;
    private AgentAuthoredCompoundCommand.Notices archi;
    private final ExecutorService threads = Executors.newFixedThreadPool(2);

    @Before
    public void setUp() {
        archi = AgentAuthoredCompoundCommand.notices;
        AgentAuthoredCompoundCommand.notices = (source, property) -> { }; // no editor model manager headless
        IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setId("model-approved-card-race");
        model.setDefaults();
        CommandStack stack = new CommandStack();
        model.setAdapter(CommandStack.class, stack);
        dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                run(command);
            }

            @Override
            protected void dispatchCommand(Command command) {
                run(command);
            }

            private void run(Command command) {
                Runnable hook = duringCommit;
                duringCommit = null;
                if (hook != null) {
                    hook.run();
                }
                executeEntry(stack, agentEntry(command));
            }
        };
        dispatcher.setApprovalModeProvider(() -> true);
        dispatcher.onModelActive(model);
    }

    @After
    public void tearDown() {
        threads.shutdownNow();
        AgentAuthoredCompoundCommand.notices = archi;
    }

    // ---- the batch ends before the enqueue ------------------------------------------------------------

    @Test
    public void batchEndsWhileTheApprovalIsPrepared_theCardIsPendingAgain() {
        for (boolean commit : new boolean[] {true, false}) {
            String id = store("approved", () -> dispatcher.endBatch(SESSION, commit));
            dispatcher.beginBatch(SESSION, "ends first");

            assertRefusedAndPending(id);
            dispatcher.removeProposal(SESSION, id);
        }
    }

    @Test
    public void batchEndsOnceTheCardHasLeftTheQueue_theCardIsPendingAgain() {
        String id = store("approved", () -> { });
        dispatcher.beginBatch(SESSION, "ends first");
        boolean[] ended = {false};
        dispatcher.addQueueListener(() -> {
            if (!ended[0]) {
                ended[0] = true;
                dispatcher.endBatch(SESSION, true);
            }
        });

        assertRefusedAndPending(id);
    }

    /** The approval was prepared against what the first batch had queued, which the second does not hold. */
    @Test
    public void anotherBatchHasReplacedIt_theCardIsNotQueuedIntoThatOne() {
        String id = store("approved", () -> {
            dispatcher.endBatch(SESSION, false);
            dispatcher.beginBatch(SESSION, "the next one");
        });
        dispatcher.beginBatch(SESSION, "ends first");

        assertRefusedAndPending(id);
        assertEquals("nothing joined the next batch", 0, dispatcher.endBatch(SESSION, true).operationCount());
        assertEquals(List.of(id), pendingIds());
    }

    /** The approval was prepared against the model alone, not against what the batch may have queued. */
    @Test
    public void aBatchOpensAfterTheRebuild_theCardIsNotQueuedIntoIt() {
        String id = store("approved", () -> { });
        boolean[] opened = {false};
        dispatcher.addQueueListener(() -> {
            if (!opened[0]) {
                opened[0] = true;
                dispatcher.beginBatch(SESSION, "opened since");
            }
        });

        assertRefusedAndPending(id);
        assertEquals("nothing joined it", 0, dispatcher.endBatch(SESSION, true).operationCount());
        assertEquals(List.of(id), pendingIds());
    }

    // ---- the batch is being committed -----------------------------------------------------------------

    @Test
    public void approvedWhileTheCommitRuns_theCardIsPendingAgain_andTheAgentsLateCallIsReported() throws Exception {
        String id = store("approved", () -> { });
        dispatcher.beginBatch(SESSION, "committing");
        dispatcher.queueForBatch(SESSION, applying("first"), "First");
        duringCommit = () -> onAnotherThread(() -> {
            assertRefusedAndPending(id);
            dispatcher.queueForBatch(SESSION, applying("late"), "Late call");
        });

        BatchSummaryDto summary = dispatcher.endBatch(SESSION, true);

        assertEquals("only what the commit held ran", List.of("first"), applied);
        assertEquals("the card the commit did not hold is pending again", List.of(id), pendingIds());
        assertEquals(String.valueOf(summary.skippedOperations()), 1, summary.skippedOperations().size());
        assertTrue(String.valueOf(summary.skippedOperations()),
                summary.skippedOperations().get(0).startsWith("Late call"));
        assertNull("something was applied", summary.nothingApplied());
    }

    @Test
    public void everyCommittedOperationDeclines_andTheAgentQueuesMidCommit_nothingWasApplied() {
        dispatcher.beginBatch(SESSION, "declining");
        dispatcher.queueForBatch(SESSION, new Declining(), "Declining");
        duringCommit = () -> onAnotherThread(
                () -> dispatcher.queueForBatch(SESSION, applying("late"), "Late call"));

        BatchSummaryDto summary = dispatcher.endBatch(SESSION, true);

        assertTrue(applied.isEmpty());
        assertEquals(Boolean.TRUE, summary.nothingApplied());
        assertEquals(String.valueOf(summary.skippedOperations()), 2, summary.skippedOperations().size());
    }

    /** The label an undo entry shows counts what the entry holds. */
    @Test
    public void defaultLabel_countsOnlyWhatTheCommitHolds() {
        MutationContext context = new MutationContext();
        context.beginBatch(null);
        context.queueCommand(applying("first"), "First");
        context.takeCommitSnapshot();
        context.queueCommand(applying("late"), "Late call");

        assertEquals("Batch mutation (1 operations)", context.buildCompoundCommand().getLabel());
    }

    /** What ran before the failure stays in the model, which must not cost the card that never joined. */
    @Test
    public void approvedWhileACommitFailsThatCannotPutTheRestBack_theCardIsPendingAgain() {
        String id = store("approved", () -> { });
        dispatcher.beginBatch(SESSION, "committing");
        dispatcher.queueForBatch(SESSION, new Command("stays") {
            @Override
            public void execute() {
                applied.add("stays");
            }

            @Override
            public void undo() {
                throw new IllegalStateException("cannot be undone");
            }
        }, "Stays");
        dispatcher.queueForBatch(SESSION, failing(), "Failing");
        duringCommit = () -> onAnotherThread(() -> assertRefusedAndPending(id));

        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to fail");
        } catch (AgentAuthoredCompoundCommand.Failed failed) {
            assertFalse("fixture: the rest could not be put back", failed.isRestPutBack());
        }

        assertEquals("nothing the card describes was written", List.of("stays"), applied);
        assertEquals(List.of(id), pendingIds());
    }

    @Test
    public void approvedAfterARefusedCommitLeftTheBatchOpen_theCardJoinsIt() {
        String id = store("approved", () -> { });
        dispatcher.beginBatch(SESSION, "refused once");
        boolean[] executable = {false};
        dispatcher.queueForBatch(SESSION, new Command("not yet") {
            @Override
            public boolean canExecute() {
                return executable[0];
            }
        }, "Not yet");
        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to be refused");
        } catch (ModelAccessException refused) {
            assertTrue(refused.getMessage(), refused.getMessage().contains("the batch is still open"));
        }

        assertNotNull(dispatcher.approveProposal(SESSION, id).batchSequenceNumber());
        executable[0] = true;
        dispatcher.endBatch(SESSION, true);

        assertEquals(List.of("approved"), applied);
        assertEquals(List.of(), pendingIds());
    }

    @Test
    public void approvedWhileAFailingCommitRuns_theCardIsPendingAgain() {
        String id = store("approved", () -> { });
        dispatcher.beginBatch(SESSION, "committing");
        dispatcher.queueForBatch(SESSION, failing(), "Failing");
        duringCommit = () -> onAnotherThread(() -> assertRefusedAndPending(id));

        try {
            dispatcher.endBatch(SESSION, true);
            fail("the commit was expected to fail");
        } catch (MutationException expected) {
            // the batch ended with it
        }

        assertTrue(applied.isEmpty());
        assertEquals(List.of(id), pendingIds());
    }

    // ---- wherever it falls ----------------------------------------------------------------------------

    @Test
    public void whereverTheEndFalls_theCardIsAppliedOrPending_neverNeitherAndNeverBoth() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        for (int round = 0; round < 4000; round++) {
            boolean commit = round % 3 != 0;
            applied.clear();
            String id = store("approved", () -> { });
            dispatcher.beginBatch(SESSION, "round " + round);
            dispatcher.queueForBatch(SESSION, applying("own"), "Own");
            Future<?> approval = threads.submit(() -> {
                start.await();
                try {
                    dispatcher.approveProposal(SESSION, id);
                } catch (MutationException endedFirst) {
                    // refused: the card must be pending
                }
                return null;
            });
            Future<?> end = threads.submit(() -> {
                start.await();
                return dispatcher.endBatch(SESSION, commit);
            });
            end.get(20, TimeUnit.SECONDS);
            approval.get(20, TimeUnit.SECONDS);

            boolean ran = applied.contains("approved");
            assertEquals("round " + round + ", commit " + commit + ": the card is "
                    + (ran ? "applied and pending" : "neither applied nor pending"), !ran,
                    pendingIds().contains(id));
            dispatcher.removeProposal(SESSION, id);
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------

    /** Stores a card whose command is rebuilt on approval, after {@code whilePreparing} has run. */
    private String store(String label, Runnable whilePreparing) {
        return dispatcher.storeProposal(SESSION, new PendingProposal(null, "create-element", "Card", () -> {
            whilePreparing.run();
            return new PreparedMutation<>(applying(label), null, null);
        }, StalenessCapture.EMPTY, null, null, null, "ok", Instant.now(), null, null));
    }

    private void assertRefusedAndPending(String id) {
        try {
            dispatcher.approveProposal(SESSION, id);
            fail("the approval was expected to be refused");
        } catch (MutationException refused) {
            assertTrue(refused.getMessage(), refused.getMessage().contains("batch"));
        }
        assertFalse("nothing was written", applied.contains("approved"));
        assertEquals(List.of(id), pendingIds());
    }

    private static final class Declining extends Command implements CommitSkippableCommand {
        @Override
        public String getSkipReason() {
            return "its target is gone";
        }

        @Override
        public boolean changedNothing() {
            return true;
        }
    }

    private static Command failing() {
        return new Command("failing") {
            @Override
            public void execute() {
                throw new IllegalStateException("boom");
            }
        };
    }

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

    private List<String> pendingIds() {
        return dispatcher.getPendingProposalDtos(SESSION).stream().map(dto -> dto.proposalId()).toList();
    }

    /** Runs {@code work} to its end elsewhere. It would not end if the commit held the batch's lock. */
    private void onAnotherThread(Runnable work) {
        try {
            threads.submit(work).get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("the other thread's work did not finish", e);
        }
    }
}

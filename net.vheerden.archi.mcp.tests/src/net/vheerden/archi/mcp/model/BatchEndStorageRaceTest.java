package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;

/**
 * A session's batch and its pending cards live in one context, which is dropped when a batch ends and
 * leaves it empty. A card stored, or a batch opened, at that moment must not be written into the context
 * being dropped: it would be gone although the caller was told it exists.
 */
public class BatchEndStorageRaceTest {

    private static final String SESSION = "batch-end-storage";

    private MutationDispatcher dispatcher;
    private final List<String> applied = new CopyOnWriteArrayList<>();
    private AgentAuthoredCompoundCommand.Notices archi;
    private final ExecutorService threads = Executors.newCachedThreadPool();

    @Before
    public void setUp() {
        archi = AgentAuthoredCompoundCommand.notices;
        AgentAuthoredCompoundCommand.notices = (source, property) -> { }; // no editor model manager headless
        IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setId("model-batch-end-storage");
        model.setDefaults();
        CommandStack stack = new CommandStack();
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
        threads.shutdownNow();
        AgentAuthoredCompoundCommand.notices = archi;
    }

    /** The check for a closed batch runs once the session's context is found and before the card is stored. */
    @Test
    public void batchEndsBetweenFindingTheContextAndStoring_theCardIsPending() {
        for (boolean commit : new boolean[] {true, false}) {
            dispatcher.beginBatch(SESSION, "ends while the card is stored");
            dispatcher.queueForBatch(SESSION, new EndsTheBatch(() -> dispatcher.endBatch(SESSION, commit)), "Closing");

            String id = store();

            assertEquals("commit " + commit, List.of(id), pendingIds());
            assertNotNull(dispatcher.approveProposal(SESSION, id));
            assertEquals("the card can be approved", List.of("approved"), applied);
            applied.clear();
        }
    }

    /**
     * Holds the clean-up of the ended batch just before it drops the context, and opens the next batch
     * there. Whichever of the two then goes first, the new batch must be the open one.
     */
    @Test
    public void batchOpensBetweenTheResetAndTheRemoval_itStaysOpen() throws Exception {
        for (boolean commit : new boolean[] {true, false}) {
            dispatcher.beginBatch(SESSION, "ending");
            CountDownLatch held = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            Future<?> holder = threads.submit(() -> sessions().compute(SESSION, (session, context) -> {
                held.countDown();
                await(release);
                return context;
            }));
            await(held);
            Future<?> end = threads.submit(() -> dispatcher.endBatch(SESSION, commit));
            until("the ended batch is reset", () -> dispatcher.getMode(SESSION) == OperationalMode.GUI_ATTACHED);
            Thread[] opener = new Thread[1];
            Future<?> begin = threads.submit(() -> {
                opener[0] = Thread.currentThread();
                dispatcher.beginBatch(SESSION, "the next one");
            });
            until("the next batch is open, or waits for the clean-up", () -> begin.isDone()
                    || opener[0] != null && opener[0].getState() == Thread.State.BLOCKED);

            release.countDown();
            holder.get(20, TimeUnit.SECONDS);
            end.get(20, TimeUnit.SECONDS);
            begin.get(20, TimeUnit.SECONDS);

            assertEquals("commit " + commit, OperationalMode.BATCH, dispatcher.getMode(SESSION));
            assertEquals("it accepts operations", 1, dispatcher.queueForBatch(SESSION, applying("own"), "Own"));
            dispatcher.endBatch(SESSION, false);
            assertEquals("an ended batch with no cards leaves nothing behind", 0, dispatcher.batchSessionCount());
        }
    }

    @Test
    public void whereverTheEndFalls_theCardIsPendingAndTheNextBatchIsOpen() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        for (int round = 0; round < 4000; round++) {
            boolean opens = round % 2 == 0;
            dispatcher.beginBatch(SESSION, "round " + round);
            Future<?> end = threads.submit(() -> {
                start.await();
                return dispatcher.endBatch(SESSION, true);
            });
            Future<String> other = threads.submit(() -> {
                start.await();
                if (!opens) {
                    return store();
                }
                while (true) {
                    try {
                        dispatcher.beginBatch(SESSION, "next");
                        return null;
                    } catch (IllegalStateException stillOpen) {
                        Thread.onSpinWait();
                    }
                }
            });
            end.get(20, TimeUnit.SECONDS);
            String id = other.get(20, TimeUnit.SECONDS);

            if (opens) {
                assertEquals("round " + round, OperationalMode.BATCH, dispatcher.getMode(SESSION));
                dispatcher.endBatch(SESSION, false);
            } else {
                assertEquals("round " + round, List.of(id), pendingIds());
                dispatcher.removeProposal(SESSION, id);
            }
        }
    }

    private String store() {
        return dispatcher.storeProposal(SESSION, new PendingProposal(null, "create-element", "Card",
                () -> new PreparedMutation<>(applying("approved"), null, null), StalenessCapture.EMPTY, null, null,
                null, "ok", Instant.now(), null, null));
    }

    private List<String> pendingIds() {
        return dispatcher.getPendingProposalDtos(SESSION).stream().map(dto -> dto.proposalId()).toList();
    }

    private Command applying(String label) {
        return new Command(label) {
            @Override
            public void execute() {
                applied.add(label);
            }
        };
    }

    @SuppressWarnings("unchecked")
    private Map<String, MutationContext> sessions() throws ReflectiveOperationException {
        Field field = MutationDispatcher.class.getDeclaredField("batchSessions");
        field.setAccessible(true);
        return (Map<String, MutationContext>) field.get(dispatcher);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue("timed out", latch.await(20, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }

    private static void until(String what, BooleanSupplier reached) throws InterruptedException {
        for (int waited = 0; !reached.getAsBoolean(); waited++) {
            assertTrue(what, waited < 20_000);
            Thread.sleep(1);
        }
    }

    /** A queued command that ends the batch when it is asked whether a card may be stored. */
    private static final class EndsTheBatch extends Command implements BatchClosingCommand {
        private final Runnable end;

        EndsTheBatch(Runnable end) {
            this.end = end;
        }

        @Override
        public Refusal refuseFollower(int seq, Command follower, String tool) {
            return null;
        }

        @Override
        public Refusal refuseProposal(int seq, String tool) {
            end.run();
            return null;
        }
    }
}

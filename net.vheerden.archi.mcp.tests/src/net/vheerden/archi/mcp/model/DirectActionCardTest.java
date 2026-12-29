package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.CommandStack;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;

import net.vheerden.archi.mcp.model.exceptions.MutationException;
import net.vheerden.archi.mcp.response.ErrorCode;
import net.vheerden.archi.mcp.response.dto.ProposalDto;

/**
 * Pins how a card is approved when it stands for work that is not a change on a model's undo history: opening
 * a new model, or writing a model to its file. Such a card runs with no model active, is refused while the
 * session's batch is open, and goes back on the queue only when its work wrote nothing.
 */
public class DirectActionCardTest {

    private static final String SESSION = "direct-action";

    private IArchimateModel active;
    private MutationDispatcher dispatcher;
    private final List<String> ran = new ArrayList<>();

    @Before
    public void setUp() {
        dispatcher = new MutationDispatcher(() -> active);
        dispatcher.setApprovalModeProvider(() -> true);
    }

    private static IArchimateModel model(String id) {
        IArchimateModel model = IArchimateFactory.eINSTANCE.createArchimateModel();
        model.setId(id);
        model.setName(id);
        model.setDefaults();
        model.setAdapter(CommandStack.class, new CommandStack());
        return model;
    }

    private String store(DirectAction action, boolean noModel) {
        return dispatcher.storeProposal(SESSION, PendingProposal.direct("create-model", "Create model 'X'",
                action, noModel, "entity", null, Map.of("name", "X"), "ok", Instant.now(), "effect"));
    }

    private ProposalDto onlyCard() {
        List<ProposalDto> cards = dispatcher.getPendingProposalDtos(SESSION);
        assertEquals(1, cards.size());
        return cards.get(0);
    }

    @Test
    public void shouldRunTheAction_whenNoModelIsOpen() {
        String id = store(() -> {
            ran.add("ran");
            return "made";
        }, true);

        ApprovalResult result = dispatcher.approveProposal(SESSION, id);

        assertEquals(List.of("ran"), ran);
        assertEquals("made", result.entity());
        assertNull(result.batchSequenceNumber());
        assertTrue(dispatcher.getPendingProposalDtos(SESSION).isEmpty());
    }

    @Test
    public void shouldBindACardFlaggedAsHavingNoModel_toNone_evenWithAModelActive() {
        active = model("model-a");
        dispatcher.onModelActive(active);

        store(() -> "made", true);

        assertNull("the card must not claim to change the open model", onlyCard().modelId());
    }

    @Test
    public void shouldRefuseAndKeepTheCard_whileTheSessionsBatchIsOpen() {
        active = model("model-a");
        dispatcher.onModelActive(active);
        String id = store(() -> {
            ran.add("ran");
            return "made";
        }, true);
        dispatcher.beginBatch(SESSION, "work");

        try {
            dispatcher.approveProposal(SESSION, id);
            fail("an open batch must stop the approval");
        } catch (MutationException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("batch"));
        }

        assertTrue("nothing ran", ran.isEmpty());
        assertEquals(id, onlyCard().proposalId());
    }

    @Test
    public void shouldKeepTheCardAndGiveTheReasonAndRemedy_whenTheActionRefuses() {
        String id = store(() -> {
            throw new ModelAccessException("The file has appeared.", ErrorCode.INVALID_PARAMETER, null,
                    "Reject this card.", null);
        }, true);

        try {
            dispatcher.approveProposal(SESSION, id);
            fail("the refusal must reach the approver");
        } catch (MutationException e) {
            assertEquals("The file has appeared. Reject this card.", e.getMessage());
        }

        ProposalDto card = onlyCard();
        assertEquals("the card is pending again under its own id", id, card.proposalId());
        assertNotNull(card.effectDescription());
    }

    @Test
    public void shouldNotPutTheCardBack_whenTheActionLeftSomethingWritten() {
        String id = store(() -> {
            throw new DirectAction.LeftTraces("The file could not be put back.", "Look at it.", null);
        }, true);

        try {
            dispatcher.approveProposal(SESSION, id);
            fail("the failure must reach the approver");
        } catch (MutationException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("could not be put back"));
        }

        assertTrue("the card no longer describes what is there",
                dispatcher.getPendingProposalDtos(SESSION).isEmpty());
    }

    @Test
    public void shouldNotShowTheRawError_norPutTheCardBack_whenTheActionFailsUnexpectedly() {
        String id = store(() -> {
            throw new IllegalStateException("internal detail");
        }, true);

        try {
            dispatcher.approveProposal(SESSION, id);
            fail("the failure must reach the approver");
        } catch (MutationException e) {
            assertTrue(e.getMessage(), !e.getMessage().contains("internal detail"));
        }

        assertTrue(dispatcher.getPendingProposalDtos(SESSION).isEmpty());
    }

    @Test
    public void shouldRunTheActionOnce_whenItIsApprovedAgainWhileItRuns() {
        String[] id = new String[1];
        id[0] = store(() -> {
            ran.add("ran");
            assertNull("the card is already taken", dispatcher.approveProposal(SESSION, id[0]));
            return "made";
        }, true);

        dispatcher.approveProposal(SESSION, id[0]);

        assertEquals(List.of("ran"), ran);
    }

    @Test
    public void shouldApproveACardBoundToItsOwnModel_whileAnotherModelIsActive() {
        IArchimateModel own = model("model-a");
        dispatcher.observeOpen(own);
        active = model("model-b");
        dispatcher.onModelActive(active);
        String id = dispatcher.storeProposal(SESSION, PendingProposal.direct("save-model", "Save", () -> "saved",
                false, null, null, Map.of(), "ok", Instant.now(), "effect")
                .withModel("model-a", "model-a", dispatcher.epochOf(own), true));

        assertEquals("model-a", onlyCard().modelId());
        assertEquals("saved", dispatcher.approveProposal(SESSION, id).entity());
    }
}

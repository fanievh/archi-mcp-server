package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.eclipse.gef.commands.Command;

import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.util.ArchimateModelUtils;

import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;

/**
 * What the spacing tools need to wait for approval: the moves they kept measured without leaving them
 * on the view, the figures the approval card shows, and the rectangles the approve reply reads back.
 */
final class SpacingTrial {

    /** What the card says the measurement is worth. */
    static final String VALIDATION_SUMMARY = "Spacing measured on a trial run that was undone; "
            + "ready for application. Operations queued in an open batch are not included in the measurement." + ProposalBuilder.REVIEWED_OR_REJECT;

    private SpacingTrial() {
    }

    /**
     * Runs {@code kept}, assesses the view, and undoes it. The command is run directly, not on the
     * command stack, so no undo entry is added. A command that fails part-way puts back what it ran, as
     * a dispatched one does. The first failure is what the caller gets, with the undo's suppressed on it.
     *
     * @param ui runs a step on the UI thread
     */
    static AssessLayoutResultDto measure(List<Command> kept, Consumer<Runnable> ui,
            Supplier<AssessLayoutResultDto> assess) {
        List<Command> ran = new ArrayList<>();
        AssessLayoutResultDto measured;
        try {
            ui.accept(() -> {
                for (Command command : kept) {
                    Command entry = new AgentAuthoredCompoundCommand(command);
                    entry.execute();
                    ran.add(entry);
                }
            });
            measured = assess.get();
        } catch (RuntimeException | Error trialFailure) {
            try {
                ComposerSpeculativeReplay.undoReverse(ran, ui);
            } catch (RuntimeException | Error undoFailure) {
                if (undoFailure != trialFailure) trialFailure.addSuppressed(undoFailure);
            }
            throw trialFailure;
        }
        ComposerSpeculativeReplay.undoReverse(ran, ui);
        return measured;
    }

    /**
     * The card's figures: the space added, the steps kept, and the view's rating now and with the change.
     *
     * @param deltas alternating name and value of the space each kept step adds, in pixels
     */
    static Map<String, Object> card(String tool, AssessLayoutResultDto before, AssessLayoutResultDto after,
            Object... deltas) {
        Map<String, Object> card = new LinkedHashMap<>();
        ProposalBuilder.putIfPresent(card, deltas);
        card.put("crossingsBefore", before.edgeCrossingCount());
        card.put("crossingsAfter", after.edgeCrossingCount());
        card.put("achievedRating", after.overallRating());
        SpacingQualityDisclosure.putOnCard(card, tool, before, after);
        return card;
    }

    /** {@code reported} at the rectangles the model holds now; an object no longer in it is left out. */
    static List<MovedViewObjectDto> asHeld(IArchimateModel model, List<MovedViewObjectDto> reported) {
        List<MovedViewObjectDto> held = new ArrayList<>();
        for (MovedViewObjectDto entry : reported) {
            if (ArchimateModelUtils.getObjectByID(model, entry.viewObjectId()) instanceof IDiagramModelObject object) {
                IBounds b = object.getBounds();
                held.add(new MovedViewObjectDto(entry.viewObjectId(), entry.name(), b.getX(), b.getY(),
                        b.getWidth(), b.getHeight()));
            }
        }
        return held;
    }
}

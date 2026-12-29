package net.vheerden.archi.mcp.model;

import java.util.List;

import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * Whether a height the caller gives a note cuts the text Archi draws in it.
 *
 * <p>The height is kept, because a caller may want a fixed size; the response says what the text needs, so
 * the caller does not have to export the view to find the last lines missing. The needed height and the
 * tolerance are the ones {@code assess-layout} counts cut notes with, so a warned note is one it
 * counts.</p>
 */
final class NoteHeightWarning {

    private static final String REMEDY_TOOL = "update-view-object";

    private NoteHeightWarning() {
    }

    /**
     * The warning for {@code obj}, or an empty list: for a call that gives no height, for anything but a
     * note, for a legend (Archi sizes it from its items), for a note that draws no text, and where the text
     * cannot be measured.
     *
     * @param newText         the text the call writes, or null
     * @param newExpression   the label expression the call writes ("" clears it), or null
     * @param styling         the styling the call writes, or null; its font is read
     * @param requestedHeight the height the caller gave, or null
     * @param width           the width the note will have
     * @param height          the height the note will have
     * @param arm             the arm to word the warning for, or null inside a pass that does not report it
     */
    static List<StructuredWarningDto> of(IDiagramModelObject obj, String newText, String newExpression,
            StylingParams styling, Integer requestedHeight, int width, int height, DispatchArm arm) {
        if (arm == null || requestedHeight == null || !(obj instanceof IDiagramModelNote note)
                || note.isLegend()) {
            return List.of();
        }
        String drawn = NoteTextFit.drawnText(note, newText, newExpression);
        if (drawn == null || drawn.isBlank()) {
            return List.of();
        }
        int needed = NoteTextFit.neededNoteHeightOrUnmeasured(drawn, width,
                StylingHelper.fontAfter(note.getFont(), styling));
        if (needed <= height + LayoutQualityAssessor.NOTE_CLIP_TOLERANCE) {
            return List.of();
        }
        String message = "The height given to this note, " + height + " px, cuts its text: Archi needs " + needed
                + " px to draw it at width " + width + ". " + (needed > NoteTextFit.MAX_NOTE_HEIGHT
                        ? "Set height to " + needed + ", or widen the note; without a height the server fits"
                                + " at most " + NoteTextFit.MAX_NOTE_HEIGHT + " px."
                        : "Set height to " + needed + ", or send the note's text or width again without a"
                                + " height and the server fits it.")
                + pending(arm, note.eContainer() == null);
        return List.of(new StructuredWarningDto(StructuredWarningCodes.NOTE_HEIGHT_TOO_SMALL, message,
                REMEDY_TOOL, List.of(note.getId()), needed));
    }

    private static String pending(DispatchArm arm, boolean newNote) {
        return switch (arm) {
            case APPLIED -> "";
            case QUEUED -> " The change is queued and not applied yet, and a change queued before it for the"
                    + " same note is not measured.";
            case AWAITING_APPROVAL -> " The change awaits the human's approval and is not applied yet."
                    + (newNote ? " Until then the note does not exist, and its id in this response is not the"
                            + " one it will get." : "");
        };
    }
}

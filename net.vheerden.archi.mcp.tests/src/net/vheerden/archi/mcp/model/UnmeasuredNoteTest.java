package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import java.util.List;
import java.util.Map;

import org.eclipse.swt.SWTError;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelNote;

import net.vheerden.archi.mcp.response.dto.BulkOperation;
import net.vheerden.archi.mcp.response.dto.BulkOperationResult;
import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.ViewObjectDto;

/**
 * Where the runtime cannot lay text out, a note's text is not measured, and the readers of that measurement
 * say nothing rather than guess: every re-fit keeps the note's height, no {@code NOTE_HEIGHT_TOO_SMALL} is
 * written, and {@code noteClipCount} counts nothing; creating a note without a height fails loudly instead
 * of guessing one. Runs without a display on purpose, which is the case it pins.
 */
public class UnmeasuredNoteTest {

    private static final String SESSION = ViewContentsFixture.SESSION;
    private static final int HEIGHT = 200;
    private static final String LONG_TEXT = "A note whose text would wrap over many lines at this width. ".repeat(12);

    private ViewContentsFixture f;
    private IDiagramModelNote note;

    @Before
    public void setUp() throws Exception {
        // A run with a display measures, so it has nothing to say here; the headless lane's empty-class
        // guard fails this class if that ever happens there.
        assumeTrue("this lane has no display to measure with", NoteTextFit.UNMEASURED
                == NoteTextFit.neededNoteHeightOrUnmeasured(LONG_TEXT, 100, null));
        f = new ViewContentsFixture("model-unmeasured-note");
        note = f.note(f.view, "note-a", 20, 20);
        note.setName("Note");
        // Above the floor, so a fit that ran would have to change it.
        note.getBounds().setHeight(HEIGHT);
    }

    @After
    public void tearDown() {
        if (f != null) {
            f.dispose();
        }
    }

    private static StylingParams fontSize(int size) {
        return new StylingParams(null, null, null, null, null, null, null, null, null, size, null, null, null,
                null, null, null);
    }

    private void assertKept(String what, ViewObjectDto updated) {
        assertEquals(what + ": the note keeps its height", HEIGHT, note.getBounds().getHeight());
        assertEquals(what, HEIGHT, updated.height());
        assertTrue(what + ": no height warning " + updated.structuredWarnings(), updated.structuredWarnings()
                .stream().noneMatch(w -> StructuredWarningCodes.NOTE_HEIGHT_TOO_SMALL.equals(w.code())));
    }

    @Test
    public void shouldKeepTheHeightWarnOfNothingAndCountNothing_onEveryUpdateThatWouldRefit() {
        assertKept("text", f.accessor.updateViewObject(SESSION, "note-a", null, null, null, null, LONG_TEXT,
                null, null, null).entity());
        assertKept("font", f.accessor.updateViewObject(SESSION, "note-a", null, null, null, null, null,
                fontSize(20), null, null).entity());
        assertKept("label expression", f.accessor.updateViewObject(SESSION, "note-a", null, null, null, null,
                null, null, null, "${content}\n" + LONG_TEXT).entity());
        assertEquals("nothing is counted as cut", 0, f.accessor.assessLayout(f.view.getId()).noteClipCount());
    }

    @Test
    public void shouldKeepTheHeight_whenABulkStampWouldRefit() {
        BulkOperationResult row = f.accessor.executeBulk(SESSION, List.of(new BulkOperation(
                "set-view-label-expression", Map.of("viewId", f.view.getId(), "labelExpression",
                        "${name}\n" + LONG_TEXT, "objectTypes", List.of("note")), null)), "label", false, null)
                .operations().get(0);

        assertEquals(1, (int) row.appliedCount());
        assertEquals(HEIGHT, note.getBounds().getHeight());
        assertEquals(List.of(), row.refittedNotes());
    }

    /** Create guesses no height: with nothing measured it refuses rather than answer a floor-height note. */
    @Test
    public void shouldRefuseToCreateANoteWithoutAHeight() {
        int before = f.view.getChildren().size();
        try {
            f.accessor.addNoteToView(SESSION, f.view.getId(), LONG_TEXT, null, null, 10, 400, 220, null, null,
                    null, null);
            fail("a note was created at a height nobody measured");
        } catch (RuntimeException | SWTError expected) {
            // Platforms differ: one without a display raises SWTError (Linux), another a runtime exception.
            assertEquals("nothing was added", before, f.view.getChildren().size());
        }
    }
}

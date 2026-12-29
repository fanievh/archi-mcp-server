package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;

import net.vheerden.archi.mcp.response.dto.BulkOperation;

/**
 * A note is fitted again when an update changes the size of the text Archi draws in it: its font, or the
 * label expression whose result it shows. Checked against Archi's own note figure
 * ({@link ArchiFigureFixture}). It needs a display.
 */
public class NoteFontAndLabelRefitTest {

    private static final String SESSION = ViewContentsFixture.SESSION;
    private static final String BODY = "A note whose text wraps over several lines at this width, so that the "
            + "size of its font decides how tall the note has to be for Archi to draw all of it.";
    private static final String LONG_EXPRESSION = "${content}\\n" + "Extra line.\\n".repeat(12) + "Last line.";

    private ArchiFigureFixture figures;
    private ViewContentsFixture f;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        f = new ViewContentsFixture("model-note-refit");
    }

    @After
    public void tearDown() throws Exception {
        f.dispose();
        figures.close();
    }

    private IDiagramModelNote addNote(IDiagramModelContainer parent, String text) {
        String id = f.accessor.addNoteToView(SESSION, f.view.getId(), text, null, null, 10, 10, 220, null,
                parent == f.view ? null : parent.getId(), null, null).entity().viewObjectId();
        return (IDiagramModelNote) parent.getChildren().stream().filter(o -> o.getId().equals(id)).findFirst()
                .orElseThrow();
    }

    /** Updates the note and checks that the response reports the height the model then holds. */
    private int update(IDiagramModelNote note, Integer height, String text, StylingParams styling,
            String labelExpression) {
        int reported = f.accessor.updateViewObject(SESSION, note.getId(), null, null, null, height, text, styling,
                null, labelExpression).entity().height();
        assertEquals("the reported height is the model's", note.getBounds().getHeight(), reported);
        return reported;
    }

    private static StylingParams font(String name, Integer size, String style) {
        return NoteFitRenderedHeightOracleTest.font(name, size, style);
    }

    /** All the text shows, and one pixel less would cut it. */
    private static void assertFitsExactly(IDiagramModelNote note) {
        assertEquals("cut pixels at " + note.getBounds().getHeight(), 0, ArchiFigureFixture.cut(note));
    }

    @Test
    public void shouldRefit_whenTheFontSizeChanges() {
        IDiagramModelNote note = addNote(f.view, BODY);
        update(note, null, null, font(null, 20, null), null);
        assertFitsExactly(note);
        int at20 = note.getBounds().getHeight();

        update(note, null, null, font(null, 16, null), null);
        assertFitsExactly(note);
        assertTrue("a smaller font needs less", note.getBounds().getHeight() < at20);
    }

    @Test
    public void shouldRefit_whenTheFontNameOrStyleChanges() {
        IDiagramModelNote note = addNote(f.view, BODY.repeat(3));
        update(note, null, null, font("Courier New", null, null), null);
        assertFitsExactly(note);
        update(note, null, null, font(null, null, "bold"), null);
        assertFitsExactly(note);
    }

    @Test
    public void shouldKeepTheHeight_whenTheCallerGivesOne() {
        IDiagramModelNote note = addNote(f.view, BODY);
        assertEquals(90, update(note, 90, null, font(null, 20, null), null));
        assertEquals(95, update(note, 95, null, null, LONG_EXPRESSION));
    }

    @Test
    public void shouldKeepTheHeight_whenOtherStylingChanges() {
        IDiagramModelNote note = addNote(f.view, BODY);
        update(note, 333, null, null, null);
        assertEquals(333, update(note, null, null, new StylingParams("#FFEEAA", null, null, null, null, null,
                "left", null, null, null, null, null, null, null, null, null), null));
    }

    @Test
    public void shouldRefitToTheExpressionsResult_andBackWhenItIsCleared() {
        IDiagramModelNote note = addNote(f.view, BODY);
        int own = note.getBounds().getHeight();

        update(note, null, null, null, LONG_EXPRESSION);
        assertFitsExactly(note);
        assertTrue("the expression draws more than the note's own text", note.getBounds().getHeight() > own);

        assertEquals(own, update(note, null, null, null, ""));
    }

    /** The expression quotes a text the same call replaces, so the fit has to read the new one. */
    @Test
    public void shouldMeasureTheNewText_whenOneCallChangesTextAndExpression() {
        IDiagramModelNote note = addNote(f.view, "Short");
        update(note, null, BODY.repeat(2), null, LONG_EXPRESSION);
        assertFitsExactly(note);
    }

    @Test
    public void shouldMeasureTheExpression_whenOnlyTheTextChanges() {
        IDiagramModelNote note = addNote(f.view, "Short");
        update(note, null, null, null, LONG_EXPRESSION);
        update(note, null, BODY.repeat(2), null, null);
        assertFitsExactly(note);
    }

    /** A text that quotes itself never settles, and Archi draws a fixed sentence for it. */
    @Test
    public void shouldMeasureTheNotesOwnText_whenTheExpressionCannotBeRendered() {
        String own = "${content} " + BODY.repeat(2);
        int expected = addNote(f.view, own).getBounds().getHeight();
        IDiagramModelNote note = addNote(f.view, own);
        update(note, 300, null, null, null);

        assertEquals(expected, update(note, null, null, null, "${content}"));
    }

    @Test
    public void shouldGrowTheParentGroup_whenANoteRefitsToALargerFont() {
        IDiagramModelGroup group = f.group(f.view, "holder", 10, 10, 300, 110);
        IDiagramModelNote note = addNote(group, BODY);

        update(note, null, null, font(null, 24, null), null);

        assertTrue("the note outgrew the group", note.getBounds().getHeight() > 110);
        assertTrue("the group holds it: " + group.getBounds().getHeight(), group.getBounds().getHeight()
                >= note.getBounds().getY() + note.getBounds().getHeight());
    }

    /** A note created by the same bulk call is updated on the other path, before it is on the view. */
    @Test
    public void shouldRefitANoteCreatedInTheSameBulkCall() {
        f.accessor.executeBulk(SESSION, List.of(
                new BulkOperation("add-note-to-view", Map.of("viewId", f.view.getId(), "content", BODY,
                        "x", 10, "y", 10, "width", 220)),
                new BulkOperation("update-view-object", Map.of("viewObjectId", "$0.id", "fontSize", 20)),
                new BulkOperation("add-note-to-view", Map.of("viewId", f.view.getId(), "content", BODY,
                        "x", 10, "y", 400, "width", 220)),
                new BulkOperation("update-view-object", Map.of("viewObjectId", "$2.id",
                        "labelExpression", LONG_EXPRESSION))), "Two notes", false);

        assertEquals(2, f.view.getChildren().size());
        f.view.getChildren().forEach(note -> assertFitsExactly((IDiagramModelNote) note));
    }
}

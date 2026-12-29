package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.BulkMutationResult;
import net.vheerden.archi.mcp.response.dto.BulkOperation;
import net.vheerden.archi.mcp.response.dto.BulkOperationResult;
import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.RefittedNoteDto;

/**
 * {@code set-view-label-expression} in {@code bulk-mutate} fits each note it stamps or clears to the text
 * Archi then draws, as {@code update-view-object} does, and grows the note's group to hold it, in the
 * operation's one undo unit. Checked against Archi's own note figure ({@link ArchiFigureFixture}), so it
 * needs a display.
 */
public class BulkLabelExpressionNoteRefitTest {

    private static final String SESSION = ViewContentsFixture.SESSION;
    private static final String BODY = "A note whose text wraps over several lines at this width, so that the "
            + "text it draws decides how tall the note has to be.";
    private static final String LONG_EXPRESSION = "${content}\n" + "Extra line.\n".repeat(12) + "Last line.";

    private ArchiFigureFixture figures;
    private ViewContentsFixture f;
    private IDiagramModelNote top;
    private IDiagramModelGroup group;
    private IDiagramModelNote inGroup;
    private IDiagramModelNote legend;
    private IDiagramModelObject box;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        f = new ViewContentsFixture("model-bulk-label-refit");
        top = addNote(f.view, "Top", 10, 10);
        group = f.group(f.view, "grp", 300, 20, 260, 140);
        inGroup = addNote(group, "In group", 10, 30);
        legend = addNote(f.view, "Legend", 10, 400);
        legend.setIsLegend(true);
        box = f.object(f.view, "vo-e", f.element("el-e"), 700, 20, 120, 55);
    }

    @After
    public void tearDown() throws Exception {
        f.dispose();
        figures.close();
    }

    private IDiagramModelNote addNote(IDiagramModelContainer parent, String name, int x, int y) {
        String id = f.accessor.addNoteToView(SESSION, f.view.getId(), BODY, null, null, x, y, 220, null,
                parent == f.view ? null : ((IDiagramModelObject) parent).getId(), null, null).entity().viewObjectId();
        IDiagramModelNote note = (IDiagramModelNote) parent.getChildren().stream()
                .filter(o -> o.getId().equals(id)).findFirst().orElseThrow();
        // A template is only stamped on a named object, so that ${name} resolves.
        note.setName(name);
        return note;
    }

    private BulkOperationResult label(String template) {
        BulkMutationResult result = f.accessor.executeBulk(SESSION, List.of(new BulkOperation(
                "set-view-label-expression", Map.of("viewId", f.view.getId(), "labelExpression", template,
                        "objectTypes", List.of("note", "element")), null)), "label", false, null);
        return result.operations().get(0);
    }

    private static int[] rect(IDiagramModelObject o) {
        IBounds b = o.getBounds();
        return new int[] {b.getX(), b.getY(), b.getWidth(), b.getHeight()};
    }

    @Test
    public void shouldFitEachNoteToTheDrawnText_andGrowItsGroup_whenAnExpressionIsSet() {
        int topBefore = top.getBounds().getHeight();
        int inGroupBefore = inGroup.getBounds().getHeight();
        int legendBefore = legend.getBounds().getHeight();

        BulkOperationResult row = label(LONG_EXPRESSION);

        assertEquals("cut pixels, top-level note", 0, ArchiFigureFixture.cut(top));
        assertEquals("cut pixels, note in a group", 0, ArchiFigureFixture.cut(inGroup));
        assertTrue("the expression draws more", top.getBounds().getHeight() > topBefore);
        assertTrue("the expression draws more", inGroup.getBounds().getHeight() > inGroupBefore);
        assertEquals("a legend keeps its height", legendBefore, legend.getBounds().getHeight());
        assertEquals("an element keeps its height", 55, box.getBounds().getHeight());

        IBounds note = inGroup.getBounds();
        assertTrue("the group holds the grown note",
                note.getY() + note.getHeight() <= group.getBounds().getHeight());

        assertEquals(List.of(new RefittedNoteDto(top.getId(), top.getBounds().getHeight()),
                new RefittedNoteDto(inGroup.getId(), inGroup.getBounds().getHeight())), row.refittedNotes());
        assertEquals(List.of("grp"), row.resizedAncestors().stream().map(MovedViewObjectDto::viewObjectId)
                .toList());
        assertEquals(group.getBounds().getHeight(), row.resizedAncestors().get(0).newHeight());
    }

    @Test
    public void shouldFitBackToTheNotesOwnText_whenTheExpressionIsCleared() {
        int topBefore = top.getBounds().getHeight();
        int inGroupBefore = inGroup.getBounds().getHeight();
        label(LONG_EXPRESSION);

        BulkOperationResult row = label("");

        assertEquals(topBefore, top.getBounds().getHeight());
        assertEquals(inGroupBefore, inGroup.getBounds().getHeight());
        assertEquals(2, row.refittedNotes().size());
    }

    @Test
    public void shouldRestoreTheExpressionsHeightsAndGroup_withOneUndo() {
        int[] topBefore = rect(top);
        int[] inGroupBefore = rect(inGroup);
        int[] groupBefore = rect(group);

        label(LONG_EXPRESSION);
        f.accessor.undo(SESSION, 1);

        assertEquals(List.of(topBefore[3], inGroupBefore[3], groupBefore[2], groupBefore[3]),
                List.of(rect(top)[3], rect(inGroup)[3], rect(group)[2], rect(group)[3]));
        assertNull(top.getFeatures().getString(UpdateViewObjectCommand.LABEL_EXPRESSION_FEATURE, null));
    }

    /** A note made by add-note-to-view has no name; it is stamped and fitted all the same. */
    @Test
    public void shouldStampAndFitANamelessNote_whenAnExpressionIsSet() {
        top.setName("");
        int before = top.getBounds().getHeight();

        BulkOperationResult row = label(LONG_EXPRESSION);

        assertEquals(LONG_EXPRESSION,
                top.getFeatures().getString(UpdateViewObjectCommand.LABEL_EXPRESSION_FEATURE, null));
        assertTrue("the expression draws more", top.getBounds().getHeight() > before);
        assertEquals(0, ArchiFigureFixture.cut(top));
        assertTrue("listed as refitted", row.refittedNotes().stream()
                .anyMatch(n -> n.viewObjectId().equals(top.getId())));
    }

    /** A move and resize queued earlier in the call is where the note is fitted, and it is kept. */
    @Test
    public void shouldKeepAnEarlierMoveAndResize_andFitAtTheNewWidth() {
        f.accessor.executeBulk(SESSION, List.of(
                new BulkOperation("update-view-object", Map.of("viewObjectId", top.getId(), "x", 40, "y", 600,
                        "width", 300, "height", 90), null),
                new BulkOperation("set-view-label-expression", Map.of("viewId", f.view.getId(), "labelExpression",
                        LONG_EXPRESSION, "objectTypes", List.of("note")), null)), "move then label", false, null);

        assertEquals(List.of(40, 600, 300), List.of(rect(top)[0], rect(top)[1], rect(top)[2]));
        assertEquals("fitted at the new width", 0, ArchiFigureFixture.cut(top));
        top.getBounds().setHeight(top.getBounds().getHeight() - 1);
        assertTrue("and no taller than that needs", ArchiFigureFixture.cut(top) > 0);
    }

    @Test
    public void shouldNameNoNote_whenNoHeightChanges() {
        BulkMutationResult result = f.accessor.executeBulk(SESSION, List.of(new BulkOperation(
                "set-view-label-expression", Map.of("viewId", f.view.getId(), "labelExpression", "${name}"),
                null)), "label", false, null);

        assertEquals(List.of(), result.operations().get(0).refittedNotes());
    }
}

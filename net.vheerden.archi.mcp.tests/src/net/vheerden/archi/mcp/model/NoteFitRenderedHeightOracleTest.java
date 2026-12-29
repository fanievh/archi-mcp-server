package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Display;
import org.eclipse.draw2d.text.ParagraphTextLayout;
import org.eclipse.jface.preference.IPreferenceStore;
import com.archimatetool.editor.ArchiPlugin;
import com.archimatetool.editor.preferences.IPreferenceConstants;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Checks fitted heights against Archi's own note and group figures ({@link ArchiFigureFixture}): every
 * line of the text has to be inside the figure, in the font the object carries, and the box may hold no
 * more than the text needs. The server's own measure is never consulted, so the two cannot be wrong
 * together. It needs a display.
 */
public class NoteFitRenderedHeightOracleTest {

    private static final int FLOOR = 80;
    private static final int CAP = 600;
    private static final int GROUP_CAP = 800;
    private static final int[] WIDTHS = {120, 185, 240, 333, 440};

    private static final List<String> TEXTS = List.of(
            "Title",
            lines("Line one", 5),
            lines("Short line of thirty chars ok.", 6),
            lines("This line is about sixty characters long, give or take a bit.", 6),
            "The quick brown fox jumps over the lazy dog while the architect reviews the model. ".repeat(4).trim(),
            "• Live component\n→ Data flow\n● Deployed\n◐ Partly deployed\n○ Planned",
            "Heading\n\nFirst paragraph of the note, which wraps at most widths.\n\nSecond one, after a blank line.\n",
            "See https://example.org/architecture/decisions/2026/a-very-long-path-that-no-space-ever-interrupts"
                    + "/until-the-end for the reasoning,\nand end-to-end/straight-through processing notes.");

    private ArchiFigureFixture figures;
    private ViewContentsFixture f;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        f = new ViewContentsFixture("model-note-fit-oracle");
    }

    @After
    public void tearDown() throws Exception {
        f.dispose();
        figures.close();
    }

    private static String lines(String line, int times) {
        return String.join("\n", Collections.nCopies(times, line));
    }

    static StylingParams font(String name, Integer size, String style) {
        return new StylingParams(null, null, null, null, null, null, null, null, name, size, style, null, null,
                null, null, null);
    }

    private IDiagramModelNote addNote(String text, int width, Integer height, StylingParams styling) {
        String id = f.accessor.addNoteToView(ViewContentsFixture.SESSION, f.view.getId(), text, null, null, 10, 10,
                width, height, null, styling, null).entity().viewObjectId();
        return (IDiagramModelNote) find(f.view, id);
    }

    private static IDiagramModelObject find(IDiagramModelContainer in, String id) {
        return in.getChildren().stream().filter(o -> o.getId().equals(id)).findFirst().orElseThrow();
    }

    /** Every text at every width: all of it drawn, and nothing to spare once above the floor. */
    private void assertFitted(StylingParams styling) {
        List<String> wrong = new ArrayList<>();
        for (String text : TEXTS) {
            for (int width : WIDTHS) {
                IDiagramModelNote note = addNote(text, width, null, styling);
                int height = note.getBounds().getHeight();
                int cut = ArchiFigureFixture.cut(note);
                if (height < CAP && cut > 0) {
                    wrong.add("cut by " + cut + ": " + height + " high, " + width + " wide, "
                            + text.substring(0, Math.min(30, text.length())));
                } else if (height > FLOOR && height < CAP) {
                    note.getBounds().setHeight(height - 1);
                    if (ArchiFigureFixture.cut(note) <= 0) {
                        wrong.add("taller than needed: " + height + " high, " + width + " wide, "
                                + text.substring(0, Math.min(30, text.length())));
                    }
                }
            }
        }
        assertTrue(wrong.size() + " wrong\n" + String.join("\n", wrong), wrong.isEmpty());
    }

    @Test
    public void shouldShowEveryLine_inArchisViewFont() {
        assertFitted(null);
    }

    /**
     * In the font the platform's own controls use. On macOS it is larger than the view font, so a fit
     * that measures in it hides a missing margin everywhere but here.
     */
    @Test
    public void shouldShowEveryLine_inTheSystemFont() {
        FontData[] system = new FontData[1];
        Display.getDefault().syncExec(() -> system[0] = Display.getDefault().getSystemFont().getFontData()[0]);
        assertFitted(font(system[0].getName(), system[0].getHeight(), null));
    }

    @Test
    public void shouldShowEveryLine_at9pt() {
        assertFitted(font(null, 9, null));
    }

    @Test
    public void shouldShowEveryLine_at13ptBold() {
        assertFitted(font(null, 13, "bold"));
    }

    @Test
    public void shouldShowEveryLine_at16pt() {
        assertFitted(font(null, 16, null));
    }

    @Test
    public void shouldShowEveryLine_at20pt() {
        assertFitted(font(null, 20, null));
    }

    @Test
    public void shouldStopAtTheCap_whenTheTextNeedsMore() {
        assertEquals(CAP, addNote("word ".repeat(2000).trim(), 185, null, null).getBounds().getHeight());
    }

    /** Archi draws a note whose stored font it cannot read in its view font, so the fit measures that. */
    @Test
    public void shouldMeasureArchisViewFont_whenTheStoredFontIsUnreadable() {
        String text = TEXTS.get(4);
        IDiagramModelNote note = addNote("Title", 240, null, null);
        note.setFont("not a font string");

        f.accessor.updateViewObject(ViewContentsFixture.SESSION, note.getId(), null, null, null, null, text, null,
                null, null);

        assertEquals(addNote(text, 240, null, null).getBounds().getHeight(), note.getBounds().getHeight());
        assertTrue(ArchiFigureFixture.cut(note) <= 0);
    }

    /** A group's label is fitted the same way, above its own larger floor. */
    @Test
    public void shouldShowEveryLineOfAGroupLabel() {
        List<String> wrong = new ArrayList<>();
        for (StylingParams styling : new StylingParams[] {null, font(null, 16, null)}) {
            for (String text : List.of(lines("Line of a label", 18), "Zone of shared services. ".repeat(20).trim(),
                    (TEXTS.get(7) + "\n").repeat(3).trim())) {
                for (int width : new int[] {150, 220, 300}) {
                    String id = f.accessor.addGroupToView(ViewContentsFixture.SESSION, f.view.getId(), text, 10, 10,
                            width, null, null, styling, null).entity().viewObjectId();
                    IDiagramModelGroup group = (IDiagramModelGroup) find(f.view, id);
                    int cut = ArchiFigureFixture.cut(group);
                    if (group.getBounds().getHeight() < GROUP_CAP && cut > 0) {
                        wrong.add("cut by " + cut + ": " + group.getBounds().getHeight() + " high, " + width
                                + " wide, " + text.substring(0, 20));
                    }
                }
            }
        }
        assertTrue(wrong.size() + " wrong\n" + String.join("\n", wrong), wrong.isEmpty());
    }

    /**
     * Archi's word-wrap preference decides how a group label breaks, and the fit reads it: under each of
     * its values every label is drawn in full, and the group is no taller than that needs once above its
     * floor.
     */
    @Test
    public void shouldFitAGroupLabel_underEveryWordWrapStyle() {
        IPreferenceStore store = ArchiPlugin.getInstance().getPreferenceStore();
        int saved = store.getInt(IPreferenceConstants.ARCHIMATE_FIGURE_WORD_WRAP_STYLE);
        List<String> wrong = new ArrayList<>();
        try {
            for (int style : new int[] {ParagraphTextLayout.WORD_WRAP_HARD, ParagraphTextLayout.WORD_WRAP_SOFT,
                    ParagraphTextLayout.WORD_WRAP_TRUNCATE}) {
                store.setValue(IPreferenceConstants.ARCHIMATE_FIGURE_WORD_WRAP_STYLE, style);
                // The last text holds words no line can break, which is where the styles part ways.
                for (String text : List.of(lines("Line of a label", 18), "Zone of shared services. ".repeat(20).trim(),
                        (TEXTS.get(7) + "\n").repeat(3).trim(),
                        ("Zone " + "Unbreakable".repeat(6) + " and a tail of words.\n").repeat(8).trim())) {
                    for (int width : new int[] {150, 220, 300}) {
                        String id = f.accessor.addGroupToView(ViewContentsFixture.SESSION, f.view.getId(), text, 10,
                                10, width, null, null, null, null).entity().viewObjectId();
                        IDiagramModelGroup group = (IDiagramModelGroup) find(f.view, id);
                        int height = group.getBounds().getHeight();
                        String where = "style " + style + ", " + height + " high, " + width + " wide, "
                                + text.substring(0, 20);
                        int cut = ArchiFigureFixture.cut(group);
                        if (height < GROUP_CAP && cut > 0) {
                            wrong.add("cut by " + cut + ": " + where);
                        } else if (height > ArchiModelAccessorImpl.DEFAULT_GROUP_HEIGHT && height < GROUP_CAP) {
                            group.getBounds().setHeight(height - 1);
                            if (ArchiFigureFixture.cut(group) <= 0) {
                                wrong.add("taller than needed: " + where);
                            }
                        }
                    }
                }
            }
        } finally {
            store.setValue(IPreferenceConstants.ARCHIMATE_FIGURE_WORD_WRAP_STYLE, saved);
        }
        assertTrue(wrong.size() + " wrong\n" + String.join("\n", wrong), wrong.isEmpty());
    }
}

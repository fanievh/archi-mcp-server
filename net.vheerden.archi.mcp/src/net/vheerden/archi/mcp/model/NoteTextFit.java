package net.vheerden.archi.mcp.model;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.draw2d.geometry.Dimension;
import org.eclipse.draw2d.text.FlowBox;
import org.eclipse.draw2d.text.FlowPage;
import org.eclipse.draw2d.text.ParagraphTextLayout;
import org.eclipse.draw2d.text.TextFlow;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.archimatetool.editor.ArchiPlugin;
import com.archimatetool.editor.preferences.IPreferenceConstants;
import com.archimatetool.editor.ui.FontFactory;
import com.archimatetool.editor.ui.textrender.TextRenderer;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * The height a note, or a group's label, needs for Archi to draw all of its text.
 *
 * <p>The text is laid out by draw2d with the flow figures, the wrap style, the font and the margins of
 * Archi's own note and group figures, so the answer is the figure's, on each platform and for every
 * break point it knows: a word wider than the box, a hyphen, a script without spaces. A sum over
 * measured words has to imitate all of that, and each thing it misses cuts the last row.</p>
 *
 * <p>One answer serves the height the server fits, the warning on a height the caller set and the
 * assessor's cut-note count, so the three cannot disagree.</p>
 */
final class NoteTextFit {

    private static final Logger logger = LoggerFactory.getLogger(NoteTextFit.class);

    /** A fitted note is never taller than this; text that needs more is cut, and counted as cut. */
    static final int MAX_NOTE_HEIGHT = 600;
    /** A group fitted to its label is never taller than this. */
    static final int MAX_GROUP_LABEL_BAND = 800;
    /** The answer of {@link #neededNoteHeightOrUnmeasured} where text cannot be measured. */
    static final int UNMEASURED = -1;

    /** The margin on each side of a note's text: the default of the grid layout its figure uses. */
    private static final int NOTE_MARGIN = 5;
    /** The margin on each side of a group's label, as its figure sets it. */
    private static final int GROUP_MARGIN = 4;

    private NoteTextFit() {
    }

    /**
     * The height a note needs to show all of {@code text}, margins included; 0 for no text.
     *
     * @param width the note's outer width
     * @param font  the note's stored font, or null for Archi's view font
     * @throws ModelAccessException if the text cannot be laid out
     * @throws SWTError             if the runtime has no display, on some platforms; others raise {@link SWTException}
     */
    static int neededNoteHeight(String text, int width, String font) {
        return layOut(text, width, NOTE_MARGIN, font, false);
    }

    /** The height a new note gets when its caller names none: what the text needs, within floor and cap. */
    static int fittedNoteHeight(String text, int width, String font, int floor) {
        return within(neededNoteHeight(text, width, font), floor, MAX_NOTE_HEIGHT);
    }

    /** The height a new group gets when its caller names none: what the label needs, within floor and cap. */
    static int fittedGroupHeight(String label, int width, String font, int floor) {
        return within(layOut(label, width, GROUP_MARGIN, font, true), floor, MAX_GROUP_LABEL_BAND);
    }

    static int within(int needed, int floor, int cap) {
        return Math.max(floor, Math.min(cap, needed));
    }

    /** As {@link #neededNoteHeight}, but {@link #UNMEASURED} where the runtime cannot measure text. */
    static int neededNoteHeightOrUnmeasured(String text, int width, String font) {
        try {
            return neededNoteHeight(text, width, font);
        } catch (SWTError | SWTException | ModelAccessException e) {
            // SWTError as well as SWTException: the platforms disagree about which of the two a
            // runtime without a display raises.
            logger.warn("Failed to measure a note's text: {}", CallerText.loggedMessage(e.getMessage()));
            return UNMEASURED;
        }
    }

    /**
     * The text Archi draws in {@code note} once a call has written what it asks for: the result of the
     * note's label expression where it has one, its own text otherwise.
     *
     * @param newText       the text the call writes, or null when it leaves the text alone
     * @param newExpression the label expression the call writes ("" clears it), or null when it leaves
     *                      it alone
     */
    static String drawnText(IDiagramModelNote note, String newText, String newExpression) {
        String own = newText != null ? newText : note.getContent();
        String expression = newExpression != null ? newExpression
                : note.getFeatures().getString(TextRenderer.FEATURE_NAME, null);
        if (expression == null || expression.isEmpty()) {
            return own;
        }
        try {
            String drawn = TextRenderer.getDefault().renderWithExpression(holding(note, own), expression);
            return drawn == null || isFailure(drawn) ? own : drawn;
        } catch (RuntimeException | LinkageError e) {
            logger.debug("A note's label expression could not be rendered; its own text is measured", e);
            return own;
        }
    }

    /**
     * {@code note} as it will read once {@code text} is written. An expression can quote the note's text,
     * which a call changing both has not written yet, and can also quote its parent or its view, which a
     * copy would not have. So this is a view of the note itself that answers one question differently.
     */
    private static IDiagramModelNote holding(IDiagramModelNote note, String text) {
        if (text == null || text.equals(note.getContent())) {
            return note;
        }
        return (IDiagramModelNote) Proxy.newProxyInstance(IDiagramModelNote.class.getClassLoader(),
                new Class<?>[] {IDiagramModelNote.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getContent")) {
                        return text;
                    }
                    try {
                        return method.invoke(note, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    /**
     * The name Archi draws in {@code object} when it is called {@code name}: the result of its label expression
     * where it has one. An expression reads the name the object has now, so a name still to come is put in for it.
     */
    static String drawnName(IDiagramModelObject object, String name) {
        String expression = object.getFeatures().getString(TextRenderer.FEATURE_NAME, null);
        if (expression == null || expression.isEmpty()) {
            return name;
        }
        if (!name.equals(object.getName())) {
            expression = expression.replace("${name}", name);
        }
        try {
            String drawn = TextRenderer.getDefault().renderWithExpression(object, expression);
            return drawn == null || isFailure(drawn) ? name : drawn;
        } catch (RuntimeException | LinkageError e) {
            logger.debug("A label expression could not be rendered; the object's own name is measured", e);
            return name;
        }
    }

    /** Archi answers an expression it cannot evaluate with a fixed sentence instead of failing. */
    private static boolean isFailure(String drawn) {
        return drawn.startsWith("*** ") && drawn.endsWith("Error in Label Expression ***");
    }

    /**
     * The size a figure lays {@code name} out in when it leaves {@code room} pixels across for it.
     *
     * @return the width of the widest line, the height of all lines, and their number
     */
    static int[] nameSize(String name, int room, String font) {
        TextFlow[] flow = new TextFlow[1];
        Dimension wrapped = layOut(name, room, font, groupWrapStyle(), flow);
        int widest = widest(flow[0]);
        int line = layOut("Ag", Integer.MAX_VALUE, font, groupWrapStyle(), flow).height;
        return new int[] {widest, wrapped.height, Math.round((float) wrapped.height / Math.max(1, line))};
    }

    /**
     * The room the longest unbreakable piece of {@code name} needs: with less, Archi breaks it inside a word, or
     * cuts the word off where its preference keeps words whole. Laid out in no room at all with words kept whole,
     * every piece stands on its own line, for each break point the layout knows.
     */
    static int longestWord(String name, String font) {
        TextFlow[] flow = new TextFlow[1];
        layOut(name, 1, font, ParagraphTextLayout.WORD_WRAP_HARD, flow);
        return widest(flow[0]);
    }

    private static int widest(TextFlow flow) {
        int widest = 0;
        for (Object fragment : flow.getFragments()) {
            widest = Math.max(widest, ((FlowBox) fragment).getWidth());
        }
        return widest;
    }

    private static int layOut(String text, int width, int margin, String font, boolean group) {
        return text == null || text.isEmpty() ? 0
                : layOut(text, Math.max(1, width - 2 * margin), font,
                        group ? groupWrapStyle() : ParagraphTextLayout.WORD_WRAP_SOFT, new TextFlow[1]).height
                        + 2 * margin;
    }

    /** @param laidOut receives the text flow as laid out, for its lines */
    private static Dimension layOut(String text, int room, String font, int wrapStyle, TextFlow[] laidOut) {
        AtomicReference<Dimension> size = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Display display = Display.getDefault();
        display.syncExec(() -> {
            try {
                FlowPage page = new FlowPage();
                TextFlow flow = new TextFlow(text);
                flow.setLayoutManager(new ParagraphTextLayout(flow, wrapStyle));
                page.add(flow);
                page.setFont(drawnFont(font, display));
                size.set(page.getPreferredSize(room, -1).getCopy());
                page.setSize(room, size.get().height);
                page.validate();
                laidOut[0] = flow;
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        if (failure.get() != null) {
            throw new ModelAccessException("Text measurement failed", failure.get(), ErrorCode.INTERNAL_ERROR);
        }
        return size.get();
    }

    /**
     * The font Archi draws a stored font in: scaled as its preferences say, and its view font where none
     * is stored or the stored one cannot be read. Without a running Archi there are no preferences to
     * read, and the display's system font stands in for the view font. Call it on the UI thread; the
     * font belongs to Archi or the display, so the caller does not dispose it.
     */
    static Font drawnFont(String stored, Display display) {
        try {
            return FontFactory.getViewFont(stored);
        } catch (RuntimeException | LinkageError e) {
            logger.debug("Archi's view font could not be read; the system font stands in for it", e);
        }
        try {
            return FontFactory.get(stored, display.getSystemFont());
        } catch (RuntimeException | LinkageError e) {
            return display.getSystemFont();
        }
    }

    /** How Archi's figures break a label, which its preferences set; a note does not read that setting. */
    private static int groupWrapStyle() {
        ArchiPlugin archi = ArchiPlugin.getInstance();
        return archi == null ? ParagraphTextLayout.WORD_WRAP_SOFT
                : archi.getPreferenceStore().getInt(IPreferenceConstants.ARCHIMATE_FIGURE_WORD_WRAP_STYLE);
    }
}

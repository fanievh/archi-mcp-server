package net.vheerden.archi.mcp.model;

import java.lang.reflect.Field;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.RegistryFactory;
import org.eclipse.draw2d.IFigure;
import org.eclipse.draw2d.geometry.Rectangle;
import org.eclipse.draw2d.text.ParagraphTextLayout;
import org.eclipse.draw2d.text.TextFlow;
import org.eclipse.draw2d.text.TextFragmentBox;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferenceStore;
import org.eclipse.swt.widgets.Display;

import com.archimatetool.editor.ArchiPlugin;
import com.archimatetool.editor.diagram.figures.AbstractDiagramModelObjectFigure;
import com.archimatetool.editor.diagram.figures.diagram.GroupFigure;
import com.archimatetool.editor.diagram.figures.diagram.NoteFigure;
import com.archimatetool.editor.preferences.IPreferenceConstants;
import com.archimatetool.editor.ui.factory.ObjectUIFactory;
import com.archimatetool.editor.ui.textrender.ITextRenderer;
import com.archimatetool.editor.ui.textrender.TextRenderer;
import com.archimatetool.editor.ui.textrender.ViewpointRenderer;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Archi's real note, group and element figures, laid out as the diagram editor lays them out, so a test can ask
 * how much of their text is cut instead of repeating the sum the server sizes them with.
 *
 * <p>The figures need things a test JVM has not got: the editor plug-in's preferences, which name the
 * default view font, and a class that reads its providers from the extension registry when it loads. And
 * one of the label expression renderers, the viewpoint's, reads a file from its bundle, so without one
 * every expression fails. {@link #install()} supplies the first two and leaves the third out, and
 * {@link #close()} undoes that. One thing stays: Archi's font registry keeps the view font it was asked
 * for, so a class that runs later in the same JVM may measure in that font, not the system's. Inside Archi
 * nothing is replaced. The figures need a display.</p>
 */
final class ArchiFigureFixture implements AutoCloseable {

    private final boolean installedPlugin;
    private final List<ITextRenderer> allRenderers;

    private ArchiFigureFixture(boolean installedPlugin) throws Exception {
        this.installedPlugin = installedPlugin;
        this.allRenderers = List.copyOf(renderers());
        if (installedPlugin) {
            renderers().removeIf(ViewpointRenderer.class::isInstance);
        }
    }

    @SuppressWarnings("unchecked")
    private static Collection<ITextRenderer> renderers() throws Exception {
        Field field = TextRenderer.class.getDeclaredField("renderers");
        field.setAccessible(true);
        return (Collection<ITextRenderer>) field.get(TextRenderer.getDefault());
    }

    /** Adds a renderer for label expressions until {@link #close()}. */
    void addRenderer(ITextRenderer renderer) throws Exception {
        renderers().add(renderer);
    }

    static ArchiFigureFixture install() throws Exception {
        boolean install = ArchiPlugin.getInstance() == null;
        if (install) {
            PreferenceStore store = new PreferenceStore();
            // Archi's own default, which its preference initialiser sets.
            store.setDefault(IPreferenceConstants.ARCHIMATE_FIGURE_WORD_WRAP_STYLE,
                    ParagraphTextLayout.WORD_WRAP_SOFT);
            new ArchiPlugin() {
                @Override
                public IPreferenceStore getPreferenceStore() {
                    return store;
                }
            };
            loadProviderRegistry();
        }
        return new ArchiFigureFixture(install);
    }

    /** Loads {@link ObjectUIFactory} against an empty registry when the JVM has none. */
    private static void loadProviderRegistry() throws Exception {
        if (RegistryFactory.getRegistry() == null) {
            IExtensionRegistry empty = RegistryFactory.createRegistry(null, null, null);
            RegistryFactory.setDefaultRegistryProvider(() -> empty);
            try {
                onUiThread(() -> ObjectUIFactory.INSTANCE);
            } finally {
                Class.forName("org.eclipse.core.internal.registry.RegistryProviderFactory")
                        .getMethod("releaseDefault").invoke(null);
            }
        }
    }

    @Override
    public void close() throws Exception {
        renderers().clear();
        renderers().addAll(allRenderers);
        if (installedPlugin) {
            ArchiPlugin.INSTANCE = null;
        }
    }

    /** How many pixels of the note's text its figure cuts off at the bottom; 0 or less when all of it shows. */
    static int cut(IDiagramModelNote note) {
        return cut(note, () -> new NoteFigure(note));
    }

    /** As {@link #cut(IDiagramModelNote)}, for a group's label. */
    static int cut(IDiagramModelGroup group) {
        return cut(group, () -> new GroupFigure(group));
    }

    /**
     * The lowest text fragment against the box that clips it. A fragment's place is relative to the text's
     * page, and the page is clipped to its own bounds, which end a margin above the figure's; measured
     * against the figure's edge without that offset, the cut reads a margin too small.
     */
    private static int cut(IDiagramModelObject object, Callable<AbstractDiagramModelObjectFigure> build) {
        return onUiThread(() -> {
            AbstractDiagramModelObjectFigure figure = build.call();
            figure.setBounds(new Rectangle(0, 0, object.getBounds().getWidth(), object.getBounds().getHeight()));
            figure.refreshVisuals();
            figure.validate();
            TextFlow flow = (TextFlow) figure.getTextControl();
            IFigure page = flow.getParent();
            int bottom = 0;
            for (Object fragment : flow.getFragments()) {
                TextFragmentBox box = (TextFragmentBox) fragment;
                bottom = Math.max(bottom, box.getBaseline() + box.getDescent());
            }
            int pageBottom = page.getBounds().y + page.getBounds().height;
            return page.getBounds().y + bottom - Math.min(pageBottom, figure.getBounds().height);
        });
    }

    /**
     * Where Archi's figure for {@code object} puts its name, as {@code [x, y, width, height]} relative to the
     * box and not clipped to it.
     */
    static int[] nameBox(IDiagramModelObject object) {
        return onUiThread(() -> {
            AbstractDiagramModelObjectFigure figure = figure(object);
            figure.setBounds(new Rectangle(0, 0, object.getBounds().getWidth(), object.getBounds().getHeight()));
            figure.refreshVisuals();
            figure.validate();
            TextFlow flow = (TextFlow) figure.getTextControl();
            IFigure page = flow.getParent();
            int left = Integer.MAX_VALUE;
            int right = 0;
            int bottom = 0;
            for (Object fragment : flow.getFragments()) {
                TextFragmentBox box = (TextFragmentBox) fragment;
                left = Math.min(left, box.getX());
                right = Math.max(right, box.getX() + box.getWidth());
                bottom = Math.max(bottom, box.getBaseline() + box.getDescent());
            }
            return new int[] {page.getBounds().x + left, page.getBounds().y, right - left, bottom};
        });
    }

    /** How many pixels of the element's name its box cuts off, at the top or the bottom; 0 when none. */
    static int cut(IDiagramModelArchimateObject element) {
        return shown(element).cut();
    }

    /**
     * What Archi shows of an object's name.
     *
     * @param cut    how many pixels of its lines are clipped, at the top or the bottom
     * @param broken whether a line ends inside a word
     * @param lines  the text of each line
     */
    record Shown(int cut, boolean broken, List<String> lines) {

        boolean whole() {
            return cut == 0 && !broken;
        }
    }

    /**
     * Reads the lines of the name from the figure. Every figure clips what it holds to its own bounds, so the
     * lines are held against the bounds of all of them, from the text's page up to the box.
     */
    static Shown shown(IDiagramModelObject object) {
        return onUiThread(() -> {
            AbstractDiagramModelObjectFigure figure = figure(object);
            figure.setBounds(new Rectangle(0, 0, object.getBounds().getWidth(), object.getBounds().getHeight()));
            figure.refreshVisuals();
            figure.validate();
            TextFlow flow = (TextFlow) figure.getTextControl();
            Rectangle clip = figure.getBounds().getCopy();
            for (IFigure holder = flow.getParent(); holder != figure; holder = holder.getParent()) {
                clip.intersect(holder.getBounds());
            }
            int pageTop = flow.getParent().getBounds().y;
            String text = flow.getText();
            BreakIterator breaks = BreakIterator.getLineInstance();
            breaks.setText(text);
            int cut = 0;
            boolean broken = false;
            int end = 0;
            List<String> lines = new ArrayList<>();
            for (Object fragment : flow.getFragments()) {
                TextFragmentBox box = (TextFragmentBox) fragment;
                cut = Math.max(cut, clip.y - (pageTop + box.getBaseline() - box.getAscent()));
                cut = Math.max(cut, pageTop + box.getBaseline() + box.getDescent() - (clip.y + clip.height));
                broken |= box.offset > 0 && box.offset == end && !breaks.isBoundary(end);
                end = box.offset + box.length;
                lines.add(text.substring(box.offset, end));
            }
            return new Shown(cut, broken, lines);
        });
    }

    /** The figure Archi draws the object with. The extension registry that names it is empty in a test JVM. */
    private static AbstractDiagramModelObjectFigure figure(IDiagramModelObject object) throws Exception {
        if (object instanceof IDiagramModelGroup) {
            return new GroupFigure(object);
        }
        IArchimateElement element = ((IDiagramModelArchimateObject) object).getArchimateElement();
        String type = element.eClass().getName();
        for (String shared : List.of("Collaboration", "Event", "Function", "Interaction", "Interface", "Process",
                "Service")) {
            if (type.endsWith(shared)) {
                type = shared;
            }
        }
        type = type.equals("BusinessObject") || type.equals("DataObject") ? "Object" : type;
        AbstractDiagramModelObjectFigure figure = (AbstractDiagramModelObjectFigure) Class
                .forName("com.archimatetool.editor.diagram.figures.elements." + type + "Figure")
                .getConstructor().newInstance();
        figure.setDiagramModelObject(object);
        return figure;
    }

    private static <T> T onUiThread(Callable<T> work) {
        AtomicReference<T> answer = new AtomicReference<>();
        AtomicReference<Exception> failure = new AtomicReference<>();
        Display.getDefault().syncExec(() -> {
            try {
                answer.set(work.call());
            } catch (Exception e) {
                failure.set(e);
            }
        });
        if (failure.get() != null) {
            throw new IllegalStateException(failure.get());
        }
        return answer.get();
    }
}

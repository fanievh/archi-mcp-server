package net.vheerden.archi.mcp.model;

import java.beans.PropertyChangeListener;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CommandStack;
import org.eclipse.gef.commands.CompoundCommand;

import com.archimatetool.editor.model.IEditorModelManager;
import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

/**
 * One model with one view, driven through a real accessor and a real command stack, for tests that
 * compare a view's geometry before and after a layout call. View objects are addressed by name.
 */
final class AccessorViewFixture {

    static final String SESSION = "view-fixture-session";

    final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    final CommandStack stack = new CommandStack();
    final IArchimateModel model = factory.createArchimateModel();
    final IArchimateDiagramModel view = factory.createArchimateDiagramModel();
    final MutationDispatcher dispatcher;
    final ArchiModelAccessorImpl accessor;
    private int nextRelationship;

    AccessorViewFixture() {
        this(ArchiModelAccessorImpl::new);
    }

    /** With an accessor of the caller's own making, for a test that replaces one of its steps. */
    AccessorViewFixture(
            BiFunction<IEditorModelManager, MutationDispatcher, ArchiModelAccessorImpl> maker) {
        model.setName("Fixture");
        model.setId("model-fixture");
        model.setDefaults();
        model.setAdapter(CommandStack.class, stack);
        view.setId("view-fixture");
        view.setName("Fixture view");
        model.getFolder(FolderType.DIAGRAMS).getElements().add(view);
        dispatcher = new MutationDispatcher(() -> model) {
            @Override
            public void dispatchImmediate(Command command) {
                stack.execute(new AgentAuthoredCompoundCommand(plain(command)));
            }
            @Override
            protected void dispatchCommand(Command command) {
                stack.execute(new AgentAuthoredCompoundCommand(plain(command)));
            }
        };
        dispatcher.setApprovalModeProvider(() -> false);
        accessor = maker.apply(new OneModelManager(model), dispatcher);
    }

    void dispose() {
        accessor.dispose();
    }

    String viewId() {
        return view.getId();
    }

    /** The compound without Archi's notification events, which need a UI thread. */
    static Command plain(Command command) {
        if (command instanceof CompoundCommand compound) {
            CompoundCommand copy = new CompoundCommand(compound.getLabel());
            for (Object child : compound.getCommands()) {
                copy.add(plain((Command) child));
            }
            return copy;
        }
        return command;
    }

    IDiagramModelGroup group(String name, int x, int y, int w, int h, IDiagramModelContainer parent) {
        IDiagramModelGroup group = factory.createDiagramModelGroup();
        group.setId("vo-" + name);
        group.setName(name);
        group.setBounds(x, y, w, h);
        (parent == null ? view : parent).getChildren().add(group);
        return group;
    }

    IDiagramModelArchimateObject box(String name, int x, int y, int w, int h,
            IDiagramModelContainer parent) {
        return box(factory.createBusinessProcess(), name, x, y, w, h, parent);
    }

    IDiagramModelArchimateObject box(IArchimateElement element, String name, int x, int y, int w,
            int h, IDiagramModelContainer parent) {
        element.setId("el-" + name);
        element.setName(name);
        model.getDefaultFolderForObject(element).getElements().add(element);
        IDiagramModelArchimateObject object = factory.createDiagramModelArchimateObject();
        object.setId("vo-" + name);
        object.setArchimateElement(element);
        object.setBounds(x, y, w, h);
        (parent == null ? view : parent).getChildren().add(object);
        return object;
    }

    /** A 100x60 note. With a target it is anchored to the target's right edge at this offset, and stands there. */
    IDiagramModelNote note(String name, IDiagramModelContainer parent, IDiagramModelObject target, int dx, int dy) {
        IDiagramModelNote note = factory.createDiagramModelNote();
        note.setId("vo-" + name);
        note.setName(name);
        note.setContent(name);
        note.setBounds(2600, 40, 100, 60);
        (parent == null ? view : parent).getChildren().add(note);
        if (target != null) {
            anchor(note, target, dx, dy);
        }
        return note;
    }

    /** Anchors {@code follower} to the right edge of {@code target}, and puts it there. */
    void anchor(IDiagramModelObject follower, IDiagramModelObject target, int dx, int dy) {
        follower.getFeatures().putString(AnchorResolver.ANCHOR_TARGET_FEATURE, target.getId());
        follower.getFeatures().putString(AnchorResolver.ANCHOR_EDGE_FEATURE, "right");
        follower.getFeatures().putString(AnchorResolver.ANCHOR_DX_FEATURE, String.valueOf(dx));
        follower.getFeatures().putString(AnchorResolver.ANCHOR_DY_FEATURE, String.valueOf(dy));
        IBounds t = target.getBounds();
        follower.setBounds(t.getX() + t.getWidth() + dx, t.getY() + dy, follower.getBounds().getWidth(),
                follower.getBounds().getHeight());
    }

    /** How far {@code follower} stands from the right edge and the top of {@code target}. */
    static String offset(IDiagramModelObject follower, IDiagramModelObject target) {
        IBounds f = follower.getBounds();
        IBounds t = target.getBounds();
        return (f.getX() - t.getX() - t.getWidth()) + "," + (f.getY() - t.getY());
    }

    /** The view object with this id, at any depth; it must be on the view. */
    IDiagramModelObject object(String id) {
        IDiagramModelObject found = find(view, id);
        if (found == null) {
            throw new AssertionError("not on the view: " + id);
        }
        return found;
    }

    private static IDiagramModelObject find(IDiagramModelContainer container, String id) {
        for (IDiagramModelObject child : container.getChildren()) {
            IDiagramModelObject found = child.getId().equals(id) ? child
                    : child instanceof IDiagramModelContainer nested ? find(nested, id) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    void connect(IDiagramModelArchimateObject source, IDiagramModelArchimateObject target) {
        IArchimateRelationship relationship = factory.createFlowRelationship();
        relationship.setId("rel-" + (++nextRelationship));
        relationship.setSource(source.getArchimateElement());
        relationship.setTarget(target.getArchimateElement());
        model.getFolder(FolderType.RELATIONS).getElements().add(relationship);
        var connection = factory.createDiagramModelArchimateConnection();
        connection.setId("vc-" + nextRelationship);
        connection.setArchimateRelationship(relationship);
        connection.connect(source, target);
    }

    /**
     * Two bands of connected boxes on which each spacing tool keeps at least one step; returns the lower one.
     *
     * @param close 10 px apart and wired straight down, which the group spacing tool needs
     */
    IDiagramModelGroup twoBands(boolean close) {
        int pitch = 260;
        IDiagramModelGroup upper = group("Upper", 20, 20, 1700, 200, null);
        IDiagramModelGroup lower = group("Lower", 20, close ? 230 : 260, 1700, 560, null);
        List<IDiagramModelArchimateObject> top = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            top.add(box("Top" + i, 20 + i * pitch, 60, 220, 90, upper));
        }
        int[] columns = {1, 2, 4, 5, 1, 2, 3, 5};
        for (int i = 0; i < columns.length; i++) {
            connect(box("Under" + i, 20 + columns[i] * pitch, i < 4 ? 60 : 420, 220, 80, lower),
                    top.get(close ? columns[i] : 5 - columns[i]));
        }
        return lower;
    }

    /** {@code [x, y, width, height]} on the canvas, not relative to the parent. */
    int[] absolute(IDiagramModelObject object) {
        IBounds b = object.getBounds();
        int x = b.getX();
        int y = b.getY();
        Object parent = object.eContainer();
        while (parent instanceof IDiagramModelObject p) {
            x += p.getBounds().getX();
            y += p.getBounds().getY();
            parent = p.eContainer();
        }
        return new int[] {x, y, b.getWidth(), b.getHeight()};
    }

    /** Every box's stored rectangle and every connection's bendpoints, keyed by view-object id. */
    Map<String, String> snapshot() {
        Map<String, String> all = new LinkedHashMap<>();
        collect(view, all);
        return all;
    }

    /** Every box's stored rectangle, keyed by view-object id. */
    Map<String, String> boxes() {
        Map<String, String> all = snapshot();
        all.keySet().removeIf(id -> id.startsWith("vc-"));
        return all;
    }

    private static void collect(IDiagramModelContainer container, Map<String, String> all) {
        for (IDiagramModelObject child : container.getChildren()) {
            IBounds b = child.getBounds();
            all.put(child.getId(), b.getX() + "," + b.getY() + " " + b.getWidth() + "x" + b.getHeight());
            for (var connection : child.getSourceConnections()) {
                StringBuilder route = new StringBuilder();
                for (var bp : connection.getBendpoints()) {
                    route.append(' ').append(bp.getStartX()).append(',').append(bp.getStartY())
                            .append('/').append(bp.getEndX()).append(',').append(bp.getEndY());
                }
                all.put(connection.getId(), route.toString());
            }
            if (child instanceof IDiagramModelContainer nested) {
                collect(nested, all);
            }
        }
    }

    private static final class OneModelManager implements IEditorModelManager {
        private final List<IArchimateModel> models;
        private final List<PropertyChangeListener> listeners = new ArrayList<>();

        OneModelManager(IArchimateModel model) {
            this.models = List.of(model);
        }

        @Override public List<IArchimateModel> getModels() { return models; }
        @Override public void addPropertyChangeListener(PropertyChangeListener l) { listeners.add(l); }
        @Override public void removePropertyChangeListener(PropertyChangeListener l) { listeners.remove(l); }
        @Override public IArchimateModel createNewModel() { return null; }
        @Override public void registerModel(IArchimateModel m) {}
        @Override public IArchimateModel openModel(File file) { return null; }
        @Override public void openModel(IArchimateModel m) {}
        @Override public IArchimateModel loadModel(File file) { return null; }
        @Override public IArchimateModel load(File file) { return null; }
        @Override public boolean closeModel(IArchimateModel m) { return false; }
        @Override public boolean closeModel(IArchimateModel m, boolean askSave) { return false; }
        @Override public boolean isModelLoaded(File file) { return false; }
        @Override public boolean isModelDirty(IArchimateModel m) { return false; }
        @Override public boolean saveModel(IArchimateModel m) { return false; }
        @Override public boolean saveModelAs(IArchimateModel m) { return false; }
        @Override public void saveState() {}
        @Override public void firePropertyChange(Object src, String p, Object oldV, Object newV) {}
    }
}

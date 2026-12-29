package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.gef.commands.Command;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.FolderType;
import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IArchimateFactory;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IArchimateRelationship;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;
import com.archimatetool.model.IFolder;

/**
 * Undo of a delete or a clear puts every view connection back at the place it held in both of its
 * ends' lists. {@code IDiagramModelConnection.reconnect()} appends, so a removal that restores with
 * it alone moves the middle connection of three behind its neighbours. The order is what Archi
 * saves and what several view reads list by, so it is part of what undo owes.
 */
public class ConnectionOrderUndoTest {

    private final IArchimateFactory factory = IArchimateFactory.eINSTANCE;
    private IArchimateModel model;
    private IArchimateDiagramModel view;
    private IDiagramModelArchimateObject a;
    private IDiagramModelArchimateObject b;
    private IDiagramModelArchimateObject c;
    private IDiagramModelArchimateObject hub;

    @Before
    public void setUp() {
        model = factory.createArchimateModel();
        model.setDefaults();
        view = newView("View");
        a = place("A");
        b = place("B");
        c = place("C");
        hub = place("Hub");
        // Created out of z-order, so neither walking the objects nor appending reproduces the lists.
        connect(c, hub);
        connect(a, hub);
        connect(b, hub);
        connect(hub, b);
        connect(hub, a);
        connect(hub, c);
    }

    @Test
    public void clearView_shouldRestoreTheOrder() {
        assertOrderSurvives(new ClearViewCommand(view));
    }

    @Test
    public void deleteElement_shouldRestoreTheOrder_whenItsConnectionIsTheMiddleOne() {
        IArchimateElement middle = a.getArchimateElement();
        assertOrderSurvives(new DeleteElementCommand(middle, DeleteCascade.ofElement(middle)));
    }

    @Test
    public void deleteRelationship_shouldRestoreTheOrder_whenItsConnectionIsTheMiddleOne() {
        IArchimateRelationship middle = ((IDiagramModelArchimateConnection) hub.getTargetConnections().get(1))
                .getArchimateRelationship();
        assertOrderSurvives(new DeleteRelationshipCommand(middle, DeleteCascade.ofRelationship(middle)));
    }

    @Test
    public void deleteView_shouldRestoreTheOrder_onTheDeletedView() {
        assertOrderSurvives(delete(view));
    }

    @Test
    public void deleteView_shouldRestoreTheOrder_onAnotherViewThatShowsIt() {
        IArchimateDiagramModel shown = newView("Shown");
        IDiagramModelReference reference = factory.createDiagramModelReference();
        reference.setReferencedModel(shown);
        view.getChildren().add(reference);
        plain(reference, hub);
        plain(hub, reference);
        connect(b, hub);
        connect(hub, c);

        assertOrderSurvives(delete(shown));
    }

    private void assertOrderSurvives(Command command) {
        List<String> before = order();
        command.execute();
        assertNotEquals("the command must take connections off, or the test proves nothing", before, order());
        command.undo();
        assertEquals("undo", before, order());
        command.redo();
        command.undo();
        assertEquals("redo, then undo", before, order());
    }

    /** Every object's outgoing and incoming list, by connection id, in order. */
    private List<String> order() {
        List<String> order = new ArrayList<>();
        for (IDiagramModelObject object : view.getChildren()) {
            order.add(object.getId() + " out " + ids(object.getSourceConnections()));
            order.add(object.getId() + " in " + ids(object.getTargetConnections()));
        }
        return order;
    }

    private static List<String> ids(List<IDiagramModelConnection> connections) {
        return connections.stream().map(IDiagramModelConnection::getId).toList();
    }

    private Command delete(IArchimateDiagramModel target) {
        IFolder folder = (IFolder) target.eContainer();
        return new DeleteViewCommand(target, folder, folder.getElements().indexOf(target));
    }

    private IArchimateDiagramModel newView(String name) {
        IArchimateDiagramModel created = factory.createArchimateDiagramModel();
        created.setName(name);
        model.getFolder(FolderType.DIAGRAMS).getElements().add(created);
        return created;
    }

    private IDiagramModelArchimateObject place(String name) {
        IArchimateElement element = factory.createApplicationComponent();
        element.setName(name);
        model.getFolder(FolderType.APPLICATION).getElements().add(element);
        IDiagramModelArchimateObject object = factory.createDiagramModelArchimateObject();
        object.setArchimateElement(element);
        ((IDiagramModelContainer) view).getChildren().add(object);
        return object;
    }

    private void connect(IDiagramModelArchimateObject source, IDiagramModelArchimateObject target) {
        IArchimateRelationship relationship = factory.createServingRelationship();
        relationship.connect(source.getArchimateElement(), target.getArchimateElement());
        model.getFolder(FolderType.RELATIONS).getElements().add(relationship);
        IDiagramModelArchimateConnection connection = factory.createDiagramModelArchimateConnection();
        connection.setArchimateRelationship(relationship);
        connection.connect(source, target);
    }

    private void plain(IDiagramModelObject source, IDiagramModelObject target) {
        factory.createDiagramModelConnection().connect(source, target);
    }
}

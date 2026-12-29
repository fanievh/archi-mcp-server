package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IConnectable;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateConnection;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelImage;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.IDiagramModelReference;

import net.vheerden.archi.mcp.response.dto.RemoveFromViewResultDto;
import net.vheerden.archi.mcp.response.dto.OperationFactsDto;

/**
 * What taking one object or connection off a view takes with it, and how a removal names what it
 * removes.
 *
 * <p>The cascade is Archi's own: {@code DiagramCommandFactory.createDeleteDiagramObjectCommand}
 * deletes, with an object, every connection attached to it or to anything inside it, and
 * {@code createDeleteDiagramConnectionCommand} first deletes every connection attached to the
 * connection it deletes, recursively. No type is excluded. A connection left attached to something
 * that is no longer in the model is saved as a reference the file cannot resolve, so the model
 * fails to reopen.</p>
 */
final class ViewRemoval {

    private ViewRemoval() {
    }

    /**
     * What removing {@code removed} takes, one list per kind: every view object nested inside it,
     * and every connection {@link #cascade} names. A kind with nothing in it is null, so it is left
     * out of the reply.
     */
    static RemoveFromViewResultDto result(IDiagramModelObject removed, String type) {
        List<String> objects = new ArrayList<>();
        if (removed instanceof IDiagramModelContainer container) {
            descendants(container, objects);
        }
        List<String> connections = cascade(removed).stream().map(IDiagramModelConnection::getId).toList();
        return new RemoveFromViewResultDto(removed.getId(), type, connections.isEmpty() ? null : connections,
                objects.isEmpty() ? null : objects);
    }

    private static void descendants(IDiagramModelContainer container, List<String> into) {
        for (IDiagramModelObject child : container.getChildren()) {
            into.add(child.getId());
            if (child instanceof IDiagramModelContainer nested) {
                descendants(nested, into);
            }
        }
    }

    /**
     * What removing {@code removed} takes, read before the first disconnect: the connections of
     * {@code cascade} still joined to an end, and everything nested in the object. Nothing when the
     * object is off its view already, because what went then went with whatever took it off.
     *
     * @param holder what {@code removed} is taken out of; null when it is out already
     * @param slots  {@link #slots} of at least {@code cascade}
     */
    static OperationFactsDto taken(IConnectable removed, EObject holder,
            List<? extends IDiagramModelConnection> cascade, Map<IDiagramModelConnection, int[]> slots) {
        EObject top = holder;
        while (top != null && !(top instanceof IDiagramModel)) {
            top = top.eContainer();
        }
        if (top == null) {
            return OperationFactsDto.cascaded(null, null);
        }
        List<String> objects = new ArrayList<>();
        if (removed instanceof IDiagramModelContainer container) {
            descendants(container, objects);
        }
        return OperationFactsDto.cascaded(objects, cascade.stream()
                .filter(connection -> slots.get(connection)[0] >= 0 || slots.get(connection)[1] >= 0)
                .map(IDiagramModelConnection::getId).toList());
    }

    /**
     * Where each connection sits in its source's outgoing list and its target's incoming list,
     * read before a removal disconnects it, so an undo can put it back there rather than at the end.
     */
    static Map<IDiagramModelConnection, int[]> slots(List<? extends IDiagramModelConnection> connections) {
        Map<IDiagramModelConnection, int[]> slots = new IdentityHashMap<>();
        for (IDiagramModelConnection connection : connections) {
            slots.put(connection, new int[] {
                    connection.getSource() == null ? -1 : connection.getSource().getSourceConnections().indexOf(connection),
                    connection.getTarget() == null ? -1 : connection.getTarget().getTargetConnections().indexOf(connection)});
        }
        return slots;
    }

    /**
     * Reconnects every connection {@link #slots} read, then moves each back to the place it held in
     * both of its ends' lists. Lowest place first, so each move lands among neighbours already back.
     */
    static void reconnectInPlace(Map<IDiagramModelConnection, int[]> slots) {
        slots.keySet().forEach(IDiagramModelConnection::reconnect);
        for (int end = 0; end < 2; end++) {
            int side = end;
            List<IDiagramModelConnection> ordered = new ArrayList<>(slots.keySet());
            ordered.sort(Comparator.comparingInt(connection -> slots.get(connection)[side]));
            for (IDiagramModelConnection connection : ordered) {
                IConnectable owner = side == 0 ? connection.getSource() : connection.getTarget();
                int place = slots.get(connection)[side];
                if (owner == null || place < 0) {
                    continue;
                }
                org.eclipse.emf.common.util.EList<IDiagramModelConnection> list =
                        side == 0 ? owner.getSourceConnections() : owner.getTargetConnections();
                list.move(Math.min(place, list.size() - 1), connection);
            }
        }
    }

    /**
     * Every connection removing {@code removed} takes with it, in a stable order: those attached to
     * the object (or, for a connection, to the connection itself) and its descendants first, then,
     * recursively, those attached to the connections already listed. A connection being removed is
     * never listed as its own cascade.
     */
    static List<IDiagramModelConnection> cascade(IConnectable removed) {
        Set<IDiagramModelConnection> found = new LinkedHashSet<>();
        attachedTo(removed, found);
        List<IDiagramModelConnection> ordered = new ArrayList<>(found);
        for (int i = 0; i < ordered.size(); i++) {
            for (IDiagramModelConnection onIt : attached(ordered.get(i))) {
                if (onIt != removed && found.add(onIt)) {
                    ordered.add(onIt);
                }
            }
        }
        return ordered;
    }

    private static void attachedTo(IConnectable connectable, Set<IDiagramModelConnection> found) {
        found.addAll(attached(connectable));
        if (connectable instanceof IDiagramModelContainer container) {
            for (IDiagramModelObject child : container.getChildren()) {
                attachedTo(child, found);
            }
        }
    }

    private static List<IDiagramModelConnection> attached(IConnectable connectable) {
        List<IDiagramModelConnection> attached = new ArrayList<>(connectable.getSourceConnections());
        attached.addAll(connectable.getTargetConnections());
        return attached;
    }

    /**
     * The {@code removedObjectType} a removal reports: the coarse nouns callers branch on for the
     * kinds the add tools place, {@code connection} for a connection that is not an ArchiMate one,
     * and the Archi type name for any other view object.
     */
    static String typeToken(EObject removed) {
        return switch (removed) {
            case IDiagramModelArchimateObject o -> "viewObject";
            case IDiagramModelGroup g -> "group";
            case IDiagramModelNote n -> "note";
            case IDiagramModelReference r -> "viewReference";
            case IDiagramModelImage i -> "image";
            case IDiagramModelArchimateConnection c -> "viewConnection";
            case IDiagramModelConnection c -> "connection";
            default -> removed.eClass().getName();
        };
    }

    /**
     * What an approval card says it removes, e.g. {@code view reference to 'Other'}. An element
     * reads {@code ApplicationComponent 'name'} and an ArchiMate connection
     * {@code connection (ServingRelationship)}; either degrades to {@code view object} or
     * {@code connection (unknown)} when the id no longer resolves.
     */
    static String subject(EObject removed) {
        return switch (removed) {
            case IDiagramModelArchimateObject o when o.getArchimateElement() != null ->
                    elementInfo(o.getArchimateElement());
            case IDiagramModelArchimateObject o -> "view object";
            case IDiagramModelGroup g -> "group" + quoted(g.getName());
            case IDiagramModelNote n -> "note";
            case IDiagramModelReference r -> "view reference"
                    + (r.getReferencedModel() == null ? "" : " to" + quoted(r.getReferencedModel().getName()));
            case IDiagramModelImage i -> "image";
            case IDiagramModelArchimateConnection c when c.getArchimateRelationship() != null ->
                    "connection (" + c.getArchimateRelationship().eClass().getName() + ")";
            case IDiagramModelArchimateConnection c -> "connection (unknown)";
            case IDiagramModelConnection c -> "connection";
            case IDiagramModelObject o -> o.eClass().getName();
            case null, default -> "view object";
        };
    }

    private static String elementInfo(IArchimateElement el) {
        return el.eClass().getName() + " '" + el.getName() + "'";
    }

    private static String quoted(String name) {
        return name == null || name.isBlank() ? "" : " '" + name + "'";
    }
}

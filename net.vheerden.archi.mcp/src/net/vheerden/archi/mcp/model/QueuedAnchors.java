package net.vheerden.archi.mcp.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.commands.Command;

import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * What an open batch has queued about anchored objects: the anchors its commands declare, and the
 * objects it adds. Until the commit an anchor is on no object and an added object is on no view, so a
 * walk of the live view finds neither.
 *
 * @param declared {@code object id → {target, edge, dx, dy}}, a cleared anchor having a null target
 * @param added    {@code object id → object and the container its add names}, less what a later queued
 *                 command takes off its view again
 */
record QueuedAnchors(Map<String, String[]> declared, Map<String, QueuedViewObject> added) {

    /** Reads {@code leaves}, a batch's commands in the order they will run. */
    static QueuedAnchors of(List<Command> leaves) {
        Map<String, String[]> declared = new LinkedHashMap<>();
        for (Command leaf : leaves) {
            if (leaf instanceof UpdateViewObjectCommand update && update.hasAnchorChange()
                    && update.getDiagramObject() != null) {
                declared.put(update.getDiagramObject().getId(), new String[] { update.getNewAnchorTarget(),
                        update.getNewAnchorEdge(), update.getNewAnchorDx(), update.getNewAnchorDy() });
            }
        }
        // An added object can only be anchored, or be a target, through an anchor the batch declares.
        return new QueuedAnchors(declared, declared.isEmpty() ? Map.of() : StagedViewState.addedBy(leaves));
    }

    /** The anchor {@code queued} holds for this object, or null when the batch declares none for it. */
    static String[] declaredFor(QueuedAnchors queued, IDiagramModelObject object) {
        return queued == null ? null : queued.declared.get(object.getId());
    }

    /** Whether the batch adds {@code object}, so that it is not on its view yet. */
    static boolean adds(QueuedAnchors queued, IDiagramModelObject object) {
        return queued != null && queued.added.containsKey(object.getId());
    }

    /** The container {@code object} is in, or the one the batch adds it to; null when neither is known. */
    static EObject containerOf(IDiagramModelObject object, QueuedAnchors queued) {
        return QueuedViewObject.containerOf(object, queued == null ? null : queued.added.get(object.getId()));
    }

    /** The objects the batch adds directly to {@code container}, in queue order. */
    static List<IDiagramModelObject> addedTo(EObject container, QueuedAnchors queued) {
        return queued == null ? List.of() : queued.added.values().stream()
                .filter(each -> each.parent() == container).map(QueuedViewObject::object).toList();
    }

    /** The children {@code container} will have: the live ones, then those the batch adds. */
    static List<IDiagramModelObject> childrenOf(IDiagramModelContainer container, QueuedAnchors queued) {
        List<IDiagramModelObject> added = addedTo(container, queued);
        if (added.isEmpty()) {
            return container.getChildren();
        }
        List<IDiagramModelObject> children = new java.util.ArrayList<>(container.getChildren());
        children.addAll(added);
        return children;
    }
}

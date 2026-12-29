package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.commands.Command;

import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * A view as a layout will leave it: the objects on it, and the rectangle of each in canvas coordinates.
 *
 * <p>Each object's rectangle is the one the last {@code UpdateViewObjectCommand} in the layout gives it,
 * else its own, and an absolute position climbs those rectangles through the object's containers. So the
 * reading is the same on every arm: once the layout is applied it is the view's, and in a batch or awaiting
 * approval it is that of the layout the call computed.</p>
 *
 * <p>On the queued arm the objects are those the open batch will leave on the view
 * ({@link StagedViewState#objectsOn}): an object the batch placed earlier is there when the layout is, though
 * it is not on the view yet. One the batch has not attached is climbed through the container its add names, and
 * a rectangle the batch's last bounds update gives an object is its own unless the layout moves it. The other
 * arms read the view as it is.</p>
 *
 * <p>EMF is read, never written.</p>
 */
final class PlannedGeometry {

    private final List<IDiagramModelObject> objects = new ArrayList<>();
    private final Map<IDiagramModelObject, int[]> laidOut = new HashMap<>();
    private Map<String, IDiagramModelContainer> parents = Map.of();

    /**
     * The view before any layout: call {@link #with} to add one.
     *
     * @param dispatcher the session's dispatcher, read on the queued arm only; may be null
     */
    PlannedGeometry(IDiagramModel view, DispatchArm arm, MutationDispatcher dispatcher, String sessionId) {
        if (arm == DispatchArm.QUEUED && dispatcher != null) {
            StagedViewState staged = StagedViewState.of(dispatcher, sessionId, null);
            objects.addAll(staged.objectsOn(view));
            parents = staged.stagedParents();
            for (Command leaf : staged.leaves()) {
                if (leaf instanceof UpdateViewObjectCommand update && update.getDiagramObject() != null
                        && !NamedAxes.NONE.equals(update.getAxes())) {
                    put(update);
                }
            }
        } else {
            collect(view, objects);
        }
    }

    /** Puts every object where {@code layout} puts it. */
    PlannedGeometry with(Command layout) {
        MutationContext.forEachCommand(layout, leaf -> {
            if (leaf instanceof UpdateViewObjectCommand update && update.getDiagramObject() != null) {
                put(update);
            }
        });
        return this;
    }

    private void put(UpdateViewObjectCommand update) {
        laidOut.put(update.getDiagramObject(), new int[] { update.getNewX(), update.getNewY(),
                update.getNewWidth(), update.getNewHeight() });
    }

    private static void collect(IDiagramModelContainer container, List<IDiagramModelObject> into) {
        for (IDiagramModelObject child : container.getChildren()) {
            into.add(child);
            if (child instanceof IDiagramModelContainer nested) {
                collect(nested, into);
            }
        }
    }

    /** Every object on the view, at any depth. */
    List<IDiagramModelObject> objects() {
        return objects;
    }

    /**
     * {@code object}'s rectangle in canvas coordinates. An object not attached yet climbs through the
     * container its staged add names; the climb is bounded against a malformed queue.
     */
    int[] absolute(IDiagramModelObject object) {
        int[] own = rectangle(object);
        int x = own[0];
        int y = own[1];
        int queuedHops = object.eContainer() == null ? 1 : 0;
        Object up = parentOf(object);
        while (up instanceof IDiagramModelObject container && queuedHops <= parents.size()) {
            int[] offset = rectangle(container);
            x += offset[0];
            y += offset[1];
            queuedHops += container.eContainer() == null ? 1 : 0;
            up = parentOf(container);
        }
        return new int[] { x, y, own[2], own[3] };
    }

    /** The live container of {@code object}, or the one its staged add names when it is not attached yet. */
    Object parentOf(IDiagramModelObject object) {
        EObject live = object.eContainer();
        return live != null ? live : parents.get(object.getId());
    }

    /** Whether {@code object} is somewhere inside {@code container}. */
    boolean holds(IDiagramModelObject container, IDiagramModelObject object) {
        Object up = parentOf(object);
        for (int hop = 0; up instanceof IDiagramModelObject each && hop <= objects.size(); hop++) {
            if (each == container) {
                return true;
            }
            up = parentOf(each);
        }
        return false;
    }

    /** {@code object}'s rectangle relative to its container, as it is stored. */
    int[] rectangle(IDiagramModelObject object) {
        int[] staged = laidOut.get(object);
        return staged != null ? staged : new int[] { object.getBounds().getX(), object.getBounds().getY(),
                object.getBounds().getWidth(), object.getBounds().getHeight() };
    }

    /** Whether two rectangles share an area; edges that touch do not. */
    static boolean overlap(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && a[0] + a[2] > b[0] && a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
    }

    /** Whether a box of this size is drawn at all. */
    static boolean drawn(int[] rectangle) {
        return rectangle[2] > 0 && rectangle[3] > 0;
    }
}

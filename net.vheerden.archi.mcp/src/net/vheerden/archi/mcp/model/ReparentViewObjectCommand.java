package net.vheerden.archi.mcp.model;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.gef.commands.Command;

import com.archimatetool.editor.model.commands.NonNotifyingCompoundCommand;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;
import com.archimatetool.model.util.ArchimateModelUtils;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * Moves a view object to another parent on the same view: a group, an element view object, or the
 * view itself. It is the move Archi makes when an object is dragged into a group: the object leaves
 * its old container's children and joins the new one's, keeping its id, styling, children and
 * connections. Connections are kept because a connection belongs to its ends, not to a container,
 * and their bendpoints stay valid because they are offsets from the ends' centres, which do not move
 * when the absolute position is kept.
 *
 * <p>Undo puts the object back at its old index in its old container, so paint order is restored.
 * The bounds are not this command's concern: the update it runs beside sets them, and its own undo
 * restores them.</p>
 */
final class ReparentViewObjectCommand extends Command {

    /**
     * Where an object moves: the new container, its id as a reply reports it (null for the view), and
     * the object's position relative to that container.
     */
    record Move(IDiagramModelContainer container, String parentId, int x, int y) {
    }

    private final IDiagramModelObject object;
    private final IDiagramModelContainer newParent;
    private IDiagramModelContainer oldParent;
    private int oldIndex;

    ReparentViewObjectCommand(IDiagramModelObject object, IDiagramModelContainer newParent) {
        this.object = object;
        this.newParent = newParent;
        setLabel("Move " + object.eClass().getName() + " to another parent");
    }

    /**
     * Plans moving {@code object} into the container {@code parentViewObjectId} names, or null when no
     * parent is named. The view's own id names the view. The object keeps its absolute position unless
     * the call also gives {@code x}/{@code y}, which are then relative to the new parent.
     *
     * @throws ModelAccessException when the id names nothing on the object's view, an object of another
     *         view, an object that cannot contain others, or the object itself or one inside it
     */
    static Move plan(IDiagramModelObject object, String parentViewObjectId, Integer x, Integer y,
            String anchorTarget, boolean nothingElse) {
        if (parentViewObjectId == null) {
            return null;
        }
        IDiagramModel view = object.getDiagramModel();
        if (view == null || !(object.eContainer() instanceof IDiagramModelContainer)) {
            throw refusal("Cannot move " + object.getId() + " to another parent: it is not on a view yet",
                    ErrorCode.INVALID_PARAMETER, "Move it once the operation that places it has run.");
        }
        IDiagramModelContainer target = view.getId().equals(parentViewObjectId) ? view
                : containerOnView(view, object, parentViewObjectId);
        refuseAnchors(object, view, anchorTarget);
        if (target == object.eContainer()) {
            if (nothingElse) {
                throw refusal(object.getId() + " is already in " + parentViewObjectId + ", and nothing else was "
                        + "asked, so nothing was changed", ErrorCode.INVALID_PARAMETER,
                        "Name another container to move it, or the view's id to move it onto the view.");
            }
            return null; // already there: nothing moves, and x/y keep their usual meaning
        }
        int[] absolute = ConnectionResponseBuilder.computeAbsoluteBounds(object);
        int[] origin = target instanceof IDiagramModelObject box
                ? ConnectionResponseBuilder.computeAbsoluteBounds(box) : new int[] {0, 0};
        // Kept where it is when that lies inside a new container; one above or left of it is placed at its
        // top or left edge instead, since a negative offset makes the container fit grow up or left.
        boolean intoBox = target instanceof IDiagramModelObject;
        int keptX = absolute[0] - origin[0];
        int keptY = absolute[1] - origin[1];
        return new Move(target, PlacementParent.of(target),
                x != null ? x : intoBox ? Math.max(0, keptX) : keptX,
                y != null ? y : intoBox ? Math.max(0, keptY) : keptY);
    }

    /** {@code update} preceded by the move {@code move} plans, as one undo step; {@code update} alone for none. */
    static Command wrap(Command update, IDiagramModelObject object, Move move) {
        if (move == null || move.container() == object.eContainer()) {
            return update;
        }
        NonNotifyingCompoundCommand compound = new NonNotifyingCompoundCommand(update.getLabel());
        compound.add(new ReparentViewObjectCommand(object, move.container()));
        compound.add(update);
        return compound;
    }

    /**
     * Refuses a move inside an open batch or bulk call: the move is planned on the model as it stands,
     * which a queued operation may still change.
     */
    static <T> T refuseQueued(String parentViewObjectId, boolean queued, java.util.function.Supplier<T> then) {
        refuseQueued(parentViewObjectId, queued);
        return then.get();
    }

    /** Whether naming {@code parentViewObjectId} moves the object: false when it names its current parent. */
    static boolean moves(IArchimateModel model, String viewObjectId, String parentViewObjectId) {
        if (parentViewObjectId == null) {
            return false;
        }
        EObject found = ArchimateModelUtils.getObjectByID(model, viewObjectId);
        return !(found instanceof IDiagramModelObject object
                && object.eContainer() instanceof com.archimatetool.model.IIdentifier parent
                && parentViewObjectId.equals(parent.getId()));
    }

    static void refuseQueued(String parentViewObjectId, boolean queued) {
        if (parentViewObjectId != null && queued) {
            throw refusal("parentViewObjectId cannot be used inside begin-batch: a move is planned on the view "
                    + "as it stands, which the batch's queued operations may still change. Nothing was queued.",
                    ErrorCode.INVALID_PARAMETER, "End or discard the batch, then move the object with "
                            + "update-view-object on its own.");
        }
    }

    /**
     * A move would carry anchored objects into the wrong coordinate space, so it is refused beside an
     * anchorTarget, for an anchored object, and for one other objects are anchored to.
     */
    private static void refuseAnchors(IDiagramModelObject object, IDiagramModel view, String anchorTarget) {
        String clear = "Clear the anchor first with update-view-object anchorTarget \"\" on the anchored object, "
                + "then move it, then anchor again.";
        if (anchorTarget != null) {
            throw refusal("parentViewObjectId cannot be combined with anchorTarget: the anchor would be resolved "
                    + "against the old parent", ErrorCode.INVALID_PARAMETER, "Move the object first, then set "
                            + "the anchor in a second call; to drop an anchor, send anchorTarget \"\" on its own.");
        }
        String own = AnchorResolver.getAnchorTarget(object);
        if (own != null && !own.isEmpty()) {
            throw refusal("Cannot move " + object.getId() + " to another parent: it is anchored to " + own,
                    ErrorCode.INVALID_PARAMETER, clear);
        }
        for (var it = view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof IDiagramModelObject other && other != object
                    && object.getId().equals(AnchorResolver.getAnchorTarget(other))) {
                throw refusal("Cannot move " + object.getId() + " to another parent: " + other.getId()
                        + " is anchored to it", ErrorCode.INVALID_PARAMETER, clear);
            }
        }
    }

    private static IDiagramModelContainer containerOnView(IDiagramModel view, IDiagramModelObject object,
            String parentViewObjectId) {
        IArchimateModel model = view.getArchimateModel();
        EObject found = model == null ? null : ArchimateModelUtils.getObjectByID(model, parentViewObjectId);
        if (!(found instanceof IDiagramModelObject box) || box.getDiagramModel() == null) {
            throw refusal("Parent view object not found: " + CallerText.bare(parentViewObjectId),
                    ErrorCode.VIEW_OBJECT_NOT_FOUND, "Use get-view-contents to find a group or element "
                            + "viewObjectId on this view, or pass the view's own id to move the object onto the view.");
        }
        if (box.getDiagramModel() != view) {
            throw refusal("Parent view object " + box.getId() + " is on another view (" + box.getDiagramModel().getId()
                    + "); an object moves only within its own view (" + view.getId() + ")",
                    ErrorCode.INVALID_PARAMETER, "Name a group or element view object on " + view.getId()
                            + ", or the view's own id to move the object onto the view.");
        }
        if (!(box instanceof IDiagramModelGroup) && !(box instanceof IDiagramModelArchimateObject)) {
            throw refusal("Parent view object " + box.getId() + " is a " + box.eClass().getName()
                    + ", which cannot contain other objects", ErrorCode.INVALID_PARAMETER,
                    "Name a group or element view object, or the view's own id.");
        }
        if (box == object || AutoConnectSkip.isAncestorOnView(object, box)) {
            throw refusal("Cannot move " + object.getId() + " into " + (box == object ? "itself" : box.getId()
                    + ", which is inside it"), ErrorCode.INVALID_PARAMETER,
                    "Name a container outside the object, or the view's own id.");
        }
        return (IDiagramModelContainer) box;
    }

    private static ModelAccessException refusal(String message, ErrorCode code, String suggestion) {
        return new ModelAccessException(message, code, null, suggestion, null);
    }

    @Override
    public void execute() {
        oldParent = (IDiagramModelContainer) object.eContainer();
        oldIndex = oldParent.getChildren().indexOf(object);
        redo();
    }

    @Override
    public void redo() {
        oldParent.getChildren().remove(object);
        newParent.getChildren().add(object);
    }

    @Override
    public void undo() {
        newParent.getChildren().remove(object);
        oldParent.getChildren().add(Math.min(oldIndex, oldParent.getChildren().size()), object);
    }
}

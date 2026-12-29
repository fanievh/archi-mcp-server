package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.gef.commands.CompoundCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.archimatetool.model.IDiagramModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * Says where a layout left the anchored objects it carried along, when that is a bad place: past the edge
 * of the container they stand in, on another object, or off the canvas.
 *
 * <p>An anchored object keeps its offset from what it is anchored to, whatever is there. The layout does
 * not look for a free place for it, and this class moves nothing either: it names the place. Only objects
 * the call itself moved are judged; what was badly placed before and stayed put is not this call's news.</p>
 *
 * <p>The positions are those of {@link PlannedGeometry}, so on the queued and the approval arm they are
 * the planned layout's, and every message there says so.</p>
 *
 * <p><strong>Never throws.</strong> A measurement that fails is logged and answers nothing: a disclosure
 * must not fail the layout it is about.</p>
 */
final class FollowerPlacementWarnings {

    private static final Logger logger = LoggerFactory.getLogger(FollowerPlacementWarnings.class);

    private static final String REMEDY = " An anchored object keeps its offset from the object it is anchored"
            + " to. To place it elsewhere, change anchorEdge, anchorDx or anchorDy with update-view-object";

    private FollowerPlacementWarnings() {
    }

    /**
     * One warning per kind of bad place, each naming every object in it, in the order outside its
     * container, overlapping, off the canvas; empty when every carried object is well placed.
     *
     * @param layout     everything the call writes, the moves of the anchored objects included
     * @param dispatcher the session's dispatcher, read on the queued arm only; may be null
     */
    static List<StructuredWarningDto> of(IDiagramModel view, CompoundCommand layout, DispatchArm arm,
            MutationDispatcher dispatcher, String sessionId) {
        return of(view, layout, arm, dispatcher, sessionId, false);
    }

    /**
     * {@link #of(IDiagramModel, CompoundCommand, DispatchArm, MutationDispatcher, String)} for a reply that already names
     * each note on an object that is not a note, as {@link AutoRouteWarnings#withLayoutOverNotes} does: such
     * a pair is left to that warning.
     */
    static List<StructuredWarningDto> besideLayoutOverNotes(IDiagramModel view, CompoundCommand layout,
            DispatchArm arm, MutationDispatcher dispatcher, String sessionId) {
        return of(view, layout, arm, dispatcher, sessionId, true);
    }

    private static List<StructuredWarningDto> of(IDiagramModel view, CompoundCommand layout, DispatchArm arm,
            MutationDispatcher dispatcher, String sessionId, boolean notesOnObjectsReported) {
        try {
            Set<String> moved = new HashSet<>();
            for (MovedViewObjectDto follower : AnchoredFollowers.movedBy(layout, view)) {
                moved.add(follower.viewObjectId());
            }
            if (moved.isEmpty()) {
                return List.of();
            }
            PlannedGeometry plan = new PlannedGeometry(view, arm, dispatcher, sessionId).with(layout);
            return measure(plan, moved, arm, notesOnObjectsReported);
        } catch (RuntimeException e) {
            logger.warn("Placement check of the anchored objects a layout moved skipped: {}", e.toString());
            return List.of();
        }
    }

    private static List<StructuredWarningDto> measure(PlannedGeometry plan, Set<String> moved, DispatchArm arm,
            boolean notesOnObjectsReported) {
        Found outside = new Found();
        Found overlapping = new Found();
        Found offCanvas = new Found();
        boolean largerHelps = false; // a container grows to the right and down only
        Map<IDiagramModelObject, int[]> canvas = new HashMap<>();
        for (IDiagramModelObject object : plan.objects()) {
            canvas.put(object, plan.absolute(object));
        }
        Set<IDiagramModelObject> judged = new HashSet<>();
        for (IDiagramModelObject follower : plan.objects()) {
            if (!moved.contains(follower.getId())) {
                continue;
            }
            judged.add(follower);
            int[] at = plan.rectangle(follower);
            if (plan.parentOf(follower) instanceof IDiagramModelObject container) {
                int[] room = plan.rectangle(container);
                boolean rightOrBottom = at[0] + at[2] > room[2] || at[1] + at[3] > room[3];
                if (PlannedGeometry.drawn(room) && (at[0] < 0 || at[1] < 0 || rightOrBottom)) {
                    largerHelps |= rightOrBottom;
                    outside.add(follower, describe(follower) + " reaches past the edge of " + describe(container));
                }
            }
            int[] own = canvas.get(follower);
            for (IDiagramModelObject other : plan.objects()) {
                int[] box = canvas.get(other);
                // Judged from the other side already when both were carried along
                if (judged.contains(other) || !PlannedGeometry.drawn(own) || !PlannedGeometry.drawn(box)
                        || !PlannedGeometry.overlap(own, box) || plan.holds(other, follower)
                        || plan.holds(follower, other)
                        || notesOnObjectsReported && isNote(follower) != isNote(other)) {
                    continue;
                }
                overlapping.add(follower, describe(follower) + " overlaps " + describe(other));
            }
            if (own[0] < 0 || own[1] < 0) {
                offCanvas.add(follower, describe(follower) + " is at " + own[0] + "," + own[1]);
            }
        }
        List<StructuredWarningDto> warnings = new ArrayList<>();
        outside.warn(warnings, StructuredWarningCodes.ANCHORED_OBJECT_OUTSIDE_CONTAINER, arm,
                "anchored object(s) past the edge of the container they stand in",
                largerHelps ? ", or make the container larger." : ".");
        overlapping.warn(warnings, StructuredWarningCodes.ANCHORED_OBJECT_OVERLAPS, arm,
                "overlap(s) of an anchored object with another object", ".");
        offCanvas.warn(warnings, StructuredWarningCodes.ANCHORED_OBJECT_OFF_CANVAS, arm,
                "anchored object(s) at a negative canvas position", ".");
        return List.copyOf(warnings);
    }

    private static boolean isNote(IDiagramModelObject object) {
        return object instanceof IDiagramModelNote;
    }

    private static String describe(IDiagramModelObject object) {
        String kind = isNote(object) ? "note " : object instanceof IDiagramModelGroup ? "group "
                : object instanceof IDiagramModelArchimateObject ? "element " : "object ";
        return kind + CascadeOverlapWarning.describe(object);
    }

    /** The cases of one kind, as they are found. */
    private static final class Found {

        private final Set<String> ids = new LinkedHashSet<>();
        private final List<String> cases = new ArrayList<>();
        private int count;

        void add(IDiagramModelObject follower, String description) {
            count++;
            ids.add(follower.getId());
            if (cases.size() < LayoutQualityAssessor.MAX_DESCRIPTIONS) {
                cases.add(description);
            }
        }

        void warn(List<StructuredWarningDto> into, String code, DispatchArm arm, String what, String remedyEnd) {
            if (count == 0) {
                return;
            }
            String listed = count + " " + what + ": " + String.join("; ", cases)
                    + (count > cases.size() ? "; and " + (count - cases.size()) + " more" : "") + ".";
            String message = switch (arm) {
                case APPLIED -> "This layout left " + listed;
                case QUEUED -> "As read from the planned layout when this call was made, the layout will leave "
                        + listed + " Nothing has been applied: this layout is queued in the open batch.";
                case AWAITING_APPROVAL -> "As read from the planned layout when this call was made, the layout"
                        + " leaves " + listed + " It is applied only when the change is approved.";
            };
            into.add(new StructuredWarningDto(code, message + REMEDY + remedyEnd, "update-view-object",
                    List.copyOf(ids)));
        }
    }
}

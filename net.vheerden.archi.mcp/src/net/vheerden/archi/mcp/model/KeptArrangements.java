package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.ErrorCode;
import net.vheerden.archi.mcp.response.dto.KeptArrangementDto;

/**
 * The containers on a view whose children stand in a row or a column, and which a grouped layout was
 * asked to leave that way.
 *
 * <p>Found once, from the positions before the call. A grouped layout runs up to three passes over the
 * view, several times when it has a target rating, and each reads what the last one wrote: asked again
 * halfway, the question would be about the tool's own arrangement.</p>
 *
 * <p>Order is the order on the canvas, not that of the child list. The list holds the order the
 * elements were added in, and it decides only which one is drawn on top.</p>
 */
final class KeptArrangements {

    /** Nothing is kept: every container is arranged by its child count. */
    static final KeptArrangements NONE = new KeptArrangements(Map.of(), false);

    private record Kept(String name, String arrangement, List<String> order) {}

    private final Map<String, Kept> byContainer;
    private final boolean requested;

    private KeptArrangements(Map<String, Kept> byContainer, boolean requested) {
        this.byContainer = byContainer;
        this.requested = requested;
    }

    /** The option means nothing to a layout that never looks at containers, so it is refused there. */
    static void requireGroupedMode(Boolean keepArrangements, String mode) {
        if (keepArrangements != null && !"grouped".equals(mode)) {
            throw new ModelAccessException(
                    "keepArrangements applies only to mode=\"grouped\". Nothing was changed.",
                    ErrorCode.INVALID_PARAMETER, null,
                    "Add mode: \"grouped\", or leave keepArrangements out.", null);
        }
    }

    /**
     * @param pending what an open batch has already queued, so that a container is judged by where its
     *                children will be when this layout runs
     */
    static KeptArrangements asRequested(Boolean keepArrangements, IArchimateDiagramModel view,
            Map<String, int[]> pending) {
        if (!Boolean.TRUE.equals(keepArrangements)) {
            return NONE;
        }
        Map<String, Kept> found = new LinkedHashMap<>();
        for (IDiagramModelObject child : view.getChildren()) {
            collect(child, pending, found);
        }
        return new KeptArrangements(found, true);
    }

    private static void collect(IDiagramModelObject object, Map<String, int[]> pending,
            Map<String, Kept> found) {
        if (!(object instanceof IDiagramModelContainer container)) {
            return;
        }
        List<IDiagramModelObject> children = NestedLayoutOperations.eligibleChildren(container);
        Map<String, int[]> rects = new LinkedHashMap<>();
        for (IDiagramModelObject child : children) {
            rects.put(child.getId(), AnchorResolver.effectiveRect(child, pending));
        }
        keepIfInLine(object, rects, found);
        for (IDiagramModelObject child : children) {
            collect(child, pending, found);
        }
    }

    private static void keepIfInLine(IDiagramModelObject container, Map<String, int[]> rects,
            Map<String, Kept> found) {
        // The detector also answers "column" for one child, or for several in one spot: nothing to keep.
        String arrangement = ArrangementDetector.detect(List.copyOf(rects.values())).type();
        int along = "row".equals(arrangement) ? 0 : 1;
        if ("grid".equals(arrangement) || spread(rects, along) <= ArrangementDetector.TOLERANCE) {
            return;
        }
        List<String> order = new ArrayList<>(rects.keySet());
        order.sort(Comparator.comparingInt(id -> rects.get(id)[along]));
        found.put(container.getId(), new Kept(container.getName(), arrangement, List.copyOf(order)));
    }

    private static int spread(Map<String, int[]> rects, int along) {
        var starts = rects.values().stream().mapToInt(rect -> rect[along]).summaryStatistics();
        return starts.getCount() == 0 ? 0 : starts.getMax() - starts.getMin();
    }

    /** {@code "row"}, {@code "column"}, or null when this container is not kept. */
    String arrangementOf(String containerId) {
        Kept kept = byContainer.get(containerId);
        return kept != null ? kept.arrangement() : null;
    }

    /** The container's children in their order on the canvas, or as given when it is not kept. */
    List<IDiagramModelObject> inOrder(String containerId, List<IDiagramModelObject> children) {
        Kept kept = byContainer.get(containerId);
        if (kept == null) {
            return children;
        }
        List<IDiagramModelObject> ordered = new ArrayList<>(children);
        ordered.sort(Comparator.comparingInt(child -> kept.order().indexOf(child.getId())));
        return ordered;
    }

    Set<String> containerIds() {
        return byContainer.keySet();
    }

    /**
     * What was kept, for the response: each container before the ones inside it, in the order the view holds them. Null
     * when the option was off, so that the response says nothing; empty when it was on and found no row or
     * column, so that the response says that.
     */
    List<KeptArrangementDto> reported() {
        return !requested ? null : byContainer.entrySet().stream().map(entry -> new KeptArrangementDto(
                entry.getKey(), entry.getValue().name(), entry.getValue().arrangement())).toList();
    }

    /** Puts the option and what it found on an approval card; a call without it adds nothing. */
    void disclose(Map<String, Object> proposedChanges) {
        if (requested) {
            proposedChanges.put("keepArrangements", true);
            proposedChanges.put("arrangementsKept", byContainer.size());
        }
    }
}

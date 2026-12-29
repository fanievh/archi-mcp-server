package net.vheerden.archi.mcp.model;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The rectangles an open batch has queued, by view-object id, and which of the sizes the caller asked for.
 *
 * <p>A pass that fits a container to its contents does not shrink it below the size the batch leaves it at. Where
 * the pass must end as it would with the batch applied first ({@link #fitToContents}), only a size the caller gave
 * counts: one an earlier pass worked out was fitted to contents that may have moved since.</p>
 */
final class QueuedRectangles extends LinkedHashMap<String, int[]> {

    private static final long serialVersionUID = 1L;

    /** The caller's [width, height] by id, 0 for a side not asked for. */
    private final Map<String, int[]> asked = new HashMap<>();

    private boolean fitToContents;

    /** Marks a map from {@code seedPending}: from here on only a size the caller gave is a least size. */
    static Map<String, int[]> fitToContents(Map<String, int[]> rectangles) {
        if (rectangles instanceof QueuedRectangles queued) {
            queued.fitToContents = true;
        }
        return rectangles;
    }

    /** Records an update that sizes an object; a side it does not name keeps the caller's earlier request. */
    void ask(String id, Integer width, Integer height) {
        if (width != null || height != null) {
            int[] sides = asked.computeIfAbsent(id, unused -> new int[2]);
            if (width != null) sides[0] = width;
            if (height != null) sides[1] = height;
        }
    }

    /** Takes over the requests of {@code other} and how it fits; it has none unless it came from a batch. */
    void askAsIn(Map<String, int[]> other) {
        if (other instanceof QueuedRectangles queued) {
            queued.asked.forEach((id, sides) -> asked.put(id, sides.clone()));
            fitToContents = queued.fitToContents;
        }
    }

    /**
     * The size [width, height] a fit of this container may not go below: the one the map holds, or what the caller
     * asked for in the batch where the map is marked to {@link #fitToContents}. Nothing is [0, 0].
     */
    static int[] minimumSize(Map<String, int[]> rectangles, String id) {
        int[] rectangle = rectangles == null ? null : rectangles.get(id);
        if (rectangles instanceof QueuedRectangles queued && queued.fitToContents) {
            return queued.asked.getOrDefault(id, new int[2]);
        }
        return rectangle == null ? new int[2] : new int[] {rectangle[2], rectangle[3]};
    }
}

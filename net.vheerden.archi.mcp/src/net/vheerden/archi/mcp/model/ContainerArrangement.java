package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.archimatetool.model.IDiagramModelObject;

/**
 * Where a run of containers goes when they are laid out in a row, a column or a grid.
 *
 * <p>Pure geometry over the containers' sizes, each the one the open batch queued where there is one: no
 * model is read beyond each container's bounds and nothing is written, so the same computation can be run against the view's coordinate
 * space or against a container's own without either knowing which it is. That is the whole reason
 * it lives apart from its caller — {@code arrange-groups} lays out the view's own containers in
 * canvas coordinates and the containers inside a host in coordinates relative to that host, and
 * two copies of this arithmetic would be two arrangements that could drift apart.
 *
 * <p>The origin is a parameter for the same reason. A container drawn at the view's top level
 * starts at the canvas origin; one drawn inside a host starts at that host's own content origin,
 * and the numbers written for it are relative to the host rather than to the canvas.
 */
final class ContainerArrangement {

    private ContainerArrangement() {}

    /** The origin every arrangement starts from, in whichever space it is being computed. */
    static final int ORIGIN = 20;

    /** The canvas width the grid's automatic column count is estimated against. */
    private static final int ESTIMATED_CANVAS_WIDTH = 1200;

    /**
     * One arrangement's result.
     *
     * @param positions the {@code [x, y]} each container moves to, in the same order as the input
     *     and in the coordinate space the origin was given in
     * @param layoutWidth the width the arrangement occupies, measured from the same origin
     * @param layoutHeight the height the arrangement occupies, measured from the same origin
     * @param columnsUsed the grid's column count, null for a row or a column arrangement
     */
    record Placement(List<int[]> positions, int layoutWidth, int layoutHeight,
            Integer columnsUsed) {}

    /** {@link #compute(List, String, Integer, int, List, int, int, Map)} at the sizes the model holds. */
    static Placement compute(List<IDiagramModelObject> containers, String arrangement,
            Integer columns, int spacing, List<Integer> laneSizes, int originX, int originY) {
        return compute(containers, arrangement, columns, spacing, laneSizes, originX, originY, null);
    }

    /**
     * Lays {@code containers} out from {@code (originX, originY)} in the requested arrangement.
     *
     * @param arrangement one of {@code row}, {@code column} or {@code grid}, already normalized
     * @param columns the caller's grid column count, or null to estimate one; a count past the containers is one row
     * @param spacing the gap between adjacent containers
     * @param laneSizes per-gap widths that override {@code spacing} where the standalone lane has
     *     something to place; empty when the lane did not run, which is the ordinary case
     * @param pending the rectangles the open batch has queued, by object id; null or empty outside a batch
     * @throws IllegalArgumentException if {@code arrangement} is none of the three
     */
    static Placement compute(List<IDiagramModelObject> containers, String arrangement,
            Integer columns, int spacing, List<Integer> laneSizes, int originX, int originY,
            Map<String, int[]> pending) {
        if (containers.isEmpty()) {
            // Nothing to lay out. Answered here rather than inside each arrangement because the
            // grid's automatic column count divides by the widest container, which is zero when
            // there is none: with spacing 0 — a legal argument — that is a division by zero, and
            // the column count it would otherwise report is 0, which reads as "the grid resolved
            // to zero columns" rather than "no grid was computed". A row or column arrangement
            // already returned exactly these bounds for an empty list, so this changes neither.
            return new Placement(List.of(), originX, originY, null);
        }
        List<int[]> sizes = new ArrayList<>(); // [width, height] per container
        for (IDiagramModelObject container : containers) {
            int[] rect = AnchorResolver.effectiveRect(container, pending);
            sizes.add(new int[]{rect[2], rect[3]});
        }
        switch (arrangement) {
        case "row":
            return row(sizes, spacing, laneSizes, originX, originY);
        case "column":
            return column(sizes, spacing, laneSizes, originX, originY);
        case "grid":
            return grid(sizes, columns, spacing, originX, originY);
        default:
            throw new IllegalArgumentException("Unexpected arrangement: " + arrangement);
        }
    }

    private static Placement row(List<int[]> sizes, int spacing,
            List<Integer> laneSizes, int originX, int originY) {
        List<int[]> positions = new ArrayList<>();
        int curX = originX;
        int maxH = 0;
        int n = sizes.size();
        for (int i = 0; i < n; i++) {
            int[] size = sizes.get(i);
            positions.add(new int[]{curX, originY});
            curX += size[0];
            if (i < n - 1) {
                curX += gapAfter(i, spacing, laneSizes);
            }
            maxH = Math.max(maxH, size[1]);
        }
        return new Placement(positions, curX, originY + maxH, null);
    }

    private static Placement column(List<int[]> sizes, int spacing,
            List<Integer> laneSizes, int originX, int originY) {
        List<int[]> positions = new ArrayList<>();
        int curY = originY;
        int maxW = 0;
        int n = sizes.size();
        for (int i = 0; i < n; i++) {
            int[] size = sizes.get(i);
            positions.add(new int[]{originX, curY});
            curY += size[1];
            if (i < n - 1) {
                curY += gapAfter(i, spacing, laneSizes);
            }
            maxW = Math.max(maxW, size[0]);
        }
        return new Placement(positions, originX + maxW, curY, null);
    }

    private static Placement grid(List<int[]> sizes, Integer columns,
            int spacing, int originX, int originY) {
        List<int[]> positions = new ArrayList<>();
        // Never more columns than there are containers, so the count reported is the count used.
        int cols = (columns != null) ? Math.min(columns, sizes.size()) : estimateColumns(sizes, spacing);
        int curX = originX;
        int curY = originY;
        int colIdx = 0;
        int rowMaxH = 0;
        int layoutWidth = 0;
        for (int i = 0; i < sizes.size(); i++) {
            int[] size = sizes.get(i);
            positions.add(new int[]{curX, curY});
            rowMaxH = Math.max(rowMaxH, size[1]);
            layoutWidth = Math.max(layoutWidth, curX + size[0]);
            colIdx++;
            if (colIdx >= cols && i < sizes.size() - 1) {
                curX = originX;
                curY += rowMaxH + spacing;
                colIdx = 0;
                rowMaxH = 0;
            } else {
                curX += size[0] + spacing;
            }
        }
        return new Placement(positions, layoutWidth, curY + rowMaxH, cols);
    }

    /** How many columns the widest container allows across an estimated canvas, at least one. */
    private static int estimateColumns(List<int[]> sizes, int spacing) {
        int widest = 0;
        for (int[] size : sizes) {
            widest = Math.max(widest, size[0]);
        }
        int cols = Math.max(1, (ESTIMATED_CANVAS_WIDTH + spacing) / (widest + spacing));
        // Never more columns than there are containers to put in them.
        return Math.min(cols, sizes.size());
    }

    /**
     * The gap after container {@code i}: the lane's width where the standalone lane reserved one,
     * and the resolved spacing everywhere else. A lane size of zero means the lane assigned that
     * gap nothing, which is the ordinary spacing case rather than a request for no gap at all.
     */
    private static int gapAfter(int i, int spacing, List<Integer> laneSizes) {
        int laneSize = (i < laneSizes.size()) ? laneSizes.get(i) : 0;
        return (laneSize > 0) ? laneSize : spacing;
    }
}

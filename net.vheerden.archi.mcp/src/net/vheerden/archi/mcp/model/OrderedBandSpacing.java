package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelNote;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Growing the spacing of a view whose left-to-right order carries meaning: reads its bands, has
 * {@link OrderedBandGrowth} shift what is in them, and turns the result into commands.
 */
final class OrderedBandSpacing {

    private OrderedBandSpacing() {}

    /**
     * @param elementsMoved boxes inside the bands that end up elsewhere on the canvas
     * @param bandsChanged  bands that moved, grew, or hold something that moved
     */
    record Grown(List<Command> commands, int elementsMoved, int bandsChanged) {}

    /** Only growth: taking space away can make boxes collide, which shifting alone cannot prevent. */
    static boolean appliesTo(IArchimateDiagramModel view, int elementDelta, int paddingDelta,
            int bandDelta) {
        return OrderedAxisRemedy.forbidsReordering(view.getViewpoint())
                && elementDelta >= 0 && paddingDelta >= 0 && bandDelta >= 0;
    }

    /**
     * @param recursive whether containers nested in a band spread their contents too, down to
     *                  {@code maxDepth}; one that does not moves as one piece
     * @param pending   the geometry an open batch has queued, which is what is grown
     */
    static Grown grow(List<IDiagramModelObject> bands, int elementDelta, int paddingDelta, int bandDelta,
            boolean recursive, int maxDepth, Map<String, int[]> pending) {
        List<IDiagramModelObject> objects = new ArrayList<>();
        List<OrderedBandGrowth.Box> boxes = new ArrayList<>();
        for (IDiagramModelObject band : bands) {
            collect(band, -1, 0, recursive ? maxDepth : 0, pending, objects, boxes);
        }
        List<int[]> grown = OrderedBandGrowth.grow(boxes, elementDelta, paddingDelta, bandDelta);

        List<Command> commands = new ArrayList<>();
        int elementsMoved = 0;
        boolean[] changed = new boolean[boxes.size()];
        for (int i = boxes.size() - 1; i >= 0; i--) {
            OrderedBandGrowth.Box box = boxes.get(i);
            int[] now = grown.get(i);
            boolean moved = now[0] != box.x() || now[1] != box.y();
            if (moved && box.parent() >= 0) {
                elementsMoved++;
            }
            changed[i] |= moved || now[2] != box.width() || now[3] != box.height();
            if (changed[i] && box.parent() >= 0) {
                changed[box.parent()] = true;
            }
            int[] stored = AnchorResolver.effectiveRect(objects.get(i), pending);
            int[] target = box.parent() < 0 ? now
                    : new int[] {now[0] - grown.get(box.parent())[0], now[1] - grown.get(box.parent())[1],
                            now[2], now[3]};
            if (!Arrays.equals(stored, target)) {
                commands.add(new UpdateViewObjectCommand(objects.get(i),
                        target[0], target[1], target[2], target[3]));
            }
        }
        int bandsChanged = 0;
        for (int i = 0; i < boxes.size(); i++) {
            if (changed[i] && boxes.get(i).parent() < 0) {
                bandsChanged++;
            }
        }
        return new Grown(commands, elementsMoved, bandsChanged);
    }

    private static void collect(IDiagramModelObject object, int parent, int depth, int maxDepth,
            Map<String, int[]> pending, List<IDiagramModelObject> objects,
            List<OrderedBandGrowth.Box> boxes) {
        int[] rect = AnchorResolver.effectiveRect(object, pending);
        int x = parent < 0 ? rect[0] : boxes.get(parent).x() + rect[0];
        int y = parent < 0 ? rect[1] : boxes.get(parent).y() + rect[1];
        boolean spreads = depth <= maxDepth && TopLevelGroupTargets.isTarget(object)
                && (parent < 0 || boxes.get(parent).spreads());
        int index = boxes.size();
        objects.add(object);
        boxes.add(new OrderedBandGrowth.Box(parent, spreads, x, y, rect[2], rect[3]));
        if (object instanceof IDiagramModelContainer container) {
            for (IDiagramModelObject child : container.getChildren()) {
                // Notes are not laid out, and stay where they are in their container.
                if (!(child instanceof IDiagramModelNote)) {
                    collect(child, index, depth + 1, maxDepth, pending, objects, boxes);
                }
            }
        }
    }
}

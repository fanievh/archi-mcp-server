package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;

import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

/**
 * Makes room on a view for groups that a reorder of their children has resized.
 *
 * <p>The groups were arranged for their old sizes. A reorder can still make one bigger: the rows of a
 * grid advance by its tallest child, so moving that child to the last row adds to the group's height.
 * Resized where it stands, the group would run over whatever comes next.</p>
 *
 * <p>So each object of the view that starts past the old right or bottom edge of a grown group moves by
 * that growth, and by the move of the group itself. Groups side by side that both grow push what is
 * below them once, by the larger growth. Any two objects that were apart on an axis stay at least as far
 * apart on it, so this never causes an overlap; one that was there already is left alone. A group that
 * shrinks pulls nothing back.</p>
 *
 * <p>EMF is read, never written: the result is commands.</p>
 */
final class GrownGroupRoom {

    private GrownGroupRoom() {
    }

    /**
     * The commands that resize the groups and move what lies past them.
     *
     * @param commands one per resized or moved object
     * @param moved    how many objects change position
     */
    record Result(List<Command> commands, int moved) {
    }

    /**
     * @param view     the view holding the groups, in the state the reorder was computed from
     * @param newSizes {width, height} of each resized group, by view object id
     * @param pending  the rectangles the open batch has queued that the view does not show yet, or null
     */
    static Result resize(IDiagramModelContainer view, Map<String, int[]> newSizes, Map<String, int[]> pending) {
        List<IDiagramModelObject> objects = view.getChildren();
        int count = objects.size();
        int[] x = new int[count];
        int[] y = new int[count];
        int[] width = new int[count];
        int[] height = new int[count];
        int[] growsRight = new int[count];
        int[] growsDown = new int[count];
        for (int i = 0; i < count; i++) {
            int[] bounds = AnchorResolver.effectiveRect(objects.get(i), pending);
            x[i] = bounds[0];
            y[i] = bounds[1];
            width[i] = bounds[2];
            height[i] = bounds[3];
            int[] size = newSizes.get(objects.get(i).getId());
            if (size != null) {
                growsRight[i] = Math.max(0, size[0] - width[i]);
                growsDown[i] = Math.max(0, size[1] - height[i]);
            }
        }
        int[] right = shifts(x, width, growsRight);
        int[] down = shifts(y, height, growsDown);

        List<Command> commands = new ArrayList<>();
        int moved = 0;
        for (int i = 0; i < count; i++) {
            int[] size = newSizes.get(objects.get(i).getId());
            boolean moves = right[i] > 0 || down[i] > 0;
            if (moves) {
                moved++;
            }
            if (moves || size != null) {
                commands.add(new UpdateViewObjectCommand(objects.get(i), x[i] + right[i], y[i] + down[i],
                        size != null ? size[0] : width[i], size != null ? size[1] : height[i]));
            }
        }
        return new Result(commands, moved);
    }

    /**
     * How far each interval moves on one axis: as far as the furthest-pushed interval that ended at or
     * before its start, counting that one's own growth.
     */
    private static int[] shifts(int[] start, int[] size, int[] growth) {
        int[] shift = new int[start.length];
        if (Arrays.stream(growth).allMatch(g -> g == 0)) {
            return shift;
        }
        Integer[] order = new Integer[start.length];
        Arrays.setAll(order, i -> i);
        Arrays.sort(order, Comparator.comparingInt(i -> start[i]));
        for (int at = 0; at < order.length; at++) {
            int object = order[at];
            for (int before = 0; before < at; before++) {
                int earlier = order[before];
                // An object at Archi's default size stores -1, which is no extent.
                if (start[earlier] + Math.max(1, size[earlier]) <= start[object]) {
                    shift[object] = Math.max(shift[object], shift[earlier] + growth[earlier]);
                }
            }
        }
        return shift;
    }
}

package net.vheerden.archi.mcp.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * Adds space to a view of bands without moving anything out of its column.
 *
 * <p>On a roadmap the left-to-right position is time: what stands above or below something belongs to
 * the same moment. Laying each band out again on its own, as other views are, closes the gaps a band
 * leaves where nothing happens, and the columns drift apart. Here every box only shifts.</p>
 *
 * <p>Boxes whose left edges or centres are within {@link #COLUMN_TOLERANCE_PX} share a column,
 * whichever band they are in and however deeply nested, and everything in a column shifts by the same
 * amount, which keeps both kinds of match whatever the widths. Within a container, a box clear to the
 * right of another shifts by at least the delta more than it does. The smallest shifts that satisfy
 * both are found by following those "at least this much further than" links from left to right. A chain
 * of matches can tie two boxes of one band together; they then shift as one and the gap between them
 * stays as it was. Uneven gaps all grow by the same amount and are not evened out.</p>
 *
 * <p>Rows grow the same way, except that a row ends at its container. Stacked bands keep their left
 * edges, and every band ends as far beyond its contents as it did.</p>
 *
 * <p>Pure geometry: no EMF, no model. {@link OrderedBandSpacing} reads and writes the view.</p>
 */
final class OrderedBandGrowth {

    static final int COLUMN_TOLERANCE_PX = 2;

    private OrderedBandGrowth() {}

    /**
     * One rectangle, in canvas coordinates.
     *
     * @param parent  index of the box that holds it, which comes earlier in the list, or -1 for a band
     * @param spreads whether its contents get more space; if not, it moves with them as one piece
     */
    record Box(int parent, boolean spreads, int x, int y, int width, int height) {}

    /**
     * @param elementDelta space to add between neighbours in one container, at least 0
     * @param paddingDelta space to add inside each container's edges, at least 0
     * @param bandDelta    space to add between neighbouring bands, at least 0
     * @return each box's new {@code [x, y, width, height]}, in the same order
     */
    static List<int[]> grow(List<Box> boxes, int elementDelta, int paddingDelta, int bandDelta) {
        Axis across = new Axis(boxes, true).solve(elementDelta, paddingDelta, bandDelta);
        Axis down = new Axis(boxes, false).solve(elementDelta, paddingDelta, bandDelta);
        List<int[]> grown = new ArrayList<>(boxes.size());
        for (int i = 0; i < boxes.size(); i++) {
            grown.add(new int[] {across.newStart[i], down.newStart[i],
                    across.newEnd[i] - across.newStart[i], down.newEnd[i] - down.newStart[i]});
        }
        return grown;
    }

    /** {@code to} shifts by at least {@code extra} more than {@code from}. */
    private record Link(int to, int extra) {}

    /**
     * One axis of the problem. Each box has two unknowns, the shift of its start (index {@code i}) and
     * that of its end (index {@code n + i}); for anything but a container that spreads they are one.
     */
    private static final class Axis {

        private final List<Box> boxes;
        private final boolean horizontal;
        private final int n;
        private final int[] start;
        private final int[] end;
        private final int[] band;
        private final boolean[] spreads;
        /** Containers whose end is tied to another's, so that their centres stay in line. */
        private final boolean[] endTied;
        private final int[] newStart;
        private final int[] newEnd;

        /** Union-find over the unknowns: those in one set get one shift. */
        private final int[] tied;
        private final List<List<Link>> links = new ArrayList<>();

        Axis(List<Box> boxes, boolean horizontal) {
            this.boxes = boxes;
            this.horizontal = horizontal;
            n = boxes.size();
            start = new int[n];
            end = new int[n];
            band = new int[n];
            spreads = new boolean[n];
            endTied = new boolean[n];
            newStart = new int[n];
            newEnd = new int[n];
            tied = new int[2 * n];
            Arrays.setAll(tied, i -> i);
            for (int i = 0; i < 2 * n; i++) {
                links.add(new ArrayList<>());
            }
            for (int i = 0; i < n; i++) {
                Box box = boxes.get(i);
                start[i] = horizontal ? box.x() : box.y();
                end[i] = start[i] + (horizontal ? box.width() : box.height());
                band[i] = box.parent() < 0 ? i : band[box.parent()];
            }
            for (int i = 0; i < n; i++) {
                int parent = boxes.get(i).parent();
                if (parent >= 0 && boxes.get(parent).spreads()) {
                    spreads[parent] = true; // only a container that holds something has contents to spread
                }
            }
        }

        Axis solve(int elementDelta, int paddingDelta, int bandDelta) {
            for (int i = 0; i < n; i++) {
                if (!spreads[i]) {
                    tie(i, n + i);
                } else {
                    link(i, n + i, 0);
                }
                int parent = boxes.get(i).parent();
                if (parent < 0) {
                    continue;
                }
                if (spreads[parent]) {
                    link(parent, i, paddingDelta);
                    link(n + i, n + parent, paddingDelta);
                } else {
                    tie(parent, i);
                    tie(n + parent, n + i);
                }
            }
            for (int i = 0; i < n; i++) {
                for (int j = i + 1; j < n; j++) {
                    if (band[i] == i && band[j] == j) {
                        relateBands(i, j, bandDelta);
                    } else if (band[i] != i && band[j] != j && !holds(i, j)) {
                        relate(i, j, elementDelta);
                    }
                }
            }
            int[] shift = smallestShifts();
            for (int i = n - 1; i >= 0; i--) {
                newStart[i] = start[i] + shift[i];
                newEnd[i] = end[i] + shift[n + i];
            }
            fitContainers(paddingDelta);
            return this;
        }

        private void relate(int i, int j, int elementDelta) {
            boolean siblings = boxes.get(i).parent() == boxes.get(j).parent();
            if (!horizontal && !siblings) {
                return; // a row ends at its container
            }
            if (Math.abs(start[i] - start[j]) <= COLUMN_TOLERANCE_PX) {
                tie(i, j);
            }
            // Tying a container's centre to a box's stops the container from growing. A column is worth
            // that; being level with the middle of a tall container is not.
            boolean centresCount = horizontal || !spreads[i] && !spreads[j];
            if (centresCount
                    && Math.abs(start[i] + end[i] - start[j] - end[j]) <= 2 * COLUMN_TOLERANCE_PX) {
                tie(i, j);
                tie(n + i, n + j);
                endTied[i] = true;
                endTied[j] = true;
            }
            if (band[i] == band[j]) {
                int first = start[i] <= start[j] ? i : j;
                int second = first == i ? j : i;
                // Boxes that overlap along this axis keep their order without gaining space.
                link(first, second, 0);
                if (siblings && end[first] <= start[second]) {
                    link(n + first, second, elementDelta);
                }
            }
        }

        private void relateBands(int i, int j, int bandDelta) {
            if (Math.abs(start[i] - start[j]) <= COLUMN_TOLERANCE_PX) {
                tie(i, j);
            }
            int first = start[i] <= start[j] ? i : j;
            int second = first == i ? j : i;
            Box a = boxes.get(i);
            Box b = boxes.get(j);
            // A band that is both below and to the right of another only has to move down.
            boolean sideBySide = a.y() < b.y() + b.height() && b.y() < a.y() + a.height();
            if (end[first] <= start[second] && (!horizontal || sideBySide)) {
                link(n + first, second, bandDelta);
            }
        }

        private boolean holds(int outer, int inner) {
            for (int i = boxes.get(inner).parent(); i >= 0; i = boxes.get(i).parent()) {
                if (i == outer) {
                    return true;
                }
            }
            return false;
        }

        /** Each container ends as far beyond its contents as it did, plus the padding asked for. */
        private void fitContainers(int paddingDelta) {
            int[] contentEnd = new int[n];
            int[] newContentEnd = new int[n];
            Arrays.fill(contentEnd, Integer.MIN_VALUE);
            Arrays.fill(newContentEnd, Integer.MIN_VALUE);
            for (int i = n - 1; i >= 0; i--) {
                if (spreads[i] && !endTied[i]) {
                    newEnd[i] = newContentEnd[i] + Math.max(0, end[i] - contentEnd[i]) + paddingDelta;
                }
                int parent = boxes.get(i).parent();
                if (parent >= 0) {
                    contentEnd[parent] = Math.max(contentEnd[parent], end[i]);
                    newContentEnd[parent] = Math.max(newContentEnd[parent], newEnd[i]);
                }
            }
        }

        // ---- the links, solved ----

        private void tie(int a, int b) {
            tied[find(a)] = find(b);
        }

        private int find(int a) {
            while (tied[a] != a) {
                tied[a] = tied[tied[a]];
                a = tied[a];
            }
            return a;
        }

        private void link(int from, int to, int extra) {
            links.get(from).add(new Link(to, extra));
        }

        /**
         * The smallest shift for every unknown, none below 0. Links that lead round in a circle cannot
         * all gain space, so what they join is tied as well; what is left has a first and a last.
         */
        private int[] smallestShifts() {
            List<Integer> order = finishOrder();
            tieCircles(order);
            int[] shift = new int[2 * n];
            // Finish order reversed is an order in which every link leads forward.
            boolean[] done = new boolean[2 * n];
            List<List<Integer>> members = membersBySet();
            for (int k = order.size() - 1; k >= 0; k--) {
                int set = find(order.get(k));
                if (done[set]) {
                    continue;
                }
                done[set] = true;
                for (int member : members.get(set)) {
                    for (Link link : links.get(member)) {
                        int to = find(link.to());
                        if (to != set) {
                            shift[to] = Math.max(shift[to], shift[set] + link.extra());
                        }
                    }
                }
            }
            int[] all = new int[2 * n];
            Arrays.setAll(all, i -> shift[find(i)]);
            return all;
        }

        private List<List<Integer>> membersBySet() {
            List<List<Integer>> members = new ArrayList<>();
            for (int i = 0; i < 2 * n; i++) {
                members.add(new ArrayList<>());
            }
            for (int i = 0; i < 2 * n; i++) {
                members.get(find(i)).add(i);
            }
            return members;
        }

        /** Depth-first over the sets, each listed once everything it leads to has been. */
        private List<Integer> finishOrder() {
            List<List<Integer>> next = setLinks(false);
            List<Integer> order = new ArrayList<>();
            boolean[] seen = new boolean[2 * n];
            int[] at = new int[2 * n];
            Deque<Integer> path = new ArrayDeque<>();
            for (int i = 0; i < 2 * n; i++) {
                if (find(i) != i || seen[i]) {
                    continue;
                }
                seen[i] = true;
                path.push(i);
                while (!path.isEmpty()) {
                    int set = path.peek();
                    if (at[set] < next.get(set).size()) {
                        int to = next.get(set).get(at[set]++);
                        if (!seen[to]) {
                            seen[to] = true;
                            path.push(to);
                        }
                    } else {
                        order.add(path.pop());
                    }
                }
            }
            return order;
        }

        /** Walking the links backwards in reverse finish order reaches exactly one circle at a time. */
        private void tieCircles(List<Integer> order) {
            List<List<Integer>> previous = setLinks(true);
            boolean[] seen = new boolean[2 * n];
            for (int k = order.size() - 1; k >= 0; k--) {
                int first = order.get(k);
                if (seen[first]) {
                    continue;
                }
                seen[first] = true;
                Deque<Integer> open = new ArrayDeque<>(List.of(first));
                while (!open.isEmpty()) {
                    int set = open.pop();
                    tie(set, first);
                    for (int from : previous.get(set)) {
                        if (!seen[from]) {
                            seen[from] = true;
                            open.push(from);
                        }
                    }
                }
            }
        }

        private List<List<Integer>> setLinks(boolean backwards) {
            List<List<Integer>> result = new ArrayList<>();
            for (int i = 0; i < 2 * n; i++) {
                result.add(new ArrayList<>());
            }
            for (int i = 0; i < 2 * n; i++) {
                for (Link link : links.get(i)) {
                    int from = find(i);
                    int to = find(link.to());
                    if (from != to) {
                        result.get(backwards ? to : from).add(backwards ? from : to);
                    }
                }
            }
            return result;
        }
    }
}

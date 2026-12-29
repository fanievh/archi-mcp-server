package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.geometry.GeometryUtils;

/**
 * Finds the drawn connections that run through the letters of a container's title. Archi paints every
 * connection over the boxes, so such a line strikes the title out. The box test cannot report it: a route has
 * to run inside a container to reach what the container holds, so containers are no obstacle to it.
 *
 * <p>The title is the text itself where Archi draws it ({@link DrawnTitle}), not the strip across the
 * container: a line through the empty part of that strip covers nothing. A container is a group, a
 * {@code Grouping}, or any other element that holds something. It counts for every connection, also for one
 * that ends in the container or on something inside it.</p>
 */
final class ConnectionThroughTitleDetector {

    /** A line this close to the edge of the text's box touches its margin, not its letters. */
    private static final double INSET = 1.0;

    private ConnectionThroughTitleDetector() {
    }

    /**
     * @param count        the (connection, container) pairs found
     * @param descriptions one sentence for each of the first of them, naming both ids
     * @param violatorIds  the ids of the connections
     * @param unmeasured   a container's title could not be measured, so no line was tested against it
     */
    record Result(int count, List<String> descriptions, Set<String> violatorIds, boolean unmeasured) {
    }

    static Result detect(List<AssessmentConnection> connections, List<List<double[]>> drawnLines,
            List<AssessmentNode> nodes, int maxDescriptions) {
        Set<String> parents = new HashSet<>();
        nodes.forEach(node -> parents.add(node.parentId()));
        int count = 0;
        List<String> descriptions = new ArrayList<>();
        Set<String> violatorIds = new LinkedHashSet<>();
        boolean unmeasured = false;
        for (AssessmentNode node : nodes) {
            if (node.isNote() || !node.drawsAName()
                    || !node.isContainer() && !parents.contains(node.id())) {
                continue;
            }
            double[] text = textBox(node);
            if (text == null) {
                unmeasured = true;
                continue;
            }
            for (int i = 0; i < connections.size(); i++) {
                List<double[]> line = drawnLines.get(i);
                if (GeometryUtils.drawsNoSegment(line) || !GeometryUtils.pathPassesThroughRect(line,
                        text[0], text[1], text[2], text[3], INSET)) {
                    continue;
                }
                count++;
                violatorIds.add(connections.get(i).id());
                if (descriptions.size() < maxDescriptions) {
                    descriptions.add("Connection '" + connections.get(i).id() + "' runs through the title of '"
                            + node.called() + "' (container '" + node.id() + "')");
                }
            }
        }
        return new Result(count, descriptions, violatorIds, unmeasured);
    }

    /** The part of the title inside the box, as {@code [x, y, width, height]}; null where it was not measured. */
    static double[] textBox(AssessmentNode node) {
        DrawnTitle title = node.title();
        if (title == null) {
            return null;
        }
        double left = Math.max(0, title.x());
        double top = Math.max(0, title.y());
        return new double[] {node.x() + left, node.y() + top,
                Math.min(node.width(), title.x() + title.width()) - left,
                Math.min(node.height(), title.y() + title.height()) - top};
    }
}

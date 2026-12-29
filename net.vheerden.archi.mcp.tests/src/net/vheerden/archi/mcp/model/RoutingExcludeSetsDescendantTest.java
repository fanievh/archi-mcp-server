package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.routing.RoutingPipeline;
import net.vheerden.archi.mcp.model.routing.RoutingResult;

/**
 * The exclusion rule itself, headless.
 *
 * <p>A connection must not treat its own endpoints' surrounding hierarchy as blocking obstacles.
 * That duty was transitive in one direction only: {@code ancestorIds} walks the whole parent chain
 * upward, while its sibling stopped at direct children going downward. A node two levels inside an
 * endpoint therefore stayed in that endpoint's own obstacle list, and a connection terminating on a
 * populated container was reported unroutable — in default mode no command is emitted for a failed
 * connection, so the route was discarded rather than merely reported.</p>
 *
 * <p>The fixture is the reported shape: a source outside, a target whose <em>centre</em> lies inside
 * its own grandchild. Nodes are constructed directly rather than collected from EMF, which is what
 * keeps this class in the default lane; the four call sites that build these sets are pinned
 * separately over real diagram objects, because a correct rule that a caller does not reach is
 * invisible to a test at this level.</p>
 */
public class RoutingExcludeSetsDescendantTest {

    // Absolute canvas rectangles, all plain elements (isContainer=false, so all obstacle-class).
    private static final AssessmentNode DC = node("dc", 0, 275, 120, 55, null);
    private static final AssessmentNode REGION = node("region", 200, 100, 600, 400, null);
    private static final AssessmentNode AZ = node("az", 250, 150, 500, 300, "region");
    private static final AssessmentNode AURORA = node("aurora", 400, 250, 200, 100, "az");
    /** Unrelated to either endpoint and squarely on the straight line dc -> region. */
    private static final AssessmentNode FOREIGN = node("foreign", 150, 250, 40, 100, null);
    /** A transit target: neither it nor dc is anywhere in the region hierarchy. */
    private static final AssessmentNode FAR = node("far", 900, 280, 120, 55, null);

    private static final List<AssessmentNode> HIERARCHY = List.of(DC, REGION, AZ, AURORA);

    // ------------------------------------------------------------------
    // DEPTH — both levels, on both ends.
    // ------------------------------------------------------------------

    @Test
    public void descendantIds_returnsTheDirectChildAndTheGrandchild() {
        assertEquals("the walk is transitive downward, not one level deep",
                Set.of("az", "aurora"),
                RoutingExcludeSets.subtreeIndex(HIERARCHY).descendantIds("region"));
    }

    @Test
    public void descendantIds_isTransitiveOnTheSourceEndToo() {
        // Same hierarchy, read from the other end: dc is the source and carries its own nesting.
        List<AssessmentNode> nodes = new ArrayList<>(HIERARCHY);
        nodes.add(node("edge", 20, 285, 60, 20, "dc"));
        nodes.add(node("port", 25, 290, 20, 10, "edge"));

        assertEquals("the source's own grandchild is exempt for the same reason the target's is",
                Set.of("edge", "port"),
                RoutingExcludeSets.subtreeIndex(nodes).descendantIds("dc"));
    }

    @Test
    public void obstacleSet_omitsBothLevelsOfBothEndpointsHierarchies() {
        List<AssessmentNode> nodes = new ArrayList<>(HIERARCHY);
        nodes.add(node("edge", 20, 285, 60, 20, "dc"));
        nodes.add(node("port", 25, 290, 20, 10, "edge"));

        Set<String> obstacles = obstacleIds(nodes, "dc", "region");

        assertFalse("the target's direct child is not an obstacle", obstacles.contains("az"));
        assertFalse("nor is the target's grandchild — the reported shape",
                obstacles.contains("aurora"));
        assertFalse("nor the source's direct child", obstacles.contains("edge"));
        assertFalse("nor the source's grandchild", obstacles.contains("port"));
        assertTrue("and the set is empty here, because every remaining node belongs to one of the"
                + " two endpoints: " + obstacles, obstacles.isEmpty());
    }

    @Test
    public void descendantIds_isEmptyForSeedsThatSelectNothing() {
        // A seed absent from the list, and a seed that is null, both select nothing rather than
        // throwing — the helper is called with an endpoint id the collector may not have produced a
        // node for, and an exclusion set that blew up there would take the whole routing pass with
        // it. The null-parentId nodes in HIERARCHY are what make the second case non-trivial: the
        // walk must not treat "no parent" as "parented by null" and sweep every top-level node in.
        assertTrue("a seed with no node in the list selects nothing",
                RoutingExcludeSets.subtreeIndex(HIERARCHY).descendantIds("no-such-node").isEmpty());
        assertTrue("a null seed selects nothing — top-level nodes are not null's children",
                RoutingExcludeSets.subtreeIndex(HIERARCHY).descendantIds(null).isEmpty());
        assertTrue("an empty node list selects nothing",
                RoutingExcludeSets.subtreeIndex(List.of()).descendantIds("region").isEmpty());
    }

    @Test
    public void descendantIds_isUnaffectedByADuplicatedNodeEntry() {
        // The collector walks EMF containment and should not produce the same id twice, but the
        // helper takes a plain List and cannot enforce that. A duplicate must not double-count or
        // change the result — the returned Set is the contract.
        List<AssessmentNode> withDuplicate = new ArrayList<>(HIERARCHY);
        withDuplicate.add(AZ);
        withDuplicate.add(AURORA);

        assertEquals("a repeated node entry changes nothing — the result is a set",
                Set.of("az", "aurora"),
                RoutingExcludeSets.subtreeIndex(withDuplicate).descendantIds("region"));
    }

    @Test
    public void descendantIds_terminatesOnACyclicParentGraph() {
        // A hand-built parent cycle: a -> b -> a. A naive recursion would not return.
        List<AssessmentNode> cyclic = List.of(
                node("a", 0, 0, 10, 10, "b"),
                node("b", 0, 0, 10, 10, "a"));

        assertEquals("a fixed-point walk visits each node once and stops",
                Set.of("a", "b"), RoutingExcludeSets.subtreeIndex(cyclic).descendantIds("a"));
    }

    // ------------------------------------------------------------------
    // NEGATIVE — the check is widened, not deleted.
    // ------------------------------------------------------------------

    @Test
    public void obstacleSet_stillContainsAnUnrelatedElementOnTheDirectPath() {
        List<AssessmentNode> nodes = new ArrayList<>(HIERARCHY);
        nodes.add(FOREIGN);

        Set<String> obstacles = obstacleIds(nodes, "dc", "region");

        assertEquals("an element belonging to neither endpoint's hierarchy is still handed to the"
                + " pipeline as an obstacle — the exemption is a widening of the exclusion rule,"
                + " not a removal of the check",
                Set.of("foreign"), obstacles);
    }

    // ------------------------------------------------------------------
    // TRANSIT — the exemption is scoped to the endpoints, not to nesting in general.
    // ------------------------------------------------------------------

    @Test
    public void obstacleSet_retainsANestedHierarchyThatIsNeitherEndpoint() {
        List<AssessmentNode> nodes = new ArrayList<>(HIERARCHY);
        nodes.add(FAR);

        Set<String> obstacles = obstacleIds(nodes, "dc", "far");

        assertEquals("a connection that merely passes through a hierarchy it does not terminate on"
                + " keeps every level of it as an obstacle",
                Set.of("region", "az", "aurora"), obstacles);
    }

    // ------------------------------------------------------------------
    // The behaviour the rule exists for, end to end through the router.
    // ------------------------------------------------------------------

    @Test
    public void routeAllConnections_routesToATargetWhoseCentreLiesInsideItsOwnGrandchild() {
        Set<String> obstacleIds = obstacleIds(HIERARCHY, "dc", "region");
        List<RoutingRect> obstacles = new ArrayList<>();
        for (AssessmentNode n : HIERARCHY) {
            if (obstacleIds.contains(n.id())) {
                obstacles.add(rect(n));
            }
        }

        RoutingPipeline.ConnectionEndpoints conn = new RoutingPipeline.ConnectionEndpoints(
                "conn-1", rect(DC), rect(REGION), obstacles, "", 0);

        List<RoutingRect> allObstacles = new ArrayList<>();
        for (AssessmentNode n : HIERARCHY) {
            allObstacles.add(rect(n));
        }

        RoutingResult result = new RoutingPipeline()
                .routeAllConnections(List.of(conn), allObstacles);

        assertEquals("the connection routes: " + result.failed(), 0, result.failed().size());
        assertEquals("and a route is produced for it", 1, result.routed().size());
    }

    // ------------------------------------------------------------------
    // One definition of "descendants" in this package, not two.
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // THE INDEX — same sets as the whole-list rescan it replaced, on any node list.
    // ------------------------------------------------------------------

    /**
     * The walk the index replaced, frozen here verbatim as the reference: it rescans the whole list
     * until nothing changes, so it is slow and obviously right. Node lists are generated with
     * everything a hand-built list may hold — duplicate ids, null ids, parents that do not exist,
     * self-parents, cycles, and rectangles that do or do not overlap their parent's.
     */
    @Test
    public void descendantIds_equalsTheFrozenRescan_onAnyNodeList() {
        Random random = new Random(20261223L);
        int nonEmpty = 0;
        for (int round = 0; round < 4000; round++) {
            int size = random.nextInt(14);
            List<AssessmentNode> nodes = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                nodes.add(node(anyId(random), random.nextInt(60), random.nextInt(60),
                        random.nextInt(50), random.nextInt(50), anyId(random)));
            }
            RoutingExcludeSets.SubtreeIndex index = RoutingExcludeSets.subtreeIndex(nodes);
            for (String seed : new String[] {null, "ghost", "n0", "n1", "n2", "n3", "n4", "n5", "n6",
                    "n7"}) {
                Set<String> expected = frozenRescan(seed, nodes);
                nonEmpty += expected.isEmpty() ? 0 : 1;
                assertEquals("round " + round + ", seed " + seed + ", nodes " + nodes,
                        expected, index.descendantIds(seed));
            }
        }
        assertTrue("the generator must produce real subtrees, not only empty answers: " + nonEmpty,
                nonEmpty > 5000);
    }

    @Test
    public void subtreeIds_keepsTheNodeItselfAndADescendantDraggedClear() {
        List<AssessmentNode> nodes = List.of(REGION, AZ,
                node("escaped", 2000, 2000, 50, 50, "az"));

        RoutingExcludeSets.SubtreeIndex index = RoutingExcludeSets.subtreeIndex(nodes);

        assertEquals("what travels with a box is decided by containment alone",
                Set.of("region", "az", "escaped"), index.subtreeIds("region"));
        assertEquals("while the obstacle exemption still drops the one dragged clear",
                Set.of("az"), index.descendantIds("region"));
    }

    @Test
    public void subtreeIds_terminatesOnACycle() {
        List<AssessmentNode> cyclic = List.of(
                node("a", 0, 0, 100, 100, "b"),
                node("b", 0, 0, 100, 100, "a"));

        assertEquals(Set.of("a", "b"), RoutingExcludeSets.subtreeIndex(cyclic).subtreeIds("a"));
    }

    private static String anyId(Random random) {
        int pick = random.nextInt(11);
        return pick < 8 ? "n" + pick : pick == 8 ? "missing" : null;
    }

    private static Set<String> frozenRescan(String nodeId, List<AssessmentNode> nodes) {
        AssessmentNode seed = null;
        for (AssessmentNode node : nodes) {
            if (node.id() != null && node.id().equals(nodeId)) {
                seed = node;
                break;
            }
        }
        Set<String> visited = new HashSet<>();
        Set<String> frontier = new HashSet<>();
        frontier.add(nodeId);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (AssessmentNode node : nodes) {
                if (node.parentId() != null && frontier.contains(node.parentId())
                        && visited.add(node.id())) {
                    frontier.add(node.id());
                    changed = true;
                }
            }
        }
        if (seed == null) {
            return visited;
        }
        Set<String> kept = new HashSet<>();
        for (AssessmentNode node : nodes) {
            if (visited.contains(node.id()) && OverlapResolver.rectsOverlap(
                    node.x(), node.y(), node.width(), node.height(),
                    seed.x(), seed.y(), seed.width(), seed.height())) {
                kept.add(node.id());
            }
        }
        return kept;
    }

    // ------------------------------------------------------------------
    // Helpers.
    // ------------------------------------------------------------------

    /**
     * Builds the obstacle-id set the way {@code buildOrthogonalRoutingCommands} builds it: the two
     * endpoints, their ancestors and their descendants are excluded, and containers and notes never
     * reach the list at all (every node here is a plain element, so neither applies).
     */
    private static Set<String> obstacleIds(List<AssessmentNode> nodes, String srcId, String tgtId) {
        Map<String, AssessmentNode> nodeMap = new LinkedHashMap<>();
        for (AssessmentNode n : nodes) {
            nodeMap.put(n.id(), n);
        }
        Set<String> excludeIds = new HashSet<>();
        excludeIds.add(srcId);
        excludeIds.add(tgtId);
        excludeIds.addAll(RoutingExcludeSets.ancestorIds(srcId, nodeMap));
        excludeIds.addAll(RoutingExcludeSets.ancestorIds(tgtId, nodeMap));
        excludeIds.addAll(RoutingExcludeSets.subtreeIndex(nodes).descendantIds(srcId));
        excludeIds.addAll(RoutingExcludeSets.subtreeIndex(nodes).descendantIds(tgtId));

        Set<String> obstacles = new HashSet<>();
        for (AssessmentNode n : nodes) {
            if (!excludeIds.contains(n.id())) {
                obstacles.add(n.id());
            }
        }
        return obstacles;
    }

    private static RoutingRect rect(AssessmentNode n) {
        return new RoutingRect((int) n.x(), (int) n.y(),
                (int) n.width(), (int) n.height(), n.id());
    }

    private static AssessmentNode node(String id, double x, double y, double w, double h,
            String parentId) {
        return new AssessmentNode(id, x, y, w, h, parentId, false, false,
                null, 0.0, null, null, 0.0, 0.0, 0.0);
    }
}

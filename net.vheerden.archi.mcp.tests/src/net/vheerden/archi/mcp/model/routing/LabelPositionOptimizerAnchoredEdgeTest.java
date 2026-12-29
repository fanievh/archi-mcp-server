package net.vheerden.archi.mcp.model.routing;

import static net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture.LOOPBACK_CLOSES;
import static net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture.MIDDLE;
import static net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture.SOURCE;
import static net.vheerden.archi.mcp.model.routing.LabelOwnershipFixture.TARGET;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * The label optimizer scores a line or a box inside the strip along a Source or Target label's anchored edges, where
 * the text starts, on the measured view geometry ({@link LabelOwnershipFixture}).
 */
public class LabelPositionOptimizerAnchoredEdgeTest {

    private final LabelPositionOptimizer optimizer = new LabelPositionOptimizer();

    @Test
    public void targetHeld_theTargetLabelOnTheFirewallLine_scoresTheLine() {
        // Nothing else is near the Target box: the score is the firewall line alone.
        assertEquals(1.0, scoreAlone(Map.of(), List.of()), 0.0);
    }

    @Test
    public void middleHeld_thePickIsOffEveryForeignLine() {
        assertThePickIsOffEveryForeignLine(MIDDLE);
    }

    /** The view as it stands: the label starts on the firewall line, so the pick has to leave Target. */
    @Test
    public void targetHeld_thePickIsOffEveryForeignLine() {
        assertEquals("fixture: where the label starts", List.of(LabelOwnershipFixture.FIREWALL_CLOSES),
                foreignLinesOn(TARGET, LabelOffsetDirection.CENTER));
        assertThePickIsOffEveryForeignLine(TARGET);
    }

    private void assertThePickIsOffEveryForeignLine(int held) {
        List<RoutingPipeline.ConnectionEndpoints> entries = LabelOwnershipFixture.entries(
                Map.of(LOOPBACK_CLOSES, held));
        LabelPositionOptimizer.LabelOptimizationResult result = optimizer.optimizeWithResidual(entries,
                LabelOwnershipFixture.paths(), LabelOwnershipFixture.obstacles(), LabelOwnershipFixture.excludes());

        Integer position = result.changedPositions().getOrDefault(LOOPBACK_CLOSES, held);
        assertNotEquals("Target draws the label on the firewall line", Integer.valueOf(TARGET), position);
        int anchor = result.offsets().getOrDefault(LOOPBACK_CLOSES, LabelOffsetDirection.CENTER);
        assertEquals("position " + position + " anchor " + anchor, List.of(), foreignLinesOn(position, anchor));
    }

    /** The ids of the other connections' lines that enter the loopback label's box at a placement. */
    private static List<String> foreignLinesOn(int position, int anchor) {
        int i = LabelOwnershipFixture.index(LOOPBACK_CLOSES);
        LabelOwnershipFixture.Line l = LabelOwnershipFixture.LINES.get(i);
        RoutingRect source = LabelOwnershipFixture.box(l.source()).rect();
        RoutingRect target = LabelOwnershipFixture.box(l.target()).rect();
        RoutingRect box = LabelPositionOptimizer.scoredLabelRect(LabelOwnershipFixture.paths().get(i), source, target,
                l.label(), position);
        int edges = LabelInset.NONE;
        if (position == MIDDLE) {
            box = LabelOffsetDirection.drawn(box, anchor);
        } else {
            edges = LabelAnchor.endpointAnchoredEdges(LabelOwnershipFixture.drawn(l), position == TARGET,
                    LabelClearance.rect(position == TARGET ? target : source));
        }
        List<String> on = new ArrayList<>();
        for (int j = 0; j < LabelOwnershipFixture.LINES.size(); j++) {
            if (j != i && ForeignLineHits.crosses(box.x(), box.y(), box.width(), box.height(), edges,
                    LabelOwnershipFixture.drawn(LabelOwnershipFixture.LINES.get(j)))) {
                on.add(LabelOwnershipFixture.LINES.get(j).id());
            }
        }
        return on;
    }

    // ==================== a box in the anchored strip ====================

    @Test
    public void aBoxInsideTheAnchoredLeftStrip_isAnOverlap_notANearMiss() {
        // Right edge at x 2933, 1 px into the box from its anchored left edge (x 2932): an inset there would hide it.
        RoutingRect strip = new RoutingRect(2900, 600, 33, 40, "strip");
        assertEquals(1.0, scoreAlone(Map.of(), List.of(strip)) - scoreAlone(Map.of(), List.of()), 0.0);
    }

    @Test
    public void aBoxInsideTheAnchoredBottomStrip_isAnOverlap_notANearMiss() {
        // Top edge at y 642, 1 px above the anchored bottom edge (y 643): an inset there would hide it.
        RoutingRect strip = new RoutingRect(3000, 642, 50, 40, "strip");
        assertEquals(1.0, scoreAlone(Map.of(), List.of(strip)) - scoreAlone(Map.of(), List.of()), 0.0);
    }

    @Test
    public void aBoxInsideTheSlackStrip_isStillANearMiss() {
        // Left edge 1 px inside the estimated far edge (x 3108): the estimate, not the text.
        RoutingRect strip = new RoutingRect(3107, 600, 40, 60, "strip");
        assertEquals(0.5, scoreAlone(Map.of(), List.of(strip)) - scoreAlone(Map.of(), List.of()), 0.0);
    }

    // ==================== the own line ====================

    /**
     * A connection's own line is never foreign, whatever lies inside its label box: excluded by identity, not by
     * geometry. Here a Source label hangs below a's EAST face and the route then turns down straight through it.
     *
     * <p>The label is x 114..191, y 134..149; its own line runs down x 160 and the crossing one down x 180.
     * The entries on either side of it have lines that miss the label and the last one's line crosses it, so
     * skipping any entry but its own changes the score: 2 with a neighbour skipped, 1 with its own.</p>
     */
    @Test
    public void theOwnLineInsideAnEndpointLabel_isNotCounted_andACrossingOneIs() {
        RoutingRect a = new RoutingRect(0, 100, 100, 60, "a");
        RoutingRect b = new RoutingRect(400, 400, 100, 60, "b");
        List<AbsoluteBendpointDto> path = List.of(new AbsoluteBendpointDto(160, 130),
                new AbsoluteBendpointDto(160, 430));
        RoutingPipeline.ConnectionEndpoints l = new RoutingPipeline.ConnectionEndpoints("l", a, b, List.of(),
                "sends orders", SOURCE);
        RoutingRect source = LabelPositionOptimizer.scoredLabelRect(path, a, b, "sends orders", SOURCE);
        List<double[]> own = LabelAnchor.drawnPoints(LabelClearance.centrePath(path, new int[]{50, 130},
                new int[]{450, 430}), LabelClearance.rect(a), LabelClearance.rect(b));
        assertTrue("fixture: the own line runs through the Source box " + source, ForeignLineHits.crosses(source.x(),
                source.y(), source.width(), source.height(),
                LabelAnchor.endpointAnchoredEdges(own, false, LabelClearance.rect(a)), own));

        assertEquals(1.0, optimizer.scoreAssignment(
                List.of(verticalLine("before", 900), l, verticalLine("after", 1000), verticalLine("crossing", 180)),
                List.of(List.of(), path, List.of(), List.of()), List.of(a, b),
                Map.of("l", Set.of("a", "b")), Map.of("l", SOURCE)), 0.0);
    }

    /** An unlabelled straight line down {@code x} from y -140 to y 600. */
    private static RoutingPipeline.ConnectionEndpoints verticalLine(String id, int x) {
        return new RoutingPipeline.ConnectionEndpoints(id, new RoutingRect(x - 30, -200, 60, 60, id + "-source"),
                new RoutingRect(x - 30, 600, 60, 60, id + "-target"), List.of(), "", MIDDLE);
    }

    /** The Target label, scored alone at Target against the fixture and {@code extra} boxes. */
    private double scoreAlone(Map<String, Integer> held, List<RoutingRect> extra) {
        List<RoutingRect> obstacles = new ArrayList<>(LabelOwnershipFixture.obstacles());
        obstacles.addAll(extra);
        return optimizer.scoreAssignment(LabelOwnershipFixture.entries(held), LabelOwnershipFixture.paths(),
                obstacles, LabelOwnershipFixture.excludes(), Map.of(LOOPBACK_CLOSES, TARGET));
    }
}

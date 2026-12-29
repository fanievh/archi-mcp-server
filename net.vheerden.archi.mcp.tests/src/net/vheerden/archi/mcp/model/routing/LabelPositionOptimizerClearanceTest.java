package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Among placements that collide alike, the optimizer leaves one with less than {@link LabelLineClearance#LEGIBLE_PX}
 * to another connection's line for one with that much. A collision always outweighs room.
 *
 * <p>The label "sends orders" (77 x 15) is on a connection from a (0, 100) to b (500, 100), both 100 x 60, drawn along
 * y 130 from x 100 to x 500: Source x 114..191, y 134..149; Middle x 262..339, y 123..138; Target x 409..486,
 * y 134..149. Other lines are short straight ones between two 30 x 5 boxes that stay clear of every slot.</p>
 */
public class LabelPositionOptimizerClearanceTest {

    private static final int SOURCE = 0;
    private static final int MIDDLE = 1;
    private static final int TARGET = 2;
    private static final int NORTH = 1;

    private static final RoutingRect A = new RoutingRect(0, 100, 100, 60, "a");
    private static final RoutingRect B = new RoutingRect(500, 100, 100, 60, "b");

    private final LabelPositionOptimizer optimizer = new LabelPositionOptimizer();

    @Test
    public void aHeldLabelWithALineCloseBy_movesToAClearSlot() {
        // 3 px below the Middle label.
        View v = new View(MIDDLE).line("f", 230, 370, 141);

        assertEquals(Map.of("l", SOURCE), v.pick(Set.of()));
    }

    @Test
    public void aHeldLabelWithEnoughRoom_stays() {
        // Exactly 6 px below. Source and Target have more room, which is no reason to move.
        View v = new View(MIDDLE).line("f", 230, 370, 144);

        assertEquals(Map.of(), v.pick(Set.of("l")));
    }

    @Test
    public void whereEverySlotIsCramped_theHeldOneStays() {
        // 2 px from Middle, 4 from Source and from Target: more room than held, but still not enough.
        View v = new View(MIDDLE).line("f", 230, 370, 140).line("g", 90, 210, 153).line("h", 390, 510, 153);

        assertEquals(Map.of(), v.pick(Set.of()));
    }

    @Test
    public void betweenTwoCrampedSlotsThatAreNotHeld_theRoomierWins() {
        // Held at Source, on a box. Middle has 2 px and comes first in candidate order; Target has 4.
        View v = new View(SOURCE).box(new RoutingRect(140, 136, 20, 10, "x"))
                .line("f", 230, 370, 140).line("h", 390, 510, 153);

        assertEquals(Map.of("l", TARGET), v.pick(Set.of()));
    }

    @Test
    public void aCollision_outweighsAnyAmountOfRoom() {
        // Source (held) and Target are on a box with room to every line; Middle is on nothing, 2 px from a line.
        View v = new View(SOURCE).box(new RoutingRect(140, 136, 20, 10, "x")).box(new RoutingRect(440, 136, 20, 10, "y"))
                .line("f", 230, 370, 140);

        assertEquals(Map.of("l", MIDDLE), v.pick(Set.of()));
    }

    @Test
    public void thePositionPreservingSearch_liftsACrampedMiddleLabel() {
        View v = new View(MIDDLE).line("f", 230, 370, 141);

        assertEquals(Map.of("l", NORTH), v.offsetsInPlace());
        assertEquals("with room, nothing is lifted", Map.of(),
                new View(MIDDLE).line("f", 230, 370, 144).offsetsInPlace());
    }

    // ==================== the measured view ====================

    /** Five trunks 10 px apart, the label on the middle one, every other slot on a line: the owner's least-bad case. */
    @Test
    public void theLabelOnTheMiddleTrunk_staysThoughItIsCramped() {
        LabelPositionOptimizer.MultiTrialResult result = measuredView();

        assertEquals(Integer.valueOf(MIDDLE), result.allPositions().get(LabelOwnershipFixture.MITIGATES));
        assertEquals(null, result.offsets().get(LabelOwnershipFixture.MITIGATES));
        assertEquals(2.0, distances(LabelOwnershipFixture.MITIGATES, MIDDLE, LabelOffsetDirection.CENTER)[1], 0.0);
    }

    /** After the optimizer, the drawn line nearest each label is its own, on every label of the measured view. */
    @Test
    public void everyLabelIsNearestItsOwnLine() {
        LabelPositionOptimizer.MultiTrialResult result = measuredView();
        List<String> wrong = new ArrayList<>();
        int labels = 0;
        for (LabelOwnershipFixture.Line l : LabelOwnershipFixture.LINES) {
            if (l.label().isEmpty()) {
                continue;
            }
            labels++;
            double[] d = distances(l.id(), result.allPositions().get(l.id()),
                    result.offsets().getOrDefault(l.id(), LabelOffsetDirection.CENTER));
            if (!(d[0] < d[1])) {
                wrong.add(l.id() + ": own " + d[0] + ", other " + d[1]);
            }
        }
        assertEquals(8, labels);
        assertEquals(List.of(), wrong);
    }

    /** The control: as the view holds them, the loopback and the banner label are not nearest their own line. */
    @Test
    public void asTheViewHoldsThem_twoLabelsAreNotNearestTheirOwnLine() {
        assertTrue(ownIsNotNearest(LabelOwnershipFixture.LOOPBACK_CLOSES));
        assertTrue(ownIsNotNearest("banner"));
    }

    private static boolean ownIsNotNearest(String id) {
        double[] d = distances(id, LabelOwnershipFixture.line(id).textPosition(), LabelOffsetDirection.CENTER);
        return d[1] <= d[0];
    }

    private LabelPositionOptimizer.MultiTrialResult measuredView() {
        return optimizer.optimizeMultiTrial(LabelOwnershipFixture.entries(Map.of()), LabelOwnershipFixture.paths(),
                LabelOwnershipFixture.obstacles(), LabelOwnershipFixture.excludes(), 10, new Random(1));
    }

    /** The label's distance to its own drawn line, then to the nearest other one. */
    private static double[] distances(String id, int position, int anchor) {
        LabelOwnershipFixture.Line own = LabelOwnershipFixture.line(id);
        RoutingRect box = LabelPositionOptimizer.scoredLabelRect(LabelOwnershipFixture.bendpoints(own),
                LabelOwnershipFixture.box(own.source()).rect(), LabelOwnershipFixture.box(own.target()).rect(),
                own.label(), position);
        if (position == MIDDLE) {
            box = LabelOffsetDirection.drawn(box, anchor);
        }
        double[] d = {0, Double.POSITIVE_INFINITY};
        for (LabelOwnershipFixture.Line l : LabelOwnershipFixture.LINES) {
            double to = LabelLineClearance.distance(box.x(), box.y(), box.width(), box.height(),
                    LabelOwnershipFixture.drawn(l));
            if (l == own) {
                d[0] = to;
            } else {
                d[1] = Math.min(d[1], to);
            }
        }
        return d;
    }

    // ==================== helpers ====================

    private final class View {
        private final List<RoutingPipeline.ConnectionEndpoints> entries = new ArrayList<>();
        private final List<List<AbsoluteBendpointDto>> paths = new ArrayList<>();
        private final List<RoutingRect> boxes = new ArrayList<>(List.of(A, B));
        private final Map<String, Set<String>> excludes = new LinkedHashMap<>();

        View(int held) {
            add(new RoutingPipeline.ConnectionEndpoints("l", A, B, List.of(), "sends orders", held));
        }

        /** An unlabelled horizontal line at {@code y}, drawn from x {@code from} to {@code to}. */
        View line(String id, int from, int to, int y) {
            RoutingRect s = new RoutingRect(from - 30, y - 2, 30, 5, id + "-s");
            RoutingRect t = new RoutingRect(to, y - 2, 30, 5, id + "-t");
            boxes.add(s);
            boxes.add(t);
            add(new RoutingPipeline.ConnectionEndpoints(id, s, t, List.of(), "", MIDDLE));
            return this;
        }

        View box(RoutingRect box) {
            boxes.add(box);
            return this;
        }

        private void add(RoutingPipeline.ConnectionEndpoints e) {
            entries.add(e);
            paths.add(List.of());
            excludes.put(e.connectionId(), Set.of(e.source().id(), e.target().id()));
        }

        /** The text positions changed by a multi-trial run, checked to be the single pass's too. */
        Map<String, Integer> pick(Set<String> offsetWritable) {
            LabelPositionOptimizer.MultiTrialResult multi = optimizer.optimizeMultiTrial(entries, paths, boxes,
                    excludes, 3, new Random(1), offsetWritable);
            assertEquals(multi.changedPositions(), optimizer.optimizeWithResidual(entries, paths, boxes, excludes,
                    offsetWritable).changedPositions());
            assertEquals(Map.of(), multi.offsets());
            return multi.changedPositions();
        }

        Map<String, Integer> offsetsInPlace() {
            return optimizer.computeOffsetsForPositions(entries, Map.of("l", List.of(), "f", List.of()), boxes,
                    excludes, Map.of("l", MIDDLE));
        }
    }
}

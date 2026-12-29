package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.eclipse.gef.commands.Command;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;

/**
 * A group that gets bigger because its children were reordered pushes what lies past it, so the layout
 * never leaves it drawn over the next group.
 *
 * <p>Display lane: the layout sizes elements by their text.</p>
 */
public class ReorderedGroupGrowthTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    /**
     * Four children in a two-by-two grid, the first much taller than the rest, wired so that the best
     * order puts it in the second row. A loose element stands below both groups.
     */
    @Test
    public void autoLayoutAndRoute_shouldKeepTheGroupsApart_whenAReorderMovesTheTallChildToTheLastRow() {
        for (String target : new String[] {null, "good"}) {
            tearDown();
            setUp();
            IDiagramModelGroup first = fixture.group("First", 20, 20, 420, 440, null);
            IDiagramModelGroup second = fixture.group("Second", 20, 600, 420, 240, null);
            List<IDiagramModelArchimateObject> top = new ArrayList<>();
            List<IDiagramModelArchimateObject> bottom = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                top.add(fixture.box("F" + i, 10 + i % 2 * 135, 40 + i / 2 * 300, 120, i == 0 ? 280 : 55, first));
                bottom.add(fixture.box("S" + i, 10 + i % 2 * 135, 40 + i / 2 * 80, 120, 55, second));
            }
            IDiagramModelArchimateObject loose = fixture.box("Loose", 20, 900, 120, 55, null);
            for (int i = 0; i < 4; i++) {
                fixture.connect(top.get(i), bottom.get(3 - i));
            }
            Map<String, String> before = fixture.boxes();

            int counted = fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), "grouped", "DOWN", 40, target,
                    null, null).entity().elementsRepositioned();
            // 8 children laid out, the 4 of the reordered group again, and the group and element pushed down.
            assertEquals("target " + target, 14, counted);

            assertTrue("the reorder this is about happened: the tall child is in the last row",
                    top.get(0).getBounds().getY() > top.get(3).getBounds().getY());
            int[] a = fixture.absolute(first);
            int[] b = fixture.absolute(second);
            int[] c = fixture.absolute(loose);
            String context = "target " + target + ": " + Arrays.toString(a) + " " + Arrays.toString(b) + " "
                    + Arrays.toString(c);
            assertFalse(context, overlaps(a, b));
            assertFalse(context, overlaps(b, c));
            assertFalse(context, overlaps(a, c));

            fixture.stack.undo();
            assertEquals("one undo restores the view", before, fixture.boxes());
        }
    }

    @Test
    public void resize_shouldMoveWhatLiesPastTheOldEdge_andNothingElse() {
        IDiagramModelGroup grown = fixture.group("Grown", 0, 0, 100, 100, null);
        IDiagramModelGroup below = fixture.group("Below", 0, 150, 100, 100, null);
        IDiagramModelArchimateObject touching = fixture.box("Touching", 300, 100, 50, 50, null);
        IDiagramModelArchimateObject beside = fixture.box("Beside", 120, 99, 50, 50, null);

        apply(Map.of(grown.getId(), new int[] {110, 140}));

        assertArrayEquals(new int[] {0, 0, 110, 140}, fixture.absolute(grown));
        assertArrayEquals(new int[] {0, 190, 100, 100}, fixture.absolute(below));
        assertArrayEquals("starting exactly on the old edges", new int[] {310, 140, 50, 50},
                fixture.absolute(touching));
        assertArrayEquals("starting above the old bottom edge", new int[] {130, 99, 50, 50},
                fixture.absolute(beside));
    }

    /** Two groups in one row grow by different amounts: the row below makes room for the larger, once. */
    @Test
    public void resize_shouldCountGrowthInOneRowOnce_andAddUpGrowthInDifferentRows() {
        IDiagramModelGroup left = fixture.group("Left", 0, 0, 100, 100, null);
        IDiagramModelGroup right = fixture.group("Right", 200, 0, 100, 100, null);
        IDiagramModelGroup middle = fixture.group("Middle", 0, 200, 100, 100, null);
        IDiagramModelGroup last = fixture.group("Last", 0, 400, 100, 100, null);

        apply(Map.of(left.getId(), new int[] {100, 130}, right.getId(), new int[] {100, 150},
                middle.getId(), new int[] {100, 107}));

        assertArrayEquals(new int[] {0, 250, 100, 107}, fixture.absolute(middle));
        assertArrayEquals(new int[] {0, 457, 100, 100}, fixture.absolute(last));
    }

    @Test
    public void resize_shouldMoveNothing_whenNoGroupGrows() {
        IDiagramModelGroup shrunk = fixture.group("Shrunk", 0, 0, 100, 100, null);
        IDiagramModelGroup under = fixture.group("Under", 50, 50, 100, 100, null);
        IDiagramModelGroup below = fixture.group("Below", 0, 200, 100, 100, null);

        GrownGroupRoom.Result result = apply(Map.of(shrunk.getId(), new int[] {80, 100}));

        assertEquals(0, result.moved());
        assertEquals("only the resize itself", 1, result.commands().size());
        assertArrayEquals(new int[] {50, 50, 100, 100}, fixture.absolute(under));
        assertArrayEquals(new int[] {0, 200, 100, 100}, fixture.absolute(below));
    }

    /** Any two boxes apart before are apart after, whichever groups grow and by how much. */
    @Test
    public void resize_shouldNeverCauseAnOverlap() {
        Random random = new Random(60);
        int grownRounds = 0;
        for (int round = 0; round < 400; round++) {
            tearDown();
            setUp();
            List<IDiagramModelObject> boxes = new ArrayList<>();
            for (int i = 0; i < 9; i++) {
                boxes.add(fixture.group("G" + i, random.nextInt(60) * 10, random.nextInt(60) * 10,
                        20 + random.nextInt(12) * 10, 20 + random.nextInt(12) * 10, null));
            }
            Map<String, int[]> sizes = new HashMap<>();
            for (int i = 0; i < 3; i++) {
                int[] box = fixture.absolute(boxes.get(i));
                sizes.put(boxes.get(i).getId(),
                        new int[] {box[2] + random.nextInt(90) - 30, box[3] + random.nextInt(90) - 30});
            }
            List<int[]> before = boxes.stream().map(fixture::absolute).toList();

            if (apply(sizes).moved() > 0) {
                grownRounds++;
            }

            List<int[]> after = boxes.stream().map(fixture::absolute).toList();
            for (int i = 0; i < boxes.size(); i++) {
                for (int j = i + 1; j < boxes.size(); j++) {
                    if (!overlaps(before.get(i), before.get(j))) {
                        assertFalse("round " + round + ": " + Arrays.toString(after.get(i)) + " "
                                + Arrays.toString(after.get(j)), overlaps(after.get(i), after.get(j)));
                    }
                }
            }
        }
        assertTrue("the rounds must move something: " + grownRounds, grownRounds > 200);
    }

    private GrownGroupRoom.Result apply(Map<String, int[]> sizes) {
        GrownGroupRoom.Result result = GrownGroupRoom.resize(fixture.view, sizes, null);
        for (Command command : result.commands()) {
            command.execute();
        }
        return result;
    }

    private static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }
}

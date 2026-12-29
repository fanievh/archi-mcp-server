package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.Test;

import net.vheerden.archi.mcp.model.OrderedBandGrowth.Box;

/** Bands get more space while everything that shares a column goes on sharing it. */
public class OrderedBandGrowthTest {

    private final List<Box> boxes = new ArrayList<>();

    private int band(int x, int y, int w, int h) {
        return box(-1, true, x, y, w, h);
    }

    private int leaf(int parent, int x, int y, int w, int h) {
        return box(parent, false, x, y, w, h);
    }

    private int box(int parent, boolean spreads, int x, int y, int w, int h) {
        boxes.add(new Box(parent, spreads, x, y, w, h));
        return boxes.size() - 1;
    }

    private List<int[]> grow(int element, int padding, int band) {
        return OrderedBandGrowth.grow(boxes, element, padding, band);
    }

    @Test
    public void grow_shouldKeepColumnsAndGaps_whenABandSkipsSome() {
        int plateaus = band(20, 20, 1000, 120);
        int p0 = leaf(plateaus, 40, 60, 100, 60);
        int p1 = leaf(plateaus, 200, 60, 100, 60);
        int p2 = leaf(plateaus, 360, 60, 100, 60);
        int p3 = leaf(plateaus, 520, 60, 100, 60);
        int work = band(20, 300, 1000, 120);
        int w1 = leaf(work, 200, 340, 100, 60);
        int w3 = leaf(work, 520, 340, 100, 60);

        List<int[]> g = grow(60, 0, 0);

        assertEquals("the first stays", 40, g.get(p0)[0]);
        assertEquals(260, g.get(p1)[0]);
        assertEquals(480, g.get(p2)[0]);
        assertEquals(700, g.get(p3)[0]);
        assertEquals("under its column", g.get(p1)[0], g.get(w1)[0]);
        assertEquals("and the gap over the missing one is still there", g.get(p3)[0], g.get(w3)[0]);
        assertArrayEquals("as far beyond the last box as before", new int[] {20, 20, 1180, 120}, g.get(plateaus));
        assertArrayEquals(new int[] {20, 300, 1180, 120}, g.get(work));
    }

    @Test
    public void grow_shouldKeepALeftEdgeMatchAndACentreMatch_whenWidthsDiffer() {
        int top = band(0, 0, 900, 100);
        int a = leaf(top, 10, 30, 80, 50);
        int b = leaf(top, 150, 30, 80, 50);
        int c = leaf(top, 400, 30, 80, 50);
        int below = band(0, 200, 900, 100);
        int left = leaf(below, 151, 230, 200, 50);      // left edge of b, 1 px out
        int bottom = band(0, 400, 900, 100);
        int centre = leaf(bottom, 201, 430, 100, 50);   // centre of "left" (251), not of b
        int onC = leaf(bottom, 420, 430, 40, 50);       // centre of c

        List<int[]> g = grow(50, 0, 0);

        assertEquals(1, g.get(left)[0] - g.get(b)[0]);
        assertEquals(mid(g, left), mid(g, centre));
        assertEquals(mid(g, c), mid(g, onC));
        assertEquals(50, g.get(b)[0] - 150);
        assertTrue(g.get(a)[0] < g.get(b)[0] && g.get(b)[0] < g.get(c)[0]);
    }

    @Test
    public void grow_shouldMoveTwoNeighboursAsOne_whenMatchesChainThemTogether() {
        int top = band(0, 0, 900, 100);
        int a = leaf(top, 100, 30, 80, 50);
        int b = leaf(top, 190, 30, 80, 50);
        int below = band(0, 200, 900, 100);
        int wide = leaf(below, 100, 230, 260, 50);      // left edge of a, centre of b
        assertEquals(230, 190 + 80 / 2);
        assertEquals(230, 100 + 260 / 2);

        List<int[]> g = grow(50, 0, 0);

        assertEquals("their gap stays as it was", 90, g.get(b)[0] - g.get(a)[0]);
        assertEquals(g.get(a)[0], g.get(wide)[0]);
        assertEquals(mid(g, b), mid(g, wide));
    }

    @Test
    public void grow_shouldGrowRowsInsideEachBandOnly() {
        int one = band(0, 0, 400, 250);
        int r1 = leaf(one, 10, 40, 100, 50);
        int r1b = leaf(one, 200, 40, 100, 60);
        int r2 = leaf(one, 10, 140, 100, 50);
        int two = band(0, 300, 400, 100);
        int other = leaf(two, 10, 340, 100, 50);

        List<int[]> g = grow(30, 0, 40);

        assertEquals(40, g.get(r1)[1]);
        assertEquals(40, g.get(r1b)[1]);
        assertEquals(170, g.get(r2)[1]);
        assertEquals(280, g.get(one)[3]);
        assertEquals("below the grown band, with the band delta on top", 370, g.get(two)[1]);
        assertEquals("and its content with it", 410, g.get(other)[1]);
        assertEquals("bands keep their left edge", 0, g.get(two)[0]);
    }

    @Test
    public void grow_shouldMoveStackedBandsDownOnly_whenOnlyTheBandDeltaIsGiven() {
        for (int[] at : new int[][] {{20, 20}, {20, 380}, {20, 900}}) {
            int band = band(at[0], at[1], 2400, 200);
            leaf(band, at[0] + 280, at[1] + 60, 220, 90);
            leaf(band, at[0] + 560, at[1] + 60, 220, 90);
        }

        List<int[]> g = grow(0, 0, 60);

        for (int i = 0; i < boxes.size(); i++) {
            Box box = boxes.get(i);
            assertArrayEquals(new int[] {box.x(), box.y() + 60 * (i / 3), box.width(), box.height()}, g.get(i));
        }
    }

    @Test
    public void grow_shouldSpreadANestedContainer_andPushWhatStandsBesideIt() {
        int band = band(0, 0, 900, 300);
        int group = box(band, true, 10, 40, 300, 200);
        int a = leaf(group, 20, 80, 100, 50);
        int b = leaf(group, 180, 80, 100, 50);
        int fixed = box(band, false, 330, 40, 300, 200);
        int inFixed = leaf(fixed, 340, 80, 100, 50);
        int inFixedToo = leaf(fixed, 500, 80, 100, 50);

        List<int[]> g = grow(40, 5, 0);

        assertArrayEquals(new int[] {15, 45, 350, 210}, g.get(group));
        assertArrayEquals("both paddings add up", new int[] {30, 90, 100, 50}, g.get(a));
        assertArrayEquals(new int[] {230, 90, 100, 50}, g.get(b));
        assertEquals("the neighbour keeps its gap and gains the delta", 20 + 40,
                g.get(fixed)[0] - (g.get(group)[0] + g.get(group)[2]));
        assertEquals(300, g.get(fixed)[2]);
        assertEquals(10, g.get(inFixed)[0] - g.get(fixed)[0]);
        assertEquals(160, g.get(inFixedToo)[0] - g.get(inFixed)[0]);
    }

    /** The promises, on layouts nobody drew by hand. */
    @Test
    public void grow_shouldKeepEveryColumnAndEveryOrder_onRandomBands() {
        Random random = new Random(7);
        for (int run = 0; run < 300; run++) {
            boxes.clear();
            int[] bandOf = new int[200];
            for (int b = 0; b < 4; b++) {
                int band = band(20, 20 + b * 400, 1400, 300);
                int x = 40 + random.nextInt(4) * 60;
                while (x < 1200) {
                    int width = 60 + random.nextInt(4) * 30;
                    boolean container = random.nextInt(4) == 0;
                    int y = 60 + b * 400 + random.nextInt(2) * 110;
                    int child = box(band, container && random.nextBoolean(), x, y,
                            width + (container ? 100 : 0), 90);
                    bandOf[child] = band;
                    if (container) {
                        for (int c = 0; c < 2; c++) {
                            bandOf[leaf(child, x + 10 + c * 80, y + 30, 60, 40)] = band;
                        }
                        width += 100;
                    }
                    x += width + random.nextInt(3) * 60 + random.nextInt(3);
                }
            }
            int delta = 1 + random.nextInt(80);
            List<int[]> g = grow(delta, random.nextInt(2) * 10, random.nextInt(2) * 30);
            for (int i = 0; i < boxes.size(); i++) {
                Box a = boxes.get(i);
                if (a.parent() >= 0) {
                    int[] in = g.get(a.parent());
                    int[] at = g.get(i);
                    assertTrue("run " + run + ": " + i + " left its container", at[0] >= in[0]
                            && at[1] >= in[1] && at[0] + at[2] <= in[0] + in[2] && at[1] + at[3] <= in[1] + in[3]);
                }
                for (int j = i + 1; j < boxes.size(); j++) {
                    Box b = boxes.get(j);
                    if (a.parent() < 0 || b.parent() < 0 || b.parent() == i) {
                        continue;
                    }
                    String context = "run " + run + ", boxes " + i + " and " + j;
                    int left = a.x() - b.x();
                    if (Math.abs(left) <= 2) {
                        assertEquals(context, left, g.get(i)[0] - g.get(j)[0]);
                    }
                    int centre = 2 * a.x() + a.width() - 2 * b.x() - b.width();
                    if (Math.abs(centre) <= 4) {
                        assertEquals(context, centre, mid(g, i) - mid(g, j));
                    }
                    if (bandOf[i] == bandOf[j] && left != 0) {
                        assertEquals(context + " changed places", Integer.signum(left),
                                Integer.signum(g.get(i)[0] - g.get(j)[0]));
                    }
                    if (a.parent() == b.parent() && a.x() + a.width() <= b.x()) {
                        assertTrue(context + " came closer", g.get(j)[0] - g.get(i)[0] - g.get(i)[2]
                                >= b.x() - a.x() - a.width());
                    }
                }
            }
        }
    }

    /** Twice the centre, so that no half is lost. */
    private static int mid(List<int[]> g, int i) {
        return 2 * g.get(i)[0] + g.get(i)[2];
    }
}

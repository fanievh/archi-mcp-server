package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;

/**
 * Grouped auto-layout and a loose element wired to two groups: where the arranged groups would cover it,
 * it is placed in a lane between them, whatever its type; anywhere else the layout is what it was.
 *
 * <p>Display lane: the layout sizes elements by their text.</p>
 */
public class GroupedLayoutLooseElementLaneTest {

    private static final String SESSION = AccessorViewFixture.SESSION;

    private AccessorViewFixture fixture;
    private IDiagramModelGroup first;
    private IDiagramModelGroup second;
    private List<IDiagramModelArchimateObject> firstChildren;
    private List<IDiagramModelArchimateObject> secondChildren;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        first = fixture.group("First", 20, 20, 420, 140, null);
        second = fixture.group("Second", 20, 600, 420, 140, null);
        firstChildren = new ArrayList<>();
        secondChildren = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            firstChildren.add(fixture.box("F" + i, 10 + i * 135, 40, 120, 55, first));
            secondChildren.add(fixture.box("S" + i, 10 + i * 135, 40, 120, 55, second));
        }
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    /** A hub of a type the arrange-groups lane never admits, wired into both groups. */
    private IDiagramModelArchimateObject hub(int x, int y, boolean both) {
        IDiagramModelArchimateObject hub = fixture.box(fixture.factory.createApplicationComponent(), "Hub", x, y,
                160, 70, null);
        fixture.connect(firstChildren.get(1), hub);
        if (both) {
            fixture.connect(hub, secondChildren.get(1));
        }
        return hub;
    }

    private void layout(String direction, Boolean keep, String targetRating) {
        fixture.accessor.autoLayoutAndRoute(SESSION, fixture.viewId(), "grouped", direction, 40, targetRating,
                null, keep);
    }

    private static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    @Test
    public void shouldPlaceACoveredHubBetweenItsGroups_inEachDirection() {
        for (String direction : List.of("DOWN", "RIGHT")) {
            for (Boolean keep : new Boolean[] {null, true}) {
                for (String target : new String[] {null, "good"}) {
                    tearDown();
                    setUp();
                    // Where the first group will land, whichever way the groups are laid out.
                    IDiagramModelArchimateObject hub = hub(60, 60, true);

                    layout(direction, keep, target);

                    String context = direction + ", keep " + keep + ", target " + target;
                    int[] h = fixture.absolute(hub);
                    int[] a = fixture.absolute(first);
                    int[] b = fixture.absolute(second);
                    assertFalse(context + ": hub under the first group", overlaps(h, a));
                    assertFalse(context + ": hub under the second group", overlaps(h, b));
                    int axis = "DOWN".equals(direction) ? 1 : 0;
                    int[] before = a[axis] < b[axis] ? a : b;
                    int[] after = a[axis] < b[axis] ? b : a;
                    assertTrue(context + ": hub between the groups " + h[axis],
                            before[axis] + before[axis + 2] <= h[axis]
                                    && h[axis] + h[axis + 2] <= after[axis]);
                }
            }
        }
    }

    /** Clear of where the groups land, the hub stays put and the groups land where they did without it. */
    @Test
    public void shouldLeaveTheLayoutAlone_whenNoGroupWouldCoverTheHub() {
        for (String direction : List.of("DOWN", "RIGHT")) {
            tearDown();
            setUp();
            layout(direction, null, null);
            Map<String, String> without = groupsOnly();

            tearDown();
            setUp();
            IDiagramModelArchimateObject hub = hub(3000, 3000, true);
            layout(direction, null, null);

            assertArrayEquals(direction, new int[] {3000, 3000, 160, 70}, fixture.absolute(hub));
            assertEquals(direction, without, groupsOnly());
        }
    }

    /**
     * A second hub clear of where the groups land without a lane, but under the second group once the
     * first hub's lane has moved it, is found too: the check runs again after each lane.
     */
    @Test
    public void shouldPlaceASecondHub_thatOnlyTheFirstHubsLaneWouldCover() {
        hub(3000, 3000, true);
        layout("DOWN", null, null);
        int[] baseFirst = fixture.absolute(first);
        int[] baseSecond = fixture.absolute(second);
        tearDown();
        setUp();
        hub(60, 60, true);
        layout("DOWN", null, null);
        int[] movedSecond = fixture.absolute(second);
        int[] spot = {baseSecond[0] + 20, baseSecond[1] + baseSecond[3] + 5, 160, 70};
        assertFalse("clear of the groups without a lane", overlaps(spot, baseFirst) || overlaps(spot, baseSecond));
        assertTrue("under the second group once the first lane moved it", overlaps(spot, movedSecond));

        tearDown();
        setUp();
        IDiagramModelArchimateObject one = hub(60, 60, true);
        IDiagramModelArchimateObject two = fixture.box(fixture.factory.createApplicationComponent(), "Hub2",
                spot[0], spot[1], spot[2], spot[3], null);
        fixture.connect(firstChildren.get(0), two);
        fixture.connect(two, secondChildren.get(0));
        layout("DOWN", null, null);

        for (IDiagramModelArchimateObject hub : List.of(one, two)) {
            int[] h = fixture.absolute(hub);
            assertFalse(hub.getName() + " under the first group", overlaps(h, fixture.absolute(first)));
            assertFalse(hub.getName() + " under the second group", overlaps(h, fixture.absolute(second)));
        }
    }

    /** A hub drawn at Archi's default size stores -1 for its size, and is still found under a group. */
    @Test
    public void shouldPlaceACoveredHubDrawnAtTheDefaultSize() {
        // Its top-left corner is above the first group, so only the drawn size reaches into it.
        IDiagramModelArchimateObject hub = hub(60, -30, true);
        hub.getBounds().setWidth(-1);
        hub.getBounds().setHeight(-1);
        layout("DOWN", null, null);
        int[] h = fixture.absolute(hub);
        int[] box = {h[0], h[1], PaletteDefaultSize.width(hub.getArchimateElement()),
                PaletteDefaultSize.height(hub.getArchimateElement())};
        assertFalse("hub under the first group", overlaps(box, fixture.absolute(first)));
        assertFalse("hub under the second group", overlaps(box, fixture.absolute(second)));
    }

    /** Wired into one group only, a covered hub is not moved: it has no gap to sit in. */
    @Test
    public void shouldLeaveAHubWiredToOneGroupWhereItIs() {
        IDiagramModelArchimateObject hub = hub(60, 60, false);
        layout("DOWN", null, null);
        assertArrayEquals(new int[] {60, 60, 160, 70}, fixture.absolute(hub));
    }

    private Map<String, String> groupsOnly() {
        Map<String, String> boxes = fixture.boxes();
        boxes.keySet().removeIf(id -> id.equals("vo-Hub"));
        return boxes;
    }
}

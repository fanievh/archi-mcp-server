package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.model.routing.RoutingPipeline.ConnectionEndpoints;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/** When {@link FreeStraightLinePass} replaces a hugging route, and what makes it leave the route alone. */
public class FreeStraightLinePassTest {

    private static final RoutingRect WIDE = new RoutingRect(0, 0, 400, 60, "wide");
    private static final RoutingRect SMALL = new RoutingRect(10, 260, 170, 55, "small");

    private final List<ConnectionEndpoints> connections = new ArrayList<>();
    private final List<List<AbsoluteBendpointDto>> paths = new ArrayList<>();
    private final List<RoutingRect> obstacles = new ArrayList<>(List.of(WIDE, SMALL));

    private static List<AbsoluteBendpointDto> path(int... xy) {
        List<AbsoluteBendpointDto> points = new ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            points.add(new AbsoluteBendpointDto(xy[i], xy[i + 1]));
        }
        return points;
    }

    private void add(RoutingRect source, RoutingRect target, List<AbsoluteBendpointDto> path) {
        connections.add(new ConnectionEndpoints("c" + connections.size(), source, target, List.of(), "", 1));
        paths.add(path);
    }

    /** Up from the small box, then along the wide box's lower face to its centre. */
    private void addHug() {
        add(SMALL, WIDE, path(95, 256, 95, 64, 200, 64));
    }

    private int run() {
        return FreeStraightLinePass.run(connections, paths, obstacles);
    }

    private void assertUntouched() {
        assertEquals(0, run());
        assertEquals(path(95, 256, 95, 64, 200, 64), paths.get(0));
    }

    @Test
    public void shouldReplaceAHugByAStraightLine() {
        addHug();

        assertEquals(1, run());

        assertEquals(path(95, 256, 95, 64), paths.get(0));
    }

    @Test
    public void shouldLeaveARouteThatDoesNotHug() {
        add(SMALL, WIDE, path(95, 256, 95, 160, 200, 160, 200, 64));

        assertEquals(0, run());
    }

    @Test
    public void shouldLeaveTheRoute_whenAnElementIsInOrBesideTheWay() {
        addHug();
        obstacles.add(new RoutingRect(100, 150, 40, 40, "beside")); // 5 px from the line

        assertUntouched();
    }

    @Test
    public void shouldIgnoreABoxThatHoldsAnEnd() {
        addHug();
        obstacles.add(new RoutingRect(0, 200, 300, 200, "parent"));

        assertEquals(1, run());
    }

    @Test
    public void shouldLeaveTheRoute_whenTheLineWouldAddACrossing() {
        addHug();
        // Another line crosses the straight one in the last stretch before the wide box, which the hug left out.
        paths.set(0, path(95, 256, 95, 250, 300, 250, 300, 64, 200, 64));
        RoutingRect a = new RoutingRect(-200, 100, 100, 40, "a");
        RoutingRect b = new RoutingRect(200, 100, 60, 40, "b");
        obstacles.addAll(List.of(a, b));
        add(a, b, path(-96, 120, 196, 120));

        assertEquals(0, run());
        assertEquals(5, paths.get(0).size());
    }

    @Test
    public void shouldLeaveTheRoute_whenTheLineWouldRunOnAnother() {
        addHug();
        add(new RoutingRect(80, 400, 30, 30, "x"), WIDE, path(97, 396, 97, 330, 97, 64));

        assertUntouched();
    }

    @Test
    public void shouldKeepTheLineOnTheBoxes_whenTheyOverlapOnlyPartly() {
        // The smaller box's centre is at 450; the two share 400 to 420.
        assertEquals(path(415, 100, 415, 64), FreeStraightLinePass.straightLine(
                new RoutingRect(400, 104, 100, 50, "s"), new RoutingRect(300, 0, 120, 60, "t")));
        assertEquals(path(164, 30, 296, 30), FreeStraightLinePass.straightLine(
                new RoutingRect(0, 0, 160, 60, "s"), new RoutingRect(300, 0, 200, 200, "t")));
    }

    @Test
    public void shouldFindNoLine_betweenBoxesDiagonalToEachOther() {
        assertNull(FreeStraightLinePass.straightLine(SMALL, new RoutingRect(600, 0, 100, 50, "far")));
        assertNull(FreeStraightLinePass.straightLine(SMALL, new RoutingRect(20, 270, 50, 20, "inside")));
    }

    @Test
    public void shouldUseOnePoint_whenTheBoxesAreClose() {
        assertEquals(path(50, 63), FreeStraightLinePass.straightLine(
                new RoutingRect(0, 0, 100, 60, "s"), new RoutingRect(0, 66, 100, 60, "t")));
    }

    /** The one point is aimed at the wide box's far centre, which reads as a hug although the line is straight. */
    @Test(timeout = 10_000)
    public void shouldEnd_whenTheStraightLineItselfReadsAsAHug() {
        RoutingRect low = new RoutingRect(0, 0, 900, 50, "low");
        RoutingRect near = new RoutingRect(10, 56, 100, 50, "near");
        obstacles.clear();
        obstacles.addAll(List.of(low, near));
        add(near, low, path(60, 53, 450, 53));

        assertEquals(1, run());

        assertEquals(path(60, 53), paths.get(0));
    }

    // ---- Boxes so close that the line has one bendpoint

    private static final RoutingRect LOW = new RoutingRect(0, 0, 900, 50, "low");
    private static final RoutingRect NEAR = new RoutingRect(10, 56, 100, 50, "near");

    /** Up from the near box into the 6 px gap, then along the low box's lower face to its centre. */
    private void addHugInAShortGap() {
        obstacles.clear();
        obstacles.addAll(List.of(LOW, NEAR));
        add(NEAR, LOW, path(60, 53, 450, 53));
    }

    private void assertShortGapUntouched() {
        assertEquals(0, run());
        assertEquals(path(60, 53, 450, 53), paths.get(0));
    }

    @Test
    public void shouldLeaveTheRoute_whenAnotherLineCrossesInAShortGap() {
        addHugInAShortGap();
        // Through the gap from the left and up again: the hug turns before it gets there.
        add(new RoutingRect(-200, 30, 50, 44, "a"), new RoutingRect(270, -200, 60, 40, "b"),
                path(-146, 52, 300, 52, 300, -156));

        assertShortGapUntouched();
    }

    @Test
    public void shouldLeaveTheRoute_whenAnotherLineRunsBesideItInAShortGap() {
        addHugInAShortGap();
        add(new RoutingRect(53, 400, 20, 20, "x"), LOW, path(63, 396, 63, 54));

        assertShortGapUntouched();
    }

    @Test
    public void shouldLeaveTheRoute_whenAnElementIsBesideTheLineInAShortGap() {
        RoutingRect tall = new RoutingRect(0, 0, 50, 900, "tall");
        RoutingRect near = new RoutingRect(56, 10, 50, 100, "near");
        obstacles.clear();
        obstacles.addAll(List.of(tall, near, new RoutingRect(51, 65, 4, 20, "beside"))); // 5 px below the line
        add(near, tall, path(53, 60, 53, 450));

        assertEquals(0, run());
        assertEquals(path(53, 60, 53, 450), paths.get(0));
    }
}

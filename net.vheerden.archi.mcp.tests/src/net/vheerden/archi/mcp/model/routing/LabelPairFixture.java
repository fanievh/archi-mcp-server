package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Pairs of labelled connections whose label boxes meet by a known number of pixels, handed to the label optimizer and
 * to the layout-quality assessor alike, in either order.
 *
 * <p>In the mixed pair, {@link #ENDPOINT} is a Source label below its element's SOUTH face, x 354..382, y 74..89: its
 * top and left edges are anchored. {@link #CENTRED} is a Middle label, 64 x 15, centred on a horizontal line that runs
 * past above it, x 358..422, whose bottom edge reaches a chosen number of pixels below the Source label's top edge. The
 * size inset is 1 px, so a reach of 1 px is the one that only the anchored edge makes an overlap. It comes from above
 * and not from the left because the Source label starts 4 px right of its own line, which a label coming from the left
 * would lie on. Neither line reaches the other label, and which line is longer is the caller's choice, because the
 * optimizer places the label of the longer line first.</p>
 */
public final class LabelPairFixture {

    public static final String ENDPOINT = "endpoint";
    public static final String CENTRED = "centred";
    public static final String FIRST = "first";
    public static final String SECOND = "second";

    /** 64 px wide: 5 + 7 + 7 + 7 + 7, a 4 px space, 5 + 5 + 7 + 10. */
    private static final String MIDDLE_LABEL = "reads from";

    private static final int SOURCE = 0;
    private static final int MIDDLE = 1;

    /** A connection with the boxes it joins, its absolute bendpoints, its label and the position it holds. */
    public record Conn(String id, RoutingRect source, RoutingRect target, List<AbsoluteBendpointDto> path,
            String label, int position) {
    }

    private LabelPairFixture() {
    }

    /** {@link #mixed(boolean, int)} with the Middle label reaching 5 px into the Source label. */
    public static List<Conn> mixed(boolean centredIsLonger) {
        return mixed(centredIsLonger, 5);
    }

    /**
     * The mixed pair, Source label first; {@code centredIsLonger} makes the Middle label's line the longer one (900 px
     * centre to centre against 600, else 400), and {@code reach} is how far (px) the optimizer's whole-pixel box of
     * the Middle label reaches past the Source label's anchored top edge. The assessor does not round, so there the
     * reach is half a pixel less.
     */
    public static List<Conn> mixed(boolean centredIsLonger, int reach) {
        Conn endpoint = new Conn(ENDPOINT, new RoutingRect(300, 0, 100, 60, "e-source"),
                new RoutingRect(300, 600, 100, 60, "e-target"), List.of(), "uses", SOURCE);
        // The line at y 66 + reach: the 15 px label's top is that less 7.5, rounded up, and its bottom is 74 + reach.
        int y = 66 + reach;
        int half = centredIsLonger ? 400 : 150;
        Conn centred = new Conn(CENTRED, new RoutingRect(390 - half - 100, y - 30, 100, 60, "m-source"),
                new RoutingRect(390 + half, y - 30, 100, 60, "m-target"), List.of(), MIDDLE_LABEL, MIDDLE);
        return List.of(endpoint, centred);
    }

    /** Two Middle labels, each 64 x 15 on a vertical line, whose boxes overlap by {@code overlap} px across. */
    public static List<Conn> bothMiddle(int overlap) {
        return List.of(vertical(FIRST, 200), vertical(SECOND, 264 - overlap));
    }

    private static Conn vertical(String id, int x) {
        return new Conn(id, new RoutingRect(x - 20, -300, 40, 60, id + "-source"),
                new RoutingRect(x - 20, 240, 40, 60, id + "-target"), List.of(), MIDDLE_LABEL, MIDDLE);
    }

    public static List<Conn> reversed(List<Conn> pair) {
        return List.of(pair.get(1), pair.get(0));
    }

    public static List<RoutingPipeline.ConnectionEndpoints> entries(List<Conn> pair) {
        List<RoutingPipeline.ConnectionEndpoints> out = new ArrayList<>();
        for (Conn c : pair) {
            out.add(new RoutingPipeline.ConnectionEndpoints(c.id(), c.source(), c.target(), List.of(), c.label(),
                    c.position()));
        }
        return out;
    }

    public static List<List<AbsoluteBendpointDto>> paths(List<Conn> pair) {
        return pair.stream().map(Conn::path).toList();
    }

    public static Map<String, Set<String>> excludes(List<Conn> pair) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        pair.forEach(c -> out.put(c.id(), Set.of(c.source().id(), c.target().id())));
        return out;
    }

    public static Map<String, Integer> held(List<Conn> pair) {
        Map<String, Integer> out = new LinkedHashMap<>();
        pair.forEach(c -> out.put(c.id(), c.position()));
        return out;
    }

    /** The line centre to centre through its bendpoints, as the assessor collects it. */
    public static List<double[]> centrePath(Conn c) {
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{c.source().centerX(), c.source().centerY()});
        c.path().forEach(p -> pts.add(new double[]{p.x(), p.y()}));
        pts.add(new double[]{c.target().centerX(), c.target().centerY()});
        return pts;
    }
}

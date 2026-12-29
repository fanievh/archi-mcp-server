package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Hand-coded geometry of a real view whose labels were measured on an Archi render, kept as test geometry so the
 * label tests are judged against the render, never against the layout-quality assessor's own output.
 *
 * <p>The source is the "Security Posture" view of the Archi MCP Plugin v1.10 sample model, rendered by Archi 5.12 on
 * macOS at scale 1 (canvas offset 2 px, pixels read at luminance below 160, accurate to about 1 px). Only the
 * sixteen connections whose centre path reaches the region x 2250..3300, y 250..760 are kept, with the elements
 * they join; the rest of the view is left out.</p>
 *
 * <p>Two labels were measured:</p>
 * <ul>
 *   <li>{@link #LOOPBACK_CLOSES} ("closes while bind is loopback") is held at Target. It enters the LAN host's top
 *   face at x 2928, beside three other arrivals: x 2856, x 2892 and the straight firewall line at x 2937. Its
 *   modelled box ({@code LabelAnchor.endpointLabelBox}, NORTH face) is x 2932, y 628, 176 x 15. The rendered text
 *   runs x {@value #LOOPBACK_INK_LEFT}..{@value #LOOPBACK_INK_RIGHT} (170 px) and y
 *   {@value #LOOPBACK_INK_TOP}..{@value #LOOPBACK_INK_BOTTOM}: it starts on the box's left edge and 2 px
 *   below its top edge, its last row is 2 px above its bottom edge, and the firewall line at x 2937 runs
 *   through its first glyph.</li>
 *   <li>{@link #MITIGATES} ("mitigates") is held at Middle on its own trunk at y 587, between four other trunks at
 *   y 567, 577, 597 and 607: a 10 px pitch. The rendered text runs x 2621..2671 and y 583..594, about 5 px below
 *   the trunk above and 3 px above the trunk below.</li>
 * </ul>
 */
public final class LabelOwnershipFixture {

    public static final int SOURCE = 0;
    public static final int MIDDLE = 1;
    public static final int TARGET = 2;

    /** The Target label on the LAN host's top face that the firewall line runs through. */
    public static final String LOOPBACK_CLOSES = "loopback-closes";
    /** The straight unrouted line from the firewall operator into the LAN host, at x 2937. */
    public static final String FIREWALL_CLOSES = "firewall-closes";
    /** The Middle label squeezed between parallel trunks. */
    public static final String MITIGATES = "mitigates";

    /** Rendered text extent of {@link #LOOPBACK_CLOSES}, canvas px, inclusive. */
    public static final int LOOPBACK_INK_LEFT = 2932;
    public static final int LOOPBACK_INK_RIGHT = 3101;
    public static final int LOOPBACK_INK_TOP = 630;
    public static final int LOOPBACK_INK_BOTTOM = 641;
    /** A row inside the rendered glyph band of {@link #LOOPBACK_CLOSES}, among its lower rows. */
    public static final int LOOPBACK_GLYPH_ROW = 638;

    /** An element box, by id. */
    public record Box(String id, int x, int y, int width, int height) {
        public RoutingRect rect() {
            return new RoutingRect(x, y, width, height, id);
        }
    }

    /** A connection as the view holds it: its ends, its label and text position, and its absolute bendpoints. */
    public record Line(String id, String source, String target, String label, int textPosition, int... bendpoints) {
    }

    public static final List<Box> BOXES = List.of(
            new Box("threat", 1795, 435, 180, 102),
            new Box("lan-host", 2820, 657, 180, 86),
            new Box("prompt-injected", 4576, 657, 180, 102),
            new Box("remote-caller", 3577, 657, 180, 86),
            new Box("known-limitation", 3869, 657, 180, 86),
            new Box("loopback-bind", 2578, 281, 180, 86),
            new Box("dns-rebinding", 1757, 657, 180, 70),
            new Box("origin-guard", 2568, 143, 260, 70),
            new Box("bearer-handler", 2296, 158, 212, 55),
            new Box("bearer-token", 2282, 289, 180, 70),
            new Box("transport-config", 1419, 158, 163, 55),
            new Box("preference-page", 2906, 12, 177, 55),
            new Box("firewall-operator", 2874, 278, 180, 86),
            new Box("any-local-process", 1997, 657, 180, 102),
            new Box("operator", 1298, 12, 120, 55),
            new Box("gated-operator", 4301, 284, 180, 86));

    public static final List<Line> LINES = List.of(
            new Line("threat-lan", "threat", "lan-host", "", MIDDLE, 1910, 607, 2856, 607),
            new Line("threat-prompt", "threat", "prompt-injected", "", MIDDLE, 1959, 567, 4612, 567),
            new Line("threat-remote", "threat", "remote-caller", "", MIDDLE, 1926, 597, 3637, 597),
            new Line("threat-known", "threat", "known-limitation", "", MIDDLE, 1942, 577, 3914, 577),
            new Line("loopback-dns", "loopback-bind", "dns-rebinding", "closes", MIDDLE,
                    2638, 385, 1557, 385, 1557, 647, 1817, 647),
            new Line(LOOPBACK_CLOSES, "loopback-bind", "lan-host", "closes while bind is loopback", TARGET,
                    2698, 547, 2928, 547),
            new Line("origin-loopback", "origin-guard", "loopback-bind", "", MIDDLE),
            new Line("handler-bearer", "bearer-handler", "bearer-token", "", MIDDLE),
            new Line("transport-loopback", "transport-config", "loopback-bind", "", MIDDLE, 1549, 223, 2638, 223),
            new Line("transport-bearer", "transport-config", "bearer-token", "", MIDDLE, 1517, 233, 2342, 233),
            new Line("banner", "preference-page", "firewall-operator", "exposure banner warns", SOURCE),
            new Line(MITIGATES, "bearer-token", "lan-host", "mitigates", MIDDLE, 2402, 587, 2892, 587),
            new Line("bearer-any-local", "bearer-token", "any-local-process", "closes when enabled", MIDDLE,
                    2342, 395, 1734, 395, 1734, 627, 2042, 627),
            new Line("owns-firewall", "operator", "firewall-operator", "owns", MIDDLE, 1378, 87, 2934, 87),
            new Line("owns-gated", "operator", "gated-operator", "owns", SOURCE, 1398, 77, 4391, 77),
            new Line(FIREWALL_CLOSES, "firewall-operator", "lan-host", "closes", MIDDLE));

    private LabelOwnershipFixture() {
    }

    public static Box box(String id) {
        return BOXES.stream().filter(b -> b.id().equals(id)).findFirst().orElseThrow();
    }

    public static Line line(String id) {
        return LINES.stream().filter(l -> l.id().equals(id)).findFirst().orElseThrow();
    }

    public static int index(String lineId) {
        for (int i = 0; i < LINES.size(); i++) {
            if (LINES.get(i).id().equals(lineId)) {
                return i;
            }
        }
        throw new IllegalArgumentException(lineId);
    }

    /** The optimizer's entries, each label at the position the view holds unless {@code held} names another. */
    public static List<RoutingPipeline.ConnectionEndpoints> entries(Map<String, Integer> held) {
        List<RoutingPipeline.ConnectionEndpoints> out = new ArrayList<>();
        for (Line l : LINES) {
            out.add(new RoutingPipeline.ConnectionEndpoints(l.id(), box(l.source()).rect(), box(l.target()).rect(),
                    List.of(), l.label(), held.getOrDefault(l.id(), l.textPosition())));
        }
        return out;
    }

    public static List<List<AbsoluteBendpointDto>> paths() {
        List<List<AbsoluteBendpointDto>> out = new ArrayList<>();
        for (Line l : LINES) {
            out.add(bendpoints(l));
        }
        return out;
    }

    public static List<AbsoluteBendpointDto> bendpoints(Line l) {
        List<AbsoluteBendpointDto> path = new ArrayList<>();
        for (int k = 0; k < l.bendpoints().length; k += 2) {
            path.add(new AbsoluteBendpointDto(l.bendpoints()[k], l.bendpoints()[k + 1]));
        }
        return path;
    }

    public static List<RoutingRect> obstacles() {
        return BOXES.stream().map(Box::rect).toList();
    }

    /** Each connection's own two ends. */
    public static Map<String, Set<String>> excludes() {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        LINES.forEach(l -> out.put(l.id(), Set.of(l.source(), l.target())));
        return out;
    }

    /**
     * The centre path the assessor reads: source centre, bendpoints, target centre, each centre with
     * {@code int} division as Archi takes it.
     */
    public static List<double[]> centrePath(Line l) {
        Box s = box(l.source());
        Box t = box(l.target());
        List<double[]> pts = new ArrayList<>();
        pts.add(new double[]{s.x() + s.width() / 2, s.y() + s.height() / 2});
        for (int k = 0; k < l.bendpoints().length; k += 2) {
            pts.add(new double[]{l.bendpoints()[k], l.bendpoints()[k + 1]});
        }
        pts.add(new double[]{t.x() + t.width() / 2, t.y() + t.height() / 2});
        return pts;
    }

    /** The line Archi draws for a connection: its centre path with each end on its element's face. */
    public static List<double[]> drawn(Line l) {
        Box s = box(l.source());
        Box t = box(l.target());
        return LabelAnchor.drawnPoints(centrePath(l), new double[]{s.x(), s.y(), s.width(), s.height()},
                new double[]{t.x(), t.y(), t.width(), t.height()});
    }
}

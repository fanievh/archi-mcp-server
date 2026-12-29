package net.vheerden.archi.mcp.model.routing;

/**
 * The box a connection label's collision tests use: the estimated label box shrunk on each edge whose place depends
 * on the estimated label size, and kept on each edge that does not.
 *
 * <p>The label size is an estimate, so an edge it places can lie past the text: the box is shrunk there by
 * {@value #INSET} px. That is the least slack measured: {@link LabelBoxEstimate} is the size Archi draws, so a larger
 * inset would leave drawn text out of the test. An edge Archi
 * places from the line alone is an <em>anchored</em> edge: a Source or Target label's text starts there ({@link
 * LabelAnchor#endpointAnchoredEdges}), so there is no slack on it and it is not shrunk. A render of Archi 5.12 on
 * macOS put the first glyph column 0 to 1 px from the anchored edge along the line and 2 px from it across, and the
 * slack on the far edges. A Middle label is centred on its point, so it has no anchored edge and every edge is
 * shrunk.</p>
 *
 * <p>The shrunk box is open: a line or box lying exactly on its edge does not enter it. On an anchored edge that is a
 * 1 px under-count at that one coordinate, within the measurement's accuracy.</p>
 *
 * <p>Two labels each have their own anchored edges, so a pair has its own test, {@link #labelsOverlap}, which does not
 * depend on the order the two are given in.</p>
 *
 * <p>The label optimizer and the layout-quality assessor both read this box, for a label on another connection's
 * line ({@link ForeignLineHits}) and for a label on a box or another label, so the label one scores as clear is the
 * label the other does not count.</p>
 */
public final class LabelInset {

    /** Inset (px) a label box is shrunk by on each edge that is not anchored. */
    public static final double INSET = 1.0;

    /** No anchored edge: every edge is shrunk (a Middle label). */
    public static final int NONE = 0;
    public static final int LEFT = 1;
    public static final int TOP = 2;
    public static final int RIGHT = 4;
    public static final int BOTTOM = 8;

    private LabelInset() {
    }

    /**
     * The label box with each edge not in {@code anchoredEdges} moved in by the inset.
     *
     * @return {@code {left, top, right, bottom}}; for a box too small to keep any inside, {@code right <= left}
     *         or {@code bottom <= top}
     */
    public static double[] shrunk(double x, double y, double width, double height, int anchoredEdges) {
        return new double[]{
                x + ((anchoredEdges & LEFT) != 0 ? 0.0 : INSET),
                y + ((anchoredEdges & TOP) != 0 ? 0.0 : INSET),
                x + width - ((anchoredEdges & RIGHT) != 0 ? 0.0 : INSET),
                y + height - ((anchoredEdges & BOTTOM) != 0 ? 0.0 : INSET)};
    }

    /**
     * True when the label box, shrunk ({@link #shrunk}), overlaps the rectangle {@code (ox, oy, ow, oh)}: both open,
     * so boxes that only touch do not overlap. The rectangle is taken whole, so this is the test for a label on a
     * box; for a label on another label use {@link #labelsOverlap}.
     */
    public static boolean overlaps(double x, double y, double width, double height, int anchoredEdges,
            double ox, double oy, double ow, double oh) {
        double[] s = shrunk(x, y, width, height, anchoredEdges);
        if (!(s[2] > s[0]) || !(s[3] > s[1])) {
            return false;
        }
        return s[0] < ox + ow && s[2] > ox && s[1] < oy + oh && s[3] > oy;
    }

    /**
     * True when two label boxes overlap: either one, shrunk on its own edges that are not anchored, overlaps the
     * other's whole box ({@link #overlaps} either way round). The answer is the same for (a, b) and (b, a), which one
     * of those tests alone is not once the two labels' anchored edges differ: text in either label's anchored strip
     * counts. Two Middle labels have the same inset on every edge, and the two tests agree.
     */
    public static boolean labelsOverlap(double ax, double ay, double aw, double ah, int aEdges,
            double bx, double by, double bw, double bh, int bEdges) {
        return overlaps(ax, ay, aw, ah, aEdges, bx, by, bw, bh) || overlaps(bx, by, bw, bh, bEdges, ax, ay, aw, ah);
    }
}

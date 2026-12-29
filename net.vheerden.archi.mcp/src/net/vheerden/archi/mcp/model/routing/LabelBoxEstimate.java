package net.vheerden.archi.mcp.model.routing;

/**
 * The one size estimate for a connection label's box, shared by every consumer that sizes one. No SWT text
 * measuring: the routing, layout and assessment paths run headless.
 *
 * <p>Two sizes, named for what they are for, so a new consumer has to choose:</p>
 * <ul>
 *   <li>{@link #renderedWidth} by {@link #RENDERED_HEIGHT} — where a label is <b>scored</b> (the layout-quality
 *       assessor and the routing label optimizer): the box Archi draws.</li>
 *   <li>{@link #reservedWidth} by {@link #HEIGHT} — where space is <b>reserved</b> (the router's label-clearance
 *       path shift, ELK edge-label spacing, hub sizing): a plain character count with padding. Those consumers move
 *       geometry, so a change here would move routes and node spacing. It is wider than the drawn label, except for one made mostly of the widest letters (m, w).</li>
 * </ul>
 *
 * <p>Null and empty labels are each caller's business: a scorer has no box for an empty label, and a
 * reserver of the label Archi shows (ELK edge-label spacing, hub sizing) reserves nothing for a blank one.</p>
 */
public final class LabelBoxEstimate {

    /** Estimated character width in pixels (Archi's default ~11pt font). */
    public static final double CHAR_WIDTH = 8.0;
    /** Estimated character height in pixels. */
    public static final double CHAR_HEIGHT = 14.0;
    /** Horizontal padding around label text. */
    public static final double PADDING_X = 10.0;
    /** Vertical padding around label text. */
    public static final double PADDING_Y = 6.0;
    /** Height a label reserves: one line of text plus its vertical padding (20 px). */
    public static final double HEIGHT = CHAR_HEIGHT + PADDING_Y;

    /**
     * Height (px) of the box Archi draws a connection label in: one line of its default connection font, with no
     * padding. Measured on the render for all four faces a Source or Target label goes out from: the last row of a
     * descender is 15 px from the edge the label is placed by, and an ascender starts 2 to 3 px below the top.
     */
    public static final double RENDERED_HEIGHT = 15.0;

    // Drawn advance of one character, in whole px, by class. See renderedWidth for the evidence.
    private static final int NARROW = 4;
    private static final int SEMI_NARROW = 5;
    private static final int NORMAL = 7;
    private static final int CAPITAL_OR_DIGIT = 8;
    private static final int WIDE = 10;
    private static final int FULL_WIDTH = 12;
    /** First code point of the CJK blocks; those scripts, and the emoji above them, draw full width. */
    private static final int FIRST_CJK = 0x2E80;

    /**
     * Gap (px) Archi leaves between a Middle label and its reference point on the side an applied "Label
     * Offset" anchor names: Archi draws a Middle label with draw2d's {@code ConnectionLocator} and calls
     * {@code setGap(5)} on it. Not a tuning knob: it is the renderer's value.
     */
    public static final int OFFSET_RENDER_GAP = 5;

    private LabelBoxEstimate() {
    }

    /**
     * How far Archi moves a centred Middle label on one axis its "Label Offset" anchor names, for a label of
     * this size on that axis (its width for East or West, its height for North or South). draw2d's
     * {@code AbstractLocator.getNewBounds} halves the label figure's whole-pixel size (integer division) and
     * adds {@link #OFFSET_RENDER_GAP}, which leaves the label that gap clear of its reference point on the
     * named side. The size here is this estimate's, whole pixels as the figure's is: the rule is the renderer's, the
     * size is still an estimate.
     *
     * @param size the label's estimated size on the moved axis, in px
     * @return the distance the label moves on that axis, in px
     */
    public static int drawnOffsetLift(double size) {
        return (int) Math.round(size) / 2 + OFFSET_RENDER_GAP;
    }

    /**
     * The width a label is scored with: the sum of its characters' drawn widths, each rounded to a class. For the
     * assessor and the label optimizer.
     *
     * <p>A width per character class and not per character count, because the text decides: at the same length Archi
     * draws a label of capitals about 1.7 times as wide as one of mostly {@code i}, {@code l} and {@code t}. A count
     * fitted to the labels of real views was up to 17 % too narrow on texts it was not fitted to. The classes are
     * from single characters measured on Archi 5.12's render on macOS, and were checked on 61 label texts, 28 of
     * them not used to choose them: the typical error is about 5 %, and none is more than 5 % too narrow. Windows
     * and Linux draw another font and are not measured; nor is a connection whose font was changed.</p>
     *
     * <p>It is not widened to be safe. Too narrow hides a collision, but too wide reports collisions with empty
     * canvas, and makes the optimizer pass over a position that is clear.</p>
     *
     * @param labelText label text, not null
     * @return estimated rendered width in whole px
     */
    public static double renderedWidth(String labelText) {
        return labelText.codePoints().map(LabelBoxEstimate::drawnWidth).sum();
    }

    private static int drawnWidth(int c) {
        if (c >= FIRST_CJK || "\u2014\u2026\u2192".indexOf(c) >= 0) { // em dash, ellipsis, right arrow
            return FULL_WIDTH;
        }
        if ("iljIJ .,:;'|!()[]{}`\u2018\u2019".indexOf(c) >= 0) {
            return NARROW;
        }
        if ("frt?\"\u201C\u201D".indexOf(c) >= 0) {
            return SEMI_NARROW;
        }
        if ("mwMW@+=".indexOf(c) >= 0) {
            return WIDE;
        }
        return Character.isUpperCase(c) || Character.isDigit(c) || c == '&' || c == '%' ? CAPITAL_OR_DIGIT : NORMAL;
    }

    /**
     * The width a label reserves: the raw char-count run plus padding. For
     * consumers that move geometry (route shifts, ELK spacing, hub sizing).
     *
     * @param labelText label text, not null
     * @return estimated reserved width in px
     */
    public static double reservedWidth(String labelText) {
        return labelText.length() * CHAR_WIDTH + PADDING_X;
    }
}

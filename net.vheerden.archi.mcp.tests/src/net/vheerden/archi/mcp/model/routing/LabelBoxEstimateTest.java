package net.vheerden.archi.mcp.model.routing;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The shared connection-label size estimate: what a label is scored with (a width per character class, one 15 px
 * line) and what it reserves (8 px per character plus 10 px padding, 20 px high). These literals are the values the
 * consumers read, so a change here moves the assessor and the label optimizer, or the reservers, together and has to
 * be made on purpose. {@link LabelBoxCalibrationTest} checks the scored size against Archi's render.
 */
public class LabelBoxEstimateTest {

    private static final double EPS = 1e-9;

    @Test
    public void renderedWidth_addsOneWidthPerCharacterClass() {
        assertEquals("narrow", 4 * 4, LabelBoxEstimate.renderedWidth("il .") , EPS);
        assertEquals("semi-narrow", 3 * 5, LabelBoxEstimate.renderedWidth("frt"), EPS);
        assertEquals("normal", 4 * 7, LabelBoxEstimate.renderedWidth("abn\u00E9"), EPS);
        assertEquals("capitals and digits", 4 * 8, LabelBoxEstimate.renderedWidth("AZ09"), EPS);
        assertEquals("wide", 4 * 10, LabelBoxEstimate.renderedWidth("mwMW"), EPS);
        assertEquals("full width", 3 * 12, LabelBoxEstimate.renderedWidth("\u4E2D\u3042\u2014"), EPS);
        assertEquals("a character outside the basic plane is one character", 12,
                LabelBoxEstimate.renderedWidth(new String(Character.toChars(0x1F512))), EPS);
        assertEquals("no padding", 0, LabelBoxEstimate.renderedWidth(""), EPS);
    }

    @Test
    public void reservedWidth_isTheRawCharCountEstimate() {
        assertEquals(42.0, LabelBoxEstimate.reservedWidth("flow"), EPS);
        assertEquals(58.0, LabelBoxEstimate.reservedWidth("serves"), EPS);
        assertEquals(74.0, LabelBoxEstimate.reservedWidth("Accesses"), EPS);
        assertEquals(330.0, LabelBoxEstimate.reservedWidth(fortyChars()), EPS);
    }

    @Test
    public void reservedHeight_isOneLineOfTextPlusPadding() {
        assertEquals(20.0, LabelBoxEstimate.HEIGHT, EPS);
        assertEquals("scored height", 15.0, LabelBoxEstimate.RENDERED_HEIGHT, EPS);
        assertEquals(LabelBoxEstimate.CHAR_HEIGHT + LabelBoxEstimate.PADDING_Y, LabelBoxEstimate.HEIGHT, EPS);
    }

    @Test
    public void baseConstants_holdTheirValues() {
        assertEquals(8.0, LabelBoxEstimate.CHAR_WIDTH, EPS);
        assertEquals(14.0, LabelBoxEstimate.CHAR_HEIGHT, EPS);
        assertEquals(10.0, LabelBoxEstimate.PADDING_X, EPS);
        assertEquals(6.0, LabelBoxEstimate.PADDING_Y, EPS);
    }

    private static String fortyChars() {
        String s = "abcdefghijklmnopqrstuvwxyzabcdefghijklmn";
        assertEquals(40, s.length());
        return s;
    }
}

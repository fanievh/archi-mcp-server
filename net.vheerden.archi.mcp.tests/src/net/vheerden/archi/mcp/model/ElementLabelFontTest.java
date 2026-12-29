package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.Display;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelArchimateObject;

import net.vheerden.archi.mcp.response.dto.BulkOperation;

/**
 * An element's label is measured in the font Archi draws it in: the one the object stores, or the one
 * the request sets on an object it creates.
 *
 * <p>Measured in the display's system font instead, a 20 pt label gets the box of a 13 pt one and is
 * drawn past its edges. Every expected size here comes from this class's own measurement of the label
 * in the named font, not from the code under test.</p>
 *
 * <p>An object with no font of its own is drawn in Archi's default view font. A plain JVM has no
 * preference store to read that from and falls back to the system font, so that case can only be
 * checked in a running Archi.</p>
 */
public class ElementLabelFontTest {

    private static final String LABEL = "Customer Relationship Management Platform";
    private static final String ARIAL_10 = "1|Arial|10.0|0|";
    private static final String ARIAL_20 = "1|Arial|20.0|0|";

    private ViewContentsFixture f;
    private IArchimateElement element;

    @Before
    public void setUp() throws Exception {
        f = new ViewContentsFixture("model-element-label-font");
        element = f.element("el-1");
        element.setName(LABEL);
    }

    @After
    public void tearDown() {
        f.dispose();
    }

    @Test
    public void measureText_shouldMeasureInTheNamedFont() {
        assertEquals(widthIn(LABEL, 10), ElementSizer.measureText(LABEL, ARIAL_10).textWidth());
        assertEquals(widthIn(LABEL, 20), ElementSizer.measureText(LABEL, ARIAL_20).textWidth());
        assertEquals(lineHeightIn(20), ElementSizer.measureText(LABEL, ARIAL_20).lineHeight());
        assertTrue("the two sizes must differ, or nothing here is tested", widthIn(LABEL, 20) > widthIn(LABEL, 10));
    }

    /** Null and an empty string both mean that the object stores no font. */
    @Test
    public void measureText_shouldTreatAnEmptyFontAsNone() {
        ElementSizer.FontMetrics none = ElementSizer.measureText(LABEL, null);
        ElementSizer.FontMetrics empty = ElementSizer.measureText(LABEL, "");
        assertEquals(none.textWidth(), empty.textWidth());
        assertEquals(none.lineHeight(), empty.lineHeight());
    }

    @Test
    public void resizeElementsToFit_shouldFitTheLabelInTheStoredFont() {
        IDiagramModelArchimateObject obj = f.object(f.view, "vo-1", element, 10, 10, 120, 55);
        obj.setFont(ARIAL_20);

        f.accessor.resizeElementsToFit(ViewContentsFixture.SESSION, f.view.getId(), null, false);

        assertHoldsLabel(obj.getBounds(), 20);
    }

    @Test
    public void resizeElementsToFit_wrapFit_shouldGrowTheHeightForTheStoredFont() {
        IDiagramModelArchimateObject obj = f.object(f.view, "vo-1", element, 10, 10, 250, 20);
        obj.setFont(ARIAL_20);

        f.accessor.resizeElementsToFit(ViewContentsFixture.SESSION, f.view.getId(), null, true);

        assertEquals("wrap-fit keeps the width", 250, obj.getBounds().getWidth());
        assertHoldsLabel(obj.getBounds(), 20);
    }

    /** A parent reserves the band its own label needs, and its child is moved below it. */
    @Test
    public void resizeElementsToFit_shouldKeepAChildBelowItsParentsLabelInTheStoredFont() {
        IDiagramModelArchimateObject parent = f.object(f.view, "vo-parent", element, 10, 10, 200, 100);
        parent.setFont(ARIAL_20);
        IDiagramModelArchimateObject child = f.object(parent, "vo-child", f.element("kid"), 10, 5, 120, 55);

        f.accessor.resizeElementsToFit(ViewContentsFixture.SESSION, f.view.getId(), null, false);

        int content = parent.getBounds().getWidth() - ElementSizer.HORIZONTAL_PADDING;
        assertTrue("the child at y " + child.getBounds().getY() + " starts below the parent's "
                + linesIn(20, content) + " line(s) of " + lineHeightIn(20) + " px",
                child.getBounds().getY() >= linesIn(20, content) * lineHeightIn(20));
    }

    /** A short name is not measured in the view font, but in a large one its band must still be. */
    @Test
    public void resizeElementsToFit_shouldKeepAChildBelowAShortParentLabelInALargeFont() {
        element.setName("Billing");
        IDiagramModelArchimateObject parent = f.object(f.view, "vo-parent", element, 10, 10, 300, 150);
        parent.setFont("1|Arial|40.0|0|");
        IDiagramModelArchimateObject child = f.object(parent, "vo-child", f.element("kid"), 10, 5, 120, 55);

        f.accessor.resizeElementsToFit(ViewContentsFixture.SESSION, f.view.getId(), null, false);

        assertTrue("the child at y " + child.getBounds().getY() + " starts below a line of " + lineHeightIn(40),
                child.getBounds().getY() >= lineHeightIn(40));
    }

    /** A name short enough for the default box in the usual font can still need more in a large one. */
    @Test
    public void computeAutoSize_shouldGrowTheBox_whenAShortNameHasALargeFont() {
        assertArrayEquals("a short name in the view font keeps the default box",
                new int[] {ElementSizer.DEFAULT_WIDTH, ElementSizer.DEFAULT_HEIGHT},
                ElementSizer.computeAutoSize("Billing Service", null));
        assertArrayEquals("as it does in a font it fits the default box in",
                new int[] {ElementSizer.DEFAULT_WIDTH, ElementSizer.DEFAULT_HEIGHT},
                ElementSizer.computeAutoSize("Billing", ARIAL_10));
        int[] large = ElementSizer.computeAutoSize("Billing Service", "1|Arial|40.0|0|");
        assertTrue("40 pt needs a wider or taller box than the default: " + large[0] + "x" + large[1],
                large[0] >= widest("Billing Service", 40) + ElementSizer.HORIZONTAL_PADDING);
    }

    @Test
    public void addToView_autoSize_shouldFitTheLabelInTheRequestedFont_onTheToolAndInBulk() {
        Map<String, Object> args = Map.of("viewId", f.view.getId(), "elementId", element.getId(), "x", 10, "y", 10,
                "autoSize", true, "fontName", "Arial", "fontSize", 20);

        String served = f.serve("add-to-view", args);
        assertTrue(served, !served.startsWith("ERROR"));
        f.accessor.executeBulk(ViewContentsFixture.SESSION, List.of(new BulkOperation("add-to-view", args, null)),
                "bulk", false);

        assertEquals(2, f.view.getChildren().size());
        IBounds tool = f.view.getChildren().get(0).getBounds();
        IBounds bulk = f.view.getChildren().get(1).getBounds();
        assertHoldsLabel(tool, 20);
        assertEquals("both routes size alike", tool.getWidth() + "x" + tool.getHeight(),
                bulk.getWidth() + "x" + bulk.getHeight());
    }

    /** The assessor's truncation check reads the same width, so a fitted box and its verdict agree. */
    @Test
    public void assessmentNodes_shouldCarryTheLabelWidthInTheStoredFont() {
        f.object(f.view, "vo-1", element, 10, 10, 120, 55).setFont(ARIAL_20);

        assertEquals(widthIn(LABEL, 20),
                AssessmentCollector.collectAssessmentNodes(f.view).get(0).labelTextWidth(), 0.0);
    }

    // ---- this class's own measurement ------------------------------------------------------------

    private static void assertHoldsLabel(IBounds box, int points) {
        int content = box.getWidth() - ElementSizer.HORIZONTAL_PADDING;
        int needed = linesIn(points, content) * lineHeightIn(points);
        assertTrue("the widest word fits across " + box.getWidth(), widest(LABEL, points) <= content);
        assertTrue("a box of " + box.getWidth() + "x" + box.getHeight() + " must hold " + needed + " px of text",
                box.getHeight() >= needed);
    }

    private static int linesIn(int points, int content) {
        int lines = 1;
        String line = "";
        for (String word : LABEL.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && widthIn(longer, points) > content) {
                lines++;
                line = word;
            } else {
                line = longer;
            }
        }
        return lines;
    }

    private static int widest(String label, int points) {
        int widest = 0;
        for (String word : label.split(" ")) {
            widest = Math.max(widest, widthIn(word, points));
        }
        return widest;
    }

    private static int widthIn(String text, int points) {
        return extent(text, points)[0];
    }

    private static int lineHeightIn(int points) {
        return extent("Ag", points)[1];
    }

    private static int[] extent(String text, int points) {
        int[] out = new int[2];
        Display display = Display.getDefault();
        display.syncExec(() -> {
            Font font = new Font(display, "Arial", points, SWT.NORMAL);
            GC gc = new GC(display);
            try {
                gc.setFont(font);
                out[0] = gc.textExtent(text).x;
                out[1] = gc.textExtent(text).y;
            } finally {
                gc.dispose();
                font.dispose();
            }
        });
        return out;
    }
}

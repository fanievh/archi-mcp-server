package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.editor.ui.textrender.TextRenderer;
import com.archimatetool.model.IApplicationFunction;
import com.archimatetool.model.IArchimateElement;
import com.archimatetool.model.IDiagramModelArchimateObject;

import net.vheerden.archi.mcp.response.dto.BulkOperation;

/**
 * Every tool that sizes a box to its name makes one in which Archi's own figure shows the whole name, read from
 * {@link ArchiFigureFixture}. It needs a display.
 */
public class NameFitInEverySizingPathTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final List<String> NAMES =
            List.of("Strong Customer Authentication", "Multi-Channel Message Delivery");
    /** Large enough that the longest word does not fit beside the icon at the first size, on every platform. */
    private static final String FONT = "1|Arial|14.0|0|";
    private static final StylingParams STYLING =
            new StylingParams(null, null, null, null, null, null, null, null, "Arial", 14, null, null, null, null, null, null);

    private ArchiFigureFixture figures;
    private AccessorViewFixture fx;

    @Before
    public void setUp() throws Exception {
        figures = ArchiFigureFixture.install();
        fx = new AccessorViewFixture();
    }

    @After
    public void tearDown() throws Exception {
        fx.dispose();
        figures.close();
    }

    private IDiagramModelArchimateObject function(String name, int width, int height,
            IDiagramModelArchimateObject parent) {
        IDiagramModelArchimateObject box =
                fx.box(fx.factory.createApplicationFunction(), name, 20, 20, width, height, parent);
        box.setFont(FONT);
        return box;
    }

    private IArchimateElement element(String name) {
        IApplicationFunction element = fx.factory.createApplicationFunction();
        element.setId("el-" + name);
        element.setName(name);
        fx.model.getDefaultFolderForObject(element).getElements().add(element);
        return element;
    }

    private static void assertWhole(IDiagramModelArchimateObject box) {
        ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);
        assertTrue(box.getName() + " at " + box.getBounds().getWidth() + "x" + box.getBounds().getHeight() + ": "
                + shown, shown.whole());
    }

    @Test
    public void shouldShowTheWholeName_whenPlacedAtAutomaticSize() {
        for (String name : NAMES) {
            int[] sized = ElementSizer.computeAutoSizeStyled(name, STYLING);
            var placed = fx.accessor.addToView(SESSION, fx.viewId(), element(name).getId(), null, null, sized[0],
                    sized[1], false, null, STYLING, null, null, true).entity().viewObject();
            var box = (IDiagramModelArchimateObject) fx.object(placed.viewObjectId());

            assertWhole(box);
            assertEquals("the reply gives the size placed", box.getBounds().getWidth() + "x"
                    + box.getBounds().getHeight(), placed.width() + "x" + placed.height());
        }
    }

    @Test
    public void shouldKeepTheSizeTheCallerGave_whenPlaced() {
        var placed = fx.accessor.addToView(SESSION, fx.viewId(), element(NAMES.get(0)).getId(), null, null, 60, 30,
                false, null, STYLING, null, null, false).entity().viewObject();

        assertEquals("60x30", placed.width() + "x" + placed.height());
    }

    @Test
    public void shouldShowTheWholeName_whenPlacedInBulk() {
        List<BulkOperation> operations = new ArrayList<>();
        for (String name : NAMES) {
            Map<String, Object> place = new HashMap<>(Map.of("viewId", fx.viewId(), "elementId",
                    element(name).getId(), "autoSize", true, "fontName", "Arial", "fontSize", 14));
            operations.add(new BulkOperation("add-to-view", place, null));
        }
        fx.accessor.executeBulk(SESSION, operations, "place", false);

        assertEquals(2, fx.view.getChildren().size());
        fx.view.getChildren().forEach(box -> assertWhole((IDiagramModelArchimateObject) box));
    }

    @Test
    public void shouldShowTheWholeName_whenResizedToFit() {
        List<IDiagramModelArchimateObject> boxes = new ArrayList<>();
        for (String name : NAMES) {
            boxes.add(function(name, 40, 20, null));
        }
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null);

        boxes.forEach(NameFitInEverySizingPathTest::assertWhole);
    }

    /**
     * The name of a container is above what it holds, however many lines it takes in the width it gets. The second
     * figure of a process starts its name lower the higher the box is.
     */
    @Test
    public void shouldPutTheChildrenBelowTheLastLine_whenAContainerIsResized() {
        for (IArchimateElement type : List.of(fx.factory.createApplicationFunction(),
                fx.factory.createBusinessProcess())) {
            for (int figure = 0; figure < 2; figure++) {
                String id = type.eClass().getName() + " " + figure;
                IDiagramModelArchimateObject parent = fx.box((IArchimateElement) fx.factory.create(type.eClass()),
                        "Internationalisation of Strong Customer Authentication " + id, 0, 0, 60, 60, null);
                parent.setFont("1|Arial|16.0|0|");
                parent.setType(figure);
                IDiagramModelArchimateObject child = fx.box("Child " + id, 10, 10, 60, 30, parent);
                fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), List.of(parent.getId(), child.getId()));

                assertWhole(parent);
                DrawnTitle title = DrawnTitle.of(parent, parent.getBounds().getWidth(),
                        parent.getBounds().getHeight(), 0, false);
                assertTrue(id + " " + title + ", child at " + child.getBounds().getY(),
                        child.getBounds().getY() >= title.y() + title.height());
            }
        }
    }

    @Test
    public void shouldWidenAContainerToItsLongestWord() {
        IDiagramModelArchimateObject parent = function("WWWWWWWWWWWWWW", 60, 60, null);
        fx.box("A", 10, 30, 40, 20, parent);
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null);

        assertWhole(parent);
    }

    @Test
    public void shouldGrowAContainerForItsOwnName_whenWrapFitted() {
        IDiagramModelArchimateObject parent = function("Internationalisation of " + NAMES.get(0), 110, 40, null);
        fx.box("A", 10, 20, 40, 20, parent);
        assertTrue("precondition", ArchiFigureFixture.shown(parent).cut() > 0);
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null, true);

        assertEquals(110, parent.getBounds().getWidth());
        assertEquals(0, ArchiFigureFixture.shown(parent).cut());
    }

    @Test
    public void shouldKeepTheWidthAndShowEveryLine_whenWrapFitted() {
        IDiagramModelArchimateObject narrow = function(NAMES.get(0), 90, 20, null);
        IDiagramModelArchimateObject wide = function(NAMES.get(1), 170, 20, null);
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null, true);

        assertEquals(90, narrow.getBounds().getWidth());
        ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(narrow);
        assertTrue(shown.toString(), shown.broken() && shown.cut() == 0);
        assertEquals(170, wide.getBounds().getWidth());
        assertWhole(wide);
        assertEquals("the broken word is reported", 1,
                fx.accessor.assessLayout(fx.viewId(), false).labelTruncationCount());
    }

    @Test
    public void shouldWidenAndKeepTheHeight_whenALayoutSizesToTheName() {
        for (boolean recursive : new boolean[] {false, true}) {
            IDiagramModelArchimateObject parent = fx.box("Parent " + recursive, 0, 0, 800, 400, null);
            // Capitals are wider than the width a layout estimates from the number of letters.
            IDiagramModelArchimateObject box = function("MAINFRAME WAREHOUSE " + recursive, 60, 30, parent);
            fx.accessor.layoutWithinGroup(SESSION, fx.viewId(), parent.getId(), "row", 20, 20, null, null, true,
                    true, null, recursive, recursive);

            assertEquals(30, box.getBounds().getHeight());
            assertWhole(box);
        }
    }

    /** The name the batch has queued is the one the box is sized to. */
    @Test
    public void shouldFitTheQueuedName_whenTheBatchRenamesTheElement() {
        IDiagramModelArchimateObject box = function("Short", 60, 40, null);
        fx.dispatcher.beginBatch(SESSION, "batch");
        fx.accessor.updateElement(SESSION, box.getArchimateElement().getId(), NAMES.get(0), null, null, null);
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null);
        fx.dispatcher.endBatch(SESSION, true);

        assertEquals(NAMES.get(0), box.getName());
        assertWhole(box);
    }

    @Test
    public void shouldFitTheQueuedName_whenItIsPlacedLaterInTheBatch() {
        for (boolean autoConnect : new boolean[] {false, true}) {
            IArchimateElement element = element("Short " + autoConnect);
            int[] sized = ElementSizer.computeAutoSizeStyled(element.getName(), STYLING);
            fx.dispatcher.beginBatch(SESSION, "batch");
            fx.accessor.updateElement(SESSION, element.getId(), NAMES.get(0), null, null, null);
            fx.accessor.addToView(SESSION, fx.viewId(), element.getId(), null, null, sized[0], sized[1], autoConnect,
                    null, STYLING, null, null, true);
            fx.dispatcher.endBatch(SESSION, true);
        }

        assertPlacedLikeTheNewName(2);
    }

    @Test
    public void shouldFitTheNewName_whenItIsPlacedLaterInTheBulkCall() {
        IArchimateElement element = element("Short");
        fx.accessor.executeBulk(SESSION, List.of(
                new BulkOperation("update-element", Map.of("id", element.getId(), "name", NAMES.get(0)), null),
                new BulkOperation("add-to-view", Map.of("viewId", fx.viewId(), "elementId", element.getId(),
                        "autoSize", true, "fontName", "Arial", "fontSize", 14), null)), "rename and place", false);

        assertPlacedLikeTheNewName(1);
    }

    /** Whole, and no larger than an element that had the name from the start. */
    private void assertPlacedLikeTheNewName(int count) {
        int[] sized = ElementSizer.computeAutoSizeStyled(NAMES.get(0), STYLING);
        var direct = fx.accessor.addToView(SESSION, fx.viewId(), element(NAMES.get(0)).getId(), null, null, sized[0],
                sized[1], false, null, STYLING, null, null, true).entity().viewObject();
        assertEquals(count + 1, fx.view.getChildren().size());
        for (var object : fx.view.getChildren()) {
            assertEquals(NAMES.get(0), object.getName());
            assertWhole((IDiagramModelArchimateObject) object);
            assertEquals(direct.width() + "x" + direct.height(),
                    object.getBounds().getWidth() + "x" + object.getBounds().getHeight());
        }
    }

    /** The label expression still reads the old name when the box is sized. */
    @Test
    public void shouldFitTheQueuedName_whenALabelExpressionDrawsIt() {
        IDiagramModelArchimateObject box = function("Short", 60, 40, null);
        box.getFeatures().putString(TextRenderer.FEATURE_NAME, "${name} for every payment channel");
        fx.dispatcher.beginBatch(SESSION, "batch");
        fx.accessor.updateElement(SESSION, box.getArchimateElement().getId(), NAMES.get(0), null, null, null);
        fx.accessor.resizeElementsToFit(SESSION, fx.viewId(), null);
        fx.dispatcher.endBatch(SESSION, true);

        ArchiFigureFixture.Shown shown = ArchiFigureFixture.shown(box);
        assertTrue(shown.toString(), String.join(" ", shown.lines()).contains("Authentication")
                && String.join(" ", shown.lines()).contains("channel"));
        assertWhole(box);
    }
}

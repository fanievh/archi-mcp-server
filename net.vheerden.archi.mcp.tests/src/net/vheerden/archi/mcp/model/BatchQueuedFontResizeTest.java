package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;

/**
 * {@code resize-elements-to-fit} inside an open batch sizes a label in the font the batch has queued
 * for that object. Each case commits the batch and compares the box with the size the same call gives,
 * outside a batch, to an object that already holds that font.
 *
 * <p>Display lane: labels are measured with SWT.</p>
 */
public class BatchQueuedFontResizeTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final String NAME = "Reads The Shared Ledger Every Night";

    private AccessorViewFixture fixture;
    private IDiagramModelArchimateObject parent;
    private IDiagramModelArchimateObject leaf;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        parent = fixture.box("Parent " + NAME, 20, 20, 200, 120, null);
        leaf = fixture.box(NAME, 10, 40, 120, 55, parent);
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void resize_shouldFitTheLeafInTheQueuedFont() throws Exception {
        assertSizedInTheQueuedFont(false, false);
    }

    @Test
    public void resize_wrapFit_shouldFitTheLeafInTheQueuedFont() throws Exception {
        assertSizedInTheQueuedFont(false, true);
    }

    @Test
    public void resize_shouldFitTheParentsLabelInTheQueuedFont() throws Exception {
        assertSizedInTheQueuedFont(true, false);
    }

    private void assertSizedInTheQueuedFont(boolean onParent, boolean wrapFit) throws Exception {
        resize(wrapFit);
        String stored = fixture.boxes().toString();

        tearDown();
        setUp();
        style(onParent, size(28));
        style(onParent, bold());
        resize(wrapFit);
        String expected = fixture.boxes().toString();
        assertNotEquals("the larger font must change the size, or the test proves nothing", stored, expected);

        tearDown();
        setUp();
        fixture.dispatcher.beginBatch(SESSION, "queued font");
        style(onParent, size(28));
        style(onParent, bold());
        resize(wrapFit);
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals("the size fits the font after both updates", expected, fixture.boxes().toString());

        tearDown();
        setUp();
        fixture.dispatcher.beginBatch(SESSION, "no queued font");
        style(onParent, new StylingParams("#112233", null, null, null, null));
        resize(wrapFit);
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals("no queued font: the stored one", stored, fixture.boxes().toString());
    }

    private void resize(boolean wrapFit) {
        fixture.accessor.resizeElementsToFit(SESSION, fixture.viewId(), null, wrapFit);
    }

    private void style(boolean onParent, StylingParams styling) {
        fixture.accessor.updateViewObject(SESSION, (onParent ? parent : leaf).getId(), null, null, null, null, null,
                styling, null, null);
    }

    private static StylingParams size(int points) {
        return new StylingParams(null, null, null, null, null, null, null, null, null, points, null, null, null, null,
                null, null);
    }

    private static StylingParams bold() {
        return new StylingParams(null, null, null, null, null, null, null, null, null, null, "bold", null, null, null,
                null, null);
    }
}

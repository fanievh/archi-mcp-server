package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;

import net.vheerden.archi.mcp.response.dto.ResizeElementsResultDto;

/**
 * {@code resize-elements-to-fit} inside an open batch sizes an element for the name the batch has queued
 * for it. Each case commits the batch and compares the boxes with those the same call gives, outside a
 * batch, once the element already holds that name.
 *
 * <p>Display lane: labels are measured with SWT.</p>
 */
public class BatchQueuedNameResizeTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final String LONGER = "Reconciles The Shared Settlement Ledger Against Every Correspondent Account "
            + "And Publishes The Differences Before The Overnight Cut Off";

    private AccessorViewFixture fixture;
    private IDiagramModelArchimateObject parent;
    private IDiagramModelArchimateObject leaf;

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        parent = fixture.box("Parent", 20, 20, 140, 120, null);
        leaf = fixture.box("Leaf", 10, 60, 120, 55, parent);
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void resize_shouldFitTheLeafsQueuedName() {
        assertSizedForTheQueuedName(false, false);
    }

    @Test
    public void resize_wrapFit_shouldFitTheLeafsQueuedName() {
        assertSizedForTheQueuedName(false, true);
    }

    @Test
    public void resize_shouldFitTheParentsQueuedName() {
        assertSizedForTheQueuedName(true, false);
    }

    /** A wrapped leaf that grows takes its parent along, and the parent's row has a name of its own. */
    @Test
    public void resize_wrapFit_shouldNameTheParentAsTheCommitLeavesIt() {
        fixture.dispatcher.beginBatch(SESSION, "queued names");
        rename(true, "Renamed parent");
        rename(false, LONGER);
        ResizeElementsResultDto reply = resize(true);
        fixture.dispatcher.endBatch(SESSION, true);

        assertEquals("Renamed parent", reply.resizedElements().stream()
                .filter(row -> row.elementId().equals(parent.getId())).findFirst().orElseThrow().name());
    }

    /** The name must also be the one the reply shows, or the row describes an element that no longer exists. */
    private void assertSizedForTheQueuedName(boolean onParent, boolean wrapFit) {
        resize(wrapFit);
        String stored = fixture.boxes().toString();

        restart();
        rename(onParent, LONGER);
        resize(wrapFit);
        String expected = fixture.boxes().toString();
        assertNotEquals("the longer name must change the size, or the test proves nothing", stored, expected);

        restart();
        fixture.dispatcher.beginBatch(SESSION, "queued name");
        rename(onParent, LONGER);
        ResizeElementsResultDto reply = resize(wrapFit);
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals("the size fits the queued name", expected, fixture.boxes().toString());
        String renamed = (onParent ? parent : leaf).getId();
        assertEquals("the row names the element as the commit leaves it", LONGER, reply.resizedElements().stream()
                .filter(row -> row.elementId().equals(renamed)).findFirst().orElseThrow().name());

        restart();
        fixture.dispatcher.beginBatch(SESSION, "no queued name");
        fixture.accessor.updateElement(SESSION, elementId(onParent), null, "Only the documentation", null, null);
        resize(wrapFit);
        fixture.dispatcher.endBatch(SESSION, true);
        assertEquals("no rename: the stored name's size", stored, fixture.boxes().toString());
    }

    private void restart() {
        tearDown();
        setUp();
    }

    private ResizeElementsResultDto resize(boolean wrapFit) {
        return fixture.accessor.resizeElementsToFit(SESSION, fixture.viewId(), null, wrapFit).entity();
    }

    private void rename(boolean onParent, String name) {
        fixture.accessor.updateElement(SESSION, elementId(onParent), name, null, null, null);
    }

    private String elementId(boolean onParent) {
        return (onParent ? parent : leaf).getArchimateElement().getId();
    }
}

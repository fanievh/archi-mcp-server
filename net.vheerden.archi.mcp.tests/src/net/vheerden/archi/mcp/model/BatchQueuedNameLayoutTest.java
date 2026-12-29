package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;

/**
 * The layouts that size a box to its name size it, inside an open batch, for the name the batch has queued.
 * Each case commits the batch and compares the boxes with those the same call gives, outside a batch, once
 * the box already has that name.
 *
 * <p>Display lane: a rename and a layout measure text through SWT.</p>
 */
public class BatchQueuedNameLayoutTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final String LONGER = "Reconciles The Shared Settlement Ledger Against Every Correspondent";

    private AccessorViewFixture fixture;

    private final Map<String, Runnable> layouts = new LinkedHashMap<>();
    {
        for (String arrangement : new String[] {"row", "column", "grid"}) {
            layouts.put("layout-within-group " + arrangement, () -> withinGroup("vo-Left", arrangement, false));
            layouts.put("layout-within-group recursive " + arrangement, () -> withinGroup("vo-Left", arrangement, true));
        }
        layouts.put("optimize-group-order", () -> fixture.accessor.optimizeGroupOrder(SESSION, fixture.viewId(),
                "column", null, null, null, null, true, null, null));
        for (String target : new String[] {null, "excellent"}) {
            layouts.put("auto-layout-and-route " + target, () -> fixture.accessor.autoLayoutAndRoute(SESSION,
                    fixture.viewId(), "grouped", "DOWN", 40, target, null, null));
        }
    }

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture();
        IDiagramModelGroup left = fixture.group("Left", 20, 20, 200, 500, null);
        IDiagramModelGroup right = fixture.group("Right", 700, 20, 200, 300, null);
        IDiagramModelArchimateObject[] a = new IDiagramModelArchimateObject[3];
        for (int i = 0; i < 3; i++) {
            a[i] = fixture.box("A" + i, 10, 40 + i * 70, 120, 55, left);
        }
        for (int i = 0; i < 3; i++) {
            fixture.connect(a[i], fixture.box("B" + i, 10, 40 + (2 - i) * 70, 120, 55, right));
        }
        fixture.group("Label", 10, 250, 120, 40, left);
        fixture.box("Deep", 10, 40, 120, 55, fixture.group("Sub", 10, 310, 160, 120, left));
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void aQueuedElementName_shouldSetTheWidth() {
        assertSizedFor(f -> f.accessor.updateElement(SESSION, "el-A1", LONGER, null, null, null));
    }

    /** An empty group is sized to its text, which update-view-object changes. */
    @Test
    public void aQueuedGroupText_shouldSetTheWidth() {
        assertSizedFor(f -> f.accessor.updateViewObject(SESSION, "vo-Label", null, null, null, null, LONGER, null, null,
                null, null, null, null, null, null));
    }

    @Test
    public void aBatchWithoutARename_shouldLayOutAsOutsideOne() {
        layouts.forEach((tool, layout) -> {
            restart();
            layout.run();
            String expected = fixture.boxes().toString();
            restart();
            fixture.dispatcher.beginBatch(SESSION, "no rename");
            fixture.accessor.updateElement(SESSION, "el-A1", null, "Only the documentation", null, null);
            layout.run();
            fixture.dispatcher.endBatch(SESSION, true);
            assertEquals(tool, expected, fixture.boxes().toString());
        });
    }

    private void assertSizedFor(Consumer<AccessorViewFixture> rename) {
        layouts.forEach((tool, layout) -> {
            restart();
            layout.run();
            String stored = fixture.boxes().toString();

            restart();
            rename.accept(fixture);
            layout.run();
            String expected = fixture.boxes().toString();
            assertNotEquals(tool + ": the longer name must change the size, or this proves nothing", stored, expected);

            restart();
            fixture.dispatcher.beginBatch(SESSION, "queued name");
            rename.accept(fixture);
            layout.run();
            fixture.dispatcher.endBatch(SESSION, true);
            assertEquals(tool, expected, fixture.boxes().toString());
        });
    }

    private void restart() {
        tearDown();
        setUp();
    }

    private void withinGroup(String group, String arrangement, boolean recursiveChildren) {
        fixture.accessor.layoutWithinGroup(SESSION, fixture.viewId(), group, arrangement, null, null, null, null, true,
                true, null, false, recursiveChildren);
    }
}

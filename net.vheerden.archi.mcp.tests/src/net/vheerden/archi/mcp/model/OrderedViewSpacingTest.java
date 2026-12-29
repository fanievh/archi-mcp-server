package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.AdjustViewSpacingResultDto;

/**
 * {@code adjust-view-spacing} on a roadmap: a band of plateaus, and a band of work packages with gaps,
 * two rows, and everything under its plateau.
 *
 * <p>Display lane: the call routes and assesses the view, which measures text.</p>
 */
public class OrderedViewSpacingTest {

    private static final String SESSION = AccessorViewFixture.SESSION;
    private static final int PITCH = 260;

    private AccessorViewFixture fixture;
    private IDiagramModelGroup plateaus;
    private IDiagramModelGroup work;
    private final List<IDiagramModelArchimateObject> top = new ArrayList<>();
    private final List<IDiagramModelArchimateObject> under = new ArrayList<>();
    /** Which column each of {@link #under} is in. */
    private final int[] columns = {1, 2, 4, 5, 1, 2, 3, 5};

    @Before
    public void setUp() {
        fixture = new AccessorViewFixture((manager, dispatcher) ->
                new ArchiModelAccessorImpl(manager, dispatcher) {
                    @Override
                    Command loopCommand(Command merged) {
                        return AccessorViewFixture.plain(merged);
                    }
                });
        fixture.view.setViewpoint("implementation_migration");
        plateaus = fixture.group("Plateaus", 20, 20, 1700, 200, null);
        work = fixture.group("Work", 20, 380, 1700, 380, null);
        for (int i = 0; i < 6; i++) {
            top.add(fixture.box(fixture.factory.createPlateau(), "Plateau" + i, 20 + i * PITCH, 60, 220, 90,
                    plateaus));
        }
        for (int i = 0; i < columns.length; i++) {
            under.add(fixture.box(fixture.factory.createWorkPackage(), "Work" + i, 20 + columns[i] * PITCH,
                    i < 4 ? 60 : 250, 220, 80, work));
            fixture.connect(under.get(i), top.get(columns[i]));
        }
    }

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void shouldKeepEveryColumn_whenElementsGetMoreSpace() {
        adjust(60, null, null);
        assertColumns();
        assertEquals("every plateau 60 px further from the last", PITCH + 60,
                x(top.get(1)) - x(top.get(0)));
        assertEquals("the rows as well", 190 + 60, y(under.get(4)) - y(under.get(0)));
        assertEquals("the band's left edge stays", 20, work.getBounds().getX());
    }

    @Test
    public void shouldMoveTheBandsApartAndNothingElse_whenOnlyTheGroupDeltaIsGiven() {
        Map<String, String> before = fixture.boxes();
        var result = adjust(0, null, 60);
        assertColumns();
        assertEquals("only what is in the lower band moved", under.size(), result.elementsRepositioned());
        assertEquals("the upper band did not change", 1, result.groupsAdjusted());
        Map<String, String> after = fixture.boxes();
        assertEquals("20,440 1700x380", after.remove(work.getId()));
        before.remove(work.getId());
        assertEquals(before, after);
    }

    @Test
    public void shouldKeepEveryColumn_whenAllThreeGrow() {
        for (String viewpoint : List.of("implementation_migration", "migration")) {
            tearDown();
            top.clear();
            under.clear();
            setUp();
            fixture.view.setViewpoint(viewpoint);
            adjust(30, 10, 40);
            assertColumns();
        }
    }

    @Test
    public void shouldLayTheBandsOutAgain_whenTheViewIsNotOrderedOrTheDeltaIsNegative() {
        fixture.view.setViewpoint("");
        adjust(60, null, null);
        assertNotEquals("as on any other view, the gaps close", x(top.get(1)), x(under.get(0)));

        tearDown();
        top.clear();
        under.clear();
        setUp();
        adjust(-10, null, null);
        assertNotEquals("taking space away is unchanged", x(top.get(1)), x(under.get(0)));
    }

    @Test
    public void shouldMoveANestedContainerAsOnePiece_whenNotRecursive() {
        var nested = fixture.group("Nested", 20 + 3 * PITCH, 60, 220, 150, work);
        var left = fixture.box("Left", 10, 40, 95, 60, nested);
        var right = fixture.box("Right", 115, 40, 95, 60, nested);

        var result = fixture.accessor.adjustViewSpacing(SESSION, fixture.viewId(), 60, null, null, false)
                .entity();

        assertColumns();
        assertEquals("in its column", x(top.get(3)), x(nested));
        Map<String, String> after = fixture.boxes();
        assertTrue(after.get(nested.getId()), after.get(nested.getId()).endsWith(" 220x150"));
        assertEquals("10,40 95x60", after.get(left.getId()));
        assertEquals("115,40 95x60", after.get(right.getId()));
        assertEquals("all but the first plateau", top.size() - 1 + under.size() + 3,
                result.elementsRepositioned());
        assertEquals(2, result.groupsAdjusted());
    }

    @Test
    public void shouldKeepEveryColumn_whenASpacingToolGrowsTheView() {
        int before = x(top.get(1)) - x(top.get(0));
        fixture.accessor.applyElementSpacingRecommendations(SESSION, fixture.viewId(), false, null, null);
        assertTrue("the tool did add space", x(top.get(1)) - x(top.get(0)) > before);
        assertColumns();
    }

    @Test
    public void shouldGrowFromWhatTheBatchHasQueued() {
        fixture.dispatcher.beginBatch(SESSION, "move, then space");
        fixture.accessor.updateViewObject(SESSION, under.get(0).getId(), 20 + 3 * PITCH, null, null, null, null,
                null, null, null);
        adjust(60, null, null);
        fixture.dispatcher.endBatch(SESSION, true);
        columns[0] = 3;
        assertColumns();
    }

    private AdjustViewSpacingResultDto adjust(Integer element, Integer padding, Integer group) {
        return fixture.accessor.adjustViewSpacing(SESSION, fixture.viewId(), element, padding, group, true)
                .entity();
    }

    private void assertColumns() {
        for (int i = 0; i < under.size(); i++) {
            assertEquals("work package " + i + " under its plateau", x(top.get(columns[i])), x(under.get(i)));
        }
        for (int i = 1; i < top.size(); i++) {
            assertTrue("plateau " + i + " changed places", x(top.get(i - 1)) < x(top.get(i)));
        }
    }

    private int x(IDiagramModelObject object) {
        return fixture.absolute(object)[0];
    }

    private int y(IDiagramModelObject object) {
        return fixture.absolute(object)[1];
    }
}

package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.junit.After;
import org.junit.Test;

import com.archimatetool.model.IArchimateDiagramModel;
import com.archimatetool.model.IArchimateModel;
import com.archimatetool.model.IDiagramModelArchimateObject;
import com.archimatetool.model.IDiagramModelGroup;

/**
 * The three spacing tools on views too dense for the spacing regime: one that rates good or
 * excellent once routed is left alone with a reason of its own, and any other keeps the re-layout
 * offer.
 *
 * <p>Display lane: every call runs an assessment over named elements, which measures text.</p>
 */
public class SpacingToolsGoodViewTest {

    private static final String GOOD =
            SpacingPreconditionInfeasibilityCertificate.REASON_DENSITY_PRECONDITION_VIEW_ALREADY_GOOD;
    private static final String REFLOW =
            SpacingPreconditionInfeasibilityCertificate.REASON_DENSITY_PRECONDITION_REFLOW_REQUIRED;
    private static final int GAP_EXCELLENT = 40;
    private static final int GAP_GOOD = 20;
    private static final int GAP_FAIR = 8;

    private AccessorViewFixture fixture;

    @After
    public void tearDown() {
        fixture.dispose();
    }

    @Test
    public void shouldLeaveAViewAloneWithItsOwnReason_whenItRoutesToExcellent() {
        assertEveryTool("excellent", GAP_EXCELLENT, GOOD);
    }

    @Test
    public void shouldLeaveAViewAloneWithItsOwnReason_whenItRoutesToGood() {
        assertEveryTool("good", GAP_GOOD, GOOD);
    }

    @Test
    public void shouldKeepTheReasonAndTheOffer_whenTheViewRoutesToFair() {
        assertEveryTool("fair", GAP_FAIR, REFLOW);
    }

    @Test
    public void shouldKeepTheReasonAndTheOffer_whenTheViewRoutesToPoor() {
        fixture = new AccessorViewFixture();
        twoDenseGroups(GAP_EXCELLENT, true);
        // A sibling overlap is a poor layout whatever the routing does.
        fixture.box("Overlapping", 25, 45, 120, 55,
                (IDiagramModelGroup) fixture.view.getChildren().get(0));
        assertEquals("poor", routedRating());
        assertReasons(REFLOW);
    }

    @Test
    public void shouldKeepTheReasonAndTheOffer_whenTheRoutedRatingCannotBeMeasured() {
        fixture = new AccessorViewFixture((manager, dispatcher) ->
                new ArchiModelAccessorImpl(manager, dispatcher) {
                    @Override
                    AutoRoutePassResult computeAutoRoutePass(String viewId,
                            IArchimateDiagramModel diagramModel, IArchimateModel model) {
                        throw new IllegalStateException("the routed copy cannot be built");
                    }
                });
        twoDenseGroups(GAP_EXCELLENT, true);
        assertEquals("the view itself is fine, so only the missing measurement keeps the offer",
                "excellent", fixture.accessor.assessLayout(fixture.viewId()).overallRating());
        assertReasons(REFLOW);
    }

    @Test
    public void shouldUseTheViewsOwnRating_whenThereIsNothingToRoute() {
        fixture = new AccessorViewFixture();
        twoDenseGroups(GAP_EXCELLENT, false);
        var dto = fixture.accessor.applyGroupSpacingRecommendations(AccessorViewFixture.SESSION,
                fixture.viewId(), false, 300, null).entity();
        assertEquals(GOOD, dto.terminationReason());
        assertNull(dto.densityFloorDiagnosis());
        fixture.dispose();

        fixture = new AccessorViewFixture();
        twoDenseGroups(GAP_FAIR, false);
        dto = fixture.accessor.applyGroupSpacingRecommendations(AccessorViewFixture.SESSION,
                fixture.viewId(), false, 300, null).entity();
        assertEquals(REFLOW, dto.terminationReason());
        assertNotNull(dto.densityFloorDiagnosis());
    }

    private void assertEveryTool(String rating, int gap, String reason) {
        fixture = new AccessorViewFixture();
        twoDenseGroups(gap, true);
        assertEquals("the fixture must rate as the case needs", rating, routedRating());
        assertReasons(reason);
    }

    /** Runs the three tools and the composed tool's two arms, and checks nothing moved. */
    private void assertReasons(String reason) {
        boolean offered = REFLOW.equals(reason);
        Map<String, String> before = fixture.snapshot();
        Command top = fixture.stack.getUndoCommand();
        String view = fixture.viewId();
        String session = AccessorViewFixture.SESSION;

        var element = fixture.accessor.applyElementSpacingRecommendations(
                session, view, false, 120, null).entity();
        assertStop(reason, offered, element.terminationReason(), element.densityFloorDiagnosis());
        assertEquals(0, element.iterationCount());

        var group = fixture.accessor.applyGroupSpacingRecommendations(
                session, view, false, 300, null).entity();
        assertStop(reason, offered, group.terminationReason(), group.densityFloorDiagnosis());
        assertEquals(0, group.iterationCount());

        var both = fixture.accessor.applySpacingRecommendations(
                session, view, "both", false, 120, 300).entity();
        assertStop(reason, offered, both.elementTerminationReason(), both.elementDensityFloorDiagnosis());
        assertStop(reason, offered, both.groupTerminationReason(), both.groupDensityFloorDiagnosis());

        assertEquals("the view is unchanged", before, fixture.snapshot());
        assertSame("nothing reached the undo stack", top, fixture.stack.getUndoCommand());
    }

    private static void assertStop(String reason, boolean offered, String actual, String offer) {
        assertEquals(reason, actual);
        if (offered) {
            assertNotNull("the offer stays", offer);
        } else {
            assertNull("a good view gets no re-layout offer", offer);
        }
    }

    /** What the view rates with its connections routed, measured by routing it and undoing that. */
    private String routedRating() {
        var accessor = fixture.accessor;
        var pass = accessor.computeAutoRoutePass(fixture.viewId(), fixture.view, fixture.model);
        var plain = new org.eclipse.gef.commands.CompoundCommand();
        for (Object command : pass.compound.getCommands()) {
            plain.add((Command) command);
        }
        plain.execute();
        try {
            return accessor.assessLayout(fixture.viewId()).overallRating();
        } finally {
            plain.undo();
        }
    }

    /** Two stacked groups of four boxes each, {@code gap} px apart everywhere. */
    private void twoDenseGroups(int gap, boolean connected) {
        List<List<IDiagramModelArchimateObject>> rows = new ArrayList<>();
        for (int g = 0; g < 2; g++) {
            int width = 20 + 4 * 120 + 3 * gap;
            IDiagramModelGroup group = fixture.group("Band" + g, 20, 20 + g * (120 + gap), width, 110, null);
            List<IDiagramModelArchimateObject> row = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                row.add(fixture.box("B" + g + i, 10 + i * (120 + gap), 40, 120, 55, group));
            }
            rows.add(row);
        }
        if (connected) {
            for (int i = 0; i < 4; i++) {
                fixture.connect(rows.get(0).get(i), rows.get(1).get(i));
            }
        }
    }
}

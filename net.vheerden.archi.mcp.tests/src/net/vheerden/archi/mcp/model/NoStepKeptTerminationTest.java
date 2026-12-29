package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

import com.archimatetool.model.IBounds;

/**
 * Every spacing step makes this view worse, so each spacing tool undoes all it tried. Its reason must say that:
 * "budget exhausted after 0 iterations" reads as if nothing was tried and more iterations would help.
 */
public class NoStepKeptTerminationTest {

    private static final String REASON = "no_step_kept_view_unchanged";
    private static final String FIXTURE = "testdata/meridian-b-typed-fixture.json";
    private static final String SESSION = "default";

    private static String boxes(CapturedViewHarness.Ctx view) {
        return view.objects.values().stream().map(o -> {
            IBounds b = o.getBounds();
            return b.getX() + "," + b.getY() + "," + b.getWidth() + "," + b.getHeight();
        }).collect(Collectors.joining(";"));
    }

    @Test
    public void elementSpacingShouldSayThatNoStepWasKept() throws Exception {
        CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(FIXTURE);
        String before = boxes(view);

        var reply = CapturedViewHarness.withStack(view, accessor -> accessor.applyElementSpacingRecommendations(
                SESSION, CapturedViewHarness.VIEW_ID, false, null, 2).entity());

        assertEquals(REASON, reply.terminationReason());
        assertEquals(List.of(), reply.appliedDeltas());
        assertEquals("the view is as it was", before, boxes(view));
    }

    @Test
    public void groupSpacingShouldSayThatNoStepWasKept() throws Exception {
        CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(FIXTURE);
        String before = boxes(view);

        var reply = CapturedViewHarness.withStack(view, accessor -> accessor.applyGroupSpacingRecommendations(
                SESSION, CapturedViewHarness.VIEW_ID, false, null, 2).entity());

        assertEquals(REASON, reply.terminationReason());
        assertEquals(List.of(), reply.appliedDeltas());
        assertEquals("the view is as it was", before, boxes(view));
    }

    @Test
    public void bothArmsShouldSayThatNoStepWasKept() throws Exception {
        CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(FIXTURE);
        String before = boxes(view);

        var reply = CapturedViewHarness.withStack(view, accessor -> accessor.applySpacingRecommendations(
                SESSION, CapturedViewHarness.VIEW_ID, "both", false, null, null, 4).entity());

        assertEquals(REASON, reply.elementTerminationReason());
        assertEquals(REASON, reply.groupTerminationReason());
        assertEquals("the view is as it was", before, boxes(view));
    }

    /** With more steps the element arm meets the density certificate: a more exact reason, which stays. */
    @Test
    public void aMoreExactReasonShouldStay() throws Exception {
        CapturedViewHarness.Ctx view = CapturedViewHarness.fromFixture(FIXTURE);

        var reply = CapturedViewHarness.withStack(view, accessor -> accessor.applySpacingRecommendations(
                SESSION, CapturedViewHarness.VIEW_ID, "both", false, null, null, 8).entity());

        assertEquals("density_floor_reflow_required", reply.elementTerminationReason());
        assertEquals(REASON, reply.groupTerminationReason());
    }
}

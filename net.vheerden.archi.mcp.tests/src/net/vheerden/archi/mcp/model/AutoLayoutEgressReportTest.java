package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.List;

import org.junit.Test;

import net.vheerden.archi.mcp.model.CapturedViewHarness.Ctx;
import net.vheerden.archi.mcp.response.dto.AutoLayoutAndRouteResultDto;
import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * {@code auto-layout-and-route} reports what the terminal-egress pass did on the routes it writes,
 * as {@code auto-route-connections} does, and says when no such pass judged them: a layout whose
 * routes are the layout engine's own abstains with {@code egressCoverage: "not-checked"} rather
 * than reporting a clean view by silence.
 *
 * <p>The captured view's routes crowd their vertical runs below the egress pre-gate, so the
 * orthogonal router skips its lift pass and connections keep hugging their faces.</p>
 */
public class AutoLayoutEgressReportTest {

    private static final String FIXTURE = "testdata/meridian-a-typed-fixture.json";

    @Test
    public void groupedLayout_shouldReportThePreGatedHugs_ofTheRoutesItWrites() throws IOException {
        Ctx c = CapturedViewHarness.fromFixture(FIXTURE);

        AutoLayoutAndRouteResultDto dto = CapturedViewHarness.layout(c, "grouped", null);

        assertEquals("the orthogonal router routed this layout", "checked", dto.egressCoverage());
        StructuredWarningDto w = warning(dto.structuredWarnings(), StructuredWarningCodes.EGRESS_LIFT_PRE_GATED);
        assertNotNull("a pre-gated skip that leaves hugs is reported: " + dto.structuredWarnings(), w);
        assertTrue("each id is a connection on the view: " + w.remediationViolatorIds(),
                c.connectionIds.containsAll(w.remediationViolatorIds()));
        assertTrue("the count in the message is the number of ids: " + w.message(),
                w.message().startsWith(w.remediationViolatorIds().size() + " connection(s) still hug"));
    }

    @Test
    public void qualityLoop_shouldReportTheEgressOfTheAttemptItKeeps_whenTheRouterRoutedIt() throws IOException {
        AutoLayoutAndRouteResultDto dto = CapturedViewHarness.layout(CapturedViewHarness.fromFixture(FIXTURE),
                "auto", "excellent");

        assertEquals("the kept attempt was routed by the orthogonal router", "checked", dto.egressCoverage());
        assertNotNull(warning(dto.structuredWarnings(), StructuredWarningCodes.EGRESS_LIFT_PRE_GATED));
    }

    @Test
    public void groupedQualityLoop_shouldReportTheEgressOfTheAttemptItKeeps() throws IOException {
        Ctx c = CapturedViewHarness.fromFixture(FIXTURE);

        AutoLayoutAndRouteResultDto dto = CapturedViewHarness.layout(c, "grouped", "excellent");

        assertEquals("every grouped attempt is routed by the orthogonal router", "checked", dto.egressCoverage());
        StructuredWarningDto w = warning(dto.structuredWarnings(), StructuredWarningCodes.EGRESS_LIFT_PRE_GATED);
        assertNotNull("the kept attempt's pre-gated hugs are reported: " + dto.structuredWarnings(), w);
        assertTrue(c.connectionIds.containsAll(w.remediationViolatorIds()));
    }

    /**
     * A grouped layout whose only connection runs from a box to itself routes nothing: the router
     * leaves the loop alone, so no egress check judged any route, on one pass or in the loop.
     */
    @Test
    public void groupedLayout_shouldAbstain_whenItRoutedNoConnection() {
        for (String targetRating : java.util.Arrays.asList(null, "excellent")) {
            Ctx c = CapturedViewHarness.newView();
            CapturedViewHarness.addBox(c, "g", "Group", null, 0, 0, 500, 300);
            CapturedViewHarness.addBox(c, "a", "ApplicationComponent", "g", 20, 40, 120, 55);
            CapturedViewHarness.addBox(c, "b", "ApplicationComponent", "g", 260, 40, 120, 55);
            CapturedViewHarness.connect(c, "loop", "a", "a");

            AutoLayoutAndRouteResultDto dto = CapturedViewHarness.layout(c, "grouped", targetRating);

            assertEquals("targetRating " + targetRating + ": nothing was routed, so nothing was checked",
                    "not-checked", dto.egressCoverage());
        }
    }

    @Test
    public void elkLayout_shouldAbstain_becauseNoEgressPassJudgedItsRoutes() throws IOException {
        AutoLayoutAndRouteResultDto dto = CapturedViewHarness.layout(CapturedViewHarness.fromFixture(FIXTURE),
                "auto", null);

        assertEquals("not-checked", dto.egressCoverage());
        assertEquals("no egress code from a pass that never ran", null,
                warning(dto.structuredWarnings(), StructuredWarningCodes.EGRESS_LIFT_PRE_GATED));
        assertEquals(null, warning(dto.structuredWarnings(), StructuredWarningCodes.EGRESS_LIFT_LAYOUT_BOUND));
    }

    private static StructuredWarningDto warning(List<StructuredWarningDto> warnings, String code) {
        if (warnings == null) {
            return null;
        }
        return warnings.stream().filter(w -> code.equals(w.code())).findFirst().orElse(null);
    }
}

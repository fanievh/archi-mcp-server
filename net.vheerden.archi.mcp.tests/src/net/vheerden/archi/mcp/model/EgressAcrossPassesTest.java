package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;

import org.eclipse.emf.ecore.EObject;
import org.junit.Test;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelConnection;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.model.CapturedViewHarness.Ctx;
import net.vheerden.archi.mcp.response.dto.AutoRouteResultDto;
import net.vheerden.archi.mcp.response.dto.StructuredWarningCodes;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * The egress warnings of {@code auto-route-connections} describe every route the call writes, not
 * only the routes its first pass routed clear. The captured view, with a box dropped across one
 * connection's path, crowds its vertical runs below the pre-gate and leaves {@link #BLOCKED_ROUTE}
 * without a clear route: written anyway under {@code force}, it hugs the face it
 * leaves.
 */
public class EgressAcrossPassesTest {

    private static final String FIXTURE = "testdata/meridian-g-typed-fixture.json";
    private static final String CROSSED = "id-0490a204ac034792a816b5d94b76e31f";
    /** The connection the dropped box leaves without a clear route. */
    private static final String BLOCKED_ROUTE = "id-e52d4989283d4829b1bab10d07544a22";

    @Test
    public void forcedRoute_shouldNameTheViolatedRouteItWrites_whenItHugs() throws IOException {
        Ctx plain = blockedView();
        List<String> firstPass = preGated(CapturedViewHarness.route(plain)).remediationViolatorIds();
        assertFalse("fixture: the route the first pass leaves violated is not judged without force: " + firstPass,
                firstPass.contains(BLOCKED_ROUTE));

        List<String> forced = preGated(CapturedViewHarness.forced(blockedView())).remediationViolatorIds();

        assertTrue("force writes the violated route, so its hug is named: " + forced, forced.contains(BLOCKED_ROUTE));
        assertTrue("and the first pass's hugs are still named: " + forced, forced.containsAll(firstPass));
    }

    /**
     * An {@code autoNudge} re-route is a routing pass of its own, over the connections the first pass
     * failed, and its egress step can skip or roll back when the first pass's did neither. Here only the
     * re-route is crowded: the first pass routes the rest of the view with room to spare.
     */
    @Test
    public void nudgedReRoute_shouldNameTheHugsItsOwnEgressStepSkipped() throws IOException {
        String failing = "id-9e322257646648c184886926a3e0b782";
        assertEquals("fixture: the first pass alone has no egress outcome to report", List.of(),
                egressCodes(CapturedViewHarness.routeWith(
                        transposed("testdata/meridian-i-typed-fixture.json", failing, 1), false)));

        AutoRouteResultDto nudged = CapturedViewHarness.routeWith(
                transposed("testdata/meridian-i-typed-fixture.json", failing, 1), true);

        assertFalse("fixture: the call nudged an element and re-routed", nudged.nudgedElements().isEmpty());
        assertEquals(List.of(failing), preGated(nudged).remediationViolatorIds());
    }

    @Test
    public void nudgedReRoute_shouldReportTheLiftsItsOwnEgressStepRolledBack() throws IOException {
        String failing = "id-358274ae841f4badb46f7198ba8f0d27";
        assertFalse("fixture: the first pass alone rolls no lift back", egressCodes(CapturedViewHarness.routeWith(
                transposed("testdata/meridian-d-typed-fixture.json", failing, 5), false))
                .contains(StructuredWarningCodes.EGRESS_LIFT_LAYOUT_BOUND));

        AutoRouteResultDto nudged = CapturedViewHarness.routeWith(
                transposed("testdata/meridian-d-typed-fixture.json", failing, 5), true);

        assertFalse("fixture: the call nudged an element and re-routed", nudged.nudgedElements().isEmpty());
        assertTrue("" + nudged.structuredWarnings(),
                egressCodes(nudged).contains(StructuredWarningCodes.EGRESS_LIFT_LAYOUT_BOUND));
    }

    /**
     * A captured view with x and y swapped, so that its long parallel runs are the vertical ones the egress
     * step's gate measures, and {@code copies} more connections beside the one the first pass fails.
     */
    private static Ctx transposed(String fixture, String connectionId, int copies) throws IOException {
        Ctx c = CapturedViewHarness.fromFixture(fixture);
        IDiagramModelConnection failing = null;
        for (Iterator<EObject> it = c.view.eAllContents(); it.hasNext();) {
            EObject each = it.next();
            if (each instanceof IDiagramModelObject o) {
                IBounds b = o.getBounds();
                o.setBounds(b.getY(), b.getX(), b.getHeight(), b.getWidth());
            } else if (each instanceof IDiagramModelConnection k && k.getId().equals(connectionId)) {
                failing = k;
            }
        }
        for (int i = 0; i < copies; i++) {
            CapturedViewHarness.connect(c, connectionId + "-copy" + i, failing.getSource().getId(),
                    failing.getTarget().getId());
        }
        return c;
    }

    private static List<String> egressCodes(AutoRouteResultDto dto) {
        return dto.structuredWarnings() == null ? List.of() : dto.structuredWarnings().stream()
                .map(StructuredWarningDto::code).filter(List.of(StructuredWarningCodes.EGRESS_LIFT_PRE_GATED,
                        StructuredWarningCodes.EGRESS_LIFT_LAYOUT_BOUND)::contains).toList();
    }

    private static Ctx blockedView() throws IOException {
        Ctx c = CapturedViewHarness.fromFixture(FIXTURE);
        IDiagramModelConnection crossed = null;
        for (Iterator<EObject> it = c.view.eAllContents(); it.hasNext();) {
            if (it.next() instanceof IDiagramModelConnection k && k.getId().equals(CROSSED)) {
                crossed = k;
            }
        }
        int[] s = absolute((IDiagramModelObject) crossed.getSource());
        int[] t = absolute((IDiagramModelObject) crossed.getTarget());
        int mx = (s[0] + s[2] / 2 + t[0] + t[2] / 2) / 2;
        int my = (s[1] + s[3] / 2 + t[1] + t[3] / 2) / 2;
        CapturedViewHarness.addBox(c, "blocker", "ApplicationComponent", null, mx - 15, my - 15, 30, 30);
        return c;
    }

    private static int[] absolute(IDiagramModelObject o) {
        int x = o.getBounds().getX();
        int y = o.getBounds().getY();
        for (Object p = o.eContainer(); p instanceof IDiagramModelObject parent; p = parent.eContainer()) {
            x += parent.getBounds().getX();
            y += parent.getBounds().getY();
        }
        return new int[] {x, y, o.getBounds().getWidth(), o.getBounds().getHeight()};
    }

    private static StructuredWarningDto preGated(AutoRouteResultDto dto) {
        StructuredWarningDto w = dto.structuredWarnings() == null ? null : dto.structuredWarnings().stream()
                .filter(each -> StructuredWarningCodes.EGRESS_LIFT_PRE_GATED.equals(each.code())).findFirst()
                .orElse(null);
        assertNotNull("the call reports a pre-gated skip: " + dto.structuredWarnings(), w);
        return w;
    }
}

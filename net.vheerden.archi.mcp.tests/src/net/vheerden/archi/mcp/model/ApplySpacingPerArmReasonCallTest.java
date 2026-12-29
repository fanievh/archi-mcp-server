package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import net.vheerden.archi.mcp.model.CapturedViewHarness.Ctx;
import net.vheerden.archi.mcp.response.dto.ApplySpacingRecommendationsResultDto;

/**
 * The per-arm termination reasons through a whole {@code apply-spacing-recommendations} call: on a
 * view with one top-level group whose elements already sit well apart, the element arm meets its
 * target and the group arm has no corridor to widen, and each arm's field names its own reason.
 */
public class ApplySpacingPerArmReasonCallTest {

    @Test
    public void shouldNameEachArmsOwnReason_whenBothArmsDeclineForDifferentReasons() {
        Ctx c = CapturedViewHarness.newView();
        CapturedViewHarness.addBox(c, "g", "Group", null, 0, 0, 1200, 400);
        CapturedViewHarness.addBox(c, "a", "ApplicationComponent", "g", 40, 60, 120, 55);
        CapturedViewHarness.addBox(c, "b", "ApplicationComponent", "g", 400, 60, 120, 55);
        CapturedViewHarness.addBox(c, "d", "ApplicationComponent", "g", 760, 60, 120, 55);
        CapturedViewHarness.connect(c, "ab", "a", "b");
        CapturedViewHarness.connect(c, "bd", "b", "d");

        ApplySpacingRecommendationsResultDto dto = CapturedViewHarness.spacing(c, "both");

        assertEquals("the element arm met its target: " + dto, SpacingControlLoop.REASON_HEURISTIC_ALREADY_MET,
                dto.elementTerminationReason());
        assertTrue("the group arm declined for want of a second group, not because a target was met: " + dto,
                dto.groupTerminationReason() != null
                        && dto.groupTerminationReason().contains("fewer_than_2_top_level_groups"));
    }
}

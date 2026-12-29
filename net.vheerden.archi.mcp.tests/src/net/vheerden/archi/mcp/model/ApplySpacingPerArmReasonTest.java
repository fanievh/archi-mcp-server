package net.vheerden.archi.mcp.model;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The composed spacing tool reports a termination reason per arm. When both arms decline before
 * their loops, each must be told its own reason: the joined sentence names both, and mapping it once
 * hands the group arm the element arm's "already met" (or the other way round) for a view the group
 * arm declined for a different, structural reason.
 */
public class ApplySpacingPerArmReasonTest {

    @Test
    public void shouldGiveEachArmItsOwnReason_whenBothDeclineForDifferentReasons() {
        // Elements already 100 px apart against a 60 px target; only one top-level group, so the group
        // arm has no corridor to widen.
        ApplySpacingDecision decision = ApplySpacingDecision.decide("both", 3, 0, 100, 0, 60, 80, false,
                true, true, false, true, false, false, null, null);

        String[] reasons = SpacingEntryGuardTermination.perArmReasons(false, decision);

        assertEquals("the element arm met its target", SpacingControlLoop.REASON_HEURISTIC_ALREADY_MET,
                reasons[0]);
        assertEquals("the group arm declined because the view has one group, not because a target was met",
                "structural_no_change_group_view_has_fewer_than_2_top_level_groups_inter_group_spacing_not_"
                        + "adjustable_a_view_needs_at_least_two_top_level_groups_before_there_is_a_between_"
                        + "group_corridor_to_widen", reasons[1]);
    }

    @Test
    public void shouldGiveBothArmsTheOneReason_whenOnlyOneArmIsInScope() {
        ApplySpacingDecision decision = ApplySpacingDecision.decide("element", 3, 0, 100, 0, 60, 80, false,
                true, true, false, true, false, false, null, null);

        String[] reasons = SpacingEntryGuardTermination.perArmReasons(false, decision);

        assertEquals(SpacingControlLoop.REASON_HEURISTIC_ALREADY_MET, reasons[0]);
        assertEquals("an arm out of scope keeps the call's reason, as before", reasons[0], reasons[1]);
    }
}

package net.vheerden.archi.mcp.handlers;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.SpacingControlLoop;
import net.vheerden.archi.mcp.registry.CallWarnings;
import net.vheerden.archi.mcp.model.SpacingPreconditionInfeasibilityCertificate;

/**
 * What a spacing tool tells the caller when it stopped before its loop ran, or its loop kept none of the steps it
 * tried. The view is as it was, so the reply must not read as if spacing had been applied. A dry run is not one of
 * these: it has wording of its own.
 */
final class SpacingPreLoopStops {

    private static final Map<String, String> WHY = Map.of(
            SpacingPreconditionInfeasibilityCertificate.REASON_DENSITY_PRECONDITION_VIEW_ALREADY_GOOD,
            "the view is dense, but it already rates good or excellent with its connections routed. "
                    + "Leave its layout as it is. If assess-layout rates the view lower as it stands, its "
                    + "routes are the cause: run auto-route-connections with mode: \"full\".",
            SpacingPreconditionInfeasibilityCertificate.REASON_DENSITY_PRECONDITION_REFLOW_REQUIRED,
            "the view is too dense for spacing to fix. Its density diagnosis "
                    + "(densityFloorDiagnosis, or elementDensityFloorDiagnosis / "
                    + "groupDensityFloorDiagnosis) offers a next step that needs the user's consent.",
            SpacingControlLoop.REASON_REROUTE_DEGRADED_INPUT_BASELINE,
            "the re-route every spacing step ends with would make this view worse than it is now. If "
                    + "its connections were never routed, run auto-route-connections first and call "
                    + "this tool again.",
            SpacingControlLoop.REASON_NO_STEP_KEPT,
            "every spacing step it tried made the view worse, so each was undone. A larger "
                    + "iterationBudget is unlikely to help: change the layout instead, for example with "
                    + "arrange-groups or by resizing the hubs that detect-hub-elements lists.");

    private SpacingPreLoopStops() {
    }

    /** Whether this termination reason means that nothing was changed. */
    static boolean stopped(String terminationReason) {
        return terminationReason != null && WHY.containsKey(terminationReason);
    }

    /** The next steps of a call that changed nothing; reasons that are not a stop are passed over. */
    static List<String> nothingChanged(String... terminationReasons) {
        Set<String> why = new LinkedHashSet<>();
        for (String reason : terminationReasons) {
            if (stopped(reason)) {
                why.add(WHY.get(reason));
            }
        }
        List<String> steps = new ArrayList<>();
        for (String reason : why) {
            steps.add(CallWarnings.record("Nothing was changed: " + reason));
        }
        return steps;
    }

    /** One arm of the composed tool stopped while the other changed the view. */
    static String armChangedNothing(String arm, String terminationReason) {
        return "The " + arm + " arm changed nothing: " + WHY.get(terminationReason);
    }
}

package net.vheerden.archi.mcp.response.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * Result DTO for the apply-group-spacing-recommendations convenience tool.
 *
 * <p>Bundles "read view's current connection count + inter-group connection
 * count + current inter-group spacing → consult inter-group heuristics table
 * (connected/unconnected column selection by inter-group-connection presence)
 * → apply adjust-view-spacing with computed interGroupDelta" into one
 * transactional response. The before/after assess-layout snapshots let the
 * agent see the visual-quality impact in the same envelope.</p>
 *
 * <p>Under {@code dryRun=true} OR {@code interGroupDelta == 0} short-circuit
 * (current spacing already meets/exceeds the heuristic, OR view has fewer
 * than 2 top-level groups, OR the corridor lies between containers drawn
 * inside a host that this tool positions none of), {@code after} and
 * {@code adjustResult} are null and {@code noChangeReason} is populated.</p>
 *
 * @param viewId                    echoed input
 * @param dryRun                    echoed input — under true, the tool
 *                                  computes the recommendation but does NOT
 *                                  mutate (no speculative-mutate-and-undo)
 * @param totalConnectionCount      total connections on the view, sourced
 *                                  from {@code assess-layout}'s
 *                                  connectionCount field (single source of
 *                                  truth)
 * @param interGroupConnectionCount count of connections that cross a
 *                                  top-level container boundary — a native
 *                                  view group and an ArchiMate
 *                                  {@code Grouping} element alike; computed
 *                                  by walking the same connection enumeration
 *                                  as {@code connectionCount} and resolving
 *                                  each endpoint's parent top-level
 *                                  container
 * @param isConnected               true when {@code interGroupConnectionCount
 *                                  > 0}; selects the connected column on the
 *                                  heuristic table
 * @param currentSpacingPx          minimum inter-group spacing across
 *                                  adjacent top-level groups along the
 *                                  dominant axis, detected via
 *                                  {@code GroupLayoutCalculator.detectInterGroupSpacing(...)}
 *                                  (most-tight pair wins; aligns with
 *                                  visual-severity hierarchy where edge-
 *                                  coincident routing forms in tightest
 *                                  inter-group corridor)
 * @param targetSpacingPx           heuristic lookup based on connectionCount
 *                                  tier + connected/unconnected column (≤15 →
 *                                  80/40px, 16–30 → 100/40px, &gt;30 →
 *                                  120/60px) OR the explicit
 *                                  {@code targetSpacingOverride} when provided
 * @param interGroupDelta           computed: {@code max(0, target - current)}
 *                                  — clamped to 0 (this tool widens tight
 *                                  inter-group corridors, never shrinks
 *                                  generous corridors)
 * @param noChangeReason            populated when delta=0 OR fewer-than-2-
 *                                  top-level-groups OR the corridor lies
 *                                  between containers this tool does not
 *                                  position; describes which short-circuit
 *                                  fired; null otherwise
 * @param heuristicRecommendation   when {@code targetSpacingOverride} was
 *                                  provided, this reports what the heuristic
 *                                  alone would have picked (informational);
 *                                  null when no override was provided
 * @param before                    assess-layout snapshot captured BEFORE any
 *                                  mutation (always populated)
 * @param after                     assess-layout snapshot captured AFTER the
 *                                  mutation; null under dryRun=true OR when
 *                                  interGroupDelta=0 (no mutation occurred)
 * @param adjustResult              delegate result from
 *                                  {@code adjustViewSpacing}; null under
 *                                  dryRun=true OR when interGroupDelta=0 (no
 *                                  mutation occurred)
 */
/**
 * <p><strong>Control-loop fields:</strong> {@code terminationReason} + {@code iterationCount} +
 * {@code appliedDeltas} surface the control-loop trajectory to the LLM agent.
 * Sibling-symmetric with {@link ApplyElementSpacingRecommendationsResultDto}.</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApplyGroupSpacingRecommendationsResultDto(
        String viewId,
        boolean dryRun,
        int totalConnectionCount,
        int interGroupConnectionCount,
        boolean isConnected,
        int currentSpacingPx,
        int targetSpacingPx,
        int interGroupDelta,
        String noChangeReason,
        Integer heuristicRecommendation,
        AssessLayoutResultDto before,
        AssessLayoutResultDto after,
        AdjustViewSpacingResultDto adjustResult,
        // Control-loop fields. Appended; backwards-compat.
        String terminationReason,
        int iterationCount,
        List<Integer> appliedDeltas,
        // Density-aware-termination field.
        // Actionable PASS-honest reflow-required diagnosis; null otherwise.
        String densityFloorDiagnosis,
        /**
         * The rating-regression disclosure: one entry when this call committed a view whose
         * overall quality is worse than the view it was handed, empty otherwise.
         *
         * <p>Empty is the ordinary case and is omitted from the wire entirely, so a clean run
         * serializes exactly as it did before this field existed.</p>
         *
         * <p><strong>Empty does not certify a clean result on a queued call.</strong> When a batch
         * is open the accepted commands are queued rather than executed and the loop has already
         * reset the model, so {@code after} re-reads the unmutated view and the comparison is
         * structurally blind. {@code nextSteps} says so in words on that path rather than leaving
         * the silence to be read as "nothing regressed".</p>
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<StructuredWarningDto> structuredWarnings,
        /**
         * The ArchiMate elements on the canvas that hold children and that this tool did not
         * measure, recommend for or move: it acts on native groups and {@code Grouping} elements
         * only, by contract. Read from the view before anything is measured, so it is the same on
         * every return path, dry run, declined call and queued call alike. Empty, and then omitted
         * from the wire, when the view holds none.
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        List<SkippedContainerDto> skippedContainers) {

    /**
     * The full form as it stood before {@code skippedContainers}: every existing call site
     * builds through it, and the field is attached with {@link #withSkippedContainers}.
     */
    public ApplyGroupSpacingRecommendationsResultDto(
            String viewId,
            boolean dryRun,
            int totalConnectionCount,
            int interGroupConnectionCount,
            boolean isConnected,
            int currentSpacingPx,
            int targetSpacingPx,
            int interGroupDelta,
            String noChangeReason,
            Integer heuristicRecommendation,
            AssessLayoutResultDto before,
            AssessLayoutResultDto after,
            AdjustViewSpacingResultDto adjustResult,
            String terminationReason,
            int iterationCount,
            List<Integer> appliedDeltas,
            String densityFloorDiagnosis,
            List<StructuredWarningDto> structuredWarnings) {
        this(viewId, dryRun, totalConnectionCount, interGroupConnectionCount, isConnected, currentSpacingPx, targetSpacingPx, interGroupDelta, noChangeReason, heuristicRecommendation, before, after, adjustResult, terminationReason, iterationCount, appliedDeltas, densityFloorDiagnosis, structuredWarnings,
                /*skippedContainers=*/ List.of());
    }

    /** This response with the element containers the tool did not measure attached. */
    public ApplyGroupSpacingRecommendationsResultDto withSkippedContainers(List<SkippedContainerDto> skipped) {
        return new ApplyGroupSpacingRecommendationsResultDto(viewId, dryRun, totalConnectionCount, interGroupConnectionCount, isConnected, currentSpacingPx, targetSpacingPx, interGroupDelta, noChangeReason, heuristicRecommendation, before, after, adjustResult, terminationReason, iterationCount, appliedDeltas, densityFloorDiagnosis, structuredWarnings, List.copyOf(skipped));
    }

    /**
     * This response with the assessment after the change, the size changes and the warnings replaced
     * by ones read from the model. Only for a run that kept a step, which has an {@code adjustResult}.
     */
    public ApplyGroupSpacingRecommendationsResultDto asRead(AssessLayoutResultDto view,
            List<MovedViewObjectDto> resized, List<MovedViewObjectDto> moved, List<StructuredWarningDto> warnings) {
        return new ApplyGroupSpacingRecommendationsResultDto(viewId, dryRun, totalConnectionCount, interGroupConnectionCount, isConnected, currentSpacingPx, targetSpacingPx, interGroupDelta, noChangeReason, heuristicRecommendation, before, view, adjustResult.asRead(view, List.of(), resized, List.of(), moved), terminationReason, iterationCount, appliedDeltas, densityFloorDiagnosis, warnings, skippedContainers);
    }

    /**
     * Backwards-compatible constructor for every call site that predates the rating-regression
     * disclosure — the pre-loop short-circuit, dry-run and no-change paths, which take no
     * comparison and therefore have nothing to disclose.
     *
     * <p>Delegates with an empty warning list, which {@code NON_EMPTY} omits, so these paths
     * serialize byte-identically to before.</p>
     */
    public ApplyGroupSpacingRecommendationsResultDto(
            String viewId,
            boolean dryRun,
            int totalConnectionCount,
            int interGroupConnectionCount,
            boolean isConnected,
            int currentSpacingPx,
            int targetSpacingPx,
            int interGroupDelta,
            String noChangeReason,
            Integer heuristicRecommendation,
            AssessLayoutResultDto before,
            AssessLayoutResultDto after,
            AdjustViewSpacingResultDto adjustResult,
            String terminationReason,
            int iterationCount,
            List<Integer> appliedDeltas,
            String densityFloorDiagnosis) {
        this(viewId, dryRun, totalConnectionCount, interGroupConnectionCount,
                isConnected, currentSpacingPx, targetSpacingPx,
                interGroupDelta, noChangeReason, heuristicRecommendation,
                before, after, adjustResult, terminationReason,
                iterationCount, appliedDeltas, densityFloorDiagnosis,
                /*structuredWarnings=*/ List.of());
    }

    /**
     * Backwards-compatible 16-arg constructor — preserves every
     * pre-existing 16-arg call site; delegates with
     * {@code densityFloorDiagnosis = null}). Only the control-loop
     * PASS-honest path forwards the real diagnosis via the 17-arg form.
     */
    public ApplyGroupSpacingRecommendationsResultDto(
            String viewId,
            boolean dryRun,
            int totalConnectionCount,
            int interGroupConnectionCount,
            boolean isConnected,
            int currentSpacingPx,
            int targetSpacingPx,
            int interGroupDelta,
            String noChangeReason,
            Integer heuristicRecommendation,
            AssessLayoutResultDto before,
            AssessLayoutResultDto after,
            AdjustViewSpacingResultDto adjustResult,
            String terminationReason,
            int iterationCount,
            List<Integer> appliedDeltas) {
        this(viewId, dryRun, totalConnectionCount, interGroupConnectionCount,
                isConnected, currentSpacingPx, targetSpacingPx,
                interGroupDelta, noChangeReason, heuristicRecommendation,
                before, after, adjustResult, terminationReason,
                iterationCount, appliedDeltas,
                /*densityFloorDiagnosis=*/ null);
    }

    /**
     * Backwards-compatible 13-arg constructor. Pre-Task-3 callers construct without the three
     * control-loop fields; delegating constructor populates with neutral
     * defaults ({@code null / 0 / List.of()}). The Task 3 accessor refactor
     * will switch to the canonical 16-arg form.
     */
    public ApplyGroupSpacingRecommendationsResultDto(
            String viewId,
            boolean dryRun,
            int totalConnectionCount,
            int interGroupConnectionCount,
            boolean isConnected,
            int currentSpacingPx,
            int targetSpacingPx,
            int interGroupDelta,
            String noChangeReason,
            Integer heuristicRecommendation,
            AssessLayoutResultDto before,
            AssessLayoutResultDto after,
            AdjustViewSpacingResultDto adjustResult) {
        this(viewId, dryRun, totalConnectionCount, interGroupConnectionCount,
                isConnected, currentSpacingPx, targetSpacingPx, interGroupDelta,
                noChangeReason, heuristicRecommendation, before, after,
                adjustResult,
                /*terminationReason=*/ null,
                /*iterationCount=*/ 0,
                /*appliedDeltas=*/ List.of());
    }
}

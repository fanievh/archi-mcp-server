package net.vheerden.archi.mcp.handlers;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.vheerden.archi.mcp.registry.CallWarnings;
import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * What an agent must know about one {@code assess-layout} metric once that metric has a finding: how to fix it,
 * and what its count does and does not say.
 *
 * <p>These sentences used to be in the tool's description, which had grown past the length a client shows, so an
 * agent never saw many of them. Here each reaches the agent in the reply that reports the finding. They are word
 * for word what the description said, and the tool's guidance topic still holds them. A warning an agent needs
 * before the call, one without which a zero or clean value misleads, or one about two metrics at once does not
 * belong here: it stays in the description. Some entries here also say what a count leaves out by design, such
 * as a note nested in a container. Those are seen only when the count is above zero, or in the topic.</p>
 *
 * <p>Each text is recorded with {@link CallWarnings}, so a compact reply carries it in {@code warnings} and a
 * full reply in {@code nextSteps}.</p>
 *
 * <p>A read-only server leaves out an entry that names a tool it does not offer, as it does every such step. So
 * a metric's sentences that name none are an entry of their own, and a reader still learns what the count means.
 * The exception is a sentence that only makes sense next to one naming such a tool: the two stay in one entry
 * and go together.</p>
 */
final class MetricWarnings {

    /** The score under which the hub-port warning asks for action. */
    private static final double HUB_PORT_REMEDY_SCORE = 0.5;

    /** The metrics with a warning here that the all-views map reports. */
    private static final Set<String> SWEEP_METRICS = Set.of("cousinOverlapCount", "ownIconOverLabelCount",
            "parentLabelObscuredCount");

    /** A metric, named as its result field, when it has a finding, and the entries to give then. */
    private record Warning(String metric, Predicate<AssessLayoutResultDto> finding, List<String> entries) {
    }

    private static Warning warning(String metric, Predicate<AssessLayoutResultDto> finding, String... entries) {
        return new Warning(metric, finding, List.of(entries));
    }

    private static final List<Warning> WARNINGS = List.of(
            warning("anchorDriftCount", dto -> dto.anchorDriftCount() > 0,
                    "Re-route the named connections (auto-route-connections) so they are recomputed against the "
                    + "current geometry — straightening cannot repair a route whose shape was never the problem."),
            warning("hubPortQualityScore", dto -> dto.hubPortQualityScore() < HUB_PORT_REMEDY_SCORE,
                    "When this score is below 0.5, run detect-hub-elements and resize the violating hubs via "
                    + "update-view-object."),
            warning("noteClipCount", dto -> dto.noteClipCount() > 0,
                    "Re-send the note's `text` (or its `width`) through update-view-object with `height` omitted "
                    + "and the server re-fits the height to the wrapped content; or raise the height / reduce the "
                    + "font size. The needed height is the one Archi draws the text in, not capped: a note the fit "
                    + "stopped at 600 is counted, and needs more width. Notes fitted by server 1.10 or earlier can "
                    + "be a few pixels short and are counted."),
            warning("parentLabelObscuredCount", dto -> dto.parentLabelObscuredCount() > 0,
                    "Since M6 a nonzero count drops layoutTier to 'poor' and vetoes the overall rating "
                    + "(Tier-1L), so fix it before a view can rate 'good'."),
            warning("vAxisParallelGapNarrow25Count", dto -> dto.vAxisParallelGapNarrow25Count() > 0,
                    "Currently INFORMATIONAL (no rating impact) — narrow-corridor regressions show up as "
                    + "`vAxisParallelGapP10` drops vs the baseline.",
                    "Convenience spacing tools cannot mitigate a narrow-corridor floor; if `vAxisParallelGapP10` "
                    + "is persistently low, redesign topology (reduce hub fan-out / split the view) or apply "
                    + "manual bendpoint surgery via update-view-connection."),
            warning("coincidentFacePortCount", dto -> dto.coincidentFacePortCount() > 0,
                    "Counted per face (the `coincidentFacePorts` violator key carries the colliding connection "
                    + "IDs), informational (no rating impact — M5 is untouched)."),
            warning("connectionRedundantBendpointCount", dto -> dto.connectionRedundantBendpointCount() > 0,
                    "The reported points are genuinely removable: remove each with update-view-connection by "
                    + "writing the connection's bendpoints without it (the drawn route does not change); that "
                    + "works for every reported point. Near-collinear DIAGONAL micro-jogs and sub-pixel artifacts "
                    + "are NOT reported — removing them would diagonalise an orthogonal segment, so they are not "
                    + "redundant. Terminal egress-stub bendpoints (a first/last bendpoint sitting on its element's "
                    + "perimeter face) are also NOT reported: the router pins them for terminal anchoring / port "
                    + "distribution, so they are intentional and re-running auto-route will not remove them."),
            warning("offFaceParallelTerminalCount", dto -> dto.offFaceParallelTerminalCount() > 0,
                    "It is deliberately NOT part of the accepted-cosmetics carve-out, so it caps "
                    + "`overallExcludingAcceptedCosmetics` too — a layout-bound hug is real and actionable, not an "
                    + "ELK cosmetic. Push the first segment perpendicular off the face before turning; if "
                    + "auto-route-connections reports EGRESS_LIFT_LAYOUT_BOUND or EGRESS_LIFT_PRE_GATED the hug "
                    + "cannot be routed away and the remedy is to spread the elements.",
                    "A re-route can itself crowd the parallel runs below the router's 8px lift floor "
                    + "(EGRESS_LIFT_PRE_GATED), even where the routes as currently drawn clear it."),
            warning("cousinOverlapCount", dto -> dto.cousinOverlapCount() > 0,
                    "Read it as a list of pairs to inspect, not as a count of distinct visible collisions: one "
                    + "collision between two nested objects usually yields several pairs, because each object also "
                    + "overlaps the other's container. It is informational and never affects the rating."),
            warning("coincidentSegmentCount", dto -> dto.coincidentSegmentCount() > 0,
                    "Increase element spacing or re-run auto-route-connections to fix."),
            warning("edgeCoincidenceGrazedElementCount", dto -> dto.edgeCoincidenceGrazedElementCount() > 0,
                    "Note the count sums distinct grazed elements PER CONNECTION (one element grazed by two "
                    + "different connections counts twice), whereas the `edgeCoincidenceGrazedElements` ID set is "
                    + "deduplicated view-wide — so the set can be smaller than the count; do not use the set size "
                    + "as the count."),
            warning("connectionThroughNoteCount", dto -> dto.connectionThroughNoteCount() > 0,
                    "Reroute the connection or move the note/image clear."),
            warning("overlayIconCollisionCount", dto -> dto.overlayIconCollisionCount() > 0,
                    "Ordinary nesting is not flagged — only icon-on-icon."),
            warning("ownIconOverLabelCount", dto -> dto.ownIconOverLabelCount() > 0,
                    "The remedy depends on the alignment and each description names the one it found: widen the "
                    + "element, move the icon to a corner that title does not reach, or change the object's "
                    + "`textAlignment` or `verticalTextAlignment`. Both alignments are properties of the VIEW "
                    + "OBJECT, not of the model element, so the fix must be repeated on every view that shows the "
                    + "element — correcting one view leaves the others colliding."),
            warning("noteOverlapCount", dto -> dto.noteOverlapCount() > 0,
                    "A note NESTED inside a container is not flagged: a note whose parent is the container it "
                    + "sits in is deliberate placement, not a collision."),
            warning("noteOnNoteOverlapCount", dto -> dto.noteOnNoteOverlapCount() > 0,
                    "Informational: no rating reads it.",
                    "Move one note clear with update-view-object, or re-add it with position below-content."),
            warning("nonOrthogonalInteriorSegmentCount", dto -> dto.nonOrthogonalInteriorSegmentCount() > 0,
                    "Re-run auto-route-connections for clean orthogonal paths."),
            warning("lateralJogReversalCount", dto -> dto.lateralJogReversalCount() > 0,
                    "Counted per connection, and never double-counted: a connection already reported as a "
                    + "pass-through or a zigzag is skipped.",
                    "Re-run auto-route-connections."),
            warning("containerFillEqualsChildCount", dto -> dto.containerFillEqualsChildCount() > 0,
                    "Counted per container, informational (no rating impact).",
                    "Note: when you place a child inside a container whose fill is unauthored, add-to-view / "
                    + "add-group-to-view already auto-recede the parent to a backdrop (opt out with recede:false), "
                    + "so this only flags blobs from an explicit same-colour fill — give the container a distinct "
                    + "(lighter) fill."),
            warning("connectionGrazesVisualCount", dto -> dto.connectionGrazesVisualCount() > 0,
                    "Informational (no rating impact)."),
            warning("labelOnNoteCount", dto -> dto.labelOnNoteCount() > 0,
                    "Informational (no rating impact) and independent of `connectionThroughNoteCount` / "
                    + "`connectionGrazesVisualCount`."),
            warning("labelOnGroupCount", dto -> dto.labelOnGroupCount() > 0,
                    "Only the strip the container's title is drawn in is tested, so a label sitting inside the "
                    + "body is normal and NOT flagged. Informational (no rating impact)."),
            warning("labelOnForeignLineCount", dto -> dto.labelOnForeignLineCount() > 0,
                    "Informational (no rating impact).",
                    "Reposition the label (set its text position, or run a full auto-route-connections, without "
                    + "connectionIds, whose label placement weighs other connections' lines) or reroute the other "
                    + "connection clear of it."),
            warning("crampedLabelCount", dto -> dto.crampedLabelCount() > 0,
                    "Informational (no rating impact).",
                    "Run auto-route-connections with mode='labels-only'; a label still listed after it is at the "
                    + "least-bad placement tried, and the lines are routed too close together: widen the element "
                    + "spacing and re-route, or accept it."),
            warning("labelOverlapCount", dto -> dto.labelOverlapCount() > 0,
                    "Labels suppressed with `showLabel: false` reserve and flag nothing.",
                    "On Archi 5.10, clear an own-endpoint bleed with auto-route-connections, which applies a "
                    + "Label Offset where the drawn lift clears the box."),
            // Null when the viewpoint could not be read: nothing was counted, so there is no finding.
            warning("viewpointNonConformingCount",
                    dto -> dto.viewpointNonConformingCount() != null && dto.viewpointNonConformingCount() > 0,
                    "Detection only, no rating impact.",
                    "Remedy: remove the object, or change the viewpoint with update-view."));

    private MetricWarnings() {
    }

    /** The warnings for every metric of {@code dto} that has a finding, each led by the metric's field name. */
    static List<String> of(AssessLayoutResultDto dto) {
        return matching(dto, warning -> true);
    }

    /** As {@link #of}, for the metrics the all-views map reports. */
    static List<String> ofSweep(AssessLayoutResultDto dto) {
        return matching(dto, warning -> SWEEP_METRICS.contains(warning.metric()));
    }

    private static List<String> matching(AssessLayoutResultDto dto, Predicate<Warning> wanted) {
        return WARNINGS.stream().filter(wanted).filter(warning -> warning.finding().test(dto))
                .flatMap(warning -> warning.entries().stream()
                        .map(entry -> CallWarnings.record(warning.metric() + ": " + entry))).toList();
    }
}

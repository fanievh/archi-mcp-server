package net.vheerden.archi.mcp.response.dto;

/**
 * Canonical {@link StructuredWarningDto#code} constants.
 *
 * <p>Test fixtures and documentation reference these constants rather than
 * string literals. Codes are stable; once published, never renamed (only
 * deprecated and superseded by a new code). This is part of the MCP response
 * contract.</p>
 */
public final class StructuredWarningCodes {

    private StructuredWarningCodes() {}

    /**
     * {@code auto-route-connections} {@code autoNudge} skipped because sibling
     * elements overlap.
     */
    public static final String AUTO_NUDGE_SKIPPED_SIBLING_OVERLAP =
            "AUTO_NUDGE_SKIPPED_SIBLING_OVERLAP";

    /**
     * {@code auto-route-connections} generated one or more off-face terminal
     * egress lifts and then rolled them back because applying them would narrow a
     * parallel-connection gap below the router's healthy floor. The hug is left in
     * place deliberately: the corridor is too tight for a healthy lift, so the
     * remedy is layout (widen the corridor / increase element spacing), not a
     * routing re-run.
     */
    public static final String EGRESS_LIFT_LAYOUT_BOUND =
            "EGRESS_LIFT_LAYOUT_BOUND";

    /**
     * {@code auto-route-connections} skipped its whole off-face terminal lift pass for the view,
     * because the vertical connection runs it had just routed sit closer together than the pass's
     * pre-gate floor (8px at the 10th percentile), and at least one connection still hugs the face
     * it leaves. The message carries the measured gap and the floor; {@code remediationViolatorIds}
     * names the connections still hugging. Distinct from {@link #EGRESS_LIFT_LAYOUT_BOUND}, where
     * the pass ran and declined individual lifts: here no lift was attempted. The two never appear
     * on one call. The remedy is the same kind — spread the parallel runs apart (element spacing)
     * and re-route; re-routing alone reproduces the same crowding.
     */
    public static final String EGRESS_LIFT_PRE_GATED =
            "EGRESS_LIFT_PRE_GATED";

    /**
     * {@code auto-route-connections} in {@code full} mode produced more edge
     * crossings than the geometry it replaced — the re-route regressed the view on
     * the crossing metric. On the immediate arm the route is applied anyway and the
     * caller decides whether to keep it. On the queued and awaiting-approval arms
     * nothing has been applied — the router still ran and still counted the
     * crossings, so the measurement stands, but the model does not yet hold the
     * paths it describes and the message says so.
     *
     * <p>Distinct from the free-text crossing-inflation message, which compares the
     * routed result against a straight-line topology estimate (a "this layout is too
     * dense to route cleanly" signal) and is silent whenever that estimate is zero.
     * This code compares against the view's actual prior geometry, so it is the only
     * signal that answers "did this call raise the view's own crossing count?" — that
     * question and no wider one. Two crossing counts cannot say whether the view reads
     * better or worse overall: crossings are the most tolerable routing defect this
     * project measures, and a re-route that adds one while clearing an interior
     * termination or a route through an element has improved the view by its own
     * weighting. The whole-view judgment belongs to the composite rating, not here.</p>
     *
     * <p>The paragraph above describes what this signal can support on every arm; the
     * <em>immediate</em> arm's message is currently the only one worded to match it. The
     * queued and awaiting-approval messages still say applying the re-route "would leave
     * the view worse than it is now", which is the same wider claim in the future tense.
     * That is a known, deliberate residue — those strings are held byte-identical as the
     * control for the immediate arm's rewrite — and it resolves when this comparison moves
     * to the composite rating on all three arms.</p>
     *
     * <p><strong>The remedy is {@code undo} once the re-route has been applied.</strong>
     * A queued re-route is not on the command stack at all, so {@code undo} there
     * reverts whichever command is really on top of it; that arm names
     * {@code end-batch}, which discards the re-route with {@code rollback:true} or
     * commits it. An awaiting-approval re-route names no tool at all, because the
     * agent cannot approve or reject its own proposal and the human rejecting it in
     * Archi is what leaves the previous paths in place. So {@code remediationTool} is
     * arm-dependent for this code and must be read, not assumed — it is the only
     * routing code of which that is true, because it is the only one whose tool
     * recovers <em>this</em> call rather than correcting the layout around it.</p>
     */
    public static final String AUTO_ROUTE_CROSSINGS_REGRESSED =
            "AUTO_ROUTE_CROSSINGS_REGRESSED";

    /**
     * {@code auto-layout-and-route}'s quality loop produced a view whose overall quality is worse
     * than the view it was handed. On the immediate arm the layout and routes are applied anyway
     * and the caller decides whether to keep them. On the batched and awaiting-approval arms
     * nothing has been applied yet — the loop still measured the regression, inside its own
     * temporary dispatch window, so the disclosure is owed there too, but the remedy is that arm's
     * and not {@code undo}.
     *
     * <p>Mirrors {@link #AUTO_ROUTE_CROSSINGS_REGRESSED} in shape and remedy on a different metric:
     * that one compares edge crossings, this one compares the assessment the loop already ranks its
     * own attempts by. The loop tracks the best of the states it <em>produced</em>; until this code
     * existed it never compared any of them against the state it <em>started from</em>, so
     * {@code achievedRating} was a statement about the outcome and never a comparison against the
     * input. A caller that had not itself run {@code assess-layout} immediately beforehand could not
     * tell a failure to improve a poor view from an active regression of a good one.
     *
     * <p><strong>The predicate is ordinal-then-score</strong> — the same composite the loop ranks
     * attempts by. A rating-band drop regresses; so does an equal band whose underlying metrics got
     * worse, because the five bands are too coarse to discriminate on their own. Reporting no
     * regression about a change the tool internally scored as worse would be a false all-clear.
     *
     * <p><strong>The remedy is {@code undo} once the run has been applied</strong>, unlike
     * {@link #CONNECTION_ROUTED_THROUGH_NOTE}: here the applied state is the thing that should
     * change, and recovery is a single call because the winning attempt is merged into one
     * compound command before dispatch. A queued run has nothing to undo and names
     * {@code end-batch}; an awaiting-approval run has nothing to undo and names no tool at all,
     * because the human holding the card is the one who decides. So {@code remediationTool} is
     * arm-dependent for this code and must be read, not assumed.
     *
     * <p>Emitted independently of {@code terminationReason}. A run can meet its target and still
     * have made the view worse, because the target test is "at least as good as", not "better than
     * before": on an already-excellent view an attempt producing {@code good} satisfies a
     * {@code good} target, stops the loop and commits the downgrade. That case reports success on
     * every other field, which is exactly why this one must not be gated on the target being
     * missed.
     *
     * <p><strong>Cardinality: at most one entry per call.</strong> The message names both ratings
     * and every metric that worsened, with its before and after count, so a same-band regression —
     * where the two ratings are identical on the wire — is still checkable by the caller.
     */
    public static final String AUTO_LAYOUT_RATING_REGRESSED =
            "AUTO_LAYOUT_RATING_REGRESSED";

    /**
     * One of the three spacing convenience tools
     * ({@code apply-element-spacing-recommendations},
     * {@code apply-group-spacing-recommendations}, {@code apply-spacing-recommendations})
     * committed a view whose overall quality is worse than the view it was handed. The spacing is
     * still applied; the caller decides whether to keep it.
     *
     * <p><strong>Why the loop could not catch this itself.</strong> The control loop accepts or
     * rejects each step on {@code LayoutQualityScalar.qualityScalar}, a six-input scalar over
     * {@code [0, 12]}: three correctness bits (boundary violations, pass-throughs, overlaps) plus
     * three graded band credits (edge-coincidence, coincident segments, hub-port quality). Element
     * overlaps enter it as <em>one binary bit</em>, however many there are, and four of the
     * dimensions the overall rating reads — cousin overlaps, off-canvas placement, content bounds
     * and the rating itself — are not inputs to it at all. Inflating spacing reliably improves
     * edge-coincidence and coincident segments, which is what it is for. So a step can lose the
     * single overlap bit, gain two or three band credits, score net-positive and be accepted while
     * overlaps appear, cousins collide and elements leave the canvas. Widening the scalar would
     * change what every accepted step is on all three tools; reporting the outcome does not.
     *
     * <p><strong>The comparison is wider than the step scalar, and its exact reach is worth
     * knowing.</strong> This code compares the two {@code assess-layout} snapshots the response
     * already carries, on the ordinal-then-score composite the quality loops rank their own
     * attempts by — not on the step scalar. A rating-band drop regresses; so does an equal band
     * whose underlying <em>scored</em> metrics got worse, because the five bands are too coarse to
     * discriminate on their own.
     *
     * <p><strong>Known limitation — it does not fire on a band-input-only regression.</strong> The
     * tie-break is the tier-weighted score, which is built from counted metrics (overlaps,
     * crossings, pass-throughs, coincident segments and their siblings). The rating also reads six
     * dimensions that carry no count — {@code spacing}, {@code offCanvas},
     * {@code hubNeighbourCrowding}, {@code alignment}, {@code nonOrthogonalInteriorSegments},
     * {@code offFaceParallelTerminals} — and those reach the <em>message</em> but not the
     * <em>decision</em>. So a run that degrades only one of them, while the overall band holds and
     * every counted metric holds, is <strong>not</strong> reported here. Measured: a view already
     * rated {@code poor} whose elements are pushed off-canvas moves {@code offCanvas} from
     * {@code pass} to {@code fair} with the band and the score both flat, and this code stays
     * silent. Widening the predicate is deliberately out of scope, because it is the same
     * predicate {@code auto-layout-and-route} commits its own attempts on and changing it changes
     * that tool's behaviour too. Callers who need that case must compare {@code before} and
     * {@code after} {@code ratingBreakdown} maps themselves — both are on the wire.
     *
     * <p><strong>The remedy is {@code undo}</strong>, and it is a single call: every accepted
     * iteration from one tool call is wrapped in one compound command before dispatch, so one undo
     * restores the pre-call state exactly. The composed tool merges both arms into that same
     * compound.
     *
     * <p><strong>Not emitted on a queued (batch) call.</strong> When a batch is open the accepted
     * commands are queued rather than executed and the loop has already reset the model, so the
     * {@code after} snapshot re-reads the unmutated view and the comparison is structurally blind.
     * Absence of this code on a queued call therefore certifies nothing; {@code nextSteps} says so
     * in words rather than leaving the silence to be read as a clean result.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, on each of the three tools. The
     * message names both ratings and every metric that moved with its before and after value, so a
     * same-band regression — where the two ratings are identical on the wire — is still checkable.
     */
    public static final String SPACING_RATING_REGRESSED =
            "SPACING_RATING_REGRESSED";

    /**
     * {@code auto-route-connections} was given one or more {@code connectionIds} that are not on
     * the target view. The connections that were found are routed normally; the unknown IDs are
     * skipped. {@link StructuredWarningDto#remediationViolatorIds} lists the IDs that missed, so
     * callers do not have to parse the free-text warnings to learn which ones they were.
     *
     * <p>Emitted only for a genuine lookup miss. Callers must not infer this condition from the
     * mere presence of free-text warnings — several unrelated routing conditions write there
     * too.</p>
     */
    public static final String CONNECTION_NOT_FOUND =
            "CONNECTION_NOT_FOUND";

    /**
     * {@code auto-route-connections} applied a route that penetrates a note.
     *
     * <p><strong>This is a disclosure, not a violation.</strong> A note is excluded from the A*
     * obstacle set on purpose — notes are often large, and treating one as solid would
     * over-constrain routing — so a connection is routed straight through a note that sits in its
     * corridor, exactly as the tool's description says it will be. Nothing was broken and no
     * constraint was defeated, which is why the crossing does not appear in {@code violations}:
     * that channel reports a route that failed a constraint, and its only reason code
     * ({@code element_crossing}) would be a false statement about an object that is not an
     * element.
     *
     * <p>What was missing was per-call attribution. The description is transmitted once, at schema
     * time, and says that <em>a</em> crossing can happen — never <em>which</em> one did. Learning
     * that required a second call to {@code assess-layout}, which answers with a count whose ids
     * are recoverable only from prose. This code puts the crossed note's id in the hand of the
     * agent on the call that created the crossing.
     *
     * <p><strong>Cardinality: exactly one entry per call</strong>, naming every (connection, note)
     * pair with the pair count in the message, and never truncated.
     * {@link StructuredWarningDto#remediationViolatorIds} holds the <em>note</em> ids, because the
     * note is what the caller moves — hence {@code update-view-object} as the remedy rather than
     * {@code undo}: the route is not the thing that should change.
     *
     * <p>Note that {@code assess-layout} counts per (connection × visual), so one connection
     * crossing three notes is 3 there and one entry here; the message states the pair count so
     * that difference in shape does not read as a disagreement. The two share one geometry and so
     * agree on every pair <em>this call routed</em> — but they are not the same population, and
     * {@code connectionThroughNoteCount} can legitimately be the larger number. It is a whole-view
     * figure, so it also counts notes crossed by connections this call did not route (a partial
     * {@code connectionIds} call), and it counts element-embedded images, which this code does not
     * report at all.
     */
    public static final String CONNECTION_ROUTED_THROUGH_NOTE =
            "CONNECTION_ROUTED_THROUGH_NOTE";

    /**
     * {@code auto-route-connections} applied a move to an element under {@code autoNudge=true} and
     * the element ended at the position it started from — a net displacement of {@code (0, 0)}.
     *
     * <p><strong>This is a disclosure, not a violation.</strong> Nothing was broken: the nudge loop
     * ran to completion and the model holds a consistent state. What it reports is an
     * <em>absence</em> — the element is not in {@code nudgedElements}, because reporting a
     * zero-displacement row there made the response contradict itself. The same response's
     * {@code failed} array still listed the connection the move was meant to unblock, and its
     * {@code recommendations} repeated the identical move, so a caller reading
     * <em>"1 element was automatically nudged"</em> was told the opposite of what the two adjacent
     * fields said. Filtering the row without this code would replace a visible contradiction with a
     * silence, which is worse: the caller would see a nudge that simply never happened.
     *
     * <p><strong>The message states the observation, not a mechanism.</strong> Two different causes
     * produce a zero sum and the accumulated map cannot tell them apart: a move applied on one
     * iteration and reversed on the next, and a move fully absorbed on its only iteration by the
     * clamp that keeps a nested child inside its parent and clear of the parent's title band. Both
     * leave the caller in the same position, and naming either one specifically would be a
     * false statement whenever the other was the cause — so the message names the outcome and says
     * plainly that the two are not distinguished.
     *
     * <p><strong>The remedy is layout, never a re-run.</strong> Both producers are properties of
     * the geometry the tool was handed: an element with no room to move to, or one already sitting
     * on its parent's floor. Re-invoking {@code auto-route-connections} recomputes the same
     * recommendation against the same geometry and reproduces the same zero, so the remediation
     * names a spacing lever — the same reasoning as {@link #EGRESS_LIFT_LAYOUT_BOUND}.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming every element that netted
     * to zero, with {@link StructuredWarningDto#remediationViolatorIds} carrying their view-object
     * ids so a caller does not have to parse the prose. Neither the list nor the message is
     * truncated.
     */
    public static final String AUTO_NUDGE_NET_ZERO =
            "AUTO_NUDGE_NET_ZERO";

    /**
     * {@code auto-route-connections} withheld a move recommendation because the element already
     * sits at its parent's left padding or title band on the side the move points, so the clamp
     * that keeps a nested child inside its parent would absorb the move entirely.
     *
     * <p>Without this the same move was recommended on every call, absorbed every time, and
     * recommended again: a loop that never converges. The recommendation is now checked against
     * that same clamp before it is offered, so it appears neither in {@code recommendations} nor in
     * {@code blockedRecommendations}, and {@code autoNudge} does not attempt it.</p>
     *
     * <p><strong>Arm-blind by design.</strong> The check is a decision taken while computing, on
     * geometry already on the view, so it reads the same whether the call is applied, queued in a
     * batch or awaiting approval. It fires whether or not {@code autoNudge} is on, because the
     * advisory list shrinks too, and a silent shrink would hide the move rather than explain
     * it.</p>
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming every withheld element,
     * its parent and the side it is held on. {@code remediationViolatorIds} carries the element ids
     * first, then their parents' ids; {@code remediationTool} is {@code update-view-object}, which
     * moves the element, its neighbours or the parent, or the element out of the parent. Moving the
     * parent carries every child with it, so it helps only when the blocked connection's other end
     * lies outside the parent.</p>
     */
    public static final String MOVE_RECOMMENDATION_WITHHELD_BY_PARENT =
            "MOVE_RECOMMENDATION_WITHHELD_BY_PARENT";

    /**
     * An annotation was placed onto a rectangle that at least one already-drawn route passes
     * through — emitted by {@code add-note-to-view}, {@code add-view-reference-to-view} and
     * {@code add-image-to-view}.
     *
     * <p>This is a <strong>disclosure at the moment of the call</strong>, not a rejection: the
     * placement is applied exactly as asked. The published ordering rule for annotations already
     * says to place them after routing, and doing so is necessary without being sufficient —
     * after routing is precisely when there are corridors to land in — so the rule cannot be
     * strengthened into a fix and the gap it leaves is measurement, taken against the routes on
     * the view as they stand.
     *
     * <p><strong>Severity differs by tool</strong>, and the message says which applies. A route
     * crossing a note is counted in the informational {@code connectionThroughNoteCount}, which
     * caps a view at good; a route crossing a view-reference or a standalone image is a rated
     * {@code connectionPassThroughs}, which can drive a view to poor. The two non-notes are the
     * damaging ones because the assessor treats them as ordinary layout nodes.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming every (connection,
     * annotation) pair found, with {@link StructuredWarningDto#remediationViolatorIds} carrying
     * the <strong>connection</strong> ids rather than the annotation's. The annotation's own id
     * is already the subject of the response that carries the warning, so repeating it would say
     * nothing; the connections are the set the caller cannot otherwise enumerate, and are what a
     * follow-up assess-layout will name back. Neither the list nor the message is truncated.
     *
     * <p>The remediation names {@code update-view-object} on the annotation, never a re-route:
     * moving one rectangle is cheaper than re-routing the connections around it, and re-routing
     * spends route quality on a crossing that did not have to exist.
     */
    public static final String ANNOTATION_PLACED_IN_ROUTED_CORRIDOR =
            "ANNOTATION_PLACED_IN_ROUTED_CORRIDOR";

    /**
     * {@code auto-route-connections} left one or more self-connections unrouted. A connection from
     * an object to itself is drawn by Archi as a loop that the orthogonal router cannot produce, so
     * one with bendpoints keeps them and one with none is given Archi's default loop instead.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, with
     * {@link StructuredWarningDto#remediationViolatorIds} carrying every such connection id, kept
     * loops first. The message says which ids kept their bendpoints and which get the loop, and
     * says it for the arm the call is on: the loop is in the model only once the call is applied,
     * and in a batch or awaiting approval which of them gets it is decided then, from the
     * bendpoints each holds, so on those arms the two lists are labelled as the reading taken when
     * the call was made.
     * The remediation names {@code update-view-connection}, the tool that reshapes a loop by hand.
     */
    public static final String SELF_CONNECTION_NOT_ROUTED = "SELF_CONNECTION_NOT_ROUTED";

    /**
     * A label expression written by {@code update-view-object} or the {@code bulk-mutate}
     * {@code set-view-label-expression} operation reads an unprefixed {@code ${property:KEY}} that
     * the object it is drawn on does not carry. Archi draws such a token as an empty string, so the
     * write succeeds and the label silently shows nothing in its place.
     *
     * <p><strong>Cardinality:</strong> one entry on {@code update-view-object}, naming every missing
     * key and carrying the view-object id; on {@code set-view-label-expression}, one entry per
     * missing key, counting the objects that lack it and listing up to ten of their ids. The
     * remediation names {@code update-element} for an element, {@code update-view} for a view
     * reference, and none for a note or a group, which no tool here gives a property. Prefixed
     * forms and {@code ${properties:SEP:KEY}} are not checked, and the message says so.</p>
     */
    public static final String LABEL_EXPRESSION_PROPERTY_MISSING =
            "LABEL_EXPRESSION_PROPERTY_MISSING";

    /**
     * {@code add-to-view} placed an element whose type the view's viewpoint does not allow, so Archi
     * draws it ghosted. A warning and never a refusal: the element is placed, and the caller may mean
     * to change the viewpoint. Names the element type and the viewpoint id, carries the new view-object
     * id, and names {@code update-view} as the remediation. Not emitted for a view with no viewpoint, a
     * Junction or a Grouping (always allowed), or when the viewpoint definitions cannot be read.
     */
    public static final String VIEWPOINT_DISALLOWS_ELEMENT = "VIEWPOINT_DISALLOWS_ELEMENT";

    /**
     * {@code add-to-view} was given {@code autoSize} and a {@code labelExpression}: the size fits the
     * element's name, which is all autoSize measures, while Archi draws the expression, which may need
     * more room. A warning and never a refusal; carries the new view-object id and names
     * {@code update-view-object} for setting the size.
     */
    public static final String AUTO_SIZE_MEASURED_NAME = "AUTO_SIZE_MEASURED_NAME";

    /**
     * A container this call grew to fit what it holds (the parent-fit cascade, a layout's
     * auto-resize, a spacing inflation) now overlaps a sibling it did not overlap before. Nothing is
     * moved to make room; the response that names the resize ({@code resizedAncestors} or
     * {@code resizedGroups}) also names the overlap.
     *
     * <p><strong>Cardinality:</strong> one entry per grown container, naming each sibling it newly
     * overlaps, with their view-object ids in {@code remediationViolatorIds}. A sibling it already
     * overlapped is not named. The remediation is {@code arrange-groups} for a top-level container
     * and {@code layout-within-group} (on the containing object) for a nested one. In a batch, a
     * bulk call or under approval the message says the overlap is projected from the view as it
     * stands.</p>
     */
    public static final String CASCADE_GROWN_INTO_SIBLING = "CASCADE_GROWN_INTO_SIBLING";

    /**
     * {@code auto-layout-and-route} left a note overlapping an element, a group or another object
     * that is not a note. Notes are not laid out: the layout moves every other object and leaves each
     * note where it was, so it can place objects over one, and the note's text is then hidden under
     * them or hides them.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming up to ten (note, object)
     * pairs and giving the total pair count, counted as {@code assess-layout}'s
     * {@code noteOverlapCount} counts them: a note nested in a container is not flagged against that
     * container. Every overlap present after the layout is named, not only those the layout made,
     * since the layout moved every object. {@code remediationViolatorIds} holds the note ids, each
     * once; {@code remediationTool} is {@code update-view-object}, which moves a note. A view with no
     * note, or none overlapped, gains no entry.</p>
     *
     * <p>In a batch or awaiting approval the overlaps are read from the layout the call computed, at
     * the time of the call, and the message says so and names the recovery for that arm.</p>
     */
    public static final String LAYOUT_OVERLAPS_NOTE = "LAYOUT_OVERLAPS_NOTE";

    /**
     * A layout carried an anchored object along, and it ends partly or wholly past the edge of the
     * container it stands in. The object keeps its offset from what it is anchored to, so nothing moves it
     * back inside. {@code layout-within-group} fits the containers it re-sizes around such an object to the
     * right and below, so in one of those only an object past the left or top edge is named. Emitted by
     * {@code layout-within-group}, {@code arrange-groups}, {@code layout-flat-view},
     * {@code optimize-group-order} and grouped {@code auto-layout-and-route}.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming up to ten objects, each with its
     * container, and giving the total. Only an object this call moved is judged.
     * {@code remediationViolatorIds} holds the ids of the anchored objects; {@code remediationTool} is
     * {@code update-view-object}, which changes the anchor's edge and offset.</p>
     *
     * <p>In a batch or awaiting approval the positions are read from the planned layout at the time of the
     * call, and the message says so. This holds for the two codes below as well.</p>
     */
    public static final String ANCHORED_OBJECT_OUTSIDE_CONTAINER = "ANCHORED_OBJECT_OUTSIDE_CONTAINER";

    /**
     * A layout carried an anchored object along, and it ends overlapping another object. Emitted by the
     * same five tools as {@link #ANCHORED_OBJECT_OUTSIDE_CONTAINER}. The containers the object stands in
     * and what it holds itself are not counted; the object it is anchored to is.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming up to ten pairs and giving the
     * total. A pair is named once, also when the call moved both of its objects.
     * {@code remediationViolatorIds} holds the ids of the anchored objects, each once. Grouped
     * {@code auto-layout-and-route} reports a note over an object that is not a note in
     * {@link #LAYOUT_OVERLAPS_NOTE}, and such a pair is not repeated here.</p>
     */
    public static final String ANCHORED_OBJECT_OVERLAPS = "ANCHORED_OBJECT_OVERLAPS";

    /**
     * A layout carried an anchored object along, and it ends at a negative canvas x or y. Emitted by the
     * same five tools as {@link #ANCHORED_OBJECT_OUTSIDE_CONTAINER}. Read in canvas coordinates: a nested
     * object left of its container is off the canvas only when the container stands that close to its edge.
     *
     * <p><strong>Cardinality: at most one entry per call</strong>, naming up to ten objects, each with its
     * canvas position, and giving the total.</p>
     */
    public static final String ANCHORED_OBJECT_OFF_CANVAS = "ANCHORED_OBJECT_OFF_CANVAS";

    /**
     * The height a caller gave a note is less than Archi needs to draw all of its text, so the last lines
     * are cut. The height is kept as given. Emitted by {@code add-note-to-view},
     * {@code update-view-object} and {@code apply-positions}, and on each {@code bulk-mutate} operation row;
     * never for a note whose height the server fits, for a legend or for a note without text.
     *
     * <p><strong>Cardinality:</strong> one entry per note. {@code requiredHeight} is the height the text
     * needs, not capped at the height the server fits to, and the message gives the same figure. The
     * measure and the 1 px tolerance are those of {@code assess-layout}'s {@code noteClipCount}.
     * {@code remediationViolatorIds} holds the note's view-object id; {@code remediationTool} is
     * {@code update-view-object}.</p>
     */
    public static final String NOTE_HEIGHT_TOO_SMALL = "NOTE_HEIGHT_TOO_SMALL";

    /**
     * A specialization's image is wider or taller than {@value #ICON_SIZE_PX} px. Archi draws a
     * specialization's image at its natural size rather than scaling it to an icon, so a larger image
     * covers the figure it decorates. Emitted by {@code create-specialization} and
     * {@code update-specialization} when the image is set and its size can be read; the message names
     * the natural width and height. Nothing is emitted when the size cannot be read: an unchecked size
     * is not reported as too large. {@code remediationTool} is {@code update-specialization}.
     */
    public static final String SPECIALIZATION_IMAGE_LARGER_THAN_ICON = "SPECIALIZATION_IMAGE_LARGER_THAN_ICON";

    /** The largest width or height, in pixels, a specialization image can have and still read as an icon. */
    public static final int ICON_SIZE_PX = 48;
}

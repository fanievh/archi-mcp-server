package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.vheerden.archi.mcp.model.CallerText;
import net.vheerden.archi.mcp.model.geometry.GeometryUtils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Computes edge attachment points for connections at element perimeters.
 * Pure-geometry class — no EMF/SWT dependencies.
 *
 * <p>After A* routing, path ordering, and edge nudging produce intermediate bendpoints,
 * this class adds terminal bendpoints at element faces. This ensures connections arrive
 * perpendicular to the element edge, eliminating "last-mile" diagonal micro-segments
 * caused by ChopboxAnchor clipping.</p>
 */
public class EdgeAttachmentCalculator {

    private static final Logger logger = LoggerFactory.getLogger(EdgeAttachmentCalculator.class);

    /** The four faces of a rectangle where connections can attach. */
    public enum Face {
        TOP, BOTTOM, LEFT, RIGHT
    }

    static final int DEFAULT_CORNER_MARGIN = 5;
    static final int DEFAULT_MIN_SPACING = 8;

    /**
     * Distance in pixels between an element's model rectangle and the <em>face line</em> — the
     * line on which this class places terminal bendpoints, and against which every downstream
     * stage tests whether a terminal is still on its face.
     *
     * <p>This margin is what keeps a terminal bendpoint <strong>outside</strong> the figure box
     * Archi's connection anchor classifies against. That classifier is not continuous: Archi's
     * {@code OrthogonalAnchor} sorts the anchor's reference point — the outermost stored
     * bendpoint — into a 5x5 zone grid, and every combination in which the reference lands
     * <em>inside</em> the box falls through to a {@code default} arm that returns the box centre.
     * A terminal one pixel the wrong side of that boundary therefore does not shift the drawn
     * endpoint by a pixel; it moves it to the middle of the element.
     *
     * <p><strong>Why this carries headroom instead of being the smallest integer that is
     * "outside": a one-pixel gap does not survive diagram zoom.</strong> Measured on a nine-column
     * probe matrix — rounded and square targets, terminal at 1 / 4 / 8 px outside the face, in the
     * corner arc band and at mid-face — rendered on macOS at 100% display scaling, where no
     * platform device-scaling effect is in play and zoom is the only variable:
     *
     * <pre>
     *   diagram zoom | margin 1 | margin 4 | margin 8
     *   -------------+----------+----------+---------
     *       100%     |  correct |  correct |  correct
     *        50%     |  BROKEN  |  correct |  correct
     *        25%     |  BROKEN  |  correct |  correct
     * </pre>
     *
     * Every margin-1 column collapses to the element centre at both reduced zooms and every
     * margin-4 and margin-8 column is correct; figure shape and position along the face make no
     * difference, and the source terminals, fixed at 8px throughout as controls, never collapse.
     * <strong>This is ordinary working zoom on every platform, not a display-scaling edge case</strong>
     * — the renderer never sees the pixel the zoom transform divided away. That is what this
     * constant is bought with.
     *
     * <p>A narrower defect with the same signature — Archi 5.10 on a <em>fractionally</em> scaled
     * Windows display (125%, 150%) losing the gap in the model-to-device transform even at 100%
     * zoom — is archimatetool/archi issue 1269, fixed upstream in two commits: a {@code
     * PrecisionRectangle} in the anchor's bounding-box arithmetic, and an adjustment moving a
     * centre-classified endpoint out to the figure edges.
     *
     * <p><strong>That upstream fix also closes the zoom path above — measured, not assumed.</strong>
     * The two commits were compiled into an otherwise identical Archi 5.10.0 and run against the
     * same model in the same workspace, with the orthogonal-anchor preference confirmed on in both:
     * unpatched, margin 1 collapses at 50%; patched, every column is correct at 50% and at 25%. A
     * single variable, so this constant has a defined end condition rather than being indefinite.
     *
     * <p><strong>It is still needed, for two reasons.</strong> Archi 5.10.0 is the released version
     * and carries neither commit, so on it margin 1 is broken at ordinary working zoom on every
     * platform. And <em>older</em> versions are untested: the {@code default} arm that returns the
     * box centre long predates 5.10, so the zoom exposure plausibly predates it too, and nothing
     * here measures 5.9 or earlier. Narrow this constant only when both are addressed — not on
     * 5.10.1 shipping alone. Re-measure with {@code tools/build-terminal-probe-matrix.py}, which
     * rebuilds the matrix from nothing over MCP and needs no particular platform and no fractional
     * display scale, only the zoom control.
     *
     * <p>The margin is single-sourced through {@link #faceLineCoordinate} precisely because it is
     * both a <em>producer</em> constant (where terminals are put) and a <em>classifier</em>
     * constant (how a face is recognised afterwards, in
     * {@code RoutingPipeline.determineFaceFromTerminal} and {@code isOnElementPerimeter}).
     * Widening one without the other makes every terminal read as off its face line and changes
     * what the terminal-restoration stages do.
     */
    public static final int TERMINAL_FACE_MARGIN = 4;

    /**
     * Absolute-canvas coordinate of {@code element}'s face line for {@code face} — the single
     * source of truth for the {@link #TERMINAL_FACE_MARGIN} offset.
     *
     * <p>For {@code LEFT} and {@code RIGHT} this is an x coordinate; for {@code TOP} and
     * {@code BOTTOM}, a y coordinate.
     */
    public static int faceLineCoordinate(RoutingRect element, Face face) {
        return switch (face) {
            case LEFT   -> element.x() - TERMINAL_FACE_MARGIN;
            case RIGHT  -> element.x() + element.width() + TERMINAL_FACE_MARGIN;
            case TOP    -> element.y() - TERMINAL_FACE_MARGIN;
            case BOTTOM -> element.y() + element.height() + TERMINAL_FACE_MARGIN;
        };
    }

    /**
     * Internal threshold for Phase 1.1 hub face redistribution — at or above this
     * connection count the algorithm redistributes connections across element faces.
     * Distinct from {@code LayoutQualityAssessor.HUB_DETECTION_THRESHOLD} (public, 5)
     * and {@code LayoutQualityAssessor.M5_FACE_GUARD_MIN_CONNECTIONS} (4).
     * Renamed from {@code DEFAULT_HUB_THRESHOLD}, 2026-05-04.
     */
    static final int HUB_FACE_REDISTRIBUTION_THRESHOLD = 6;

    /**
     * Below this spacing (in pixels), connections on a face are mapped to a
     * reduced number of evenly-spaced ports instead of being fully distributed.
     * On undersized hubs, distributed ports at sub-12px spacing are visually
     * indistinguishable through ChopboxAnchor rendering but each locks out the
     * coincident segment resolver's terminal-anchoring predicate. Reducing to
     * fewer shared ports preserves directional diversity (paths start from
     * different positions) while allowing the resolver to freely offset
     * overlapping routes. Calibrated to preserve full distribution for hubs
     * sized per detect-hub-elements suggestions (233px / 17 connections =
     * 12.39px spacing).
     */
    static final int VISUAL_DISTINGUISHABILITY_THRESHOLD = 12;

    /** Trigger redistribution when a single face has more than this ratio of an element's connections. */
    static final double MAX_FACE_LOAD_RATIO = 0.60;

    /** Distance outside element for redirect bendpoints during hub redistribution. */
    static final int REDIRECT_MARGIN = 12;

    private final int cornerMargin;
    private final int minSpacing;
    private final int hubThreshold;

    public EdgeAttachmentCalculator() {
        this(DEFAULT_CORNER_MARGIN, DEFAULT_MIN_SPACING, HUB_FACE_REDISTRIBUTION_THRESHOLD);
    }

    EdgeAttachmentCalculator(int cornerMargin, int minSpacing) {
        this(cornerMargin, minSpacing, HUB_FACE_REDISTRIBUTION_THRESHOLD);
    }

    EdgeAttachmentCalculator(int cornerMargin, int minSpacing, int hubThreshold) {
        this.cornerMargin = cornerMargin;
        this.minSpacing = minSpacing;
        this.hubThreshold = hubThreshold;
    }

    /**
     * Determines which face of an element a bendpoint approaches from,
     * based on which axis-aligned edge is closest to the bendpoint.
     *
     * @param element    the element rectangle
     * @param bendpointX x coordinate of the approaching bendpoint
     * @param bendpointY y coordinate of the approaching bendpoint
     * @return the face the bendpoint approaches
     */
    public static Face determineFace(RoutingRect element, int bendpointX, int bendpointY) {
        int cx = element.centerX();
        int cy = element.centerY();
        int dx = bendpointX - cx;
        int dy = bendpointY - cy;

        if (Math.abs(dx) > Math.abs(dy)) {
            // Horizontal approach
            return dx < 0 ? Face.LEFT : Face.RIGHT;
        } else {
            // Vertical approach (tie-breaks to vertical)
            return dy < 0 ? Face.TOP : Face.BOTTOM;
        }
    }

    /**
     * Computes an attachment point on an element face, distributed across the face
     * when multiple connections share it.
     *
     * @param element     the element rectangle
     * @param face        which face to attach to
     * @param index       0-based index of this connection on the face
     * @param totalOnFace total number of connections on this face
     * @return [x, y] coordinates on the element's face line — {@link #TERMINAL_FACE_MARGIN}
     *         pixels outside the element rectangle
     */
    public int[] computeAttachmentPoint(RoutingRect element, Face face, int index, int totalOnFace) {
        int x = element.x();
        int y = element.y();
        int w = element.width();
        int h = element.height();

        switch (face) {
            case TOP: {
                int attachY = faceLineCoordinate(element, Face.TOP);
                int attachX = computeDistributedPosition(x, w, index, totalOnFace);
                // Nudge slot off centerX to break ChopboxAnchor ray collinearity
                if (totalOnFace > 1 && attachX == x + w / 2) {
                    attachX += 1;
                }
                return new int[]{attachX, attachY};
            }
            case BOTTOM: {
                int attachY = faceLineCoordinate(element, Face.BOTTOM);
                int attachX = computeDistributedPosition(x, w, index, totalOnFace);
                if (totalOnFace > 1 && attachX == x + w / 2) {
                    attachX += 1;
                }
                return new int[]{attachX, attachY};
            }
            case LEFT: {
                int attachX = faceLineCoordinate(element, Face.LEFT);
                int attachY = computeDistributedPosition(y, h, index, totalOnFace);
                // Nudge slot off centerY to break ChopboxAnchor ray collinearity
                if (totalOnFace > 1 && attachY == y + h / 2) {
                    attachY += 1;
                }
                return new int[]{attachX, attachY};
            }
            case RIGHT: {
                int attachX = faceLineCoordinate(element, Face.RIGHT);
                int attachY = computeDistributedPosition(y, h, index, totalOnFace);
                if (totalOnFace > 1 && attachY == y + h / 2) {
                    attachY += 1;
                }
                return new int[]{attachX, attachY};
            }
            default:
                throw new IllegalArgumentException("Unknown face: " + face);
        }
    }

    /**
     * Distributes a position along a face edge.
     * For a single connection, returns the midpoint.
     * For multiple, distributes evenly with corner margin.
     */
    private int computeDistributedPosition(int edgeStart, int edgeLength, int index, int total) {
        if (total <= 1) {
            return edgeStart + edgeLength / 2;
        }
        // Usable range after corner margins
        int usableStart = edgeStart + cornerMargin;
        int usableLength = edgeLength - 2 * cornerMargin;
        if (usableLength <= 0) {
            usableStart = edgeStart;
            usableLength = edgeLength;
        }
        double spacing = (double) usableLength / (total + 1);
        // When spacing is below the visual distinguishability threshold,
        // reduce the number of ports to what the face can visually accommodate.
        // Multiple connections share each reduced port. This preserves
        // directional diversity (paths start from different y/x positions)
        // while allowing the coincident resolver to offset shared-port segments.
        if (spacing < VISUAL_DISTINGUISHABILITY_THRESHOLD) {
            int maxPorts = Math.max(1, (int) Math.floor(
                    (double) usableLength / VISUAL_DISTINGUISHABILITY_THRESHOLD - 1));
            int reducedIndex = (maxPorts >= total) ? index
                    : (int) ((long) index * maxPorts / total);
            double reducedSpacing = (double) usableLength / (maxPorts + 1);
            return (int) Math.round(usableStart + reducedSpacing * (reducedIndex + 1));
        }
        if (spacing < minSpacing) {
            // Enforce minimum spacing: center the group with minSpacing gaps
            double neededWidth = (double) minSpacing * (total - 1);
            if (neededWidth <= edgeLength) {
                double center = edgeStart + edgeLength / 2.0;
                double groupStart = center - neededWidth / 2.0;
                return (int) Math.round(groupStart + (double) minSpacing * index);
            }
            // Face too narrow even for minSpacing — distribute evenly across full width
            spacing = (double) edgeLength / (total + 1);
            return (int) Math.round(edgeStart + spacing * (index + 1));
        }
        return (int) Math.round(usableStart + spacing * (index + 1));
    }

    /**
     * Applies edge attachment terminal bendpoints to all routed connections.
     *
     * <p>For each connection, prepends a source-face terminal bendpoint and appends
     * a target-face terminal bendpoint. When multiple connections share a face,
     * attachment points are distributed across the face.</p>
     *
     * <p>Legacy 3-arg overload — delegates to the 5-arg variant with
     * throwaway output anchoring lists. Used by earlier tests that have no
     * use for the per-connection {@link TerminalAnchoring} record.</p>
     *
     * @param connectionIds  connection identifiers
     * @param bendpointLists mutable bendpoint lists per connection (modified in place)
     * @param connections    connection endpoint data for source/target rectangles
     */
    public void applyEdgeAttachments(
            List<String> connectionIds,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections) {
        applyEdgeAttachments(connectionIds, bendpointLists, connections, null, null);
    }

    /**
     * Producer overload: applies edge attachment terminal bendpoints AND
     * exposes the per-connection {@link TerminalAnchoring} pairs to the caller.
     *
     * <p>When {@code outSourceAnchorings} / {@code outTargetAnchorings} are
     * non-null, each list is cleared and populated in connection-index order
     * with the {@link TerminalAnchoring} record built from the resolved face
     * for that connection's source / target. Per Dev Notes §5.3 the pipeline
     * stashes these on parallel arrays alongside {@code sourceCenters} /
     * {@code targetCenters}; downstream wrap sites in {@link PathStraightener}
     * and {@link CoincidentSegmentDetector#applyOffsets} consume them via
     * the {@link TerminalAnchoring#preservesEndpoints} predicate.</p>
     */
    public void applyEdgeAttachments(
            List<String> connectionIds,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            List<TerminalAnchoring> outSourceAnchorings,
            List<TerminalAnchoring> outTargetAnchorings) {

        logger.info("Applying edge attachments to {} connections", connectionIds.size());

        // Phase 1: Determine faces for all connections
        Face[] sourceFaces = new Face[connectionIds.size()];
        Face[] targetFaces = new Face[connectionIds.size()];

        for (int i = 0; i < connectionIds.size(); i++) {
            List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(i);
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);
            RoutingRect source = conn.source();
            RoutingRect target = conn.target();

            // Determine source exit face
            if (!bendpoints.isEmpty()) {
                AbsoluteBendpointDto firstBp = bendpoints.get(0);
                sourceFaces[i] = determineFace(source, firstBp.x(), firstBp.y());
            } else {
                sourceFaces[i] = determineFace(source, target.centerX(), target.centerY());
            }

            // Determine target entry face
            if (!bendpoints.isEmpty()) {
                AbsoluteBendpointDto lastBp = bendpoints.get(bendpoints.size() - 1);
                targetFaces[i] = determineFace(target, lastBp.x(), lastBp.y());
            } else {
                targetFaces[i] = determineFace(target, source.centerX(), source.centerY());
            }
        }

        // Phase 1.1: Face load balancing for hub elements
        redistributeHubFaces(connectionIds, bendpointLists, connections, sourceFaces, targetFaces);

        // Phase 1.2: Natural approach direction correction
        // When source and target are aligned on one axis (dominant axis > 1.2x minor axis),
        // prefer the natural entry direction over the bendpoint-derived face.
        // Hub elements are skipped for weak alignments (1.2:1-2:1) but corrected for strong (2:1+).
        correctApproachDirection(connectionIds, connections, sourceFaces, targetFaces);

        // Phase 1.3: Self-element pass-through face validation
        // ORDERING CONSTRAINT: Must run AFTER Phase 1.1 (hub) and 1.2 (approach) which may
        // change faces, and BEFORE Phase 1.5 (face groups) which consumes the final faces.
        // After all face adjustments (hub redistribution, natural approach), validate that
        // the assigned faces don't cause the path to clip through its own source/target element.
        validateFacesForSelfPassThrough(connectionIds, bendpointLists, connections,
                sourceFaces, targetFaces);

        // Phase 1.4: Re-apply strong-alignment face corrections after self-pass-through validation
        // TECH DEBT: This is a workaround for the self-pass-through hasSelfPassThrough() using trial paths that lack
        // ensurePerpendicularSegment alignment BPs, causing false-positive pass-through detection.
        // The proper fix is to make the self-pass-through trial path include alignment BPs. Until then, Phase 1.4
        // re-corrects only strong-alignment hub connections that self-pass-through validation falsely reverted.
        // Only strong alignments (2:1+) are re-corrected — weaker diagonal-gap corrections stay reverted.
        correctApproachDirection(connectionIds, connections, sourceFaces, targetFaces, true);

        // Faces are now final — populate the output anchoring lists
        // (per Dev Notes §5.3). Skipped when caller passes nulls
        // (legacy 3-arg overload, used by earlier unit tests).
        if (outSourceAnchorings != null) {
            outSourceAnchorings.clear();
            for (int i = 0; i < connectionIds.size(); i++) {
                outSourceAnchorings.add(new TerminalAnchoring(sourceFaces[i]));
            }
        }
        if (outTargetAnchorings != null) {
            outTargetAnchorings.clear();
            for (int i = 0; i < connectionIds.size(); i++) {
                outTargetAnchorings.add(new TerminalAnchoring(targetFaces[i]));
            }
        }

        // Phase 1.5: Build unified face groups
        // Key: elementId + "|" + face → list of connection indices (both inbound and outbound)
        Map<String, List<Integer>> unifiedFaceGroups = new HashMap<>();

        for (int i = 0; i < connectionIds.size(); i++) {
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);

            String sourceKey = conn.source().id() + "|" + sourceFaces[i];
            unifiedFaceGroups.computeIfAbsent(sourceKey, k -> new ArrayList<>()).add(i);

            String targetKey = conn.target().id() + "|" + targetFaces[i];
            unifiedFaceGroups.computeIfAbsent(targetKey, k -> new ArrayList<>()).add(i);
        }

        // Phase 2: Sort unified face groups by perpendicular approach coordinate
        // and build index map for O(1) lookup in Phase 3
        Map<String, Map<Integer, Integer>> faceIndexMaps = new HashMap<>();
        for (Map.Entry<String, List<Integer>> entry : unifiedFaceGroups.entrySet()) {
            String key = entry.getKey();
            List<Integer> indices = entry.getValue();
            if (indices.size() > 1) {
                // Determine if each connection is source or target for this element+face
                String elementId = key.substring(0, key.lastIndexOf('|'));
                indices.sort((a, b) -> {
                    int coordA = getUnifiedApproachCoordinate(a, elementId, bendpointLists, connections,
                            sourceFaces, targetFaces);
                    int coordB = getUnifiedApproachCoordinate(b, elementId, bendpointLists, connections,
                            sourceFaces, targetFaces);
                    return Integer.compare(coordA, coordB);
                });
            }
            // Build connectionIndex → position map
            Map<Integer, Integer> indexMap = new HashMap<>();
            for (int pos = 0; pos < indices.size(); pos++) {
                indexMap.put(indices.get(pos), pos);
            }
            faceIndexMaps.put(key, indexMap);
        }

        // Phase 3: Apply terminal bendpoints
        for (int i = 0; i < connectionIds.size(); i++) {
            List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(i);
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);

            // Source attachment — look up from unified group for source element+face
            String sourceKey = conn.source().id() + "|" + sourceFaces[i];
            List<Integer> sourceGroup = unifiedFaceGroups.get(sourceKey);
            int sourceIndex = faceIndexMaps.get(sourceKey).get(i);
            int[] sourceAttach = computeAttachmentPoint(
                    conn.source(), sourceFaces[i], sourceIndex, sourceGroup.size());

            // Target attachment — look up from unified group for target element+face
            String targetKey = conn.target().id() + "|" + targetFaces[i];
            List<Integer> targetGroup = unifiedFaceGroups.get(targetKey);
            int targetIndex = faceIndexMaps.get(targetKey).get(i);
            int[] targetAttach = computeAttachmentPoint(
                    conn.target(), targetFaces[i], targetIndex, targetGroup.size());

            // Prepend source terminal bendpoint
            bendpoints.add(0, new AbsoluteBendpointDto(sourceAttach[0], sourceAttach[1]));
            // Append target terminal bendpoint
            bendpoints.add(new AbsoluteBendpointDto(targetAttach[0], targetAttach[1]));

            // Ensure perpendicular source exit segment
            if (bendpoints.size() >= 2) {
                ensurePerpendicularSegment(bendpoints, 0, 1, sourceFaces[i], true,
                        conn.obstacles());
            }
            // Ensure perpendicular target entry segment
            if (bendpoints.size() >= 2) {
                ensurePerpendicularSegment(bendpoints, bendpoints.size() - 1,
                        bendpoints.size() - 2, targetFaces[i], false,
                        conn.obstacles());
            }

            logger.debug("Connection {}: source face={} attach=({},{}), target face={} attach=({},{})",
                    connectionIds.get(i), sourceFaces[i], sourceAttach[0], sourceAttach[1],
                    targetFaces[i], targetAttach[0], targetAttach[1]);
        }
    }

    /** Offset steps tried when the original alignment is blocked by an obstacle.
     *  Extended range: ±48, ±64, ±96 provide wider search before forced fallback. */
    private static final int[] ALTERNATIVE_OFFSETS = {8, -8, 16, -16, 24, -24, 32, -32,
            48, -48, 64, -64, 96, -96};

    /**
     * Ensures the segment between a terminal and its adjacent bendpoint is perpendicular
     * to the terminal's face. Inserts an alignment bendpoint if needed to create
     * an L-shaped approach. When the original alignment is blocked by an obstacle,
     * tries alternative offsets (±8 through ±96) before force-inserting at offset=0.
     *
     * <p><b>Behavior change:</b> No longer silently skips alignment when all offsets are blocked.
     * Instead, force-inserts the alignment at offset=0. A perpendicular segment that crosses
     * an obstacle is preferable to a diagonal — downstream stages
     * ({@code removeObstacleViolations}, {@code enforceSegmentClearance}) will correct
     * the crossing.</p>
     *
     * <p><b>Note:</b> Alternative offsets shift the perpendicular coordinate, producing
     * near-perpendicular segments (e.g. 8px drift over ~100px = ~4.5° deviation).
     * This is a deliberate trade-off: a near-perpendicular approach that avoids obstacles
     * is preferred over skipping alignment entirely. Shifted alignment points are not
     * bounds-checked against source/target elements (which are excluded from the
     * obstacle list), so in rare cases the alignment may land near an element edge.</p>
     */
    void ensurePerpendicularSegment(List<AbsoluteBendpointDto> bendpoints,
            int terminalIndex, int adjacentIndex, Face face, boolean isSource,
            List<RoutingRect> obstacles) {
        AbsoluteBendpointDto terminal = bendpoints.get(terminalIndex);
        AbsoluteBendpointDto adjacent = bendpoints.get(adjacentIndex);

        boolean needsAlignment;
        AbsoluteBendpointDto alignment;

        if (face == Face.TOP || face == Face.BOTTOM) {
            // Perpendicular approach is vertical → need same X
            needsAlignment = terminal.x() != adjacent.x();
            alignment = new AbsoluteBendpointDto(terminal.x(), adjacent.y());
        } else {
            // Perpendicular approach is horizontal → need same Y
            needsAlignment = terminal.y() != adjacent.y();
            alignment = new AbsoluteBendpointDto(adjacent.x(), terminal.y());
        }

        if (needsAlignment) {
            // Try original alignment first (offset = 0)
            AbsoluteBendpointDto bestAlignment = alignment;
            boolean found = !isAlignmentBlocked(terminal, alignment, adjacent, obstacles);

            if (!found) {
                // Try alternative offsets: ±8 through ±96
                for (int offset : ALTERNATIVE_OFFSETS) {
                    AbsoluteBendpointDto alt;
                    if (face == Face.TOP || face == Face.BOTTOM) {
                        alt = new AbsoluteBendpointDto(alignment.x() + offset, alignment.y());
                    } else {
                        alt = new AbsoluteBendpointDto(alignment.x(), alignment.y() + offset);
                    }
                    if (!isAlignmentBlocked(terminal, alt, adjacent, obstacles)) {
                        bestAlignment = alt;
                        found = true;
                        logger.debug("Using alternative alignment offset {} at ({},{})",
                                offset, alt.x(), alt.y());
                        break;
                    }
                }
            }

            if (!found) {
                // Force-insert at original alignment (offset=0) — downstream stages
                // (removeObstacleViolations, enforceSegmentClearance) will handle any
                // resulting obstacle crossing. A perpendicular segment that crosses
                // is better than a diagonal segment.
                bestAlignment = alignment;
                logger.debug("Force-inserting alignment at ({},{}) — all {} offsets blocked, "
                        + "relying on downstream obstacle correction",
                        alignment.x(), alignment.y(), ALTERNATIVE_OFFSETS.length);
            }
            // Always insert alignment (either found clear offset or forced)
            if (isSource) {
                bendpoints.add(terminalIndex + 1, bestAlignment);
            } else {
                bendpoints.add(terminalIndex, bestAlignment);
            }
        }
    }

    /**
     * Checks whether an alignment bendpoint creates segments that intersect any obstacle.
     * Tests both the terminal→alignment and alignment→adjacent segments.
     */
    private boolean isAlignmentBlocked(AbsoluteBendpointDto terminal,
            AbsoluteBendpointDto alignment, AbsoluteBendpointDto adjacent,
            List<RoutingRect> obstacles) {
        for (RoutingRect obs : obstacles) {
            if (lineSegmentIntersectsRect(
                    terminal.x(), terminal.y(), alignment.x(), alignment.y(),
                    obs.x(), obs.y(), obs.width(), obs.height())) {
                return true;
            }
            if (lineSegmentIntersectsRect(
                    alignment.x(), alignment.y(), adjacent.x(), adjacent.y(),
                    obs.x(), obs.y(), obs.width(), obs.height())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests if a line segment intersects an axis-aligned rectangle.
     * Delegates to {@link GeometryUtils#lineSegmentIntersectsRect(int, int, int, int, int, int, int, int)}.
     */
    static boolean lineSegmentIntersectsRect(int x1, int y1, int x2, int y2,
                                              int rx, int ry, int rw, int rh) {
        return GeometryUtils.lineSegmentIntersectsRect(x1, y1, x2, y2, rx, ry, rw, rh);
    }

    /**
     * Gets the approach coordinate for a connection in a unified face group.
     * Determines whether the connection uses this element as source or target
     * based on the elementId, then returns the perpendicular approach coordinate.
     */
    private int getUnifiedApproachCoordinate(int connectionIndex, String elementId,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces) {
        List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(connectionIndex);
        RoutingPipeline.ConnectionEndpoints conn = connections.get(connectionIndex);

        boolean isSource = elementId.equals(conn.source().id());
        Face face = isSource ? sourceFaces[connectionIndex] : targetFaces[connectionIndex];

        if (isSource) {
            if (!bendpoints.isEmpty()) {
                AbsoluteBendpointDto first = bendpoints.get(0);
                return (face == Face.TOP || face == Face.BOTTOM) ? first.x() : first.y();
            }
            return (face == Face.TOP || face == Face.BOTTOM)
                    ? conn.target().centerX() : conn.target().centerY();
        } else {
            if (!bendpoints.isEmpty()) {
                AbsoluteBendpointDto last = bendpoints.get(bendpoints.size() - 1);
                return (face == Face.TOP || face == Face.BOTTOM) ? last.x() : last.y();
            }
            return (face == Face.TOP || face == Face.BOTTOM)
                    ? conn.source().centerX() : conn.source().centerY();
        }
    }

    // =========================================================================
    // Phase 1.1: Hub port distribution
    // =========================================================================

    /**
     * Redistributes connections on overloaded faces of hub elements to adjacent faces.
     * Only elements with {@code hubThreshold} or more total connections participate.
     * For each overloaded face (>60% of element's connections), excess connections
     * are moved to adjacent faces based on their approach angle quadrant.
     * Tracks dynamic face counts to prevent target faces from becoming overloaded.
     */
    private void redistributeHubFaces(
            List<String> connectionIds,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces) {

        // Count connections per element (both as source and target)
        Map<String, List<int[]>> elementConnections = new LinkedHashMap<>(); // hubs in view order, not by id hash
        // Each int[] = {connectionIndex, 0=source/1=target}

        for (int i = 0; i < connectionIds.size(); i++) {
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);
            elementConnections.computeIfAbsent(conn.source().id(), k -> new ArrayList<>())
                    .add(new int[]{i, 0});
            elementConnections.computeIfAbsent(conn.target().id(), k -> new ArrayList<>())
                    .add(new int[]{i, 1});
        }

        // Build element lookup map (avoids O(N) scan per hub element)
        Map<String, RoutingRect> elementLookup = new HashMap<>();
        for (RoutingPipeline.ConnectionEndpoints conn : connections) {
            elementLookup.putIfAbsent(conn.source().id(), conn.source());
            elementLookup.putIfAbsent(conn.target().id(), conn.target());
        }

        for (Map.Entry<String, List<int[]>> entry : elementConnections.entrySet()) {
            List<int[]> connRefs = entry.getValue();
            int totalConns = connRefs.size();

            if (totalConns < hubThreshold) {
                continue; // Not a hub element
            }

            // Count connections per face for this element
            Map<Face, List<int[]>> faceLoads = new HashMap<>();
            for (Face f : Face.values()) {
                faceLoads.put(f, new ArrayList<>());
            }

            for (int[] ref : connRefs) {
                int connIdx = ref[0];
                boolean isSource = ref[1] == 0;
                Face face = isSource ? sourceFaces[connIdx] : targetFaces[connIdx];
                faceLoads.get(face).add(ref);
            }

            // Track dynamic face counts for capacity checking
            Map<Face, Integer> dynamicCounts = new HashMap<>();
            for (Face f : Face.values()) {
                dynamicCounts.put(f, faceLoads.get(f).size());
            }

            // Count active faces (faces with at least one connection)
            int activeFaces = 0;
            for (List<int[]> fl : faceLoads.values()) {
                if (!fl.isEmpty()) activeFaces++;
            }
            if (activeFaces < 2) {
                // Only one face used — need at least 2 to redistribute
                activeFaces = 2;
            }

            int maxPerFace = (int) Math.ceil((double) totalConns / activeFaces);

            String elementId = entry.getKey();
            RoutingRect element = elementLookup.get(elementId);
            if (element == null) continue;

            // Check each face for overload
            for (Face face : Face.values()) {
                List<int[]> faceConns = faceLoads.get(face);
                if (faceConns.size() <= maxPerFace) continue;
                if ((double) faceConns.size() / totalConns <= MAX_FACE_LOAD_RATIO) continue;

                int excess = faceConns.size() - maxPerFace;
                if (excess <= 0) continue;

                // Sort by distance from face midpoint (farthest first = best candidates to move)
                sortByDistanceFromFaceMidpoint(faceConns, face, element,
                        bendpointLists, connections, sourceFaces, targetFaces);

                // Redistribute the farthest connections to adjacent faces
                int alternateCounter = 0;
                for (int m = 0; m < excess && m < faceConns.size(); m++) {
                    int[] ref = faceConns.get(m);
                    int connIdx = ref[0];
                    boolean isSource = ref[1] == 0;

                    Face newFace = selectAdjacentFace(face, connIdx, isSource,
                            bendpointLists, connections, alternateCounter);

                    if (newFace == face) continue; // No suitable adjacent face

                    // Check target face capacity before redistribution
                    if (dynamicCounts.get(newFace) >= maxPerFace) continue;

                    // Try redirect with obstacle check — skip if blocked
                    boolean redirected = insertRedirectBendpoint(connIdx, isSource, face, newFace,
                            element, bendpointLists, connections);

                    if (!redirected) continue;

                    // Apply reassignment
                    if (isSource) {
                        sourceFaces[connIdx] = newFace;
                    } else {
                        targetFaces[connIdx] = newFace;
                    }

                    // Update dynamic counts
                    dynamicCounts.merge(face, -1, Integer::sum);
                    dynamicCounts.merge(newFace, 1, Integer::sum);

                    logger.debug("Hub redistribution: conn {} moved from {} to {} on element {}",
                            connectionIds.get(connIdx), face, newFace, CallerText.logged(elementId));

                    alternateCounter++;
                }
            }
        }
    }

    /**
     * Corrects terminal approach direction when it contradicts the natural source-to-target
     * alignment. When elements are aligned on one axis (dominant axis offset > 1.2x
     * minor axis offset), the approach should use the dominant axis direction.
     * Relaxed the threshold from 2:1 to 1.2:1 to handle diagonal-gap cases.
     *
     * <p>For example, if source is nearly directly above target (large dy, small dx),
     * the target should be entered from TOP, not from LEFT/RIGHT — even if the A* path's
     * last bendpoint happens to approach from the side.
     *
     * <p>Hub elements (≥hubThreshold connections) are skipped for weak alignments (1.2:1 to 2:1)
     * to preserve hub redistribution. For strong alignments (2:1+), hubs are still corrected
     * because the wrong face is visually jarring at high ratios.
     *
     * @param connectionIds  connection IDs for logging
     * @param connections    connection endpoints
     * @param sourceFaces    source face array (modified in place)
     * @param targetFaces    target face array (modified in place)
     */
    void correctApproachDirection(
            List<String> connectionIds,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces) {
        correctApproachDirection(connectionIds, connections, sourceFaces, targetFaces, false);
    }

    /**
     * @param strongHubOnly when true, only correct hub elements with strong alignment (2:1+).
     *                      Used by Phase 1.4 to re-apply hub corrections that self-pass-through validation falsely reverted.
     *                      Non-hub corrections reverted by self-pass-through validation are kept because its pass-through
     *                      detection is accurate for non-hub paths.
     */
    void correctApproachDirection(
            List<String> connectionIds,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces, boolean strongHubOnly) {

        // Count connections per element to identify hubs
        Map<String, Integer> elementConnectionCounts = new HashMap<>();
        for (RoutingPipeline.ConnectionEndpoints conn : connections) {
            elementConnectionCounts.merge(conn.source().id(), 1, Integer::sum);
            elementConnectionCounts.merge(conn.target().id(), 1, Integer::sum);
        }

        int corrections = 0;
        for (int i = 0; i < connections.size(); i++) {
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);
            RoutingRect source = conn.source();
            RoutingRect target = conn.target();

            int dx = Math.abs(target.centerX() - source.centerX());
            int dy = Math.abs(target.centerY() - source.centerY());

            // Skip if not aligned on one axis (need 6:5 = 1.2:1 ratio minimum)
            // Relaxed from 2:1 to catch diagonal-gap cases where one axis
            // dominates by 20%+ but the old threshold skipped correction entirely
            if (5 * dy <= 6 * dx && 5 * dx <= 6 * dy) {
                continue;
            }

            // Note: "nearlyVertical" includes the diagonal-gap range (1.2:1+), not just the 2:1+ range
            boolean nearlyVertical = 5 * dy > 6 * dx;
            // Distinguish diagonal-gap corrections (1.2:1 to 2:1) from strong corrections (2:1+)
            boolean strongAlignment = nearlyVertical ? dy > 2 * dx : dx > 2 * dy;

            // Phase 1.4 only re-corrects strong-alignment hub connections
            if (strongHubOnly && !strongAlignment) {
                continue;
            }

            String logPrefix = strongAlignment ? "strong-alignment" : "diagonal-gap";

            // Correct target face if it contradicts natural alignment
            // Hubs skipped for weak alignments (1.2:1-2:1); corrected for strong (2:1+)
            // Phase 1.4 (strongHubOnly): only re-corrects hub targets with strong alignment
            boolean targetIsHub = elementConnectionCounts.getOrDefault(target.id(), 0) >= hubThreshold;
            boolean shouldCorrectTarget = strongHubOnly
                    ? (targetIsHub && strongAlignment)
                    : (!targetIsHub || strongAlignment);
            if (shouldCorrectTarget) {
                Face naturalTargetFace = getNaturalFace(nearlyVertical, source, target, false);
                if (targetFaces[i] != naturalTargetFace
                        && contradicts(targetFaces[i], nearlyVertical)) {
                    logger.debug("{} correction: conn {} target face {} → {} (natural alignment{})",
                            logPrefix, connectionIds.get(i), targetFaces[i], naturalTargetFace,
                            targetIsHub ? ", hub override" : "");
                    targetFaces[i] = naturalTargetFace;
                    corrections++;
                }
            }

            // Correct source face if it contradicts natural alignment
            // Phase 1.4 (strongHubOnly): only re-corrects hub sources with strong alignment
            boolean sourceIsHub = elementConnectionCounts.getOrDefault(source.id(), 0) >= hubThreshold;
            boolean shouldCorrectSource = strongHubOnly
                    ? (sourceIsHub && strongAlignment)
                    : (!sourceIsHub || strongAlignment);
            if (shouldCorrectSource) {
                Face naturalSourceFace = getNaturalFace(nearlyVertical, source, target, true);
                if (sourceFaces[i] != naturalSourceFace
                        && contradicts(sourceFaces[i], nearlyVertical)) {
                    logger.debug("{} correction: conn {} source face {} → {} (natural alignment{})",
                            logPrefix, connectionIds.get(i), sourceFaces[i], naturalSourceFace,
                            sourceIsHub ? ", hub override" : "");
                    sourceFaces[i] = naturalSourceFace;
                    corrections++;
                }
            }
        }

        if (corrections > 0) {
            logger.info("Corrected {} approach direction(s) to natural alignment{}", corrections,
                    strongHubOnly ? " (hub-only re-pass)" : "");
        }
    }

    /**
     * Returns the natural face for an element given the source-to-target alignment.
     *
     * @param nearlyVertical true if elements are nearly vertically aligned
     * @param source         source element
     * @param target         target element
     * @param isSource       true if computing face for source element, false for target
     * @return the natural face for the alignment direction
     */
    private static Face getNaturalFace(boolean nearlyVertical, RoutingRect source,
            RoutingRect target, boolean isSource) {
        if (nearlyVertical) {
            // Source above target → source exits BOTTOM, target enters TOP
            // Source below target → source exits TOP, target enters BOTTOM
            boolean sourceAbove = source.centerY() < target.centerY();
            if (isSource) {
                return sourceAbove ? Face.BOTTOM : Face.TOP;
            } else {
                return sourceAbove ? Face.TOP : Face.BOTTOM;
            }
        } else {
            // Nearly horizontal: source left of target → source exits RIGHT, target enters LEFT
            boolean sourceLeft = source.centerX() < target.centerX();
            if (isSource) {
                return sourceLeft ? Face.RIGHT : Face.LEFT;
            } else {
                return sourceLeft ? Face.LEFT : Face.RIGHT;
            }
        }
    }

    /**
     * Checks if the current face contradicts the natural alignment axis.
     * A vertical alignment is contradicted by LEFT/RIGHT faces.
     * A horizontal alignment is contradicted by TOP/BOTTOM faces.
     */
    private static boolean contradicts(Face face, boolean nearlyVertical) {
        if (nearlyVertical) {
            return face == Face.LEFT || face == Face.RIGHT;
        } else {
            return face == Face.TOP || face == Face.BOTTOM;
        }
    }

    // =========================================================================
    // Phase 1.3: Self-element pass-through face validation
    // =========================================================================

    /** Inset distance for self-element pass-through detection (matches RoutingPipeline and assessor). */
    static final int SELF_ELEMENT_INSET = 5;

    /**
     * Validates assigned faces for self-element pass-throughs and reassigns faces when needed.
     * Runs after Phase 1.2 (natural approach direction) and before Phase 1.5 (unified face groups).
     *
     * <p>For each connection, builds a trial full path with the current face assignments and checks
     * if the path clips through its own source or target element. If a pass-through is detected,
     * tries alternative faces in angular proximity order (nearest angle to other element first).
     * If no clean alternative exists, keeps the original face (Phase B in RoutingPipeline catches it).
     */
    void validateFacesForSelfPassThrough(
            List<String> connectionIds,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces) {

        int corrections = 0;

        for (int i = 0; i < connectionIds.size(); i++) {
            List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(i);
            RoutingPipeline.ConnectionEndpoints conn = connections.get(i);
            RoutingRect source = conn.source();
            RoutingRect target = conn.target();

            // Check and fix source face
            if (hasSelfPassThrough(bendpoints, source, target, sourceFaces[i], targetFaces[i], true)) {
                Face newFace = findCleanAlternativeFace(bendpoints, source, target,
                        sourceFaces[i], targetFaces[i], true);
                if (newFace != null) {
                    logger.debug("Self-pass-through elimination (phase A): conn {} source face {} → {}",
                            connectionIds.get(i), sourceFaces[i], newFace);
                    sourceFaces[i] = newFace;
                    corrections++;
                }
            }

            // Check and fix target face (using potentially updated source face)
            if (hasSelfPassThrough(bendpoints, source, target, sourceFaces[i], targetFaces[i], false)) {
                Face newFace = findCleanAlternativeFace(bendpoints, source, target,
                        sourceFaces[i], targetFaces[i], false);
                if (newFace != null) {
                    logger.debug("Self-pass-through elimination (phase A): conn {} target face {} → {}",
                            connectionIds.get(i), targetFaces[i], newFace);
                    targetFaces[i] = newFace;
                    corrections++;
                }
            }
        }

        if (corrections > 0) {
            logger.info("Self-pass-through elimination (phase A): corrected {} face(s) to avoid self-element pass-throughs", corrections);
        }
    }

    /**
     * Checks if a trial path with the given faces would cause a self-element pass-through.
     *
     * @param bendpoints  intermediate bendpoints (no terminal BPs yet)
     * @param source      source element rectangle
     * @param target      target element rectangle
     * @param sourceFace  current source face assignment
     * @param targetFace  current target face assignment
     * @param checkSource true to check source element, false for target
     * @return true if a self-element pass-through is detected
     */
    boolean hasSelfPassThrough(List<AbsoluteBendpointDto> bendpoints,
            RoutingRect source, RoutingRect target,
            Face sourceFace, Face targetFace, boolean checkSource) {

        List<int[]> fullPath = buildTrialPath(bendpoints, source, target, sourceFace, targetFace);
        if (fullPath.size() < 3) return false;

        RoutingRect element = checkSource ? source : target;
        int ix = element.x() + SELF_ELEMENT_INSET;
        int iy = element.y() + SELF_ELEMENT_INSET;
        int iw = element.width() - 2 * SELF_ELEMENT_INSET;
        int ih = element.height() - 2 * SELF_ELEMENT_INSET;
        if (iw <= 0 || ih <= 0) return false;

        // Skip first segment for source (sourceCenter→sourceTerminal naturally crosses source)
        // Skip last segment for target (targetTerminal→targetCenter naturally crosses target)
        int start = checkSource ? 1 : 0;
        int end = checkSource ? fullPath.size() - 1 : fullPath.size() - 2;

        for (int s = start; s < end; s++) {
            int[] a = fullPath.get(s);
            int[] b = fullPath.get(s + 1);
            if (lineSegmentIntersectsRect(a[0], a[1], b[0], b[1], ix, iy, iw, ih)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds a trial full path with current face assignments for pass-through checking.
     * Path: [sourceCenter, sourceTerminalBP, ...intermediates..., targetTerminalBP, targetCenter]
     *
     * <p>Trial terminal BPs use face midpoints (index=0, total=1) since the actual
     * distribution across shared faces happens later in Phase 3.
     */
    private List<int[]> buildTrialPath(List<AbsoluteBendpointDto> bendpoints,
            RoutingRect source, RoutingRect target,
            Face sourceFace, Face targetFace) {
        int[] sourceTerminal = computeAttachmentPoint(source, sourceFace, 0, 1);
        int[] targetTerminal = computeAttachmentPoint(target, targetFace, 0, 1);

        List<int[]> path = new ArrayList<>();
        path.add(new int[]{source.centerX(), source.centerY()});
        path.add(sourceTerminal);
        for (AbsoluteBendpointDto bp : bendpoints) {
            path.add(new int[]{bp.x(), bp.y()});
        }
        path.add(targetTerminal);
        path.add(new int[]{target.centerX(), target.centerY()});
        return path;
    }

    /**
     * Finds an alternative face that eliminates a self-element pass-through.
     * Tries faces in angular proximity order (nearest angle to other element first),
     * consistent with {@link RoutingPipeline#calculateAlternativeEdgePorts}.
     *
     * @return the clean alternative face, or null if no alternative eliminates the pass-through
     */
    private Face findCleanAlternativeFace(List<AbsoluteBendpointDto> bendpoints,
            RoutingRect source, RoutingRect target,
            Face currentSourceFace, Face currentTargetFace, boolean fixSource) {

        RoutingRect element = fixSource ? source : target;
        RoutingRect other = fixSource ? target : source;
        Face currentFace = fixSource ? currentSourceFace : currentTargetFace;

        Face[] alternatives = getAlternativeFacesInAngularOrder(element, other, currentFace);

        for (Face candidateFace : alternatives) {
            Face trialSourceFace = fixSource ? candidateFace : currentSourceFace;
            Face trialTargetFace = fixSource ? currentTargetFace : candidateFace;

            if (!hasSelfPassThrough(bendpoints, source, target,
                    trialSourceFace, trialTargetFace, fixSource)) {
                return candidateFace;
            }
        }

        return null; // No clean alternative — Phase B will handle it
    }

    /**
     * Returns alternative faces sorted by angular proximity to the other element.
     * Same ordering logic as {@link RoutingPipeline#calculateAlternativeEdgePorts}:
     * computes angle from element center to other element center, then sorts faces
     * by angular distance from that target angle (nearest first).
     */
    Face[] getAlternativeFacesInAngularOrder(RoutingRect element, RoutingRect other, Face currentFace) {
        int ecx = element.centerX(), ecy = element.centerY();
        int ocx = other.centerX(), ocy = other.centerY();
        double targetAngle = Math.atan2(ocy - ecy, ocx - ecx);

        record FaceWithAngle(Face face, double angleDist) {}
        List<FaceWithAngle> alternatives = new ArrayList<>();

        for (Face f : Face.values()) {
            if (f == currentFace) continue;
            double faceAngle = getFaceAngle(f);
            double diff = Math.abs(faceAngle - targetAngle);
            if (diff > Math.PI) diff = 2 * Math.PI - diff;
            alternatives.add(new FaceWithAngle(f, diff));
        }

        alternatives.sort((a, b) -> Double.compare(a.angleDist(), b.angleDist()));

        Face[] result = new Face[alternatives.size()];
        for (int i = 0; i < alternatives.size(); i++) {
            result[i] = alternatives.get(i).face();
        }
        return result;
    }

    /**
     * Returns the representative angle for a face direction (from element center outward).
     */
    static double getFaceAngle(Face face) {
        switch (face) {
            case RIGHT:  return 0;
            case BOTTOM: return Math.PI / 2;
            case LEFT:   return Math.PI;
            case TOP:    return -Math.PI / 2;
            default:     return 0;
        }
    }

    /**
     * Selects the best adjacent face for redistribution based on the connection's
     * approach angle quadrant. Only 90-degree adjacent faces are considered
     * (never opposite faces — no 180-degree redirects). When the approach is
     * exactly centered (dx==0 or dy==0), alternates between the two adjacent faces.
     */
    private Face selectAdjacentFace(Face currentFace, int connIdx, boolean isSource,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            int alternateCounter) {

        RoutingPipeline.ConnectionEndpoints conn = connections.get(connIdx);
        RoutingRect element = isSource ? conn.source() : conn.target();
        List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(connIdx);

        // Get the approach point (first BP for source, last BP for target)
        int approachX, approachY;
        if (isSource) {
            if (!bendpoints.isEmpty()) {
                approachX = bendpoints.get(0).x();
                approachY = bendpoints.get(0).y();
            } else {
                RoutingRect other = conn.target();
                approachX = other.centerX();
                approachY = other.centerY();
            }
        } else {
            if (!bendpoints.isEmpty()) {
                AbsoluteBendpointDto last = bendpoints.get(bendpoints.size() - 1);
                approachX = last.x();
                approachY = last.y();
            } else {
                RoutingRect other = conn.source();
                approachX = other.centerX();
                approachY = other.centerY();
            }
        }

        int cx = element.centerX();
        int cy = element.centerY();
        int dx = approachX - cx;
        int dy = approachY - cy;

        switch (currentFace) {
            case BOTTOM:
                return dx < 0 ? Face.LEFT : (dx > 0 ? Face.RIGHT :
                        (alternateCounter % 2 == 0 ? Face.LEFT : Face.RIGHT));
            case TOP:
                return dx < 0 ? Face.LEFT : (dx > 0 ? Face.RIGHT :
                        (alternateCounter % 2 == 0 ? Face.LEFT : Face.RIGHT));
            case LEFT:
                return dy < 0 ? Face.TOP : (dy > 0 ? Face.BOTTOM :
                        (alternateCounter % 2 == 0 ? Face.TOP : Face.BOTTOM));
            case RIGHT:
                return dy < 0 ? Face.TOP : (dy > 0 ? Face.BOTTOM :
                        (alternateCounter % 2 == 0 ? Face.TOP : Face.BOTTOM));
            default:
                return currentFace;
        }
    }

    /**
     * Sorts connection references by distance from the face midpoint (farthest first).
     * Connections farthest from the midpoint are the best candidates for redistribution
     * because they are the least "natural" fit for the current face.
     */
    private void sortByDistanceFromFaceMidpoint(List<int[]> faceConns, Face face,
            RoutingRect element,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections,
            Face[] sourceFaces, Face[] targetFaces) {

        int midX = element.centerX();
        int midY = element.centerY();

        faceConns.sort((a, b) -> {
            int distA = getApproachDistance(a, face, midX, midY, bendpointLists, connections);
            int distB = getApproachDistance(b, face, midX, midY, bendpointLists, connections);
            return Integer.compare(distB, distA); // Farthest first
        });
    }

    /**
     * Gets the distance of a connection's approach point from the face midpoint along the face axis.
     */
    private int getApproachDistance(int[] ref, Face face, int midX, int midY,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections) {

        int connIdx = ref[0];
        boolean isSource = ref[1] == 0;
        List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(connIdx);
        RoutingPipeline.ConnectionEndpoints conn = connections.get(connIdx);

        int approachCoord;
        if (face == Face.TOP || face == Face.BOTTOM) {
            // Perpendicular to vertical faces = X coordinate
            if (isSource && !bendpoints.isEmpty()) {
                approachCoord = bendpoints.get(0).x();
            } else if (!isSource && !bendpoints.isEmpty()) {
                approachCoord = bendpoints.get(bendpoints.size() - 1).x();
            } else {
                RoutingRect other = isSource ? conn.target() : conn.source();
                approachCoord = other.centerX();
            }
            return Math.abs(approachCoord - midX);
        } else {
            // Perpendicular to horizontal faces = Y coordinate
            if (isSource && !bendpoints.isEmpty()) {
                approachCoord = bendpoints.get(0).y();
            } else if (!isSource && !bendpoints.isEmpty()) {
                approachCoord = bendpoints.get(bendpoints.size() - 1).y();
            } else {
                RoutingRect other = isSource ? conn.target() : conn.source();
                approachCoord = other.centerY();
            }
            return Math.abs(approachCoord - midY);
        }
    }

    /**
     * Inserts a redirect bendpoint when a connection is redistributed to an adjacent face.
     * Creates an L-shaped approach: the connection continues on its original approach path,
     * then turns 90 degrees to enter the new face perpendicularly.
     * Checks obstacle intersection before inserting — returns false if blocked.
     *
     * @return true if the redirect was inserted, false if an obstacle blocks the redirect segment
     */
    private boolean insertRedirectBendpoint(int connIdx, boolean isSource,
            Face originalFace, Face newFace, RoutingRect element,
            List<List<AbsoluteBendpointDto>> bendpointLists,
            List<RoutingPipeline.ConnectionEndpoints> connections) {

        List<AbsoluteBendpointDto> bendpoints = bendpointLists.get(connIdx);
        if (bendpoints.isEmpty()) return true;

        List<RoutingRect> obstacles = connections.get(connIdx).obstacles();

        int redirectX, redirectY;

        if (isSource) {
            // Source side: redirect is near the first intermediate bendpoint
            AbsoluteBendpointDto firstBp = bendpoints.get(0);

            if (newFace == Face.LEFT || newFace == Face.RIGHT) {
                // Redirecting to a vertical face — redirect X is outside that face
                redirectX = (newFace == Face.RIGHT)
                        ? element.x() + element.width() + REDIRECT_MARGIN
                        : element.x() - REDIRECT_MARGIN;
                redirectY = firstBp.y();
            } else {
                // Redirecting to a horizontal face — redirect Y is outside that face
                redirectX = firstBp.x();
                redirectY = (newFace == Face.BOTTOM)
                        ? element.y() + element.height() + REDIRECT_MARGIN
                        : element.y() - REDIRECT_MARGIN;
            }

            // Check redirect segment against obstacles
            for (RoutingRect obs : obstacles) {
                if (lineSegmentIntersectsRect(
                        firstBp.x(), firstBp.y(), redirectX, redirectY,
                        obs.x(), obs.y(), obs.width(), obs.height())) {
                    logger.debug("Redirect blocked by obstacle at ({},{}) for conn {}",
                            obs.x(), obs.y(), connIdx);
                    return false;
                }
            }

            bendpoints.add(0, new AbsoluteBendpointDto(redirectX, redirectY));
        } else {
            // Target side: redirect is near the last intermediate bendpoint
            AbsoluteBendpointDto lastBp = bendpoints.get(bendpoints.size() - 1);

            if (newFace == Face.LEFT || newFace == Face.RIGHT) {
                redirectX = (newFace == Face.RIGHT)
                        ? element.x() + element.width() + REDIRECT_MARGIN
                        : element.x() - REDIRECT_MARGIN;
                redirectY = lastBp.y();
            } else {
                redirectX = lastBp.x();
                redirectY = (newFace == Face.BOTTOM)
                        ? element.y() + element.height() + REDIRECT_MARGIN
                        : element.y() - REDIRECT_MARGIN;
            }

            // Check redirect segment against obstacles
            for (RoutingRect obs : obstacles) {
                if (lineSegmentIntersectsRect(
                        lastBp.x(), lastBp.y(), redirectX, redirectY,
                        obs.x(), obs.y(), obs.width(), obs.height())) {
                    logger.debug("Redirect blocked by obstacle at ({},{}) for conn {}",
                            obs.x(), obs.y(), connIdx);
                    return false;
                }
            }

            bendpoints.add(new AbsoluteBendpointDto(redirectX, redirectY));
        }
        return true;
    }

}

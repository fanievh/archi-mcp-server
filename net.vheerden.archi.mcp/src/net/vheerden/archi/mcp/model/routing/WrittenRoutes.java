package net.vheerden.archi.mcp.model.routing;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.model.RoutingRect;
import net.vheerden.archi.mcp.response.dto.AbsoluteBendpointDto;

/**
 * Turns the chosen routing attempt into what is written to the view. A caller that forces its routes also gets
 * those that failed validation, so {@link OwnEndClearancePass} and {@link OverhangClearancePass} run on all of them
 * here. Where they move a line, the attempt's labels were placed on a line that is no longer there, and they are
 * placed again.
 */
public final class WrittenRoutes {

    private WrittenRoutes() {
    }

    /**
     * @param force             the routes that failed validation are written too
     * @param offsetWritableIds the connections whose label offset is written
     * @return {@code attempt} with the routes to write as its {@code routed}, and the labels and the egress
     *         outcome that belong to them
     */
    public static RoutingResult of(RoutingResult attempt, boolean force,
            List<RoutingPipeline.ConnectionEndpoints> connections, List<RoutingRect> obstacles,
            Map<String, Set<String>> labelExcludeSets, Set<String> offsetWritableIds) {
        Map<String, List<AbsoluteBendpointDto>> routes = new LinkedHashMap<>(attempt.routed());
        if (force) {
            routes.putAll(attempt.violatedRoutes());
        }
        routes.replaceAll((id, path) -> new ArrayList<>(path)); // the passes change them in place
        Set<String> moved = OwnEndClearancePass.run(connections, routes);
        moved.addAll(OverhangClearancePass.run(connections, routes));
        EgressOutcome egress = attempt.egress().judgedOn(connections, routes);
        if (moved.isEmpty()) {
            return new RoutingResult(routes, attempt.failed(), attempt.recommendations(), attempt.violatedRoutes(),
                    attempt.labelsOptimized(), attempt.optimalPositions(), attempt.straightLineCrossings(),
                    attempt.egressRolledBack(), attempt.unresolvableLabels(), egress, attempt.labelOffsets());
        }
        // A route that is not written still takes part, as it does when the attempt places its labels.
        List<List<AbsoluteBendpointDto>> paths = new ArrayList<>();
        for (RoutingPipeline.ConnectionEndpoints connection : connections) {
            String id = connection.connectionId();
            paths.add(routes.getOrDefault(id, attempt.violatedRoutes().getOrDefault(id, List.of())));
        }
        LabelPositionOptimizer.LabelOptimizationResult labels = new LabelPositionOptimizer().optimizeWithResidual(
                connections, paths, obstacles, labelExcludeSets, offsetWritableIds);
        // Each pass moves a line only to where it meets no element, so a moved one no longer violates anything.
        List<FailedConnection> failed = attempt.failed().stream()
                .filter(f -> !moved.contains(f.connectionId())).toList();
        return new RoutingResult(routes, failed, failed.isEmpty() ? List.of() : attempt.recommendations(),
                attempt.violatedRoutes(), labels.changedPositions().size(), labels.changedPositions(),
                attempt.straightLineCrossings(), attempt.egressRolledBack(), labels.unresolvableLabels(), egress,
                labels.offsets());
    }
}

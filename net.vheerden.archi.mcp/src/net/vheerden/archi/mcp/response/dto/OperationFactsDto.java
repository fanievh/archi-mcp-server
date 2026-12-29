package net.vheerden.archi.mcp.response.dto;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * What one {@code bulk-mutate} operation took off the model with it, or holds, under the names its
 * standalone tool uses. A field the operation has nothing to say about is null and stays off the row.
 *
 * <p>All but {@code childViewObjectIds} describe something that is gone, so no later read can recover
 * them: a shortened reply keeps them.</p>
 *
 * @param elementsRemoved             {@code clear-view}: the top-level view objects it removed
 * @param connectionsRemoved          {@code clear-view}: the connections it removed
 * @param nonArchimateObjectsRemoved  {@code clear-view}: how many of the objects show no element
 * @param cascadeRemovedViewObjectIds {@code remove-from-view}: what was nested in the removed object
 * @param cascadeRemovedConnectionIds {@code remove-from-view}: the connections that went with it
 * @param clearedFromConcepts         {@code delete-specialization}: the concepts that lost it
 * @param childViewObjectIds          {@code add-group-to-view}: what the group holds
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OperationFactsDto(
        Integer elementsRemoved,
        Integer connectionsRemoved,
        Integer nonArchimateObjectsRemoved,
        List<String> cascadeRemovedViewObjectIds,
        List<String> cascadeRemovedConnectionIds,
        Integer clearedFromConcepts,
        List<String> childViewObjectIds) {

    /** What clearing a view removed. */
    public static OperationFactsDto cleared(int elements, int connections, int nonArchimateObjects) {
        return new OperationFactsDto(elements, connections, nonArchimateObjects, null, null, null, null);
    }

    /** What went with a removed object. A list with nothing in it is left out, as the standalone reply does. */
    public static OperationFactsDto cascaded(List<String> viewObjectIds, List<String> connectionIds) {
        return new OperationFactsDto(null, null, null,
                viewObjectIds == null || viewObjectIds.isEmpty() ? null : List.copyOf(viewObjectIds),
                connectionIds == null || connectionIds.isEmpty() ? null : List.copyOf(connectionIds), null, null);
    }

    /** How many concepts lost a deleted specialization. */
    public static OperationFactsDto clearedFrom(int concepts) {
        return new OperationFactsDto(null, null, null, null, null, concepts, null);
    }

    /** What a group holds; present though empty, as the standalone reply has it. */
    public static OperationFactsDto holding(List<String> viewObjectIds) {
        return new OperationFactsDto(null, null, null, null, null, null, List.copyOf(viewObjectIds));
    }

    /** The fields a row carries, by name; a null one is not among them. */
    public Map<String, Object> fields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("elementsRemoved", elementsRemoved);
        fields.put("connectionsRemoved", connectionsRemoved);
        fields.put("nonArchimateObjectsRemoved", nonArchimateObjectsRemoved);
        fields.put("cascadeRemovedViewObjectIds", cascadeRemovedViewObjectIds);
        fields.put("cascadeRemovedConnectionIds", cascadeRemovedConnectionIds);
        fields.put("clearedFromConcepts", clearedFromConcepts);
        fields.put("childViewObjectIds", childViewObjectIds);
        fields.values().removeIf(java.util.Objects::isNull);
        return fields;
    }
}

package net.vheerden.archi.mcp.response.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Data Transfer Object for the result of a remove-from-view operation.
 *
 * <p>Contains the ID and type of the removed object or connection, and what the removal took with
 * it, one field per kind: {@code cascadeRemovedViewObjectIds} lists every view object nested inside
 * the removed one, and {@code cascadeRemovedConnectionIds} every connection the removal took. The
 * type is {@code viewObject}, {@code group}, {@code note}, {@code viewReference}, {@code image},
 * {@code viewConnection}, {@code connection} (not an ArchiMate one), or the Archi type name of any
 * other view object. A list is omitted from JSON when nothing of its kind cascaded (NON_NULL).</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RemoveFromViewResultDto(
    String removedObjectId,
    String removedObjectType,
    List<String> cascadeRemovedConnectionIds,
    List<String> cascadeRemovedViewObjectIds
) {
    public RemoveFromViewResultDto(String removedObjectId, String removedObjectType,
            List<String> cascadeRemovedConnectionIds) {
        this(removedObjectId, removedObjectType, cascadeRemovedConnectionIds, null);
    }

    /** How many view objects nested in the removed one went with it. */
    @JsonIgnore
    public int cascadeViewObjectCount() {
        return cascadeRemovedViewObjectIds == null ? 0 : cascadeRemovedViewObjectIds.size();
    }

    /** How many connections the removal took. */
    @JsonIgnore
    public int cascadeConnectionCount() {
        return cascadeRemovedConnectionIds == null ? 0 : cascadeRemovedConnectionIds.size();
    }

    /**
     * What went with the removed object, counted per kind ({@code "2 view objects and 3
     * attached connections"}), or an empty string when nothing did.
     */
    @JsonIgnore
    public String cascadeCounts() {
        int objects = cascadeViewObjectCount();
        int connections = cascadeConnectionCount();
        String objectText = objects == 0 ? "" : objects + " view object" + (objects == 1 ? "" : "s");
        String connectionText = connections == 0 ? ""
                : connections + " attached connection" + (connections == 1 ? "" : "s");
        if (objectText.isEmpty() || connectionText.isEmpty()) {
            return objectText + connectionText;
        }
        return objectText + " and " + connectionText;
    }
}

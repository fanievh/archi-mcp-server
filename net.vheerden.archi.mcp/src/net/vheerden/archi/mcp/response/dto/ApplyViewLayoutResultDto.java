package net.vheerden.archi.mcp.response.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Result DTO for the apply-positions compound operation.
 *
 * @param structuredWarnings one {@link StructuredWarningCodes#NOTE_HEIGHT_TOO_SMALL} per note whose given
 *                           height cuts its text; omitted when empty
 * @param movedObjects       every view object the call placed or re-sized, a group it re-fitted around
 *                           them included, at the rectangle it lands at; omitted when empty
 */
public record ApplyViewLayoutResultDto(
    String viewId,
    int positionsUpdated,
    int connectionsUpdated,
    int totalOperations,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) List<StructuredWarningDto> structuredWarnings,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) List<MovedViewObjectDto> movedObjects) {

    public ApplyViewLayoutResultDto {
        structuredWarnings = structuredWarnings != null ? List.copyOf(structuredWarnings) : List.of();
        movedObjects = movedObjects != null ? List.copyOf(movedObjects) : List.of();
    }

    /** A result that names no moved object. */
    public ApplyViewLayoutResultDto(String viewId, int positionsUpdated, int connectionsUpdated,
            int totalOperations, List<StructuredWarningDto> structuredWarnings) {
        this(viewId, positionsUpdated, connectionsUpdated, totalOperations, structuredWarnings, List.of());
    }

    /** A result without warnings. */
    public ApplyViewLayoutResultDto(String viewId, int positionsUpdated, int connectionsUpdated,
            int totalOperations) {
        this(viewId, positionsUpdated, connectionsUpdated, totalOperations, List.of());
    }
}

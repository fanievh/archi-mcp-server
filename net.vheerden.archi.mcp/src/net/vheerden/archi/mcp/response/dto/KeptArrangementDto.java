package net.vheerden.archi.mcp.response.dto;

/**
 * A container whose children a grouped layout left in the row or column they stood in.
 *
 * @param viewObjectId the container on the view
 * @param name         its name
 * @param arrangement  {@code "row"} or {@code "column"}
 */
public record KeptArrangementDto(String viewObjectId, String name, String arrangement) {}

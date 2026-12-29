package net.vheerden.archi.mcp.response.dto;

/**
 * A note an operation fitted again to the text Archi draws in it, and the height it was given.
 *
 * @param viewObjectId the note
 * @param height       the note's height once the operation has run
 */
public record RefittedNoteDto(String viewObjectId, int height) {
}

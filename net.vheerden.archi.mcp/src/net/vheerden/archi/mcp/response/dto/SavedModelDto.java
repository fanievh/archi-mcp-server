package net.vheerden.archi.mcp.response.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A model as {@code save-model} left it, read back after the write.
 *
 * @param id         the model id
 * @param name       the model name
 * @param file       the file the model now has
 * @param fileSize   that file's size in bytes; absent when it could not be read
 * @param dirty      whether the model still holds unsaved changes
 * @param keptCopy   the server's copy of the version this save replaced; absent when none was due, because the
 *                   file is new or its last version was an agent's own save
 * @param keptImages the folder holding copies of the image files this save deleted; absent when it deleted none
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedModelDto(
    String id,
    String name,
    String file,
    Long fileSize,
    boolean dirty,
    String keptCopy,
    String keptImages
) {
}

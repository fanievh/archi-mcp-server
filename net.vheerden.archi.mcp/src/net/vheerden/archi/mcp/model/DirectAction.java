package net.vheerden.archi.mcp.model;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * Work that an approved card runs itself, instead of executing a command on a model's undo history: opening a
 * new model, or writing a model to its file. Neither is a change Archi can undo, so neither is dressed up as a
 * command.
 */
@FunctionalInterface
interface DirectAction {

    /**
     * Does the work, on the thread that approves the card.
     *
     * @return what the work produced, read back afterwards
     * @throws LeftTraces if the work failed and something it wrote may still be there
     * @throws ModelAccessException if the work was refused or failed with nothing written, so the card may wait
     *         for another approval
     */
    Object run();

    /** A failure after which the files or models are not as they were, so the card no longer describes them. */
    final class LeftTraces extends ModelAccessException {

        private static final long serialVersionUID = 1L;

        LeftTraces(String message, String suggestedCorrection, Throwable cause) {
            super(message, cause, ErrorCode.MUTATION_FAILED, null, suggestedCorrection, null);
        }
    }
}

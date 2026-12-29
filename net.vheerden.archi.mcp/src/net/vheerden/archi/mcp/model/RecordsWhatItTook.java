package net.vheerden.archi.mcp.model;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;

import net.vheerden.archi.mcp.response.dto.OperationFactsDto;

/**
 * A command that records, while it runs, what it takes off the model.
 *
 * <p>An operation of a bulk call is prepared before the ones ahead of it have run, so what it was
 * expected to take can already be gone, or be more than was there. What it took cannot be read from the
 * model afterwards either. Only the command, at the moment it runs, sees both.</p>
 */
interface RecordsWhatItTook {

    /** What the first run took, or null when the command has not run. */
    OperationFactsDto taken();

    /**
     * What the commands under one operation took, or null when none of them recorded anything. A forced
     * {@code delete-specialization} is several commands that each clear some of its concepts, so their
     * counts add up; every other operation has one recording command.
     */
    static OperationFactsDto of(Command command) {
        if (command instanceof RecordsWhatItTook recording) {
            return recording.taken();
        }
        OperationFactsDto found = null;
        if (command instanceof CompoundCommand compound) {
            for (Object child : compound.getCommands()) {
                OperationFactsDto taken = of((Command) child);
                found = found != null && taken != null && found.clearedFromConcepts() != null
                        && taken.clearedFromConcepts() != null
                        ? OperationFactsDto.clearedFrom(found.clearedFromConcepts() + taken.clearedFromConcepts())
                        : found == null ? taken : found;
            }
        }
        return found;
    }
}

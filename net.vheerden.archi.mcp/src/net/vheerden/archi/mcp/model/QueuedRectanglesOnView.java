package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.eclipse.gef.commands.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.AssessLayoutResultDto;

/**
 * Lets a spacing tool measure a view as the open batch will leave it: the rectangles the batch has queued are put
 * on the view while the tool looks for its steps, and taken off again before the steps are queued.
 *
 * <p>The tools try each step on the view and read the result from it, in many places: the current spacing, the
 * density, the hubs, the routes and the rating. With the queued rectangles in place, every one of those reads what
 * it would read had the batch been committed first. Nothing goes on the command stack.</p>
 *
 * <p>Outside a batch, and in one that queued no rectangle, it does nothing.</p>
 */
final class QueuedRectanglesOnView implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(QueuedRectanglesOnView.class);

    private final Consumer<Runnable> ui;
    private List<Command> placed = List.of();

    /** @param ui runs a step on the UI thread */
    QueuedRectanglesOnView(Consumer<Runnable> ui) {
        this.ui = ui;
    }

    /** Puts the rectangles on the view. When they cannot be read, the view stays as stored, and that is logged. */
    void show(IDiagramModelContainer view, Supplier<Map<String, int[]>> queued) {
        List<Command> commands = new ArrayList<>();
        try {
            Map<String, int[]> rectangles = queued.get();
            if (rectangles == null) {
                return;
            }
            rectangles.forEach((id, to) -> {
                IDiagramModelObject object = AnchorResolver.findChild(view, id);
                IBounds now = object == null ? null : object.getBounds();
                if (now != null && (now.getX() != to[0] || now.getY() != to[1] || now.getWidth() != to[2]
                        || now.getHeight() != to[3])) {
                    commands.add(new UpdateViewObjectCommand(object, to[0], to[1], to[2], to[3]));
                }
            });
        } catch (RuntimeException e) {
            logger.warn("The rectangles queued in the batch could not be read; spacing is measured on the stored view",
                    e);
            return;
        }
        placed = commands;
        ComposerSpeculativeReplay.replayForward(placed, ui);
    }

    /** {@code stored}, or the view assessed again when queued rectangles are on it. */
    AssessLayoutResultDto assessed(AssessLayoutResultDto stored, Supplier<AssessLayoutResultDto> assess) {
        return placed.isEmpty() ? stored : assess.get();
    }

    /** Puts the stored rectangles back; a second call does nothing. */
    @Override
    public void close() {
        List<Command> back = placed;
        placed = List.of();
        ComposerSpeculativeReplay.undoReverse(back, ui);
    }
}

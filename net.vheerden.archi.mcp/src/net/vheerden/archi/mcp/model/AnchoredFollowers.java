package net.vheerden.archi.mcp.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntFunction;

import org.eclipse.gef.commands.Command;
import org.eclipse.gef.commands.CompoundCommand;

import com.archimatetool.editor.model.commands.NonNotifyingCompoundCommand;
import com.archimatetool.model.IBounds;
import com.archimatetool.model.IDiagramModelContainer;
import com.archimatetool.model.IDiagramModelObject;

import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;

/**
 * What one pass of a layout did to the objects anchored to what it moved.
 *
 * <p>A pass builds one compound of absolute placements. {@link #append} closes it with one absolute move
 * for each follower, computed from where the compound leaves its target, so the follower moves in the
 * same undo entry. An object the pass arranges itself is never moved by its anchor: the arrangement is
 * what the caller asked for. An object the pass merely pushed aside to make room is a follower like any
 * other, and its push is dropped in favour of its anchored place.</p>
 *
 * <p>The passes of one call build on each other: each measures against what the ones before it leave,
 * and an object an earlier pass arranged stays arranged in the later ones. When their compounds are
 * merged, {@link #dropSuperseded} leaves only the last move of each follower.</p>
 *
 * <p>EMF is read, never written: the result is commands.</p>
 */
final class AnchoredFollowers {

    /** No pass has run: every object is where the model, or the open batch, has it. */
    static final AnchoredFollowers NONE = new AnchoredFollowers(Map.of(), Set.of(), Map.of());

    /** Far deeper than any view nests: ends the fitting when anchors lead round in a circle. */
    private static final int MAX_FIT_LEVELS = 20;

    /** The move of each follower, by view object id. */
    private final Map<String, Command> moves;
    /** Every object this pass or one before it arranged. */
    private final Set<String> arranged;
    /** The rectangle this pass or one before it left each object it placed at. */
    private final Map<String, int[]> landed;

    private AnchoredFollowers(Map<String, Command> moves, Set<String> arranged, Map<String, int[]> landed) {
        this.moves = moves;
        this.arranged = arranged;
        this.landed = landed;
    }

    /** A pass that moved its own followers: everything {@code compound} places that is not {@code arranged}. */
    static AnchoredFollowers alreadyIn(NonNotifyingCompoundCommand compound, Set<String> arranged) {
        Map<String, Command> moves = AnchorResolver.lastPlacements(compound);
        Map<String, int[]> landed = rectangles(moves);
        moves.keySet().removeAll(arranged);
        return new AnchoredFollowers(moves, arranged, landed);
    }

    /**
     * Appends to {@code compound} the move of each follower its commands leave away from its anchored place.
     *
     * @param arranged      what the pass arranged itself, or null when that is everything the compound places
     * @param before        what the passes before this one left, {@link #NONE} for the first
     * @param queuedBounds  the open batch's queued rectangles, null outside a batch
     * @param queuedAnchors the open batch's queued anchors and added objects, null outside a batch
     */
    static AnchoredFollowers append(NonNotifyingCompoundCommand compound, IDiagramModelContainer view,
            Set<String> arranged, AnchoredFollowers before, Map<String, int[]> queuedBounds,
            QueuedAnchors queuedAnchors) {
        return new Pass(compound, view, arranged, before, queuedBounds, queuedAnchors, false).run();
    }

    /**
     * {@link #append} for one step of a run that tries several, each on the view the steps before it left,
     * and keeps some. The step arranges everything its compound places.
     *
     * <p>The open batch's rectangles are the same for every step, so a follower one of them describes can seem
     * to be in its place already when an earlier step has moved it on the view. It is moved then too: the last
     * step that is kept decides where it ends.</p>
     */
    static AnchoredFollowers appendStep(NonNotifyingCompoundCommand compound, IDiagramModelContainer view,
            AnchoredFollowers before, Map<String, int[]> queuedBounds, QueuedAnchors queuedAnchors) {
        return new Pass(compound, view, null, before, queuedBounds, queuedAnchors, true).run();
    }

    /**
     * What a step owes after its trial has fitted the groups around their contents: the resizes in
     * {@code groupResizes}, and the move of each object anchored to a group they grow. Such a follower can
     * need room in the group it stands in, and that group can have followers of its own, so the two are
     * worked out in turn until neither changes, one level of nesting at a time. {@code groupResizes} is left
     * with every resize in the result.
     *
     * @param groupBounds the working map the groups were fitted with
     * @param bulkParents the in-flight bulk pass's containment, or null
     * @param queuedParents the open batch's containment, or null
     */
    NonNotifyingCompoundCommand fitAndFollow(IDiagramModelContainer view, int padding, Map<String, int[]> groupBounds,
            Map<String, Command> groupResizes, Map<String, IDiagramModelContainer> bulkParents,
            Map<String, IDiagramModelContainer> queuedParents, Map<String, int[]> queuedBounds,
            QueuedAnchors queuedAnchors) {
        // A follower the batch adds is not on the view, so fitting the view's own objects missed it.
        ParentFitCascade.fitDisplaced(moves, padding, groupBounds, groupResizes, bulkParents, queuedParents);
        for (int level = 0;; level++) {
            NonNotifyingCompoundCommand refits = new NonNotifyingCompoundCommand();
            groupResizes.values().forEach(refits::add);
            AnchoredFollowers carried = appendStep(refits, view, this, queuedBounds, queuedAnchors);
            Map<String, Command> fitted = new LinkedHashMap<>(groupResizes);
            ParentFitCascade.fitDisplaced(carried.moves, padding, groupBounds, groupResizes, bulkParents, queuedParents);
            if (fitted.equals(groupResizes) || level == MAX_FIT_LEVELS) {
                groupResizes.keySet().retainAll(fitted.keySet());
                groupResizes.putAll(fitted);
                return refits;
            }
        }
    }

    /** Takes out of {@code merged} each move of this pass that {@code later} replaces with its own. */
    void dropSuperseded(NonNotifyingCompoundCommand merged, AnchoredFollowers later) {
        later.moves.keySet().stream().map(moves::get).forEach(merged.getCommands()::remove);
    }

    /** Every follower either pass moved, at the rectangle {@code merged} leaves it at. */
    static List<MovedViewObjectDto> report(NonNotifyingCompoundCommand merged, IDiagramModelContainer view,
            AnchoredFollowers earlier, AnchoredFollowers later) {
        Map<String, Command> moved = new LinkedHashMap<>(earlier == null ? Map.of() : earlier.moves);
        if (later != null) {
            moved.putAll(later.moves);
        }
        return AnchorResolver.projectMoves(moved, AnchorResolver.lastPlacements(merged), view);
    }

    /**
     * {@link #append} for a tool of one pass, which arranges everything it places, and what it reports:
     * the {@link #movedBy followers} it moved.
     */
    static List<MovedViewObjectDto> carry(NonNotifyingCompoundCommand compound, IDiagramModelContainer view,
            Map<String, int[]> queuedBounds, QueuedAnchors queuedAnchors) {
        append(compound, view, null, NONE, queuedBounds, queuedAnchors);
        return movedBy(compound, view);
    }

    /**
     * Every follower that {@code finished} moves at any depth, once, at the last rectangle written to it.
     * Read from the commands, so a merge of several passes or steps needs no account of which of them
     * moved what.
     */
    static List<MovedViewObjectDto> movedBy(CompoundCommand finished, IDiagramModelContainer view) {
        Set<String> followers = new HashSet<>();
        collect(finished, followers);
        Map<String, Command> landed = AnchorResolver.lastPlacements(finished);
        landed.keySet().retainAll(followers);
        return AnchorResolver.projectMoves(landed, view);
    }

    /**
     * {@link #movedBy(CompoundCommand, IDiagramModelContainer)} for the merged steps of a spacing run, whose
     * later step can put a follower back: one that ends where it started is left out. Read with the steps undone.
     */
    static List<MovedViewObjectDto> movedBy(CompoundCommand finished, IDiagramModelContainer view,
            Map<String, int[]> queuedBounds, QueuedAnchors queuedAnchors) {
        Map<String, Command> landed = AnchorResolver.lastPlacements(finished);
        return movedBy(finished, view).stream().filter(row -> {
            IDiagramModelObject follower = ((UpdateViewObjectCommand) landed.get(row.viewObjectId())).getDiagramObject();
            int[] from = AnchorResolver.effectiveRect(follower, queuedBounds);
            return QueuedAnchors.adds(queuedAnchors, follower) || row.newX() != from[0] || row.newY() != from[1];
        }).toList();
    }

    private static void collect(Command command, Set<String> followers) {
        if (command instanceof CompoundCommand compound) {
            for (Object child : compound.getCommands()) {
                collect((Command) child, followers);
            }
        } else if (command instanceof FollowerMove move) {
            followers.add(move.getDiagramObject().getId());
        }
    }

    /** A placement written because of an anchor, which is how a finished compound tells it from a layout's own. */
    private static final class FollowerMove extends UpdateViewObjectCommand {
        FollowerMove(IDiagramModelObject follower, int x, int y, int width, int height) {
            super(follower, x, y, width, height);
        }
    }

    int count() {
        return moves.size();
    }

    private static Map<String, int[]> rectangles(Map<String, Command> placements) {
        Map<String, int[]> rectangles = new LinkedHashMap<>();
        placements.forEach((id, command) -> {
            UpdateViewObjectCommand placed = (UpdateViewObjectCommand) command;
            rectangles.put(id, new int[] {placed.getNewX(), placed.getNewY(), placed.getNewWidth(),
                    placed.getNewHeight()});
        });
        return rectangles;
    }

    /**
     * Where the followers of a layout come to stand, asked before it has run: what a container must be
     * fitted around besides the objects arranged in it. Each lands where {@link #append} will put it.
     *
     * @param queuedBounds  the open batch's queued rectangles, null outside a batch
     * @param queuedAnchors the open batch's queued anchors and added objects, null outside a batch
     */
    record Room(Map<String, int[]> queuedBounds, QueuedAnchors queuedAnchors) {

        /**
         * The rectangle of each object in {@code container} whose anchor leads to one of {@code placed},
         * directly or through other such objects. All of them, moved or not: a container fitted only around
         * those that move would shrink away from them when the same layout runs again.
         *
         * @param placed the rectangles the layout writes in this container, by view object id
         */
        Map<String, int[]> beside(IDiagramModelContainer container, Map<String, int[]> placed) {
            Map<String, IDiagramModelObject> siblings = new LinkedHashMap<>();
            QueuedAnchors.childrenOf(container, queuedAnchors).forEach(each -> siblings.put(each.getId(), each));
            Map<String, int[]> landed = new LinkedHashMap<>();
            for (IDiagramModelObject each : siblings.values()) {
                if (!placed.containsKey(each.getId())) {
                    land(each, siblings, placed, landed, new HashSet<>());
                }
            }
            return landed;
        }

        private int[] land(IDiagramModelObject object, Map<String, IDiagramModelObject> siblings,
                Map<String, int[]> placed, Map<String, int[]> landed, Set<String> asked) {
            int[] known = placed.getOrDefault(object.getId(), landed.get(object.getId()));
            if (known != null || !asked.add(object.getId())) {
                return known;
            }
            String[] anchor = AnchorResolver.anchorOf(object, queuedAnchors);
            IDiagramModelObject target = anchor[0] == null ? null : siblings.get(anchor[0]);
            int[] beside = target == null ? null : land(target, siblings, placed, landed, asked);
            if (beside == null) {
                return null;
            }
            int[] own = AnchorResolver.effectiveRect(object, queuedBounds);
            int[] at = AnchorResolver.resolveByEdge(anchor[1], beside[0], beside[1], beside[2], beside[3], own[2],
                    own[3], AnchorResolver.parseOffset(anchor[2]), AnchorResolver.parseOffset(anchor[3]));
            int[] rectangle = {at[0], at[1], own[2], own[3]};
            landed.put(object.getId(), rectangle);
            return rectangle;
        }

        /** {@code positions}, the rectangles of {@code arranged}, and after them each follower's. */
        List<int[]> around(IDiagramModelContainer container, List<IDiagramModelObject> arranged,
                List<int[]> positions) {
            List<int[]> all = new ArrayList<>(positions);
            all.addAll(beside(container, byId(arranged, positions)).values());
            return all;
        }

        /**
         * {@code derived}, a grid whose column count was taken from the container's width, or the grid of
         * fewer columns the container already holds. The room a fit gave its followers makes the container
         * wider than its columns, and read from that width alone the same call would add a column each time.
         */
        GroupLayoutCalculator.GridLayoutResult standing(IDiagramModelContainer container,
                IDiagramModelObject containerObject, List<IDiagramModelObject> arranged, int padding,
                GroupLayoutCalculator.GridLayoutResult derived,
                IntFunction<GroupLayoutCalculator.GridLayoutResult> withColumns) {
            if (beside(container, byId(arranged, derived.positions())).isEmpty()) {
                return derived;
            }
            int[] now = AnchorResolver.effectiveRect(containerObject, queuedBounds);
            for (int columns = derived.columnsUsed() - 1; columns > 0; columns--) {
                GroupLayoutCalculator.GridLayoutResult grid = withColumns.apply(columns);
                List<int[]> positions = grid.positions();
                int[] fitted = AnchorResolver.refitRect(containerObject, GroupLayoutCalculator
                        .computeAutoResizeDimensions(around(container, arranged, positions), padding), queuedBounds);
                boolean stands = Arrays.equals(now, fitted);
                for (int i = 0; stands && i < arranged.size(); i++) {
                    stands = Arrays.equals(positions.get(i),
                            AnchorResolver.effectiveRect(arranged.get(i), queuedBounds));
                }
                if (stands) {
                    return grid;
                }
            }
            return derived;
        }

        static Map<String, int[]> byId(List<IDiagramModelObject> arranged, List<int[]> positions) {
            Map<String, int[]> placed = new LinkedHashMap<>();
            for (int i = 0; i < arranged.size(); i++) {
                placed.put(arranged.get(i).getId(), positions.get(i));
            }
            return placed;
        }
    }

    /** The working state of one {@link #append}. */
    private static final class Pass {

        private final NonNotifyingCompoundCommand compound;
        private final Map<String, Command> placements;
        private final Set<String> arranged;
        private final QueuedAnchors queuedAnchors;
        private final boolean oneOfSeveral;
        private final Map<String, IDiagramModelObject> objects = new LinkedHashMap<>();
        private final Map<String, int[]> start;
        private final Map<String, int[]> now;
        private final Map<String, Command> moves = new LinkedHashMap<>();
        private final Set<String> settled = new HashSet<>();

        Pass(NonNotifyingCompoundCommand compound, IDiagramModelContainer view, Set<String> arranged,
                AnchoredFollowers before, Map<String, int[]> queuedBounds, QueuedAnchors queuedAnchors,
                boolean oneOfSeveral) {
            this.compound = compound;
            this.placements = AnchorResolver.lastPlacements(compound);
            this.arranged = new HashSet<>(before.arranged);
            this.arranged.addAll(arranged == null ? placements.keySet() : arranged);
            this.queuedAnchors = queuedAnchors;
            this.oneOfSeveral = oneOfSeveral;
            this.start = AnchorResolver.seedPending(queuedBounds);
            this.start.putAll(before.landed);
            this.now = new LinkedHashMap<>(start);
            this.now.putAll(rectangles(placements));
            index(view);
        }

        AnchoredFollowers run() {
            objects.values().forEach(this::settle);
            moves.values().forEach(compound::add);
            return new AnchoredFollowers(moves, arranged, now);
        }

        private void index(IDiagramModelContainer container) {
            for (IDiagramModelObject child : QueuedAnchors.childrenOf(container, queuedAnchors)) {
                objects.put(child.getId(), child);
                if (child instanceof IDiagramModelContainer nested) {
                    index(nested);
                }
            }
        }

        /**
         * Puts one follower at its anchored place, after its target when that is a follower too. Settled
         * is marked on the way in, so two objects anchored to each other end the walk.
         */
        private void settle(IDiagramModelObject follower) {
            String id = follower.getId();
            if (!settled.add(id) || arranged.contains(id)) {
                return;
            }
            String[] anchor = AnchorResolver.anchorOf(follower, queuedAnchors);
            IDiagramModelObject target = anchor[0] == null ? null : objects.get(anchor[0]);
            // Bounds are stored relative to the parent, so an anchor holds between siblings only.
            if (target == null || target == follower || QueuedAnchors.containerOf(target, queuedAnchors)
                    != QueuedAnchors.containerOf(follower, queuedAnchors)) {
                return;
            }
            settle(target);
            Command pushed = placements.get(id);
            if (pushed == null && !placements.containsKey(target.getId()) && !moves.containsKey(target.getId())) {
                return;
            }
            compound.getCommands().remove(pushed);
            int[] from = AnchorResolver.effectiveRect(follower, start);
            int[] beside = AnchorResolver.effectiveRect(target, now);
            int[] to = AnchorResolver.resolveByEdge(anchor[1], beside[0], beside[1], beside[2], beside[3],
                    from[2], from[3], AnchorResolver.parseOffset(anchor[2]), AnchorResolver.parseOffset(anchor[3]));
            now.put(id, new int[] {to[0], to[1], from[2], from[3]});
            // The rectangle known here for an object the batch adds may not be where its anchor's own command
            // leaves it, so its move is never left out.
            IBounds live = follower.getBounds();
            if (to[0] != from[0] || to[1] != from[1] || QueuedAnchors.adds(queuedAnchors, follower)
                    || oneOfSeveral && (to[0] != live.getX() || to[1] != live.getY())) {
                moves.put(id, new FollowerMove(follower, to[0], to[1], from[2], from[3]));
            }
        }
    }
}

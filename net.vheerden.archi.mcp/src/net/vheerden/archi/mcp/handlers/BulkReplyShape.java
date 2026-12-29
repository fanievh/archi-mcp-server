package net.vheerden.archi.mcp.handlers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.vheerden.archi.mcp.response.dto.MovedViewObjectDto;
import net.vheerden.archi.mcp.response.dto.StructuredWarningDto;

/**
 * The per-operation rows of a {@code bulk-mutate} reply, at one of the sizes the reply can be answered in.
 *
 * <p>A client cuts off, or refuses to show, a reply that is too large, and then the caller learns nothing
 * about changes that were made. So a reply over {@link #MAX_REPLY_CHARS} leaves out what can be read again
 * from the model, and says that it did. Each shape is tried in order and the first that fits is sent; the
 * last one is sent whatever its size, because what it still holds must never be left out: each operation's
 * index, tool, action and object id, its deletion report and what a removal took (neither can be read again), and the
 * whole row of an operation that declined. Failed operations are not rows and are never shortened.</p>
 *
 * @param rows        the rows to send
 * @param noticeTotals notices summed over every operation of the call, when the rows no longer carry them; else
 *                    empty
 * @param leftOut     the row fields that at least one row lost, in first-seen order; empty when the rows
 *                    are the full ones
 * @param notices     how much of the notices the rows carry
 */
record BulkReplyShape(List<Map<String, Object>> rows, Map<String, Object> noticeTotals, Set<String> leftOut,
        Notices notices) {

    /** The most characters a reply may hold before it is shortened, counted on the whole serialized reply. */
    static final int MAX_REPLY_CHARS = 40_000;

    /** How a reply carries what an operation changed, or declined to draw, without being asked. */
    enum Notices {
        /** As the full reply has them. */
        FULL,
        /** On each row, as warning codes, object ids and counts. */
        CUT,
        /** Counts for the whole call, off the rows. */
        TOTALS
    }

    private static final Set<String> KEPT = Set.of("index", "tool", "action", "entityId", "appliedCount",
            "skippedCount", "deletion", "elementsRemoved", "connectionsRemoved", "nonArchimateObjectsRemoved",
            "cascadeRemovedViewObjectIds", "cascadeRemovedConnectionIds", "clearedFromConcepts");
    private static final String WARNINGS = "structuredWarnings";
    private static final String RESIZED = "resizedAncestors";
    private static final String MOVED = "movedObjects";
    private static final String NESTED = "skippedDueToNesting";
    private static final String CAPPED = "skippedByCap";
    private static final Set<String> NOTICES = Set.of(WARNINGS, RESIZED, MOVED, NESTED, CAPPED);

    /** The full rows, nothing left out. */
    static BulkReplyShape full(List<Map<String, Object>> rows) {
        return new BulkReplyShape(rows, Map.of(), Set.of(), Notices.FULL);
    }

    /**
     * The compact rows.
     *
     * @param full     the full rows
     * @param declined the index of each operation that declined; its row is kept whole
     */
    static BulkReplyShape compact(List<Map<String, Object>> full, Collection<Integer> declined, Notices notices) {
        List<Map<String, Object>> rows = new ArrayList<>(full.size());
        Set<String> leftOut = new LinkedHashSet<>();
        boolean anyCut = false;
        Map<String, Integer> codes = new LinkedHashMap<>();
        Map<String, Object> totals = new LinkedHashMap<>();
        for (Map<String, Object> row : full) {
            if (notices == Notices.TOTALS) {
                count(row, codes, totals);
            }
            if (declined.contains(row.get("index"))) {
                rows.add(row);
                continue;
            }
            Map<String, Object> compact = new LinkedHashMap<>();
            for (Map.Entry<String, Object> field : row.entrySet()) {
                String key = field.getKey();
                if (KEPT.contains(key) || (notices == Notices.FULL && NOTICES.contains(key))) {
                    compact.put(key, field.getValue());
                } else if (!NOTICES.contains(key)) {
                    if (field.getValue() != null) {
                        leftOut.add(key);
                    }
                } else {
                    anyCut = true;
                    if (notices == Notices.CUT) {
                        cut(compact, key, field.getValue());
                    }
                }
            }
            rows.add(compact);
        }
        if (!codes.isEmpty()) {
            totals.put(WARNINGS, codes);
        }
        // With no notice to cut, the rows are as complete in that respect as the full ones.
        return new BulkReplyShape(rows, anyCut ? totals : Map.of(), leftOut, anyCut ? notices : Notices.FULL);
    }

    /** Adds one full row's notices to the call's totals, a declined row's included: they are the whole call's. */
    private static void count(Map<String, Object> row, Map<String, Integer> codes, Map<String, Object> totals) {
        row.forEach((key, value) -> {
            if (WARNINGS.equals(key)) {
                warnings(value).forEach(warning -> codes.merge(warning.code(), 1, Integer::sum));
            } else if (NOTICES.contains(key)) {
                totals.merge(key, ((List<?>) value).size(), (a, b) -> (int) a + (int) b);
            }
        });
    }

    private static void cut(Map<String, Object> row, String key, Object value) {
        switch (key) {
            case WARNINGS -> row.put(WARNINGS, byCode(warnings(value)));
            case RESIZED -> row.put("resizedAncestorIds", ids(value));
            case MOVED -> row.put("movedObjectIds", ids(value));
            case NESTED -> row.put("skippedDueToNestingCount", ((List<?>) value).size());
            case CAPPED -> row.put("skippedByCapCount", ((List<?>) value).size());
            default -> throw new IllegalArgumentException(key);
        }
    }

    /** One entry per code: how many warnings carried it, and the objects they named. */
    private static List<Map<String, Object>> byCode(List<StructuredWarningDto> warnings) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Set<String>> violators = new LinkedHashMap<>();
        for (StructuredWarningDto warning : warnings) {
            counts.merge(warning.code(), 1, Integer::sum);
            violators.computeIfAbsent(warning.code(), code -> new LinkedHashSet<>())
                    .addAll(warning.remediationViolatorIds());
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        counts.forEach((code, count) -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("code", code);
            entry.put("count", count);
            if (!violators.get(code).isEmpty()) {
                entry.put("remediationViolatorIds", violators.get(code));
            }
            entries.add(entry);
        });
        return entries;
    }

    @SuppressWarnings("unchecked")
    private static List<StructuredWarningDto> warnings(Object value) {
        return (List<StructuredWarningDto>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<String> ids(Object value) {
        return ((List<MovedViewObjectDto>) value).stream().map(MovedViewObjectDto::viewObjectId).toList();
    }

    /** Whether these rows hold less than the full ones. */
    boolean isShortened() {
        return !leftOut.isEmpty() || notices != Notices.FULL;
    }

    /**
     * What this reply left out and how to read it.
     *
     * @param applied whether the changes are in the model; until they are there is nothing to read
     */
    String nextStep(boolean applied) {
        StringBuilder step = new StringBuilder("This reply was shortened to stay within " + MAX_REPLY_CHARS
                + " characters; every operation is still listed.");
        if (!leftOut.isEmpty()) {
            step.append(" Left out of the rows: ").append(String.join(", ", leftOut)).append(". Read them ")
                    .append(applied ? "" : "once the changes are applied, ")
                    .append("with get-element, get-relationships or get-view-contents.");
        }
        if (notices == Notices.CUT) {
            step.append(" Notices are cut to warning codes, object ids and counts.");
        } else if (notices == Notices.TOTALS) {
            step.append(" Notices are cut to the counts for the whole call in noticeTotals.");
        }
        if (notices != Notices.FULL) {
            step.append(" Their full text cannot be read again: to receive it, split later changes into smaller "
                    + "bulk-mutate calls.");
        }
        return step.toString();
    }
}

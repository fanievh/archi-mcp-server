package net.vheerden.archi.mcp.model;

import java.util.List;
import java.util.Map;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * The most entries one apply-positions call may carry, and its refusal. Shared by the handler, which
 * counts the raw arrays before reading a single entry, and the accessor, which counts what it was given,
 * so an oversized payload is refused with the same code and message whichever answers first.
 */
public final class LayoutOperationLimit {

    /** Generous for any realistic view, small enough to bound the work and the refusal one call costs. */
    public static final int MAX_LAYOUT_OPERATIONS = 10000;

    private LayoutOperationLimit() {
    }

    /** Refuses {@code count} entries when there are more than {@link #MAX_LAYOUT_OPERATIONS}. */
    public static void require(int count) {
        if (count > MAX_LAYOUT_OPERATIONS) {
            throw new ModelAccessException("Layout operation count (" + count + ") exceeds maximum ("
                    + MAX_LAYOUT_OPERATIONS + ")", ErrorCode.INVALID_PARAMETER);
        }
    }

    /** As {@link #require(int)}, over the arrays under {@code keys} in raw arguments; other values count 0. */
    public static void requireRaw(Map<String, Object> args, String... keys) {
        int count = 0;
        for (String key : keys) {
            if (args != null && args.get(key) instanceof List<?> list) {
                count += list.size();
            }
        }
        require(count);
    }
}

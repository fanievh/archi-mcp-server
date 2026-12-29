package net.vheerden.archi.mcp.model;

import java.util.List;
import java.util.Set;

import net.vheerden.archi.mcp.response.ErrorCode;

/**
 * Which end of a relationship auto-connect-view's {@code elementIds} filter is held to. By default
 * either end will do, so naming a hub draws every relationship touching it; {@code outgoing} keeps
 * only relationships whose source is a named element, {@code incoming} only those whose target is.
 */
final class AutoConnectDirection {

    static final String BOTH = "both";
    static final String OUTGOING = "outgoing";
    static final String INCOMING = "incoming";

    /** The accepted values, in the order a refusal lists them. */
    static final List<String> VALUES = List.of(BOTH, OUTGOING, INCOMING);

    private AutoConnectDirection() {
    }

    /**
     * Refuses a direction that is not one of {@link #VALUES}, and any direction given without
     * {@code elementIds}, since there would be no element for it to be the direction from.
     */
    static void require(String direction, List<String> elementIds) {
        if (direction == null) {
            return;
        }
        if (!VALUES.contains(direction)) {
            throw new ModelAccessException("Invalid direction: " + CallerText.quoted(direction),
                    ErrorCode.INVALID_PARAMETER, null,
                    "direction must be one of: " + String.join(", ", VALUES) + " (omit for both).", null);
        }
        if (elementIds == null || elementIds.isEmpty()) {
            throw new ModelAccessException("direction '" + direction + "' needs elementIds: it says which end "
                    + "of a relationship must be one of them", ErrorCode.INVALID_PARAMETER, null,
                    "Name the elements in elementIds, or omit direction.", null);
        }
    }

    /**
     * Whether a relationship from {@code sourceId} to {@code targetId} passes the filter; every one does
     * when there is no filter.
     */
    static boolean keeps(String direction, Set<String> elementFilter, String sourceId, String targetId) {
        if (elementFilter == null) {
            return true;
        }
        if (OUTGOING.equals(direction)) {
            return elementFilter.contains(sourceId);
        }
        if (INCOMING.equals(direction)) {
            return elementFilter.contains(targetId);
        }
        return elementFilter.contains(sourceId) || elementFilter.contains(targetId);
    }
}

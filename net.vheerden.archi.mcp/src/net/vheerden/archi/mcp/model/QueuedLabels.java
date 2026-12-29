package net.vheerden.archi.mcp.model;

import java.util.Map;

import com.archimatetool.model.IArchimateRelationship;

/**
 * What an open batch has queued that decides how a connection label is drawn. A pass running inside the
 * batch reads a model none of the batch's commands have run on, so it sizes and places a label by these
 * values, which are what will be true at commit.
 *
 * <p>A null {@code QueuedLabels} is every call outside a batch: the model answers alone.</p>
 *
 * @param visibility connection id → the visibility the last queued command sets
 * @param names      relationship id → the name the last queued command sets
 */
record QueuedLabels(Map<String, Boolean> visibility, Map<String, String> names) {

    /** The queued visibility, or null outside a batch, as {@link LabelVisibilityReadback#isShown} takes it. */
    static Map<String, Boolean> visibilityOf(QueuedLabels queued) {
        return queued == null ? null : queued.visibility;
    }

    /** The name {@code relationship} will have: the queued one, else the model's; empty when it has none. */
    static String nameOf(IArchimateRelationship relationship, QueuedLabels queued) {
        String name = queued == null ? null : queued.names.get(relationship.getId());
        if (name == null) {
            name = relationship.getName();
        }
        return name == null ? "" : name;
    }
}

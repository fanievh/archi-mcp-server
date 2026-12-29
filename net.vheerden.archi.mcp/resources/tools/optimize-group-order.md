# optimize-group-order

The full reference for `optimize-group-order`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Reorder elements within groups to minimize inter-group edge crossings using barycentric heuristic. Best used EARLY in the workflow (before initial routing) — reordering elements after routing invalidates existing routes. After optimization, MUST re-run layout-within-group with adequate spacing before auto-route-connections. Works on ALL top-level containers in the view simultaneously — native view groups and ArchiMate Grouping elements alike. That parity is about container KIND. On DEPTH this tool is narrower than arrange-groups: it reorders the view's own containers only. A container drawn inside a host — a Node typing a cloud region, say — is neither counted into the set this tool reorders nor reordered itself; arrange-groups does position such a container, inside its host. A view holding only those is refused with a message naming how many containers it holds, rather than one calling it groupless. AUTO-DETECTION: When arrangement is omitted, each group's arrangement is auto-detected from current child positions — preserving per-group layout choices from layout-within-group (e.g., column for one group, grid for another). Use groupArrangements for explicit per-group overrides. Response includes arrangementUsed and arrangementSource per group. Deterministic — same input always produces same output. Reports before/after crossing counts. NOTE: Crossing counts are topological estimates based on center-to-center straight lines between connected elements — they do NOT reflect actual routed connection paths. Actual routed crossings (reported by assess-layout) may be higher because orthogonal routing, bendpoints, and obstacle avoidance create additional crossings not predicted by the straight-line heuristic. Use assess-layout as the authoritative crossing count after routing. Does NOT move elements between groups — only reorders within each group. Groups are auto-resized after reordering. IMPORTANT: Reordering may change group sizes — always follow with arrange-groups to prevent group-on-group overlaps. REORDERING ALSO RE-SIZES CHILDREN, and `resizedElements` names every one whose SIZE this call changed, with the rectangle it landed at, so you do not plan your next call against a width this one already replaced. Three mechanisms populate it: a grid arrangement gives every cell the width of the widest element in that group, autoWidth derives a width from the label, and an explicit elementWidth or elementHeight imposes one. The third is reported like the other two even though you asked for it — what is reported is what the model ENDED UP holding, and a size you requested that did not land is exactly what you need told. `elementsReordered` counts only the children whose POSITION IN THE ORDER changed; a child that kept its index is re-placed and re-sized like every other child of that group and is not in that count, so the count can never tell you any of this happened. It is an observation — a child re-written to the size it already had does not appear, including when you requested that size — and it is omitted entirely when empty. A child that only MOVED and kept its size is not in it: this list is about size alone. It names CHILDREN; the group's own re-fit is not in it. Typical workflow: add elements → layout-within-group → optimize-group-order → arrange-groups → auto-route-connections → assess-layout → adjust-view-spacing (if spacing too tight). Related: layout-within-group (initial arrangement), arrange-groups (fix group positions after reorder), auto-route-connections (route after optimization), assess-layout (evaluate result), undo (roll back if unsatisfied).

**Anchored objects:** an object anchored to something this call moves or re-sizes goes along with it and is listed in `movedObjects`. No container is grown to make room for such an object, so it can end outside its group. When such an object ends past the edge of its container, on another object or at a negative canvas position, `structuredWarnings` names it: `ANCHORED_OBJECT_OUTSIDE_CONTAINER`, `ANCHORED_OBJECT_OVERLAPS`, `ANCHORED_OBJECT_OFF_CANVAS`, at most one entry of each per call. In a batch or under approval the entry is read from the planned layout.

**In a batch:** a group is fitted to its reordered contents, also when an earlier move in the batch made it grow. A width or height the caller gave the group in the same batch is the least it gets.

## Parameters

### `viewId`

ID of the view to optimize

### `arrangement`

Optional. When provided, used as default arrangement for all groups. When omitted, each group's arrangement is auto-detected from current child positions (preserving per-group layout choices from layout-within-group). Values: 'row' (horizontal), 'column' (vertical), or 'grid'.

### `spacing`

Space between elements in pixels (default: 40, at most 1000)

### `padding`

Space from group edges in pixels (default: 10, at most 1000)

### `elementWidth`

Resize all children to this width. Omit to preserve existing sizes. At most 100000.

### `elementHeight`

Resize all children to this height. Omit to preserve existing sizes. At most 100000.

### `autoWidth`

Compute each element's width from its label text (default: false). Ignored when elementWidth is set. A Junction draws no label and keeps its width.

### `columns`

Number of columns for grid arrangement (default: auto-detected). Only used with arrangement: 'grid'.

### `groupArrangements`

Optional per-group arrangement overrides. Keys are group view object IDs, values are 'row', 'column', or 'grid'. Overrides auto-detection for specified groups.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

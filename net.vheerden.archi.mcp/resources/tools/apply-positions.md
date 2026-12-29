# apply-positions

The full reference for `apply-positions`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Apply a complete visual layout to a view as a single atomic operation. Repositions elements/groups/notes and updates connection bendpoints with up to 10,000 total entries (vs bulk-mutate's 150-operation limit). All changes form a single undo unit in Archi. Requires viewId. Optional: positions (array of viewObjectId with x/y/width/height), connections (array of viewConnectionId with bendpoints or absoluteBendpoints). Absolute bendpoints are converted against where each connection's ends are after this call's positions, and in a batch any earlier queued change, have been applied. A connection added earlier in the same batch has no ends until it is committed, so it cannot take absoluteBendpoints until then; give its route on add-connection-to-view instead. At least one of positions or connections must be provided. All-or-nothing: if any entry fails validation, no changes are applied. Validation does not stop at the first bad entry: every entry failing the same check is listed in a 'failed' array, each naming the array it came from, its index in that array and its own errorCode — those per-entry codes are the authority, since the single code on the error describes the first failure only. Rows do not repeat what they share: a long ending common to every row of one error code is published once beside the array — in 'messages' and 'corrections', keyed by that error code — and the row names it with 'messageRef' or 'correctionRef'. A split row keeps its own head under the field's own name, so head followed by the shared string is the whole value; a row that shares the WHOLE of its suggestedCorrection carries 'correctionRef' and no 'suggestedCorrection' at all, so resolve the reference rather than reading that row as having no remedy. Unreadable entry shapes are checked before ids are resolved, so a payload with both kinds of defect reports the shapes first and the unresolvable ids on the next call. CONTAINERS GROW: a position that pushes an object past the bounds of the container it sits in re-fits that container, and every ancestor above it, and carries any object anchored to something the call repositions along with it. Each container is measured ONCE per call against what the same call has already decided about it, so two entries needing different axes of the same group both survive and the order they arrive in does not change the result. Those re-fits are committed AFTER every position lands. A container that also has its own entry in 'positions' takes its re-fit into that entry: asking for it SMALLER than its children need loses to the fit — the canvas cannot show a container clipping its own contents — but it still lands where the entry puts it, and a side asked BIGGER keeps that size. The response's movedObjects names every object it placed and every container it re-fitted, at the rectangle each landed at. SPECULATIVE EXECUTION: To preview layout quality, apply layout → assess-layout → undo if unsatisfied. No dry-run needed — undo is cheap and instant. ORDERING: applying positions to a view that has already been routed leaves the stored bendpoints anchored to bounds that have since moved, and the drawn polyline shears away from the stored one — worst at its first and last bendpoint. Re-run auto-route-connections after such a call and confirm assess-layout reports anchorDriftCount back at zero. Related: get-view-contents (get current layout and IDs), bulk-mutate (general mutations), update-view-object (single element), update-view-connection (single connection), undo (roll back if unsatisfied).

## Parameters

### `viewId`

ID of the view to apply layout to

### `positions`

Array of element/group/note position updates. Each entry updates one view object's bounds.

### `positions.viewObjectId`

View object ID from get-view-contents

### `positions.x`

New X coordinate (omit to keep current). For objects nested inside a group, this is RELATIVE to the parent group's top-left corner, not an absolute canvas coordinate. From -1000000 to 1000000.

### `positions.y`

New Y coordinate (omit to keep current). For objects nested inside a group, this is RELATIVE to the parent group's top-left corner, not an absolute canvas coordinate. From -1000000 to 1000000.

### `positions.width`

New width (omit to keep current). At most 100000.

### `positions.height`

New height (omit to keep current). EXCEPTION for a note: omitting height while supplying width re-fits the height to the wrapped text, exactly as update-view-object does — the same rule reaches a note through whichever tool changes its wrap. A height that cuts a note's text raises NOTE_HEIGHT_TOO_SMALL, with requiredHeight, in structuredWarnings. At most 100000.

### `connections`

Array of connection bendpoint updates. Each entry updates one connection's routing. An entry key other than viewConnectionId, bendpoints and absoluteBendpoints is refused, naming the entry.

### `connections.viewConnectionId`

Connection ID from get-view-contents

### `connections.bendpoints`

Relative bendpoints (mutually exclusive with absoluteBendpoints). An empty array clears the route (straight line), as does an entry naming neither key; a value that is not an array of bendpoints is refused. Each offset from -20000000 to 20000000.

### `connections.absoluteBendpoints`

Absolute canvas coordinate bendpoints (mutually exclusive with bendpoints). They are converted once this call's positions have landed, so they hold for an end the same call moves. An empty array clears the route (straight line), as does an entry naming neither key; a value that is not an array of bendpoints is refused. Each coordinate from -10000000 to 10000000.

### `description`

Optional label for the undo history entry in Archi

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

# layout-flat-view

The full reference for `layout-flat-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] PREFERRED LAYOUT TOOL for views WITHOUT groups — positions all top-level elements using row, column, or grid arrangement. Use THIS tool when the view has no groups or when you want to arrange top-level items (elements and groups) on the canvas. Computes positions server-side using each element's actual current size — elements with embedded children get proportionally more space. EMBEDDED CHILDREN: automatically repositions children inside parent elements in a column layout and auto-resizes parents to fit (set autoLayoutChildren=false to skip). THAT AUTO-RESIZE IS THE ONE THING THIS CALL CHANGES THAT YOU DID NOT ASK FOR, and `resizedElements` names it: every object whose SIZE this call changed, with the rectangle it landed at, so you do not plan your next call against a height this one already replaced. `movedObjects` names every object the call placed, children included, at the rectangle it landed at. A parent grown to contain the children laid out inside it is what populates it — nothing else here resizes anything, because all three arrangements write each element its own size and the grid is uniform in cell SPACING, not cell SIZE. Inside an OPEN BATCH the sizes come from what the batch has already queued rather than from the view as it stands, so a size an earlier operation of the same batch asked for SURVIVES this call instead of being overwritten by the older one, and it is what the neighbouring elements are spaced around. `resizedElements` measures against that same basis, so an element left at the size the batch already gave it does not appear in it. `elementsRepositioned` and `childrenRepositioned` count objects PLACED, moved or not and resized or not, so neither can tell you this happened. It is an observation — an element re-written to the size it already had does not appear — and it is omitted entirely when empty. An element that only MOVED and kept its size is not in it: this list is about size alone. With autoLayoutChildren=false nothing can grow, so it is always absent. Does NOT route connections — run auto-route-connections after for clean orthogonal paths. Use 'sortBy' to sort elements before layout and 'categoryField' to create visual sections by type or layer without needing explicit groups. SPECULATIVE EXECUTION: layout → assess-layout → undo if unsatisfied (try different spacing or arrangement). Related: auto-route-connections (route after layout), assess-layout (evaluate result), auto-layout-and-route (ELK — for grouped views or when you need combined layout+routing), layout-within-group (layout elements INSIDE a specific group).

**Anchored objects:** an object anchored to something this call moves or re-sizes goes along with it and is listed in `movedObjects`, beside the objects the call placed. No container is grown to make room for such an object, so it can end outside its group. When such an object ends past the edge of its container, on another object or at a negative canvas position, `structuredWarnings` names it: `ANCHORED_OBJECT_OUTSIDE_CONTAINER`, `ANCHORED_OBJECT_OVERLAPS`, `ANCHORED_OBJECT_OFF_CANVAS`, at most one entry of each per call. In a batch or under approval the entry is read from the planned layout.

## Parameters

### `viewId`

ID of the view to layout

### `arrangement`

Arrangement pattern: 'row' (horizontal left-to-right), 'column' (vertical top-to-bottom), or 'grid' (rows and columns).

### `spacing`

Space between elements in pixels (default: 40, at most 1000). Use 80-120 for interaction/flow views that need routing corridors.

### `padding`

Margin from view origin (0,0) in pixels (default: 20, at most 1000).

### `sortBy`

Sort elements before positioning: 'name' (alphabetical), 'type' (by ArchiMate element type), or 'layer' (by ArchiMate layer in standard order: Strategy → Business → Application → Technology → Physical).

### `categoryField`

Group elements into visual sections by this field. 'type' creates sections per element type (e.g., all ApplicationComponents together). 'layer' creates sections per ArchiMate layer. Sections have 2x spacing between them for visual separation. Within each section, elements are arranged using the specified arrangement pattern.

### `columns`

Number of columns for grid arrangement (default: auto-detected from element count as ceil(sqrt(n))). Only applies to arrangement: 'grid' — ignored for 'row' and 'column'.

### `autoLayoutChildren`

Automatically layout embedded children within parent elements using a column arrangement (default: true). When true, children that are stacked at default positions inside parent elements are repositioned in a column layout, and parents are auto-resized to fit. Set to false to skip child layout and use separate layout-within-group calls instead.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

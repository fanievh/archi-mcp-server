# arrange-groups

The full reference for `arrange-groups`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Positions top-level containers and qualifying standalone elements relative to each other in a grid, row, or column layout. Use AFTER creating and populating containers with elements, BEFORE routing connections.

**Two kinds of container are arranged, and both count as a "group" here:**
- a native view group created by add-group-to-view — a diagram-only box with no model semantics
- an ArchiMate `Grouping` element created by create-element and placed by add-to-view — a real concept that participates in relationships and is queryable in the model

Prefer the `Grouping` element when you want to ask questions later ("what runs in this VPC?"); prefer a native group for a purely visual box. A container nested inside another CONTAINER OF THE SAME KIND is a member of it, not a target, and moves with it. But a container nested inside a HOST — a Node typing a cloud region, say — is nobody's member: nothing above it is a zone, so it IS arranged. It cannot join the canvas layout, because a nested object's x/y are stored relative to its parent rather than to the canvas, so it is arranged INSIDE its host, in that host's own coordinate space, and reported in `nestedContainersArranged` with the `hostViewObjectId` its coordinates are measured from. A host too small to hold the arrangement is declined whole rather than half-filled — this tool never grows an ArchiMate element to make room.

**A third kind of container is NOT arranged BY DEFAULT, and this is deliberate:** a plain ArchiMate element that happens to hold children — a `Node` typing a cloud region or account, for example. Such an element is a host, not a zone: on a call that does not name it, it is left exactly where it is and is not counted in groupsPositioned. That is easy to miss on a large view, so the response carries `skippedContainers` naming every direct child of the view that holds children and was not positioned.

**Name such a container in `groupIds` and it IS arranged**, whatever its element type — positioned alongside the zones, counted in groupsPositioned, returned in positionedContainers, and absent from skippedContainers. This is a per-call opt-in, not a change of default: you can see the canvas and this tool cannot, so a `skippedContainers` entry you disagree with is answered by passing its `viewObjectId` straight back in `groupIds`. Omit `groupIds` and every view is arranged exactly as before.

**The response accounts for every direct child of the view, so you never have to count them yourself.** `topLevelObjects` is the total this call measured against, and the four buckets below always sum to it exactly:
```
groupsPositioned + standaloneElementsPlaced + skippedContainers + unhandled = topLevelObjects
```
`nestedContainersArranged` is deliberately OUTSIDE that identity and counted by none of the four. Those containers are not direct children of the view, so they are not in `topLevelObjects` either; counting them in `groupsPositioned` would make the equality above arithmetically false on exactly the views the field exists for. A host whose zones were arranged still appears in `skippedContainers` — the host itself was not moved — and its `reason` says the containers inside it were.
`unhandled` names every direct child none of the other three claimed — a loose element, a note, an image, a view reference — each with `viewObjectId`, `name`, `elementType` and a `reason` that leads with a stable code you can filter on without reading the prose:
- `not-requested` — a container you excluded yourself by passing groupIds; name it there to have it arranged
- `not-an-archimate-element` — a note, image or view reference; never arranged by any layout tool
- `lane-not-run` — a Node/Device/Path/CommunicationNetwork on a call that was not `arrangement: "topology"` resolving to a row or column
- `no-inter-container-gap` — the lane ran, but this call arranged fewer than two containers ON THE CANVAS, so there is no gap between containers to place anything in; no connection you add would change that. Reads zero on a view whose containers are all drawn inside a host, since those are arranged in the host's own space and leave the canvas empty. Decided before the connection count for exactly that reason
- `insufficient-connections` — the lane ran, and this element reaches fewer than 2 of the arranged containers. **A connection reaches a container both when it terminates on an element INSIDE it and when it terminates on the container's own box** — the node-as-container shape `archimate://recipes/technology-deployment` prescribes is the second kind. Two connections to the same container count once
- `type-not-lane-eligible` — the standalone lane never places this element's type

The OBJECT itself in `skippedContainers` or `unhandled` is where it was, unless `movedObjects` lists it. An object anchored to something this call moved is carried along with it: it is listed in `movedObjects` with the rectangle it landed at, stays in `unhandled` because it was not arranged, and need not be placed again. A host whose nested containers this call arranged is still listed here because the host did not move, and its `reason` says the containers inside it did; read the entry as "this box is where you left it", not as "nothing under it changed". On a freshly built view an unmoved object usually means stacked at the origin under something else. If it matters to your layout: a container (anything in `skippedContainers`, or an `unhandled` entry reading `not-requested`) is arranged by naming its `viewObjectId` in `groupIds` on the next call; anything else — a note, an image, a view reference, a childless element — holds no children and must be placed with apply-positions or update-view-object. Both lists and the total are computed from the view as read, so they are populated and correct on a queued or proposed call too, where the effective geometry cannot be.

**Recommended workflow for grouped views:**
1. Create containers and add elements to them
2. Use layout-within-group for each group's internal layout
3. Use arrange-groups to position groups relative to each other
4. Use auto-route-connections to route inter-group connections

**When NOT to use:**
- For positioning elements inside groups → use layout-within-group
- For full automatic layout of flat (non-grouped) views → use auto-layout-and-route
- For one-step grouped layout without fine-grained control → use auto-layout-and-route (ELK handles groups natively)

Repositions groups (preserves each group's current width and height) and, for `arrangement: "topology"` with a 1D layout (row or column — NOT a topology+columns grid), also repositions qualifying standalone top-level elements: a `Node`, `Device`, `Path`, or `CommunicationNetwork` that reaches ≥ 2 of the arranged target groups is auto-placed in a reserved inter-group lane between its connected groups (centred vertically + horizontally). **A connection reaches a group whether it terminates on an element INSIDE the group or on the group's own container box**, and two connections to the same group count once. `auto-layout-and-route` with `mode: "grouped"` places those same elements, and ALSO a loose element of any other type that reaches two arranged groups when a group would otherwise be laid over it; this tool never moves one of those. Grouped mode takes no `groupIds` and so arranges only the DEFAULT containers: a candidate that reaches its second container only through a host you named in `groupIds` is placed here and NOT there. It is narrower on DEPTH too — it positions the view's own containers only, where this tool also arranges a container drawn inside a host. That tool also carries no `unhandled` bucket in which to report what it did or did not place. This matches the recipe topology promise (`archimate://recipes/application-integration` hub-and-spoke + `archimate://recipes/technology-deployment` zones-with-Path). If no qualifier exists, output is unchanged from direct row/column/grid behaviour. The qualifier predicate is automatic — there is no opt-in parameter. The `groupIds` parameter still constrains the arranged set; qualifier qualification is computed against the constrained set, and a container you named there is arranged rather than lane-placed, so it never counts in standaloneElementsPlaced.

**Related:**
- `apply-group-spacing-recommendations` is the explicit-opt-in convenience-tool surface for the same heuristic; useful when you want a `dryRun` preview, post-routing application, or the full before/after metrics envelope.
- `adjust-view-spacing` is for inflating spacing on an EXISTING layout without re-positioning groups. Any archimate:// URI named here can also be read by calling get-guidance with that uri, for clients that do not expose MCP resources.

**Anchored objects:** an object anchored to something this call moves goes along with it and is listed in `movedObjects`. No container is grown to make room for such an object, so it can end outside its group. When such an object ends past the edge of its container, on another object or at a negative canvas position, `structuredWarnings` names it: `ANCHORED_OBJECT_OUTSIDE_CONTAINER`, `ANCHORED_OBJECT_OVERLAPS`, `ANCHORED_OBJECT_OFF_CANVAS`, at most one entry of each per call. In a batch or under approval the entry is read from the planned layout.

## Parameters

### `viewId`

ID of the view containing the groups to arrange

### `arrangement`

Layout pattern: 'grid' (rows × columns), 'row' (single horizontal row), 'column' (single vertical column), 'topology' (analyzes inter-group connection density and orders groups to minimize long-range crossings — best for views with connections between groups, defaults to vertical/column layout; use 'direction' param to switch to horizontal/row layout)

### `columns`

Number of columns for grid arrangement. Auto-detected if not specified. Ignored for row/column arrangements.

### `spacing`

Gap in pixels between groups (static default: 40, at most 1000). Groups are larger than elements, so 40px is recommended minimum. When `spacing` is OMITTED (parameter not provided) AND the view has inter-group connections, the tool derives a heuristic-driven default from the view's connection count instead of using 40. Heuristic targets per connection count (connected views): ≤15 → 80 px; 16-30 → 100 px; >30 → 120 px (`archimate://reference/archimate-view-patterns` Pre-Layout Planning §2). Pass an explicit `spacing` value (including 0 or 40) to suppress default-resolution. The response DTO's `defaultResolutionReason` field reports whether default-resolution fired and which heuristic tier produced the value. (Applies to direct `arrange-groups` invocations only — internal compound flows that use the static 40 default are unaffected.)

### `direction`

Direction for topology arrangement: 'vertical' (top-to-bottom, default) or 'horizontal' (left-to-right). Use horizontal for producer→middleware→consumer flow patterns. Only applies to topology arrangement without columns; ignored for row/column/grid arrangements.

### `groupIds`

Optional list of container view-object IDs to arrange (an empty array is refused). Any DIRECT child of this view that CAN hold children is accepted: a native group, an ArchiMate Grouping element, and also a plain ArchiMate element acting as a container — a Node typing a cloud region, for example — which is NOT arranged by default. Naming such a container here is the way to have it positioned, and is exactly what the skippedContainers entries in the response are for. The test is the object's capacity to hold children, not whether it currently holds any, so a childless top-level element is accepted too and is positioned like an empty group. A container drawn inside a HOST is accepted too, and is arranged in that host's own coordinate space rather than on the canvas; naming one restricts the arrangement inside that host to the containers you named. A container that is a member of another arrangement target is still refused: it moves with the target holding it, and positioning it separately would fight that arrangement. A note, an image and a view reference cannot hold children and are refused; place those with apply-positions or update-view-object. So is an id naming an object on another view, a connection, this view itself, or a model concept rather than the view object drawn from it — each refusal says which and names its own remedy. IMPORTANT: groupIds REPLACES the default set rather than adding to it, so name every container you want arranged, not only the extra one. If omitted, the view's default top-level containers are arranged and nothing else. Non-listed containers remain in their current positions.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

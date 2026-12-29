# MCP Protocol Integration

This document describes how the plugin integrates with the Model Context Protocol (MCP), including tool registration, response formatting, error handling, session management, resources, and transport configuration.

## Table of Contents

- [Tool Registration](#tool-registration)
- [Response Envelope](#response-envelope)
- [Error Responses](#error-responses)
- [Session Management](#session-management)
- [MCP Resources](#mcp-resources)
- [Transport Layer](#transport-layer)

## Tool Registration

The `CommandRegistry` is the central registry for all MCP tool definitions.

### Registration Flow

```mermaid
flowchart LR
    H["Handler.registerTools()"] -->|"registerTool(spec)"| R["CommandRegistry"]
    R -->|"wrap with timing"| W["Wrapped Spec"]
    R -->|"add to list"| L["CopyOnWriteArrayList"]
    R -->|"if servers running"| S["MCP Servers"]
    S -->|"notifyToolsListChanged()"| C["Connected Clients"]
```

1. Each handler calls `registry.registerTool(spec)` during initialization
2. The registry wraps the spec with timing instrumentation (injects `durationMs` into `_meta`)
3. The spec is added to the thread-safe tool list
4. If MCP servers are already running, the tool is added to both Streamable-HTTP and SSE servers, and connected clients are notified

### Tool Specification Structure

Each tool defines:
- **Name** (kebab-case): `get-element`, `create-relationship`, `assess-layout`
- **Description**: product-quality documentation (purpose, parameters, related tools)
- **Input schema**: JSON Schema defining parameters with types and descriptions
- **Call handler**: `BiFunction<McpSyncServerExchange, CallToolRequest, CallToolResult>`
- **Annotations**: `readOnlyHint` and, for a tool that can change something, `destructiveHint` (see below)

### Server Instructions

The `initialize` reply carries `instructions` on both transports: what the server is for, and the tools to look for in each main task (explore, create, build a view, lay out, check, start or save a model, undo, read guidance). A client that loads tools on demand shows the agent these instead of the tool definitions, so they are how the agent learns when to search. Claude Code cuts instructions at 4,096 characters, and a test keeps them within that. A read-only server sends its own text instead ([Read and Write Tools](#read-and-write-tools)).

### Read and Write Tools

Every tool is classified once, in `handlers/ToolAccess.java`, as **READ** (never changes the model or writes to the server's disk) or **WRITE** (can change either, or exists only to serve such a change, as the batch and approval tools do). There is no default: a tool missing from the table cannot be registered. The classification is applied at registration, in every mode, as MCP tool annotations:

- `readOnlyHint: true` on the 20 READ tools, `false` on the rest.
- `destructiveHint: true` on the WRITE tools that remove or destroy something (the `delete-*` tools, `remove-from-view`, `clear-view`, `merge-elements`, and `save-model`, which replaces a file's previous version), `false` on the other WRITE tools, and absent on a READ tool, where the hint has no meaning.

Some clients use these hints to decide whether to ask before running a tool.

**Read-only serving.** With the `mcp.server.readOnly` preference on (a checkbox on the MCP preference page, or a `-pluginCustomization` preset), the server registers only the READ tools. It reads the setting once each time it starts. On such a server:

- `tools/list` does not list a WRITE tool, and a call to one is answered by the SDK as an unknown tool (JSON-RPC `-32602`, `Tool not found: <name>` in `data`).
- The `initialize` reply carries `instructions` saying the server is read-only, and `get-model-info` reports `readOnly: true`.
- `nextSteps` leave out any suggestion that names a withheld tool. Tool descriptions and other response text can still name one; the instructions say so.
- `export-view` is READ because it only returns the picture; it refuses `inline: false`, so nothing is written to the server's disk.

[headless-deployment.md](headless-deployment.md) shows a read-only server in a container.

### Thread Safety

- `CopyOnWriteArrayList` for the tool spec list (safe reads from multiple Jetty threads)
- Volatile server references for cross-thread visibility
- Synchronized registration + notification for atomic tool addition

**Source:** `registry/CommandRegistry.java`

## Response Envelope

All tool responses use a consistent JSON envelope built by `ResponseFormatter`.

### Success Response

```json
{
  "result": {
    "id": "abc-123",
    "name": "Application Service",
    "type": "ApplicationService",
    "layer": "Application"
  },
  "nextSteps": [
    "Use get-relationships to explore connections",
    "Use search-elements to find related elements"
  ],
  "_meta": {
    "modelVersion": "42",
    "resultCount": 1,
    "isTruncated": false,
    "totalCount": 1,
    "sessionActive": true,
    "durationMs": 42,
    "model": { "id": "model-1", "name": "Bank", "resolution": "sole-model" }
  }
}
```

The example above is a full reply. By default the server sends compact replies (the **Full replies** setting, `mcp.server.fullReplies`, is `false`): a successful reply leaves out `nextSteps`, `_meta.sessionActive`, `_meta.resultCount` and `_meta.durationMs`, and `_meta` is left out when nothing remains in it. Its warnings, the steps that warned of a regression, an overflow, a cap, a shortened reply, failed operations or a change awaiting approval, and `_meta.warning`, are in a top-level `warnings` array, before `_meta`, present only when there is one. Fourteen tools are the exception on `nextSteps`, because their steps say what the call found, changed or left to fix, and how to deal with it: `assess-layout`, `detect-hub-elements`, `apply-spacing-recommendations`, `apply-element-spacing-recommendations`, `apply-group-spacing-recommendations`, `auto-layout-and-route`, `auto-route-connections`, `optimize-group-order`, `find-concept-usage`, `merge-elements`, `change-element-type`, `change-relationship-type`, `get-specialization-usage` and `delete-specialization`. Their compact reply keeps `nextSteps`, after `warnings`, without the steps that moved to `warnings`. A change reply (`update-element`, `update-relationship`, `update-view` and their `bulk-mutate` rows) leaves out the documentation and properties the call did not touch; a touched field shows the value the model now holds, a cleared documentation as `""`. In a `bulk-mutate` row, `effectiveElement` and `effectiveRelationship` leave out `id`, and `effectiveConnection` leaves out `viewConnectionId`: the row's `entityId` is that id. Error replies are the same in both modes. With **Full replies** on, every reply is as in v1.10, except that `assess-layout` also gives what to know about each metric with a finding in `nextSteps`.

```json
{
  "result": { "id": "abc-123", "name": "Application Service", "type": "ApplicationService" },
  "warnings": ["WARNING: Children overflow the group bounds."],
  "_meta": { "modelVersion": "42", "isTruncated": false, "totalCount": 1,
    "model": { "id": "model-1", "name": "Bank", "resolution": "sole-model" } }
}
```

### Which keys each envelope carries

`ResponseFormatter` has one method per envelope shape, and every key below is written only where the table says. The registry then adds `durationMs` (and `model`, when the call acted on one) to every tool response, errors included. The table is the full reply; a compact success drops the rows the paragraph above names.

| Key | Success (`formatSuccess`) | Graph (`formatGraph`) | Summary (`formatSummary`) | Error (`formatError`) | Error with extras (`formatErrorWithExtras`) | Dry run (`formatDryRun`) |
|-----|---------|-------|---------|-------|------------------|---------|
| top-level body | `result` | `graph` (`nodes`, `edges`) | `summary` (a string) | `error` | `error`, with the extra fields merged in | `dryRun` |
| `nextSteps` | when the tool gives any | when the tool gives any | when the tool gives any | never | when the tool gives any | when the tool gives any |
| `_meta.modelVersion` | yes | yes | yes | — | yes | yes |
| `_meta.resultCount` | yes | yes (the node count) | yes | — | — | — |
| `_meta.edgeCount` | — | yes | — | — | — | — |
| `_meta.totalCount` | yes | yes | yes | — | — | — |
| `_meta.isTruncated` | yes | yes | always `false` | — | — | — |
| `_meta.dryRun` | — | — | — | — | — | always `true` |
| `_meta.sessionActive` | yes | yes | yes | yes | yes | yes |
| `_meta.durationMs` | yes | yes | yes | yes | yes | yes |
| `_meta.model` | when the call acted on a model | same | same | same | same | same |

| Key | Meaning |
|-----|---------|
| `nextSteps` | Suggested next actions for the agent. Omitted, not empty, when the tool gives none. On a read-only server, entries naming a tool the server does not offer are dropped from a success response, which can leave an empty array. In compact replies only the fourteen tools named above have them |
| `_meta.modelVersion` | The model's mutation counter as a decimal string (`"42"`); compare it as an integer (see below) |
| `_meta.resultCount` / `totalCount` / `isTruncated` | Items in this response, items available, and whether the response holds fewer than are available. On `bulk-mutate` these count operations, and `isTruncated: true` means the rows were shortened, never that one is missing ([Large bulk-mutate replies](#large-bulk-mutate-replies)) |
| `_meta.edgeCount` | Edges in a graph response |
| `_meta.dryRun` | Marks a cost estimate, which carries no result ([Dry runs](#dry-runs)) |
| `_meta.sessionActive` | Always `true`. It carries no information; a compact success leaves it out, and full replies and errors keep it so existing clients do not break |
| `warnings` | Compact success replies only: the warnings among the next steps, then `_meta.warning`. Absent when there is none |
| `_meta.durationMs` | Time the call took, in milliseconds |
| `_meta.model` | The model the call acted on: `id`, `name` and `resolution` (`addressed`, `session-default` or `sole-model`). Present on every call that acted on a model, in immediate, batched and proposal modes alike. A rolled-back batch names the model it was bound to, even once that model has closed; `_meta.modelVersion` is then absent |

Handlers add these to the `_meta` of the envelope they built, when they apply:

| Key | Set when |
|-----|----------|
| `_meta.modelChanged` | The model changed since this session's last query (`addModelChangedFlag`) |
| `_meta.cursor` | More pages are available; pass it back to get the next one (`addCursorToken`) |
| `_meta.cacheHit` | The response was served from the session cache (`addCacheHitFlag`) |
| `_meta.sessionWarning` | The session is approaching an unhealthy state, such as a high error count (`addSessionWarning`) |
| `_meta.warning` | A query tool did not use what was asked for, such as an unknown `fields` preset it replaced with the default |
| `_meta.notFound` | `get-element` was given several ids and some name no element; it lists them |

### Large bulk-mutate replies

A client cuts off a reply that is too large, and the caller then learns nothing about changes that were made. So a `bulk-mutate` reply that would exceed 40,000 characters is shortened without being asked, whether the call was applied, queued into a batch or stored for approval. At or under the limit nothing changes.

- **What is counted.** The whole serialized reply as the client receives it, in characters. `_meta.durationMs` is not known when the server measures, so six digits are set aside for it: a reply within five characters of the limit may be shortened although it would just have fitted.
- **What a shortened reply says.** `_meta.isTruncated` is `true`, `_meta.totalCount` is the number of operations, and the first `nextSteps` entry (in a compact reply, the first `warnings` entry) names the fields left out and the tools that read them back.
- **What each row keeps.** `index`, `tool`, `action` and `entityId`, plus `appliedCount`, `skippedCount`, `deletion` and what a removal took (`elementsRemoved`, `connectionsRemoved`, `nonArchimateObjectsRemoved`, `cascadeRemovedViewObjectIds`, `cascadeRemovedConnectionIds`, `clearedFromConcepts`) when the operation has them, plus its notices: `structuredWarnings`, `resizedAncestors`, `movedObjects`, `skippedDueToNesting` and `skippedByCap`. Everything else is left out, because it can be read again: `entityType`, `entityName`, the `effective…` state, `recededParent`, a group's `childViewObjectIds` and the connections `autoConnect` drew (`autoConnections`) among them.
- **If it is still too large**, the notices are cut. First on each row: `structuredWarnings` to one entry per code (`code`, `count`, `remediationViolatorIds`), the two object lists to `resizedAncestorIds` and `movedObjectIds`, and the two connection lists to `skippedDueToNestingCount` and `skippedByCapCount`. If even the ids do not fit, the rows carry no notices and `result.noticeTotals` gives the counts for the whole call.
- **What is never shortened.** Every failed operation; the reason and the full row of every skipped one; every `deletion` report and what a removal took, because neither can be read again. A reply holding many of those can pass the limit.

Stored proposals and approval cards keep the full data.

### Render Staleness Stamp (`export-view`)

`export-view` stamps every response with the model's monotonic mutation counter (the same `getModelVersion()` token described under `_meta.modelVersion`) so a consumer can detect that a render predates a later model change — i.e. the exported image is stale. The value is read **once, after the export**, so every response path reports the same number, and it lands in a format-appropriate slot:

- **Inline modes** (`png`, `jpg`, `svg`, `pdf` returned base64/blob) — a top-level `modelVersion` field on the image wrapper (alongside `metadata`).
- **File mode** (written to disk) — `_meta.modelVersion`, via the standard envelope.

The counter is **decimal-encoded; compare it as an integer, not a string** (a lexicographic compare would order `"10"` before `"9"`). Against a later `assess-layout` `_meta.modelVersion`: if the export's `modelVersion` is numerically **lower**, the model changed after the render and the image should be re-exported before relying on it for a visual close-out. (Before this change the inline formats carried no version and the file mode stamped `null`.)

### Implementation Notes

- Jackson ObjectMapper with `NON_NULL` inclusion (null fields omitted from JSON)
- CamelCase field names (Jackson default for Java records)
- LinkedHashMap for predictable field ordering
- Single shared ObjectMapper instance (thread-safe after configuration)

**Source:** `response/ResponseFormatter.java`

### Replies read after the write

A change that runs replies with what the model holds once the write has landed, never with the request
or with what the server planned before the write:

- **Immediate and approved changes are read back.** After the command ran, the reply is rebuilt from
  the model: an element, relationship, view or folder in full, as its read tool maps it; a moved
  object's folder path; a placed or updated view object's bounds and parent (its styling is the
  prepare's), and an `add-to-view`'s auto-connections still on the view; a view connection in full,
  ends and bendpoints included; `update-model`'s name, purpose and properties; a created or updated
  specialization's name, concept type and image. Any other reply is the prepare's. An approved
  proposal replies the same way, read after the human's approval dispatched it. A create that found
  its duplicate keeps its own reply, `alreadyExisted` included.
- **A queued update previews what its commit writes.** `update-element`, `update-relationship` and
  `update-view` in a batch reply under `preview` with the values the commit writes; fields the call
  leaves alone are as the model holds them before the batch commits.
- **`bulk-mutate` rows say what was taken.** A `clear-view` row carries `elementsRemoved`,
  `connectionsRemoved` and `nonArchimateObjectsRemoved`, a `remove-from-view` row
  `cascadeRemovedViewObjectIds` and `cascadeRemovedConnectionIds`, and a `delete-specialization` row
  `clearedFromConcepts`, as the standalone replies do. Each is what that operation took when it ran:
  what an earlier operation in the call had already taken is not in it. A row whose operation declined
  has none of them. An `add-group-to-view` row carries `childViewObjectIds`, what the group holds once
  the whole call has run. In a call that was queued or awaits approval these fields are the projection,
  as `deletion` is.
- **Counts are measured.** A delete, `clear-view`, `remove-from-view` and `delete-specialization` count
  what the model lost by comparing it before and after the write.
- **`save-model` reads the file back.** `file`, `fileSize` and `dirty` are read after the write.
  `keptCopy` names the server's copy of the version the save replaced and `keptImages` the folder with
  the image files it deleted; each is absent when no copy was due. A save waiting for approval replies
  with `proposal` and a `preview` of the file, whether it exists, and that every unsaved change is
  included, also with approval mode off. A `create-model` waiting for approval gives no id: the model
  gets one when it is created, and `get-models` then lists it.
- **Queued changes stay under `preview`.** Inside an open batch nothing has run; the preview is what the
  batch will land, and is held to equal the model once the batch commits.
- **`remove-from-view` lists what went, by kind.** `cascadeRemovedConnectionIds` names every connection
  the removal took and `cascadeRemovedViewObjectIds` every view object nested inside the removed one;
  each is omitted when empty. The approval card and `nextSteps` count both kinds. One undo puts every
  connection back at its place in both of its ends' connection lists.
- **Layout replies name what else moved.** `auto-layout-and-route`, in ELK and grouped mode, lists in
  `movedObjects` the objects anchored to what it laid out, each at the rectangle it landed at; grouped
  mode also lists a top-level group it re-fitted in `nestedContainersFitted`; `optimize-group-order` names a group it
  re-fitted in `resizedElements` and the objects anchored to what it reordered in `movedObjects`, absent when
  nothing was anchored. `layout-within-group`, `arrange-groups` and `adjust-view-spacing` list the objects
  anchored to what they moved or re-sized in `movedObjects` too, and the three spacing recommendation tools in
  `adjustResult.movedObjects`, beside `resizedElements`. In `arrange-groups` such an object stays in `unhandled`:
  it was carried along, not arranged.
- **Layout replies name an anchored object left in a bad place.** `layout-within-group`, `arrange-groups`,
  `layout-flat-view`, `optimize-group-order` and grouped `auto-layout-and-route` add up to three entries to
  `structuredWarnings`, one per code: `ANCHORED_OBJECT_OUTSIDE_CONTAINER`, `ANCHORED_OBJECT_OVERLAPS` and
  `ANCHORED_OBJECT_OFF_CANVAS`. `remediationViolatorIds` are the anchored objects, `remediationTool` is
  `update-view-object`. The field is new on `arrange-groups`, `layout-flat-view` and `optimize-group-order`,
  and absent there when there is nothing to name.
- **`apply-positions` and `layout-flat-view` list what they placed.** `movedObjects` names every object
  the call placed (and, for `apply-positions`, every container it re-fitted; for `layout-flat-view`, every
  object anchored to what it placed), at the rectangle it lands at; omitted when empty.
- **Grouped `auto-layout-and-route` with `keepArrangements: true` names the rows and columns it kept** in
  `keptArrangements` (`viewObjectId`, `name`, `arrangement`), an empty list when there were none.
- **`add-image-to-model` reports the size the archive holds**, read from the stored image.
- **Egress warnings cover every route written.** `auto-route-connections` emits `EGRESS_LIFT_LAYOUT_BOUND`
  and `EGRESS_LIFT_PRE_GATED` after its last pass, adding each `autoNudge` re-route's outcome to the
  first pass's, and judges the violated routes `force` writes as well as the clear ones.
  `auto-layout-and-route` emits the same codes for the routes it writes and sets `egressCoverage`:
  `"checked"` when the orthogonal router routed them, `"not-checked"` when they are ELK's own and no
  egress check ran.
- **`create-specialization` and `update-specialization` warn** with
  `SPECIALIZATION_IMAGE_LARGER_THAN_ICON` when the image they set is wider or taller than 48 px, naming
  its natural size: Archi draws a specialization's image at that size. No warning is given when the
  size cannot be read.

## Error Responses

All errors follow a structured format for consistent LLM parsing.

### Structure

```json
{
  "error": {
    "code": "ELEMENT_NOT_FOUND",
    "message": "No element found with ID 'xyz-789'",
    "details": "The model contains 2,341 elements.",
    "suggestedCorrection": "Use search-elements with a name query to find the element",
    "archiMateReference": null
  }
}
```

| Field | Required | Description |
|-------|----------|-------------|
| `code` | Yes | Machine-readable error code from `ErrorCode` enum |
| `message` | Yes | User-facing error description |
| `details` | No | Technical context |
| `suggestedCorrection` | No | Actionable fix suggestion |
| `archiMateReference` | No | Link to ArchiMate specification |

### Error Code Categories

| Category | Codes |
|----------|-------|
| **Query errors** | ELEMENT_NOT_FOUND, RELATIONSHIP_NOT_FOUND, VIEW_NOT_FOUND, FOLDER_NOT_FOUND, VIEW_OBJECT_NOT_FOUND, OBJECT_NOT_FOUND, IMAGE_NOT_FOUND, SOURCE_ELEMENT_NOT_FOUND, TARGET_ELEMENT_NOT_FOUND |
| **Mutation errors** | MUTATION_FAILED, RELATIONSHIP_NOT_ALLOWED, RELATIONSHIP_MISMATCH, POTENTIAL_DUPLICATES, CONNECTION_ALREADY_ON_VIEW |
| **Folder errors** | FOLDER_NOT_EMPTY, CANNOT_DELETE_DEFAULT_FOLDER, CANNOT_MOVE_DEFAULT_FOLDER, CANNOT_CREATE_ROOT_FOLDER, CIRCULAR_FOLDER_REFERENCE, ALREADY_IN_TARGET_FOLDER, INVALID_MOVE_TARGET, FOLDER_LAYER_MISMATCH |
| **Validation errors** | INVALID_PARAMETER, BULK_VALIDATION_FAILED, INVALID_ELEMENT_TYPE, INVALID_RELATIONSHIP_TYPE, INVALID_CURSOR, FORMAT_NOT_AVAILABLE |
| **Model addressing** | MODEL_AMBIGUOUS, MODEL_NOT_OPEN, MODEL_COPIES_AMBIGUOUS, BATCH_MODEL_MISMATCH, MODEL_SHARED, BOUND_MODEL_CLOSED, BOUND_MODEL_NOT_ACTIVE |
| **Mode errors** | BATCH_NOT_ACTIVE, BATCH_ALREADY_ACTIVE |
| **State errors** | MODEL_NOT_LOADED, PROPOSAL_STALE |
| **System errors** | INTERNAL_ERROR |

`PROPOSAL_STALE` is raised on the human's approve seam in Archi only, when a proposal no longer describes what approving it would do; the proposal stays queued and its card shows the reason. No tool returns it to an agent.

`INVALID_ELEMENT_TYPE` and `INVALID_RELATIONSHIP_TYPE` also answer an abstract ArchiMate type (`BusinessElement`, `StructuralRelationship`, …), naming concrete types to use instead. An `INTERNAL_ERROR` is written to the Archi log with its stack trace; a caller's own mistake is never answered as one.

**Unknown arguments are refused, on every tool.** Nothing validates a call against the tool's input schema, so before any tool runs the call scope refuses an argument the tool does not read with `INVALID_PARAMETER`, naming every such key and the keys the tool accepts; nothing is written, queued or proposed. `bulk-mutate` applies the same rule to each operation's `params`, as that operation's failure row. A call missing a required argument still reaches the tool, which names a near-miss spelling (see `model/ToolArguments.java`, `model/ParamNameDiagnostics.java`).

**Declared arguments are read strictly, by one rule on a tool and its bulk operation.** A boolean argument takes a JSON boolean or the string `"true"`/`"false"` in any case. Any other value (`"yes"`, `1`, `""`) is refused naming the key and the value, instead of being read as `false` or as the default. An id or type filter whose absence means "act on all" (`connectionIds`, `elementIds`, `relationshipTypes`, `relationshipIds`, `groupIds`) refuses a value that is not an array, an empty array, and an entry that is not a non-empty string: omit the filter to act on everything. `auto-route-connections` `snapThreshold`/`perimeterMargin` take any whole number and clamp it as published; a fraction or a string is refused. Every other whole-number argument (coordinates, sizes, styling numbers, layout options, `limit`, `depth`, `steps`, bendpoint coordinates) is read the same way: `20` and `20.0` are read, and a fraction, a string, a boolean or a value past the integer range is refused rather than truncated, read as the default or wrapped round; its published range is checked after the read. A string argument such as `set-session-filter` `type` or `create-view` `connectionRouterType` refuses a blank or non-string value instead of reading it as absent. A `bulk-mutate` operation that cannot honour a key its tool declares refuses it as that operation's row, instead of dropping it: `update-view-object` there refuses the four anchor keys and `parentViewObjectId`, which the tool itself takes. A note's `position` (`above-content`/`below-content`) is refused in `bulk-mutate` and inside `begin-batch` when an earlier operation of the call or the batch has changed the view's content, because that change has not run when the note is placed (see `model/ToolArguments.java`, `model/QueuedViewGeometry.java`).

**Source:** `response/ErrorResponse.java`, `response/ErrorCode.java`

## Session Management

The `SessionManager` maintains per-session state including filters, field selection, and query caching.

### Session Filters

```mermaid
flowchart LR
    C["Client"] -->|"set-session-filter\ntype=ApplicationComponent"| SM["SessionManager"]
    SM -->|"Store filter"| SS["SessionState"]
    C -->|"search-elements"| H["Handler"]
    H -->|"getEffectiveType()"| SM
    SM -->|"Return filter"| H
    H -->|"Apply filter\nto query"| M["Model"]
```

**Available filters:**

| Filter | Values | Effect |
|--------|--------|--------|
| `type` | Any ArchiMate element type | Only return elements of this type |
| `layer` | Business, Application, Technology, etc. | Only return elements in this layer |
| `fields` | `"minimal"`, `"standard"`, `"full"` | Control response verbosity |
| `exclude` | Array of field names | Additional fields to exclude |

**Precedence:** Per-query parameters override session filters. Session filters apply when the query omits the parameter.

**Reach on `get-view-contents`.** `fields` routes only the element and relationship rows through its verbosity filter. A `format: "graph"` edge names its `type`, `sourceId` and `targetId` at every preset, `minimal` included; an `exclude` of `type` leaves the type out. The other arrays a view response carries — `visualMetadata`, `connections`, `groups`, `notes`, `images`, `viewReferences` and `nonArchimateConnections` — go in whole at every preset, so `exclude` is the parameter that drops a whole visual array and is normally the one that moves the response size. Both are inert on `format: "summary"` and `format: "tree"`, which return before the field selector runs.

### Dry runs

`dryRun: true` on `search-elements`, `search-relationships`, `get-views`, `get-view-contents` and `get-relationships` answers with `dryRun` instead of a result: `estimatedResultCount`, `estimatedTokens`, `recommendedPreset`, `recommendation` and, when they apply, `assumptions`.

- **What is measured.** The elements the reply would carry, at the chosen `fields` preset and `exclude`, so documentation and properties count at their real length. `get-relationships` measures them at `depth` 2 and 3 and when traversing; at `depth` 1, the default, its element summaries are priced at a typical width. Relationships, views, notes and visual arrays are always priced at a typical width. For a reply made mostly of measured elements, the estimate is held to within 20% of the real JSON reply from about 100 rows; long text in the other rows, such as notes or relationship documentation, can take it further off.
- **`assumptions`** is a list of sentences, absent when there is nothing to state. It says when a `graph` or `summary` was asked for and the figure prices JSON (`get-view-contents` prices the format asked for), when more results match than one page holds, and that depth 3 of `get-relationships` assumes a typical number of relationships for each connected element.

### Session Caching

- Query results are cached per session, with keys encoding the model instance, the command name and the effective filters
- Model versions are tracked per session and per model instance, so one model's changes never stale another's cached answers
- `dryRun=true` queries neither read the cache nor fill it: an estimate is always measured on the model as it is

### Model Change Detection

The SessionManager implements `ModelChangeListener`, and keeps every session's state when models open, close or change:

1. **The active model changes:** nothing is cleared. Caches and versions are keyed by model instance, so a different active model is simply a different key, and session filters belong to their session.
2. **A model closes:** only the cache entries and version tracking keyed by that model instance are dropped.

A query on a model that changed since the session last read it sets `_meta.modelChanged = true`.

### Session ID

Extracted from the MCP exchange. Falls back to `"default"` if unavailable.

### Session end

A session's state is forgotten when the idle sweep evicts it (24 hours without a call) or, on the streamable transport, as soon as its client ends it with a successful HTTP `DELETE` on `/mcp`; a `DELETE` the transport refuses (an unknown id) forgets nothing. Either way, the session's filters, cache and model-version tracking are dropped, and so are its hold on the model it last acted on and its chosen default model, so another session's `undo` and `redo` are no longer refused with `MODEL_SHARED` on its account. An open batch and pending proposals of the session are not discarded. A call of that session still running when it ends, or a human later approving one of its proposals, records the hold again; that hold then lapses 15 minutes after it was recorded. The legacy `/sse` transport has no such request; a session there stops holding a model 15 minutes after its last call on it.

**Source:** `session/SessionManager.java`, `handlers/SessionHandler.java`, `server/SessionEndHandler.java`

## MCP Resources

The plugin serves static reference materials as MCP Resources via the `ResourceHandler`.

### Available Resources

**Prompts (workflow templates):**

| URI | Name | Content |
|-----|------|---------|
| `archimate://prompts/model-exploration-guide` | Model Exploration Guide | Strategy for efficient model exploration |
| `archimate://prompts/explore-dependencies` | Explore Dependencies | Systematic dependency analysis workflow |
| `archimate://prompts/landscape-overview` | Landscape Overview | Architecture landscape summary generation |
| `archimate://prompts/routing-preconditions-checklist` | Routing Preconditions Checklist | Single-page checklist for LLM agents to fetch before invoking `auto-route-connections` or `auto-layout-and-route` on a non-trivial view |

**References (domain knowledge):**

| URI | Name | Content |
|-----|------|---------|
| `archimate://reference/archimate-layers` | ArchiMate Layers Reference | All layers with element types, plus a concept-to-element-type decision aid |
| `archimate://reference/archimate-relationships` | ArchiMate Relationships Reference | Relationship types with valid combinations and semantic-attribute parameters (`accessType`, `associationDirected`, `influenceStrength`) |
| `archimate://reference/archimate-specializations` | ArchiMate Specializations Reference | Specialization vocabulary, identity rules, when-to-use guidance, tool pipeline, icon support |
| `archimate://reference/archimate-view-patterns` | ArchiMate View Patterns | Layout, diagramming best practices, label expressions, styling completeness, image and view-reference visuals |

**Viewpoint recipes (progressive-disclosure layout library):**

| URI | Name | Content |
|-----|------|---------|
| `archimate://recipes/index` | Recipe Selector | Fetch first. Conventional-vs-non-conventional decision table, invariant build sequence, family selector |
| `archimate://recipes/application-integration` | Application Integration Recipe | Hub-and-spoke recipe for Application Cooperation / Integration views |
| `archimate://recipes/behaviour-process-flow` | Behaviour / Process Flow Recipe | Swimlane recipe for Business Process Cooperation, plus Service Design / Customer Journey band layout |
| `archimate://recipes/motivation` | Motivation Recipe | Directed influence-chain recipe (stakeholder → driver → assessment → goal → requirement) |
| `archimate://recipes/technology-deployment` | Technology Deployment Recipe | Nested-deployment recipe — nodes as containers with deployed software/artifacts, wired by network paths |
| `archimate://recipes/roadmap-migration` | Roadmap / Migration Recipe | Left-to-right plateau-timeline recipe for Implementation & Migration views |

**Tool reference (a tool's full text, also served as a resource):**

| URI | Name | Content |
|-----|------|---------|
| `archimate://tools/{tool-name}` | Tool reference — {tool-name} | The tool's description and every parameter text in their full form, word for word. One for each of 48 tools; the description names its URI. Nine of them (the long layout and batch tools) serve a shorter description, and the topic holds their full text; the other 39 serve the same text in the tool list. |
| `archimate://tools/shared-parameters` | Tool reference — shared parameters | The longer form of parameter texts several tools share (`modelId`, `x`/`y`, the style and image parameters). |

A shorter description keeps the tool's purpose, its required parameters and its warnings near its
start, so an agent that never reads the topic still sees what stops a mistake. Only nine tools have
one: agents built views less reliably when most tools' texts were shortened.

**Warnings about one `assess-layout` metric are in the reply.** The description of `assess-layout` stays
within the 16,384 characters Claude Code shows of a tool it loads on demand. What an agent must know
before the call is there, and so are the warnings without which a zero or clean value misleads. A
warning about a single metric that matters once the metric has a finding (how to fix it, what its count
leaves out) is in the reply that reports the finding, as one or two entries that start with the metric's
field name, such as `noteClipCount: Re-send the note's ...`. It is in `warnings` in a compact reply and
in `nextSteps` in a full one, and absent when the metric is clean. A reply for `scope: "all-views"`
carries each once, for the metrics its map reports. Some entries also say what a count leaves out by
design, such as a note nested in a container; those are seen only when the count is above zero, or in
the topic. On a read-only server an entry that names a tool the server does not offer is dropped, as
every such step is. What the count means is therefore an entry of its own, which stays. Where that
sentence only makes sense next to the remedy, both are dropped: `noteClipCount` and
`connectionRedundantBendpointCount` have no entry on a read-only server, and
`offFaceParallelTerminalCount` loses the sentence on how it caps the rating. The topic above has them
all.

Total resource count: 63 (14 guidance resources and 49 tool-reference topics).

### Resource Templates

The same URIs are also advertised as MCP resource templates, one per namespace:

| Template | Expands to |
|----------|-----------|
| `archimate://prompts/{name}` | the 4 prompt resources |
| `archimate://reference/{name}` | the 4 reference resources |
| `archimate://recipes/{name}` | the 6 recipe resources |
| `archimate://tools/{name}` | the 49 tool-reference topics |

A URI-template variable matches exactly one path segment, and every resource URI is exactly two
segments, so these templates expand to the URIs listed above **verbatim** — no URI is renamed and no
placeholder parameter is introduced. This matters: the guidance pointers embedded in tool
descriptions and tool responses name the concrete two-segment form, so a template that did not match
them would leave those pointers unreachable.

Templates are additive. Clients that read static resources are unaffected; clients that implement
only `resources/templates/list` gain a route to the same bodies.

### The `get-guidance` Tool

Not every MCP client exposes resource reads to the model. Because this server points agents at
`archimate://` URIs from inside tool descriptions and tool responses, the same content is also
reachable through a tool — the one MCP surface every client implements.

| Call | Returns |
|------|---------|
| `get-guidance` (no arguments) | the catalogue: every available uri with its name and description, no bodies |
| `get-guidance` with `uri` | that resource's full markdown body |

An unknown `uri` returns a structured `INVALID_PARAMETER` error naming the URI and listing the valid
ones — never an empty success.

`get-guidance` is read-only and touches no model state. The catalogue, the MCP resource
registrations and the resource templates are all derived from one declaration in `ResourceHandler`,
so the two delivery routes cannot drift apart.

**Interim workaround, no rebuild required.** On a client that supports neither resource reads nor
this tool, dump the resource bodies you need (the 14 guidance resources, and any `archimate://tools/` topic) to local files and reference them as `file://` entries in the
client's own agent configuration.

### Loading and Serving

1. Resource bodies load from the classpath on first use and are cached in memory
2. LLM clients request resources via URI, via an expanded template URI, or via `get-guidance`
3. The resource routes return `TextResourceContents` with MIME type `text/markdown`;
   `get-guidance` returns the same body inside the standard response envelope

A contract test (`GuidancePointerReachabilityTest`) scans the shipped source for every
`archimate://` URI and asserts each one resolves in the catalogue, so a pointer that names a
non-existent resource fails the build rather than surfacing as an agent that cannot follow it.

**Source:** `handlers/ResourceHandler.java`, `net.vheerden.archi.mcp/resources/`

## Transport Layer

The plugin embeds a Jetty server supporting two MCP transport protocols.

### Dual Transport

| Transport | Endpoint | Protocol | Primary Client |
|-----------|----------|----------|----------------|
| Streamable-HTTP | `/mcp` | Stateful HTTP | Claude CLI |
| Server-Sent Events (SSE) | `/sse` | SSE streaming | Cline |

Both transports serve the same tool and resource registrations. Tools registered at runtime are added to both simultaneously.

The server negotiates MCP protocol versions up to `2025-06-18`: a client that asks for a later version is answered with `2025-06-18`, and one that asks for `2025-03-26` or `2024-11-05` gets the version it asked for. `serverInfo.version` in the `initialize` reply is the installed plug-in's version, build stamp included.

**Clients that speak only stdio** (Claude Desktop's configuration file, for one) reach the server through a bridge that runs as a local process: `mcp-remote` (Node.js) passes the client's own `initialize` through, while `mcp-proxy` (Python) ends the session itself and re-serves the server through the Python MCP SDK. The README gives both configurations.

### TLS/HTTPS

Optional TLS support via PKCS12/JKS keystore:

- When enabled, both endpoints use HTTPS
- Self-signed certificate generation available via preferences
- Keystore path and password configured in Archi preferences
- Validated at startup (path existence, password correctness)

### Authentication (Bearer Token)

Optional, opt-in bearer-token authentication enforced by `BearerTokenAuthHandler`, a Jetty `Handler.Wrapper` that runs *before* either transport servlet. It is the orthogonal complement to TLS: TLS encrypts the channel, the bearer token authenticates the caller.

- **Off by default** (`PREF_AUTH_TOKEN_ENABLED = false`) so existing clients are unaffected until a user opts in.
- When enabled, **every request to both `/mcp` and `/sse`** must carry an `Authorization: Bearer <token>` header. The `Bearer` scheme keyword is matched case-insensitively; the token value is matched exactly.
- A missing or invalid token returns **`401 Unauthorized`** with a `WWW-Authenticate: Bearer realm="MCP Server"` challenge (RFC 7235 / RFC 6750). The 401 body is the same JSON-RPC error envelope as every other HTTP-level error (`-32600`, `data.httpStatus: 401`).
- The presented token is compared to the stored token in **constant time** (both SHA-256-digested, compared via `MessageDigest.isEqual`), so neither the value nor the length leaks via timing. The token value is never logged.
- **Fail-closed:** if enabled but the token cannot be read from secure storage at startup, the server starts with an unmatchable random token so every request is rejected rather than served unauthenticated.

The token itself is managed by `BearerTokenStore`: a 256-bit `SecureRandom` value, URL-safe Base64 without padding (43 characters), generated and regenerated from the preferences page and persisted in **Equinox secure storage** (never written to plaintext preferences). Regenerating invalidates the old token — every client must update its `Authorization` header.

This composes with the loopback/DNS-rebinding `OriginHostValidationHandler` (which returns `403` for disallowed `Origin`/`Host` on a browser, loopback bind only): Origin/Host validation is the outer guard, the bearer token the inner one enforced on every request regardless of bind address.

**Source:** `server/BearerTokenAuthHandler.java`, `server/BearerTokenStore.java`

### Request Validation (charset / UTF-8)

The wire protocol is JSON, which MCP requires to be UTF-8. Two default-on Jetty `Handler.Wrapper`s reject a mis-encoded request body with **HTTP 415**, rendered as the canonical JSON-RPC error envelope (`-32600`, `data.httpStatus: 415`) by the shared `JsonErrorHandler`:

- **`RequestCharsetValidationHandler`** — a header-only check. It rejects any request whose `Content-Type` declares a non-UTF-8 `charset` (e.g. `charset=iso-8859-1`). It never reads the body, so it composes cleanly with the async transport servlets and the size cap; charset extraction reuses Jetty's `MimeTypes.getCharsetFromContentType`, and the header is lowercased first so a case-insensitive parameter name (`CHARSET=`) cannot bypass it. No charset, or `charset=utf-8`, passes through unchanged.
- **`RequestBodyUtf8ValidationHandler`** — a body-scanning check that catches an *undeclared* mis-encoded body (a client sending ISO-8859-1 / Windows-1252 bytes with **no** charset, which the header check cannot see). For a POST it reads the body once via `Content.Source.asByteBuffer` (still bounded by the outer size cap, so the 32 MiB / 413 limit applies), tests strict UTF-8 **well-formedness** with a `CharsetDecoder` in REPORT mode — *not* a `U+FFFD`-literal scan, so a body legitimately containing a genuine replacement character is accepted — and either returns 415 or replays the identical bytes to the servlet via a `Request.Wrapper`.

Each has a kill switch (`-Darchi.mcp.rejectNonUtf8=false`, `-Darchi.mcp.scanBodyUtf8=false`). Both live in the `server/` layer, which stays Jetty/JDK-only (no Jackson).

#### Guard chain ordering

The Jetty handler wrappers are nested **outermost-first**, so a request passes the DoS and security gates before the request-correctness gates:

```text
SizeLimit → Origin/Host → Bearer → charset-header → body-UTF-8 → session-end → transport servlet
```

`SessionEndHandler` (innermost) never answers a request itself: it watches for a client ending its streamable session with an HTTP `DELETE` on `/mcp` carrying `Mcp-Session-Id`, and once that response completes with a 2xx it tells the session manager, which forgets the session (see [Session Management](#session-management)). The MCP SDK's transport closes the session but exposes no hook for it, so the end is observed at the HTTP layer.

The DoS gate (`SizeLimitHandler`) is outermost; the security gates (Origin/Host, then Bearer) come next, so an unauthenticated or bad-origin client receives `403`/`401` **before** any body-correctness work; the two charset gates are innermost, just in front of the servlet.

**Source:** `server/RequestCharsetValidationHandler.java`, `server/RequestBodyUtf8ValidationHandler.java`, `server/JsonErrorHandler.java`

### Server Lifecycle

```mermaid
stateDiagram-v2
    [*] --> STOPPED
    STOPPED --> STARTING: start()
    STARTING --> RUNNING: Success
    STARTING --> ERROR: Failure
    RUNNING --> STOPPING: stop()
    STOPPING --> STOPPED: Success
    STOPPING --> ERROR: Failure
    ERROR --> STOPPED: Reset
```

**Startup errors** are mapped to user-friendly messages:

| Error Code | Message |
|------------|---------|
| `PORT_IN_USE` | Port already in use |
| `INVALID_BIND_ADDRESS` | Invalid bind address |
| `INVALID_TLS_CONFIG` | TLS configuration error |

### Listener Pattern

Components register for server state changes via `McpServerStateListener`:

```java
manager.addStateListener((oldState, newState) -> {
    // React to STOPPED, STARTING, RUNNING, STOPPING, ERROR
});
```

**Source:** `server/McpServerManager.java`, `server/TransportConfig.java`

---

**See also:** [Architecture Overview](architecture.md) | [Mutation Model](mutation-model.md) | [Extension Guide](extension-guide.md)

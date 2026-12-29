# create-element

The full reference for `create-element`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Create a new ArchiMate element. Picking the right element type matters — if unsure, consult the concept-to-element-type decision aid in archimate://reference/archimate-layers (Component vs Service, Process vs Function, Node vs Component, Actor vs Role). Checks for potential duplicates of the same type before creating — if similar elements are found, returns them for review instead of creating. Use force: true to skip duplicate detection. If folderId targets a folder whose ArchiMate layer is illegal for the element type (e.g. a Junction under the Application folder), the request is rejected up front with FOLDER_LAYER_MISMATCH rather than failing later when Archi saves the model. Required: type, name. Optional: documentation, properties, folderId, force, source, specialization. Source traceability: provide source map to tag the element with provenance metadata (keys auto-prefixed with 'mcp.source.'). A source key that already carries the prefix, or whose prefixed form collides with a properties entry of the same name, is rejected rather than silently double-prefixed or overwriting the caller's value. It is a create-time parameter on every path this tool has, bulk-mutate included. To add or correct provenance afterwards, write the same keys through update-element's properties map with the 'mcp.source.' prefix spelled out; no update tool takes a source map. Specialization: provide a profile name to create the element as a domain-specific subtype (e.g., 'Cloud Server' Node). The profile is auto-created on first use and reused (case-insensitive) thereafter. Two elements with the same name but different specializations are NOT considered duplicates. NOTE: visual styling (figureType, textAlignment, verticalTextAlignment, colours) is placement-time, not creation-time — set it on the subsequent add-to-view call. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. Related: get-or-create-element (idempotent creation), search-elements (find existing), get-folders (discover folder IDs), create-relationship (connect elements), list-specializations. Any archimate:// URI named here can also be read by calling get-guidance with that uri, for clients that do not expose MCP resources.

## Parameters

### `type`

ArchiMate element type (e.g., 'BusinessActor', 'ApplicationComponent', 'Node', 'Stakeholder'). Must be a valid EClass name from IArchimatePackage.

### `name`

Name for the new element

### `documentation`

Optional documentation text for the element

### `properties`

Optional key-value properties map (e.g., {"status": "active"})

### `folderId`

Optional folder ID to place the element in. Use get-folders to discover available folders. The folder must be under the correct root folder for the element's ArchiMate layer (e.g., Strategy elements in Strategy subfolders, Business elements in Business subfolders). If omitted, element is placed in the default folder for its type.

### `force`

Skip duplicate detection and create immediately. Use when you have already reviewed potential duplicates and confirmed creation is needed.

### `source`

Optional source traceability map. Keys are auto-prefixed with 'mcp.source.' in element properties (e.g., {"tool": "import-script"} becomes property 'mcp.source.tool' = 'import-script'). A source key that already carries the prefix, or whose prefixed form collides with a properties entry of the same name, is rejected rather than silently double-prefixed or overwriting the caller's value.

### `specialization`

Optional specialization (profile) name to assign as the element's primary specialization (e.g., 'Cloud Server' for a Node, 'Microservice' for an ApplicationComponent). Profile lookup is case-insensitive and scoped by element type. If a profile with this name and type does not exist in the model, it is auto-created. Profile creation and element creation are wrapped in a single undoable operation.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

# set-session-filter

The full reference for `set-session-filter`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Session] Set persistent filters and field selection that apply to all subsequent queries in this session. Essential for large models — scope analysis to a specific layer or element type to reduce noise and token usage. Field selection controls response verbosity across all tools. Use clear=true to remove all session filters and field selection. Filters apply to: search-elements, get-element, get-views, get-view-contents, get-relationships.

## Parameters

### `type`

ArchiMate element type to filter by in subsequent queries. Example: 'ApplicationComponent', 'BusinessProcess'.

### `layer`

ArchiMate layer to filter by in subsequent queries. Valid values: Business, Application, Technology, Physical, Strategy, Motivation, Implementation & Migration.

### `clear`

Set to true to remove all session filters and field selection. If combined with type/layer/fields/exclude, clears first then sets new values.

### `fields`

Field verbosity preset for element/view data in subsequent queries. 'minimal' returns only id and name. 'standard' (default) returns id, name, type, layer, documentation, properties. 'full' returns all available fields.

### `exclude`

Fields to exclude from element/view data in subsequent queries. Applied after fields preset. Valid values: connectionRouterType, connections, documentation, folderPath, groups, images, layer, nonArchimateConnections, notes, properties, specialization, type, viewReferences, viewpointType, visualMetadata. Note: id and name cannot be excluded.

# get-views

The full reference for `get-views`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Views] List all views (diagrams) in the ArchiMate model. Optionally filter by viewpoint type or name substring. Results are paginated if they exceed the limit. Use the cursor from _meta.cursor to retrieve subsequent pages. Use 'fields' to control response verbosity and 'exclude' to omit specific fields. Set dryRun=true to get a cost estimate without returning results. Set format=graph for node/edge structure, format=summary for condensed text overview. Related: get-view-contents (explore a specific diagram), search-elements (find elements without browsing views).

## Parameters

### `viewpoint`

Optional viewpoint name to filter views (e.g., 'Application Usage')

### `name`

Filter views by name (case-insensitive substring match). Example: 'Application' returns all views with 'application' in the name.

### `fields`

Field verbosity preset for view data. 'minimal' returns only id and name. 'standard' (default) returns id, name, viewpointType, folderPath. 'full' returns all available fields.

### `exclude`

Fields to exclude from view data. Applied after fields preset. Valid values: connectionRouterType, documentation, folderPath, properties, viewpointType. Note: id and name cannot be excluded.

### `limit`

Maximum number of results per page (1-500). Default: 50. Use with cursor for pagination.

### `cursor`

Pagination cursor from a previous response's _meta.cursor. When provided, retrieves the next page of results. Cursor parameters override viewpoint and name parameters.

### `dryRun`

Set to true to get a cost estimate without returning results. Returns estimated result count, token size, and recommended field preset. Ignores cursor and limit parameters.

### `format`

Response format. 'json' (default) returns standard result array. 'graph' returns nodes/edges structure (nodes = views, edges = empty). 'summary' returns condensed natural language overview with viewpoint distributions.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

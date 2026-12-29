# search-elements

The full reference for `search-elements`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Search] Search across all ArchiMate elements by text, optionally filtered by element type and/or layer. Matches against element names, documentation, and property values using case-insensitive substring matching. The primary exploration tool for medium and large models. Use query='' to list all elements. Use type/layer filters to narrow results efficiently. Results are paginated if they exceed the limit. Use the cursor from _meta.cursor to retrieve subsequent pages. Use 'fields' to control response verbosity and 'exclude' to omit specific fields. Set dryRun=true to get a cost estimate without returning results. Set format=graph for node/edge structure, format=summary for condensed text overview. Results include specialization field for each element. Supports optional specialization filter for exact-match filtering by specialization name. Related: get-element (full details by ID), get-relationships (explore connections from a found element).

## Parameters

### `query`

Text to search for across element names, documentation, and property values (case-insensitive substring match). Use an empty string to return all elements (subject to pagination and session filters).

### `type`

Optional ArchiMate element type filter (e.g., 'ApplicationComponent', 'BusinessProcess'). Only elements of this type are returned.

### `layer`

Optional ArchiMate layer filter (e.g., 'Application', 'Technology', 'Business'). Only elements in this layer are returned.

### `specialization`

Optional specialization name filter (exact match, case-insensitive). Only elements with this primary specialization are returned. Use list-specializations to see available specializations.

### `fields`

Field verbosity preset for element data. 'minimal' returns only id and name. 'standard' (default) returns id, name, type, specialization, layer, documentation, properties. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. 'full' returns all available fields.

### `exclude`

Fields to exclude from element data. Applied after fields preset. Valid values: documentation, layer, properties, specialization, type. Note: id and name cannot be excluded.

### `limit`

Maximum number of results per page (1-500). Default: 200. Use with cursor for pagination.

### `cursor`

Pagination cursor from a previous response's _meta.cursor. When provided, retrieves the next page of results. Cursor parameters override query/type/layer parameters.

### `dryRun`

Set to true to get a cost estimate without returning results. Returns estimated result count, token size, and recommended field preset. Ignores cursor and limit parameters. Use before executing expensive queries to choose the most efficient approach.

### `format`

Response format. 'json' (default) returns standard result array. 'graph' returns nodes/edges structure (nodes = elements, edges = empty for search). 'summary' returns condensed natural language overview with type/layer distributions.

### `propertyKeys`

Return only the properties with these keys (an empty value as ""). Omit for all properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

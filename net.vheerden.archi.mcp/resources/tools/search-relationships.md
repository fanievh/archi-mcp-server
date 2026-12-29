# search-relationships

The full reference for `search-relationships`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Search] Search across ALL ArchiMate relationships in the model by text, type, and source/target element layer. No element ID needed. Matches against relationship names, documentation, and property values (case-insensitive substring match). Use query='' to list all relationships. Use type filter to find specific relationship types (e.g., type='FlowRelationship'). Use sourceLayer/targetLayer to find cross-layer relationships (e.g., sourceLayer='Business', targetLayer='Application'). Results are paginated if they exceed the limit. Use fields='full' to include documentation, properties, and resolved source/target names. Even under fields='full' a relationship reports properties only when the relationship has any, so an absent properties field means it carries none rather than that the field was excluded. WHEN TO USE: Find relationships by text/type/layer across the entire model. Supports optional specialization filter for exact-match filtering by specialization name. USE INSTEAD: get-relationships when you have a specific element ID and want its connections.

## Parameters

### `query`

Text to search for across relationship names, documentation, and property values (case-insensitive substring match). Use an empty string to return all relationships (subject to pagination and session filters).

### `type`

Optional ArchiMate relationship type filter (e.g., 'FlowRelationship', 'ServingRelationship', 'AccessRelationship'). Only relationships of this type are returned.

### `sourceLayer`

Optional filter by ArchiMate layer of the SOURCE element (e.g., 'Business', 'Application'). Only relationships where the source element is in this layer are returned.

### `targetLayer`

Optional filter by ArchiMate layer of the TARGET element (e.g., 'Technology', 'Application'). Only relationships where the target element is in this layer are returned. Combine with sourceLayer to find cross-layer relationships (e.g., sourceLayer='Business', targetLayer='Application').

### `specialization`

Optional specialization name filter (exact match, case-insensitive). Only relationships with this primary specialization are returned. Use list-specializations to see available specializations.

### `fields`

Field verbosity preset for relationship data. 'minimal' returns only id and name. 'standard' (default) returns id, name, type, sourceId, targetId. 'full' returns all fields including specialization, documentation, properties, sourceName, targetName.

### `exclude`

Fields to exclude from relationship data. Applied after fields preset. Valid values: documentation, properties, specialization, type. Note: id and name cannot be excluded.

### `limit`

Maximum number of results per page (1-500). Default: 200. Use with cursor for pagination.

### `cursor`

Pagination cursor from a previous response's _meta.cursor. When provided, retrieves the next page of results. Cursor parameters override query/type/layer parameters.

### `dryRun`

Set to true to get a cost estimate without returning results. Returns estimated result count, token size, and recommended field preset.

### `format`

Response format. 'json' (default) returns standard result array. 'graph' returns nodes/edges structure (relationships as edges, source/target elements as nodes). 'summary' returns condensed natural language overview with type distributions.

### `propertyKeys`

Return only the properties with these keys (an empty value as ""). Omit for all properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

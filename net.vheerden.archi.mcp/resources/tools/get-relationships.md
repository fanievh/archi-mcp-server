# get-relationships

The full reference for `get-relationships`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Traversal] Retrieve relationships for an ArchiMate element. Two modes: (1) depth mode (default) — returns direct relationships with configurable depth 0-3 for element expansion. (2) traverse=true — follows relationship chains across multiple hops with direction filtering, cycle detection, and progress indication. Supports filtering by relationship type (excludeTypes/includeTypes), connected element layer (filterLayer), and field selection (fields/exclude). Set dryRun=true to get a cost estimate without returning results. Set format=graph for deduplicated node/edge structure, format=summary for condensed text overview. Relationships include specialization field showing primary specialization name (null if none). A relationship reports properties only when the relationship has any, so an absent properties field means it carries none — not that the field was left out of the selection. Related: get-element (full element details), search-elements (find elements by name).

## Parameters

### `elementId`

The unique identifier of the ArchiMate element to retrieve relationships for.

### `depth`

Level of detail for related elements. 0: relationship IDs only, 1: element summaries (default), 2: full element details, 3: full details with nested relationships. Ignored when traverse is true.

### `traverse`

Enable multi-hop traversal to follow relationship chains transitively. When true, follows relationships across multiple hops up to maxDepth. When false (default), returns only direct relationships.

### `maxDepth`

Maximum number of hops for traversal (1-5). Only used when traverse is true. Default: 3.

### `direction`

Direction to follow relationships during traversal. 'outgoing': follow from source to target. 'incoming': follow from target to source. 'both': follow in both directions (default). Only used when traverse is true.

### `excludeTypes`

Relationship types to exclude from results and traversal. Blacklist approach: relationships of these types are filtered out. Example: ["AssociationRelationship", "InfluenceRelationship"].

### `includeTypes`

Relationship types to include (whitelist). Only relationships of these types are returned. Example: ["ServingRelationship", "RealizationRelationship"].

### `filterLayer`

Filter by the connected element's ArchiMate layer. Only relationships where the connected element belongs to this layer are included. Valid values: Business, Application, Technology, Physical, Strategy, Motivation, Implementation & Migration.

### `fields`

Field verbosity preset for expanded element data within relationships. 'minimal' returns only id and name. 'standard' (default) returns id, name, type, layer, documentation, properties. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. 'full' returns all available fields. Applies to depth 1+ element expansions. At depth 0 it selects the RELATIONSHIP's own fields instead: 'minimal' gives id and name, 'standard' adds type, sourceId, targetId and any semantic attributes, and 'full' adds specialization, documentation, properties and the resolved endpoint names sourceName and targetName.

### `exclude`

Fields to exclude from expanded element data. Applied after fields preset. Valid values: documentation, layer, properties, specialization, type. Note: id and name cannot be excluded.

### `dryRun`

When true, returns a cost estimate (item count, estimated tokens, recommended preset) without returning actual data. Use to preview query cost before executing. Ignores cursor/limit.

### `format`

Response format. 'json' (default) returns standard result structure. 'graph' returns deduplicated nodes/edges (depth mode: elements as nodes, relationships as edges; traverse mode: flattened hops with hopLevel on edges). 'summary' returns condensed natural language overview with relationship type distributions.

### `propertyKeys`

Return only the properties with these keys (an empty value as ""). Omit for all properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

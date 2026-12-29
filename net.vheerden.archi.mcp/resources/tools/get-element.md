# get-element

The full reference for `get-element`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Query] Retrieve ArchiMate element(s) by ID. Use 'id' for a single element or 'ids' for batch retrieval of multiple elements in one call. Use 'fields' to control response verbosity and 'exclude' to omit specific fields. Get element IDs from search-elements or get-view-contents. Response includes specialization field showing the element's primary specialization name (null if none). Related: get-relationships (explore connections), get-view-contents (see in diagrams).

## Parameters

### `id`

The unique identifier of a single ArchiMate element to retrieve. Use this for single element lookup.

### `ids`

Array of element IDs for batch retrieval. Returns all found elements with unfound IDs listed in _meta.notFound. More efficient than multiple get-element calls.

### `fields`

Field verbosity preset for element data. 'minimal' returns only id and name. 'standard' (default) returns id, name, type, layer, documentation, properties. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. 'full' returns all available fields.

### `exclude`

Fields to exclude from element data. Applied after fields preset. Valid values: documentation, layer, properties, specialization, type. Note: id and name cannot be excluded.

### `propertyKeys`

Return only the properties with these keys (an empty value as ""). Omit for all properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

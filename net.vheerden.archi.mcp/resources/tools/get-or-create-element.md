# get-or-create-element

The full reference for `get-or-create-element`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Discovery] Get an existing element or create a new one. Returns the existing element if an exact name+type match exists (case-insensitive), otherwise creates and returns a new element. Ideal for idempotent model building. Required: type, name. Optional: documentation, properties, folderId, source. This tool splits its result differently from other mutations: in batch mode the element is at result.element and result.preview holds only the action marker, whereas under the approval gate the element is nested at result.preview.element — and a newly created element's id there is provisional, because the object is rebuilt on approval and gets a different id. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. Related: create-element (explicit creation with duplicate warnings), search-elements (broader search).

## Parameters

### `type`

ArchiMate element type (e.g., 'BusinessActor', 'ApplicationComponent')

### `name`

Element name to find or create

### `documentation`

Optional documentation text (only used if creating a new element)

### `properties`

Optional key-value properties (only used if creating a new element)

### `folderId`

Optional folder ID (only used if creating a new element). The folder must be under the correct root folder for the element's ArchiMate layer (e.g., Strategy elements in Strategy subfolders). If omitted, element is placed in the default folder for its type.

### `source`

Optional source traceability map (only used if creating). Keys auto-prefixed with 'mcp.source.' in element properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

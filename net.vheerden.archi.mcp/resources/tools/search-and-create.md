# search-and-create

The full reference for `search-and-create`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Discovery] Search for existing elements and create one if none found. Searches first using the query; if results are found, returns them without creating. If no results, creates the specified element automatically. If unsure which createType to use, consult the concept-to-element-type decision aid in archimate://reference/archimate-layers. Required: query, createType, createName. Optional: type (search filter), createDocumentation, createProperties, createFolderId, createSource. This tool splits its result differently from other mutations: in batch mode the element is at result.element and result.preview holds only the action marker, whereas under the approval gate the element is nested at result.preview.element — and a newly created element's id there is provisional, because the object is rebuilt on approval and gets a different id. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. Related: search-elements (search only), create-element (create only). Any archimate:// URI named here can also be read by calling get-guidance with that uri, for clients that do not expose MCP resources.

## Parameters

### `query`

Search query to find existing elements

### `type`

Optional type filter for the search

### `createType`

ArchiMate element type for the new element if search returns no results

### `createName`

Name for the new element if search returns no results

### `createDocumentation`

Optional documentation for the new element

### `createProperties`

Optional properties for the new element

### `createFolderId`

Optional folder ID for the new element. The folder must be under the correct root folder for the element's ArchiMate layer (e.g., Strategy elements in Strategy subfolders). If omitted, element is placed in the default folder for its type.

### `createSource`

Optional source traceability map for the new element. Keys auto-prefixed with 'mcp.source.' in element properties.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

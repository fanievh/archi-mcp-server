# update-element

The full reference for `update-element`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Update an existing ArchiMate element. Requires id. Optional: name (new display name), documentation (new description text), properties (object with key-value pairs; set value to null to remove a property), specialization (new profile name; empty string clears). Only provided fields are modified; omitted fields remain unchanged, and the reply leaves out documentation and properties unless this call set them (full replies keep both). If a property key appears multiple times on the element, only the first occurrence is updated. Specialization semantics: providing a name REPLACES any existing specialization (auto-creating the profile if needed); empty string removes all specializations; omitting leaves them unchanged. Provenance: this tool takes no source map — create-element and create-relationship accept one at create time only. To add or correct source traceability afterwards, put the keys in properties with the 'mcp.source.' prefix spelled out (e.g. 'mcp.source.tool'); that is the same storage a create-time source map produces. Returns the updated id, name, type, layer, documentation, properties; specialization only when set. An element reports documentation and properties only when it has them, so an absent field means the element carries nothing there rather than that it was left out. Pending approval the values are pre-update; in a batch they are the values the commit writes. Related: get-element (inspect before/after), search-elements (find element to update), create-element (create new elements), list-specializations.

## Parameters

### `id`

ID of the element to update

### `name`

New display name for the element (omit to leave unchanged)

### `documentation`

New documentation text for the element (omit to leave unchanged)

### `properties`

Properties to add, update, or remove. Set value to a string to add/update, set value to null to remove the property key. Omit to leave properties unchanged.

### `specialization`

New specialization (profile) name for the element. Profile lookup is case-insensitive and scoped by element type; auto-creates the profile if absent. Setting a value REPLACES any existing specialization. Empty string ("") clears all specializations from the element. Omit to leave the current specialization unchanged.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

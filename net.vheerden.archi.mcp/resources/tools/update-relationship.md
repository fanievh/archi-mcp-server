# update-relationship

The full reference for `update-relationship`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Update an existing ArchiMate relationship's name, documentation, properties, or specialization. Requires id. Only provided fields are modified; omitted fields remain unchanged. Source, target, and type CANNOT be changed — to change these, delete and recreate the relationship. Specialization semantics: providing a name REPLACES any existing specialization (auto-creating the profile if needed); empty string removes all specializations; omitting leaves them unchanged. Optional ArchiMate semantic attributes (type-conditional — each applies only when the relationship is the matching subtype, otherwise rejected): accessType (AccessRelationship — 'access' / 'read' / 'write' / 'readwrite'; use 'access' to set back to unspecified), associationDirected (AssociationRelationship — boolean), influenceStrength (InfluenceRelationship — free text, max 255 chars; empty string clears). Omit to leave unchanged. Provenance: this tool takes no source map — create-element and create-relationship accept one at create time only. To add or correct source traceability afterwards, put the keys in properties with the 'mcp.source.' prefix spelled out (e.g. 'mcp.source.tool'); that is the same storage a create-time source map produces. Returns id, name, type, sourceId, targetId; the resolved endpoint names sourceName and targetName whenever the relationship still has that endpoint; specialization only when set; documentation only when this call set it, and properties only when the relationship has any and this call set them (with full replies on: documentation always, and properties only when the relationship has any). The values are re-read from the model after the write, so clearing documentation returns it as an empty string rather than omitting the field. Pending approval the values are pre-update; in a batch they are the values the commit writes. Related: get-relationships (verify changes), search-relationships (find relationship to update), get-view-contents (check visual representation), list-specializations.

## Parameters

### `id`

ID of the relationship to update

### `name`

New display name for the relationship (omit to leave unchanged). Empty string clears the name (relationships can be unnamed in ArchiMate).

### `documentation`

New documentation text for the relationship (omit to leave unchanged). Empty string clears documentation.

### `properties`

Properties to add, update, or remove. Set value to a string to add/update, set value to null to remove the property key. Omit to leave properties unchanged.

### `specialization`

New specialization (profile) name for the relationship. Profile lookup is case-insensitive and scoped by relationship type; auto-creates the profile if absent. Setting a value REPLACES any existing specialization. Empty string ("") clears all specializations. Omit to leave the current specialization unchanged.

### `accessType`

New access type for AccessRelationship only. 'access' = unspecified; 'read' = data read by source; 'write' = data written by source; 'readwrite' = bidirectional. Omit to leave unchanged. REJECTED if the target relationship is not AccessRelationship.

### `associationDirected`

New directed flag for AssociationRelationship only. true = directional, false = undirected. Omit to leave unchanged. REJECTED if the target relationship is not AssociationRelationship.

### `influenceStrength`

New free-text strength qualifier for InfluenceRelationship only. Empty string clears the value. Max 255 characters. Omit to leave unchanged. REJECTED if the target relationship is not InfluenceRelationship.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

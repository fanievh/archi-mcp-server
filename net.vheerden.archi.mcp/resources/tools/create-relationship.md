# create-relationship

The full reference for `create-relationship`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Create a relationship between two elements. Requires type (e.g., 'ServingRelationship', 'CompositionRelationship'), sourceId, and targetId. ArchiMate specification rules are enforced — invalid source/target/type combinations return detailed errors with valid alternatives. Optional: name, specialization, documentation, properties, source. Provenance can be recorded at create time: documentation takes free text, properties takes a key-value map, and source takes a traceability map whose keys are auto-prefixed with 'mcp.source.' and merged into properties — the same convention create-element uses. A source key that already carries the prefix, or whose prefixed form collides with a properties entry of the same name, is rejected rather than silently double-prefixed or overwriting the caller's value. No follow-up update-relationship call is needed to mark where a relationship came from. Specialization: provide a profile name to create the relationship as a domain-specific subtype (e.g., 'Data Flow' FlowRelationship). The profile is auto-created on first use and reused (case-insensitive) thereafter. Optional ArchiMate semantic attributes (type-conditional, each applies only when the relationship is the matching subtype): accessType (AccessRelationship — enum: 'access' (unspecified) / 'read' / 'write' / 'readwrite'), associationDirected (AssociationRelationship — boolean), influenceStrength (InfluenceRelationship — free text, max 255 chars). Returns id, name, type, sourceId, targetId, and the documentation and properties the relationship actually holds after the write — documentation always, as an empty string when the relationship holds none, and properties only when the relationship has any, so an absent properties field means the relationship carries nothing there rather than that the write was not applied; sourceName and targetName only on a fresh create. A duplicate returns the existing relationship with alreadyExisted: true — absent, not false, otherwise — and omits the two name fields. A duplicate is NOT modified: documentation, properties and source supplied on a create that matches an existing relationship are ignored, and the response reports the existing values. Use update-relationship to change them. Related: get-relationships (verify), get-element (check endpoints), create-element (create endpoints first), list-specializations.

## Parameters

### `type`

ArchiMate relationship type (e.g., 'ServingRelationship', 'CompositionRelationship', 'AssociationRelationship'). ArchiMate specification rules are enforced.

### `sourceId`

ID of the source element

### `targetId`

ID of the target element

### `name`

Optional name for the relationship

### `specialization`

Optional specialization (profile) name to assign as the relationship's primary specialization (e.g., 'Data Flow' for a FlowRelationship). Profile lookup is case-insensitive and scoped by relationship type. If a profile with this name and type does not exist in the model, it is auto-created. Profile creation and relationship creation are wrapped in a single undoable operation.

### `accessType`

Optional: Access type for AccessRelationship only. 'access' = unspecified direction (default); 'read' = data read by source; 'write' = data written by source; 'readwrite' = bidirectional. REJECTED if the relationship type is not AccessRelationship.

### `associationDirected`

Optional: Direction flag for AssociationRelationship only. true = directional (renders an arrowhead); false = undirected (default). REJECTED if the relationship type is not AssociationRelationship.

### `influenceStrength`

Optional: Free-text strength qualifier for InfluenceRelationship only. Common values: '+', '-', '+/-', '+1', '-2'. Empty string clears the value. Max 255 characters. REJECTED if the relationship type is not InfluenceRelationship.

### `documentation`

Optional documentation text describing the relationship. A blank string is not stored.

### `properties`

Optional key-value properties map stored on the relationship.

### `source`

Optional source traceability map. Keys are auto-prefixed with 'mcp.source.' in relationship properties (e.g., {"tool": "import-script"} becomes property 'mcp.source.tool' = 'import-script'). A source key that already carries the prefix, or whose prefixed form collides with a properties entry of the same name, is rejected rather than silently double-prefixed or overwriting the caller's value.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

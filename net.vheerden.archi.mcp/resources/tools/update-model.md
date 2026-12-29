# update-model

The full reference for `update-model`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Update the loaded ArchiMate model's own metadata — name, purpose, and custom properties. At least one of name, purpose, or properties must be provided. Optional: name (new display name, rejected if empty), purpose (new free-text description, or empty string to clear), properties (object with key-value pairs; set value to null to remove a property). Only provided fields are modified; omitted fields remain unchanged. The model's free-text field IS the purpose — Archi has no separate model-level documentation API; set the purpose field for descriptive model context. If a property key appears multiple times on the model, only the first occurrence is updated, and the response DTO may show the last value for that key (mirrors update-view's multi-key warning). Related: get-model-info (read counterpart — includes name, purpose, properties plus element/relationship counts and distributions).

## Parameters

### `name`

New display name for the model (omit to leave unchanged). Reject empty string — provide a non-empty name or omit the parameter. Example: "Acme Bank EA — v2".

### `purpose`

New purpose / free-text description for the model (omit to leave unchanged). Set to empty string to clear the purpose. This IS the model-level free-text field Archi exposes — there is no separate model-level documentation field in Archi. Example: "Strategic enterprise architecture for retail bank XYZ — Q3 2026 cut".

### `properties`

Custom model-level properties to add, update, or remove. Set value to a string to add/update, set value to null to remove the property key. Omit to leave properties unchanged. Example: {"Author": "Jane Doe", "Tag": "draft", "ApprovedBy": null}.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

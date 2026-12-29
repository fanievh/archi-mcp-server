# create-specialization

The full reference for `create-specialization`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Define a new specialization (profile) in the model's vocabulary. Idempotent: if a specialization with the same name and conceptType already exists (case-insensitive), it is returned with 'created: false' and no model change occurs. Use this to pre-register a vocabulary at the start of a modeling session, or to enforce a style guide. For one-shot creation of an element with a specialization, use create-element with the inline 'specialization' parameter — that auto-creates the profile and the element in a single undoable operation. Required: name, conceptType. Optionally accepts imagePath to set the specialization's icon (must be an archive path from add-image-to-model or list-model-images). Idempotent re-creation by name+conceptType STILL returns 'created: false' even if the supplied imagePath differs from the existing one — use update-specialization to change the icon on an existing specialization. Related: list-specializations (browse), get-specialization-usage (audit), update-specialization (rename / set icon), delete-specialization (remove), create-element/create-relationship (inline auto-create). When the image is wider or taller than 48 px the reply carries a SPECIALIZATION_IMAGE_LARGER_THAN_ICON warning naming its natural size, because Archi draws it at that size rather than as an icon.

## Parameters

### `name`

Specialization name (e.g., 'Cloud Server', 'Microservice'). Case-insensitive lookup, but the original casing is preserved on creation.

### `conceptType`

ArchiMate concept EClass name this specialization binds to (e.g., 'Node', 'BusinessActor', 'ApplicationComponent', 'FlowRelationship'). Must be a concrete (non-abstract) ArchiMate concept type.

### `imagePath`

Optional archive imagePath returned by add-image-to-model or list-model-images. When set, Archi renders this image as the specialization's icon on every element/relationship of this specialization. The value is opaque and server-generated — pass it back exactly as received; never construct or parse one. Must resolve to existing bytes in the model archive — typo'd paths are rejected with IMAGE_NOT_FOUND. Omit to leave the specialization without an icon (Archi falls back to the default ArchiMate icon for the conceptType).

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

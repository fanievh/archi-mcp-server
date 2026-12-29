# update-specialization

The full reference for `update-specialization`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Update an existing specialization (profile) — rename and/or change its icon. Updates the profile *definition*; every element and relationship that references this specialization automatically reflects the changes. Refuses to merge: if a specialization named '<newName>' already exists for this conceptType, the operation fails with INVALID_PARAMETER. To merge two specializations, manually re-assign the affected elements via update-element first, then delete the now-empty profile. Required: name, conceptType. At least one of newName, imagePath, or clearImagePath=true must be supplied. imagePath sets/changes the icon; clearImagePath=true explicitly clears it. Mutually exclusive — providing both is rejected with INVALID_PARAMETER. Omit both to leave the icon unchanged. Returns the effective post-update name and conceptType, plus imagePath only while an icon is set — its absence after clearImagePath confirms removal. Related: get-specialization-usage (preview impact), list-specializations (now surfaces imagePath), delete-specialization, add-image-to-model (import an icon first). When the image is wider or taller than 48 px the reply carries a SPECIALIZATION_IMAGE_LARGER_THAN_ICON warning naming its natural size, because Archi draws it at that size rather than as an icon.

## Parameters

### `name`

Current specialization name

### `conceptType`

ArchiMate concept EClass name (e.g., 'Node'). Identifies the specialization together with its name.

### `newName`

Optional new specialization name. Refuses to merge: if a specialization named '<newName>' already exists for this conceptType, the operation fails. Omit to leave the name unchanged. newName is optional — at least one of newName / imagePath / clearImagePath must be supplied.

### `imagePath`

Optional. Set or change the specialization's icon. Archive imagePath returned by add-image-to-model or list-model-images. The value is opaque and server-generated — pass it back exactly as received; never construct or parse one. Must resolve to existing bytes in the model archive — typo'd paths are rejected with IMAGE_NOT_FOUND. Omit to leave the icon unchanged. Mutually exclusive with clearImagePath.

### `clearImagePath`

Optional. Set to true to explicitly clear the specialization's icon — the specialization falls back to the default ArchiMate icon for the conceptType. Mutually exclusive with imagePath. Mirrors the clearViewpoint / clearPurpose pattern on update-view / update-model.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

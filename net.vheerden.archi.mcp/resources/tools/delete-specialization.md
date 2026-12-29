# delete-specialization

The full reference for `delete-specialization`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Remove a specialization (profile) definition from the model. By default refuses if the specialization is in use, returning the usageCount so you can decide. Pass force=true to clear the specialization from every referencing concept and delete it in one atomic, undoable operation. Force-delete is refused if any referenced concept holds more than one specialization (safety guard) — detach the others manually first. Required: name, conceptType. Optional: force (default false). Recommended workflow: call get-specialization-usage first to inspect impact before force-deleting. On success returns name, conceptType, deleted: true and clearedFromConcepts (concepts detached). usageCount is NOT in that success result — a refusal returns it in the error details. Related: get-specialization-usage (preview), update-specialization (rename instead of delete), list-specializations.

## Parameters

### `name`

Specialization name to delete

### `conceptType`

ArchiMate concept EClass name (e.g., 'Node')

### `force`

If true, clear the specialization from every concept that references it and then delete the profile in one undoable operation. If false (default), the operation is refused with usageCount when the profile is in use. Force-delete is refused if any usage concept holds multiple specializations (safety guard against silent loss of co-existing profiles).

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

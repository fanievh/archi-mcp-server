# remove-from-view

The full reference for `remove-from-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Remove a visual element, group, note, view reference, image or connection from a view without deleting any model object. As Archi's own Delete does, the removal also takes every connection attached to the object or to anything inside it, and every connection attached to those connections. The viewObjectId can reference any view object, or any view connection, ArchiMate or not. Required: viewId (string), viewObjectId (string) — the ID of the view object or connection to remove. Respects approval mode (human-gated in Archi). Returns removedObjectId and removedObjectType (viewObject/group/note/viewReference/image/viewConnection; connection for a connection that is not an ArchiMate one; the Archi type name for any other view object). It lists cascadeRemovedConnectionIds (connections taken) and cascadeRemovedViewObjectIds (nested objects); omitted, not empty, if none. Related: get-view-contents (inspect view + get IDs), add-to-view (re-place elements), add-connection-to-view (re-add connections).

## Parameters

### `viewId`

ID of the view containing the object to remove

### `viewObjectId`

ID of the view object or connection to remove (a viewObjectId from get-view-contents visualMetadata, groups, notes, images or viewReferences, a viewConnectionId from connections or nonArchimateConnections, or the viewObjectId an add tool returned)

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

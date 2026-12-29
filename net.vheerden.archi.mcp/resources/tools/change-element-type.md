# change-element-type

The full reference for `change-element-type`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Change the ArchiMate type of existing elements in place, as Archi's own Change Type does. Each element keeps its id, name, documentation, properties and features; every relationship keeps its id, name, documentation, properties and attributes with the element still at its end; every diagram object keeps its id, bounds, nesting, styling and connections (with bendpoints and label positions) and now shows the new type. The element stays in its folder at its place when that folder belongs to the new type's layer, and moves to the end of the new type's default folder otherwise (folderChanged). Dropped: the element's specialization, which belongs to the old type (specializationDropped; the specialization stays in the model). Reset: each box's figure, to the new type's default figure as Archi does (figureTypesReset). Refused, with nothing changed: a relationship the new types would make invalid in ArchiMate (every one is named; delete it first or pick another type; the check uses the new type of every listed element, so two related elements can change together), unless invalidRelationships is 'to-association', which turns each such relationship into an Association as Archi does (relationshipsConverted; like Archi, it does not check that a junction it joins still holds relationships of one type), a Junction or the type Junction, the element's own type, an unknown or abstract type, an element listed twice, and relationship, view or unknown ids. Every entry is checked before anything is written, in this order: entry shape, repeated ids, ids that resolve, types, relationships; the first problem is reported. Reported per element: resultingId, fromType, toType, relationshipsRepointed, diagramObjectsRepointed, folderId; idMap maps each id passed to its id now (the same id), for a later call such as merge-elements. The numbers are what the write did; the change is decided again when it runs, so an approved proposal acts on the model as it is then, and writes nothing if a relationship added meanwhile would be invalid. Refused inside a batch (end-batch first). The whole call is one undo step: one Ctrl+Z in Archi or one undo call restores the model exactly. Respects approval mode (one card per call). Related: merge-elements (merge duplicates once they share a type), update-element (name, documentation, properties, specialization), get-relationships (inspect what must stay valid).

## Parameters

### `changes`

One entry per element; each may take its own type. Many elements in one call make one approval card and one undo step. An element may appear once.

### `changes.elementId`

ID of the element whose type changes. It keeps this id.

### `changes.type`

The ArchiMate element type it should have (e.g., 'BusinessRole', 'ApplicationComponent', 'Node'), as create-element takes. Must be a concrete element type other than the element's own, and not Junction.

### `invalidRelationships`

What happens to a relationship the new types would make invalid in ArchiMate. 'refuse' (default): the call is refused, every such relationship is named, and nothing changes. 'to-association': each becomes an Association, as Archi's own Change Type does once it has asked. It keeps its id, name, documentation, properties, its place in its folder, every view connection (with its id, bendpoints, styling and label position) and every relationship attached to it. Dropped and reported: the old type's attributes (attributesDropped: accessType, influenceStrength) and its specialization (specializationDropped; the specialization stays in the model). When Archi's 'add documentation note' preference is on, Archi's documentation note '(Changed from <type>)' is put above its documentation, as Archi does (documentationNoteAdded).

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

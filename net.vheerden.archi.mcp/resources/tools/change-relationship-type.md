# change-relationship-type

The full reference for `change-relationship-type`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Change the ArchiMate type of existing relationships in place, as Archi's own Change Type does for a relationship. Each relationship keeps its id, name, documentation (no note is added), properties and features, its source and target, and its place in its folder; every view connection that draws it keeps its id, ends, bendpoints, styling, label position and its place among its ends' connections, and now draws the new type; every relationship attached to it stays attached. Dropped and reported: the old type's own attribute (attributesDropped: accessType, associationDirected when true, influenceStrength when set) and the specialization (specializationDropped; the specialization stays in the model). Reset: the new type's own attribute takes its default, reported as the model holds it (attributes: an Access is 'write', an Association undirected). Refused, with nothing changed: a type ArchiMate does not allow between the ends or with a relationship attached to it (every one is named; the check uses the new type of every listed relationship, so two joined relationships can change together), a relationship at a Junction unless the call lists every one there with one type (every relationship at a Junction must share one type, judged by the type each will have, so a whole Junction can change in one call; Archi's own Change Type judges each relationship alone and never changes one at a Junction), the relationship's own type, an unknown, element or abstract type, a relationship listed twice, and element, view, view connection or unknown ids. Every entry is checked before anything is written, in this order: entry shape, repeated ids, ids that resolve, types, allowed types; the first problem is reported. Reported per relationship: resultingId, fromType, toType, sourceId, targetId, connectionsRepointed, relationshipsRepointed, folderId, and attributesDropped, attributes and specializationDropped when they hold something; idMap maps each id passed to its id now (the same id). The numbers are what the write did; the change is decided again when it runs, so an approved proposal acts on the model as it is then. Refused inside a batch (end-batch first). The whole call is one undo step: one Ctrl+Z in Archi or one undo call restores the model exactly. Respects approval mode (one card per call). Related: update-relationship (set the new type's attributes), get-relationships, change-element-type

## Parameters

### `changes`

One entry per relationship; each may take its own type. Many relationships in one call make one approval card and one undo step. A relationship may appear once.

### `changes.relationshipId`

ID of the relationship whose type changes. It keeps this id.

### `changes.type`

The ArchiMate relationship type it should have (e.g., 'TriggeringRelationship', 'ServingRelationship', 'RealizationRelationship'), as create-relationship takes. Must be a concrete relationship type other than the relationship's own.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

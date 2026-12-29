# merge-elements

The full reference for `merge-elements`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Collapse duplicate ArchiMate elements into one. For each cluster, everything that referred to a duplicate is re-pointed to the target in place, never recreated: relationships keep their ids, names, documentation, properties and attributes; diagram objects keep their ids, bounds, nesting, styling and connections (with bendpoints and label positions) and now show the target. The emptied duplicates are then deleted. Only the listed ids merge, and only elements of one type: a duplicate of another type is refused (change its type first with change-element-type), as are an and-junction with an or-junction, an id listed twice anywhere in the call, a target listed as a source, and relationship, view or unknown ids. Every cluster is checked before anything is written, in this order: policies, cluster shape, repeated ids, ids that resolve, types; the first problem is reported and the model is left unchanged. Reported: parallelRelationships (two relationships of one type that share both ends after the call; both are kept, and only collapseParallel folds any) and doublePlacements (a view that now shows the target in more than one box; every box is kept). Also reported per cluster: relationshipsRepointed (relationships still in the model with an end moved, kept self-relationships included), diagramObjectsRepointed, selfRelationshipsDropped (with their connections), cascadedRelationshipIds and cascadedConnectionIds (removed with a dropped relationship), propertiesCopied, specializationDiffers (a duplicate's specialization is not copied) and namesDropped (a duplicate's name that is now gone). idMap maps each duplicate id to its target, for references held outside the model. The numbers are what the write did; the merge is decided again when it runs, so an approved proposal acts on the model as it is then, but deletes nothing the card did not list: if it would, it writes nothing and says why. Inside a batch the call is queued as one operation and decided at commit, after the operations queued before it, so it sees what they did; its preview counts the model before the batch commits. Queue merges last: once a merge is queued, every later operation but another merge is refused until end-batch, and a later merge may not name an earlier merge's duplicates; it may name an earlier merge's target as a duplicate, which merges that target too. A target or duplicate created in the same batch is refused. The whole call is one undo step: one Ctrl+Z in Archi or one undo call restores the model exactly. Respects approval mode (one card per call). Related: search-elements (find duplicates), get-relationships (inspect what moves), delete-element (remove without merging).

## Parameters

### `merges`

One entry per cluster of duplicates. Many clusters in one call make one approval card and one undo step. An element may appear once in the whole call, as a target or as a source.

### `merges.targetId`

ID of the element that survives. It keeps its id, name, folder, specialization and features.

### `merges.sourceIds`

IDs of the duplicates to merge into targetId. Each must have the target's type. They are deleted once everything that referred to them points at the target.

### `propertyPolicy`

How the duplicates' properties and documentation reach the target. 'union' (default): a key the target lacks is copied, an exact key/value pair it already has is skipped, a key it holds with another value keeps the target's value and is reported in propertyConflicts ('mergedFrom' lineage is copied whatever the target holds). 'keep-target': the duplicates' properties and documentation are discarded (counted in propertiesDiscarded) and the target's are left as they are, apart from what recordMergedIds adds. 'append': every property is copied, repeated keys included. Under union and append a duplicate's documentation is appended to the target's, headed 'from <name> [<id>]:', unless it is blank, the same as the target's, or already appended.

### `selfRelationships`

What happens to a relationship between two members of one cluster, which would become a relationship of the target with itself. A relationship a duplicate already had with itself is not one of these: it moves to the target like any other. 'drop' (default): it is deleted with its view connections and whatever is attached to it, as deleting it in Archi would. 'keep': it is kept when Archi allows that relationship type from the target's type to itself, otherwise dropped with reason INVALID_SELF.

### `recordMergedIds`

When true, the target gets one property per merged duplicate: key 'mergedFrom', value the duplicate's id. Default false.

### `collapseParallel`

When true, relationships the merge makes parallel (one type, same source, same target) are folded into one survivor per group: the one already on the target, else the first by merges and sourceIds order, then model order. A re-pointed relationship folds only when its name, documentation, properties and attributes would not be lost: each name and each documentation is blank on one side or exactly equal, the property lists are empty on one side or the same key/value pairs (order ignored, repeats counted), and the type's attributes (access type, influence strength, association direction) and specializations are equal (features are not compared; the survivor keeps its own). The survivor's blank name or documentation, or empty property list, takes the folded one's. Each view connection of a folded relationship is re-pointed to the survivor (keeping its id, bendpoints and style), or removed where the survivor is already drawn between the same two objects; relationships and connections that hung on it move to the survivor. Reported per cluster in parallelsCollapsed and parallelsNotCollapsed (with reasons NAME_DIFFERS, DOCUMENTATION_DIFFERS, PROPERTIES_DIFFER, ATTRIBUTE_DIFFERS, JOINED_TO_SURVIVOR when a relationship joins it to the survivor, or CREATED_BY_COLLAPSE for a pair only a fold's move made parallel, which is not folded again), and in relationshipIdMap (each folded id to its survivor). Default false.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

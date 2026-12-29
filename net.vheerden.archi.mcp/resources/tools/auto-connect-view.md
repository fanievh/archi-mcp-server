# auto-connect-view

The full reference for `auto-connect-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Retroactively create visual connections on a view for all existing model relationships between elements already placed on that view. Draws what Archi draws when a relationship is dragged onto a view: for each relationship, a connection from every occurrence of its source to every occurrence of its target, skipping a pair the relationship already runs between in that direction (counted in connectionsSkipped), so an element placed twice is connected twice; relationshipIdsConnected names a relationship once per connection drawn. Use after placing elements via add-to-view to batch-create all connections at once. RECOMMENDED: Use the relationshipTypes filter to connect only the relationship types relevant to the view's perspective — omitting the filter connects ALL relationship types which can clutter the diagram. For a precise curated slice (e.g. a directional producer→hub→consumer flow, or excluding same-type reverse edges), pass relationshipIds — an explicit allow-list of relationship IDs, AND-composed with the type/element filters — instead of many single add-connection-to-view calls. Optional: showLabel (false to suppress labels on all created connections). Optional: lineColor (#RRGGBB hex, empty string clears), fontColor (#RRGGBB hex, empty string clears), lineWidth (1-3) — applied to all created connections. NOTE: lineStyle is a view-object property only; connection line style is determined by the ArchiMate relationship type and cannot be overridden on the view. Passing lineStyle here is REJECTED (INVALID_PARAMETER) rather than ignored. To distinguish connections visually — synchronous versus asynchronous flows, for example — use lineColor and lineWidth, both available on this call. TIP: Call multiple times with different relationshipTypes + lineColor to colour-code connections by type (e.g. blue for API calls, orange for events). Pairs where one endpoint is visually nested inside the other on this view are skipped (a connection between ancestor and descendant on the view renders as a self-pass-through). Skipped pairs are reported in the response under skippedDueToNesting; the model relationship is preserved. A relationship from an element to itself departs from Archi's drag, which draws no connection from an object to itself: each occurrence that has no loop for it gets one, and two occurrences are joined both ways, as Archi joins them. The loop is Archi's default loop, as Archi's palette draws it, since a self-connection with no bendpoints draws no line. The loop is sized from the element as it is when the connection is created, so a resize an earlier operation of the same batch makes counts. Related: add-connection-to-view (single connection), auto-route-connections (compute bendpoints for existing connections).

## Parameters

### `viewId`

ID of the view to auto-connect

### `elementIds`

Only consider relationships involving these elements. Omit for all elements on the view; an empty array is refused.

### `relationshipTypes`

Only connect relationships of these types (e.g., ["ServingRelationship", "FlowRelationship"]). Omit for all types; an empty array is refused.

### `relationshipIds`

Only connect relationships whose model ID is in this list (AND-composed with relationshipTypes/elementIds). Use to curate a directional slice (e.g. producer→hub→consumer) or to exclude same-type reverse flows in a single call. Each ID must be a real relationship. Omit for all relationships; an empty array is refused.

### `direction`

With elementIds: 'both' (default), 'outgoing' (source is one) or 'incoming' (target is one). 'outgoing' keeps only relationships whose source is one of elementIds, so naming a hub draws its outbound fan without the relationships into it; 'incoming' only those whose target is. Refused without elementIds.

### `showLabel`

Set to false to suppress labels on all created connections. Default is true (labels shown). Use to reduce visual clutter on dense diagrams without needing follow-up update calls.

### `lineColor`

Line colour in #RRGGBB hex format. Empty string clears to default. Omit to leave unchanged.

### `fontColor`

Font/label colour in #RRGGBB hex format. Empty string clears to default. Omit to leave unchanged.

### `lineWidth`

Line width from 1 to 3. Default is 1. Omit to leave unchanged.

### `fontName`

Font family name for the connection label (e.g. 'Segoe UI', 'Arial'). Empty string sets the family of Archi's default view font. Omit to leave unchanged. On a connection with no font yet, a family or size the call does not set is taken from Archi's default view font. Example: 'Verdana'.

### `fontSize`

Font point size for the connection label (positive integer). Omit to leave the per-type default unchanged. Example: 11.

### `fontStyle`

Font style for the connection label. Values: 'normal' (default), 'bold', 'italic', 'bold-italic'. Omit to leave unchanged. Example: 'italic'.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

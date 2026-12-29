# add-connection-to-view

The full reference for `add-connection-to-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Add a visual connection between two view objects. Links an existing model relationship as a visible arrow/line on the diagram. Requires viewId, relationshipId, sourceViewObjectId, targetViewObjectId. Optional: bendpoints (relative offsets from source/target element centers) OR absoluteBendpoints (absolute canvas coordinates, server converts automatically). Absolute bendpoints are converted when the connection is created, against where the two view objects are then, so a move, resize or placement an earlier operation of the same batch or bulk-mutate gives an end is taken into account. Omit both for a straight line. A connection from a view object to itself given neither, or only empty lists, is stored with Archi's default loop, the three bendpoints Archi's palette adds, because with none it draws no line; the loop is sized from the object when the connection is created, and bendpoints you supply are kept. Archi renders connection endpoints at element perimeter intersections automatically (ChopboxAnchor) — you do not need to specify where lines attach to element edges. Optional styling: lineColor, fontColor (#RRGGBB hex or empty to clear), lineWidth (1-3). Optional: showLabel (false to suppress relationship name label). Optional: labelPosition ('source'/'middle'/'target') to control label placement. Optional typography: fontName, fontSize, fontStyle ('normal'/'bold'/'italic'/'bold-italic'). NOTE: lineStyle is a view-object property only; connection line style is determined by the ArchiMate relationship type and cannot be overridden on the view. Passing lineStyle here is REJECTED (INVALID_PARAMETER) rather than ignored. To distinguish connections visually — synchronous versus asynchronous flows, for example — use lineColor and lineWidth. The relationship's elements must match the view objects' elements (either orientation; asked for from the relationship's target, the connection is drawn the relationship's way, its ends, route and label position exchanged, and the response's sourceViewObjectId and targetViewObjectId say so: connected the other way, Archi would turn the relationship itself round in the model). Refused (CONNECTION_ALREADY_ON_VIEW) only when a connection for the same relationship already runs from this source to this target, the test Archi applies: the same relationship between other occurrences of the elements is still drawn. Returns viewConnectionId, relationshipId, relationshipType and both endpoint view-object IDs. Related: add-to-view (place elements first), get-view-contents (find view object IDs in visualMetadata), get-relationships (find relationship IDs), archimate-view-patterns resource (styling completeness reference).

## Parameters

### `viewId`

ID of the view containing the view objects

### `relationshipId`

ID of the model relationship to visualize as a connection

### `sourceViewObjectId`

View object ID of the source element (from get-view-contents visualMetadata viewObjectId)

### `targetViewObjectId`

View object ID of the target element (from get-view-contents visualMetadata viewObjectId)

### `bendpoints`

Optional routing bendpoints in relative format. Each bendpoint has startX/startY (offset from source element center) and endX/endY (offset from target element center). Mutually exclusive with absoluteBendpoints. Omit for straight line. Each offset from -20000000 to 20000000.

### `absoluteBendpoints`

Optional routing bendpoints in absolute canvas coordinates. Each bendpoint has x/y (absolute position). The server converts to Archi's relative format automatically, against where the two view objects are when the connection is created. Preferred over relative bendpoints for ease of use. Mutually exclusive with bendpoints. Omit for straight line. Each coordinate from -10000000 to 10000000.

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

### `showLabel`

Set to false to suppress the relationship name label on this connection. Default is true (label shown). Use to reduce visual clutter on dense diagrams.

### `labelPosition`

Position the relationship name label along the connection path. 'source' = just past the source end of the line, outside the source element, 'middle' = the middle of the line, 'target' = just before the target end, outside the target element (where Archi draws each). Default is middle. Use to reduce label overlaps on dense diagrams.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

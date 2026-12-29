# update-view-connection

The full reference for `update-view-connection`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Replace the bendpoints and/or update styling of a connection on a view. Bendpoints define routing waypoints for the visual connection line. Providing an empty array removes all bendpoints (straight line; on a connection from an object to itself, no line at all, since both ends are then on the element's centre). Supports two formats: bendpoints (relative offsets: {startX, startY, endX, endY} from source/target element centers) or absoluteBendpoints (absolute canvas coordinates: {x, y}, server converts automatically). Absolute bendpoints are converted when the change is applied, so they hold for an end that an earlier operation of the same batch or bulk-mutate moved. A connection added earlier in the same batch or bulk-mutate has no ends until it is committed, so it cannot take absoluteBendpoints until then; give its route on add-connection-to-view instead. The underlying model relationship is not affected. Archi renders connection endpoints at element perimeter intersections automatically (ChopboxAnchor) — bendpoints only control intermediate routing waypoints, not where lines attach to element edges. Required: viewConnectionId (string). Provide either bendpoints or absoluteBendpoints (not both). Optional styling: lineColor, fontColor (#RRGGBB hex or empty to clear), lineWidth (1-3). Optional: showLabel (false to suppress relationship name label, true to restore). Optional: labelPosition ('source'/'middle'/'target') to control label placement. Optional typography: fontName, fontSize, fontStyle ('normal'/'bold'/'italic'/'bold-italic'). NOTE: lineStyle is a view-object property; connection line style is determined by the ArchiMate relationship type and cannot be overridden on the view. Passing lineStyle here is REJECTED (INVALID_PARAMETER) rather than ignored, and so is any other argument this tool does not list. Every argument you send must read, or the call is refused: a listed argument holding a value it cannot read (a wrong type, a blank fontStyle, null) is refused even beside one it can, and nothing is changed. To distinguish connections visually — synchronous versus asynchronous flows, for example — use lineColor and lineWidth. Respects approval mode (human-gated in Archi). All changes execute as a single undo unit. Returns post-update viewConnectionId, relationshipId, endpoint IDs and stored bendpoints. The nameVisible field is present only when the label is hidden — absence means visible. Related: get-view-contents (inspect view + get connection IDs and absoluteBendpoints), add-connection-to-view (add connections), archimate-view-patterns resource (styling completeness reference).

## Parameters

### `viewConnectionId`

ID of the connection to update (from get-view-contents connections)

### `bendpoints`

Bendpoints in relative format. Each bendpoint has startX/startY (offset from source element center) and endX/endY (offset from target element center). Mutually exclusive with absoluteBendpoints. An empty array clears all bendpoints (straight line). Omitting both formats leaves them unchanged, except in a call that sets nothing else, which clears them. Each offset from -20000000 to 20000000.

### `absoluteBendpoints`

Bendpoints in absolute canvas coordinates. Each bendpoint has x/y (absolute position). The server converts to Archi's relative format when the change is applied, against where the two ends are at that moment. Preferred over relative bendpoints for ease of use. Mutually exclusive with bendpoints. An empty array clears all bendpoints (straight line). Omitting both formats leaves them unchanged, except in a call that sets nothing else, which clears them. Each coordinate from -10000000 to 10000000.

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

Set to false to suppress the relationship name label on this connection. Set to true to restore it. Omit to leave unchanged.

### `labelPosition`

Position the relationship name label along the connection path. 'source' = just past the source end of the line, outside the source element, 'middle' = the middle of the line, 'target' = just before the target end, outside the target element (where Archi draws each). Omit to leave unchanged. Use to reduce label overlaps on dense diagrams.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

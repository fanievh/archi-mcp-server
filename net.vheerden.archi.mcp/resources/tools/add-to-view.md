# add-to-view

The full reference for `add-to-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Place an existing model element onto a view diagram. Creates a visual representation (diagram object) of the element on the view. The same element can be placed multiple times on a view — each placement creates a separate visual object with its own ID, position, and size. This is useful for deployment views where the same infrastructure element appears in multiple locations (e.g., across availability zones). Requires viewId and elementId. Optional: x, y (both or neither for auto-placement), width, height (default 120x55; a Junction 15x15, as Archi's palette places one; a side given alone keeps the other side's default), autoSize (auto-size to fit label — recommended for flat views), autoConnect (auto-create connections to elements already on the view, to every occurrence of each, as Archi's drop does; in a batch, including what it placed and related earlier), fillColor, lineColor, fontColor (#RRGGBB hex), opacity (0-255), lineWidth (1-3), figureType ('rectangular' or 'tabbed' — applies to ArchiMate Grouping element only; silently ignored on other element classes), textAlignment ('left' / 'centre' / 'right' — horizontal label alignment), verticalTextAlignment ('top' / 'centre' / 'bottom' — vertical label position within the figure). Optional typography: fontName, fontSize, fontStyle ('normal'/'bold'/'italic'/'bold-italic'). Optional gradient ('none'/'top-bottom'/'bottom-top'/'left-right'/'right-left'). Optional deriveLineColor (boolean — when false, lineColor is used verbatim instead of being derived from fill). Optional outlineOpacity (0-255). Optional lineStyle ('solid'/'dashed'/'dotted'/'none' — view-object outline border style). Returns viewObject with the new viewObjectId and resolved x, y, width, height — the EFFECTIVE geometry the model holds after the write, which can differ from what you asked for because Archi auto-fits a container to its children — plus parentViewObjectId, the container the object landed in, omitted when it sits on the view itself. Read that one before the geometry beside it: x and y are RELATIVE to the parent's top-left corner whenever there is a parent, so without it they are a frame with no origin, and a parentViewObjectId that came back as something other than the container you meant is a mis-nesting you can still fix. The response carries autoConnections only when autoConnect is true (may be empty). When autoConnect nests this object inside an endpoint it has a relationship with, that connection is NOT drawn — on a view the nesting already expresses the relationship, and the line would leave the container and re-enter it, which is the self-pass-through assess-layout flags. The pair is reported instead, under 'skippedDueToNesting', with both view-object ids and the relationship, which is preserved: draw it yourself with add-connection-to-view if you want it anyway. The sibling auto-connect-view declines the same pair for the same reason. 'skippedByCap' names the connections the 50-connection cap dropped, which skippedAutoConnections counts; that count appears only when over 50 were eligible, and both lists are omitted when empty. A container it grew that now overlaps a sibling it did not overlap before is named in structuredWarnings (code CASCADE_GROWN_INTO_SIBLING, the siblings in remediationViolatorIds); nothing is moved to make room. In a batch or pending approval it is measured against the view as it stands and says so. 'resizedAncestors' names any container this placement GREW that you did not ask it to touch — reserving a corner icon band widens the icon-bearing parent, and the parent-fit cascade can carry that up to a group above it — each entry carrying the id and the rectangle it ended at, so you never have to re-query to learn where a container you never named ended up. Omitted when nothing grew — and also absent in a batch or pending approval, where nothing has executed yet and the entity is nested under 'preview', so do not read its absence there as 'nothing grew'. An element whose type the view's viewpoint does not allow is placed, as Archi places it, and named in structuredWarnings (code VIEWPOINT_DISALLOWS_ELEMENT). Related: get-view-contents (inspect view), get-views (list views), auto-connect-view (batch connections), add-connection-to-view (individual connections), create-view (create new view), archimate-view-patterns resource (styling completeness reference).

## Parameters

### `viewId`

ID of the view to place the element on

### `elementId`

ID of the model element to place on the view

### `x`

Optional X coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `y`

Optional Y coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `width`

Optional width (default: 120; a Junction 15, Archi's palette size). At most 100000.

### `height`

Optional height (default: 55; a Junction 15, Archi's palette size). At most 100000.

### `autoSize`

Auto-size the element to fit its label text using font metrics and aspect-ratio-aware sizing (target 1.5:1, range [1.2:1, 2.5:1]). Short names (<=15 chars) keep default 120x55 unless a word does not fit. A Junction draws no label and keeps Archi's 15x15 palette size. Ignored if explicit width/height are provided. Recommended for flat views and individual element placement to prevent label truncation (default: false).

### `autoConnect`

Auto-create visual connections for existing relationships to elements already on the view (default: false). Draws what Archi's drop draws: a connection to every occurrence of a related element, outgoing relationships first; a relationship from the element to itself is drawn once each way to each occurrence. Inside begin-batch (and in bulk-mutate), 'already on the view' includes objects placed earlier in the batch, and relationships created earlier in it count; ones removed or deleted earlier do not

### `parentViewObjectId`

Optional view object ID of a group or element to nest this element inside. The element becomes a visual child of the parent on the diagram. NOTE: When a parent is specified, x/y coordinates are relative to the parent's origin (top-left corner), not absolute canvas coordinates. For example, x=30, y=30 places the element 30px from the left and 30px from the top of the parent. Get valid parent viewObjectIds from get-view-contents (groups or elements).

### `recede`

Optional. When this placement nests the element inside a parent group or element (via parentViewObjectId) whose fill colour is unauthored (never set by a caller), the parent's fill automatically recedes to a subtle backdrop so the nested view does not read as a flat single-colour blob; the shade differs from the fills of the parent's own parent and children, and the response reports it as recededParent. A parent with an authored fill is never touched. Set recede=false to suppress this for the call (default: true).

### `labelExpression`

Label expression for the new object, e.g. '${name}'; a '${property:KEY}' it lacks adds LABEL_EXPRESSION_PROPERTY_MISSING. The response's viewObject.labelExpression is the value the object holds.

### `fillColor`

Fill/background colour in #RRGGBB hex format (e.g. '#FF0000' for red). Empty string clears to default. Omit to leave unchanged.

### `lineColor`

Line/border colour in #RRGGBB hex format. Empty string clears to default. Omit to leave unchanged.

### `fontColor`

Font/text colour in #RRGGBB hex format. Empty string clears to default. Omit to leave unchanged.

### `opacity`

Opacity from 0 (fully transparent) to 255 (fully opaque). Default is 255. Omit to leave unchanged.

### `lineWidth`

Line width from 1 to 3. Default is 1. Omit to leave unchanged.

### `figureType`

Figure type. Values: 'rectangular' (flat) or 'tabbed' (folder-tab — Archi default). Applies ONLY to native groups (add-group-to-view) and the ArchiMate Grouping element (add-to-view with type='Grouping') — these are the only targets where the 'tabbed/rectangular' vocabulary is meaningful. Other ArchiMate elements (Actor, Component, Node, etc.) also have alternate figures via setType, but their alternates are element-specific (stick-vs-box, 3D-vs-flat, etc.) and not exposed through this surface; figureType is silently ignored on those targets. Notes use a separate border-type semantics (dogear/rectangle/none) — also out of scope. Refused by name on an image or a view reference, which have no figure type. Omit to leave the per-type default unchanged. Example: 'rectangular' to flatten a Group's folder-tab figure.

### `textAlignment`

Horizontal text alignment for the element/group/note label. Values: 'left', 'centre' (UK) / 'center' (US — accepted as a synonym), or 'right'. Applies to all view objects (groups, ArchiMate elements, notes — every IDiagramModelObject implements ITextAlignment). Omit to accept the type's default: this server writes 'left' at creation on a Grouping, a native group and a note — the three types whose Archi default is a fixed constant, so those match a hand-drawn object on any host — and leaves every other element at 'centre'. Archi derives a plain element's default from a user preference instead, so on a host where that preference was changed a hand-drawn element can differ from one placed here; pass this parameter explicitly when the alignment matters. Example: 'left' to left-align a plain element's label.

### `verticalTextAlignment`

Vertical position of the label inside the figure. Values: 'top', 'centre' (UK) / 'center' (US — accepted as a synonym), or 'bottom'. Applies to groups, notes, and ArchiMate elements (each implements ITextPosition). Omit to leave the per-type default unchanged (top — Archi's default; labels render in the top header band of the figure). Example: 'centre' to vertically centre a group label inside the group's bounding rectangle.

### `fontName`

Font family name (e.g. 'Segoe UI', 'Arial', 'Courier New'). Empty string sets the family of Archi's default view font. Omit to leave unchanged. On an object with no font yet, a family or size the call does not set is taken from Archi's default view font, so setting only the style keeps the label's face and size. Archi falls back at render time when the named font is not installed on the host system — the server does not pre-validate against installed fonts. Example: 'Comic Sans MS'.

### `fontSize`

Font point size (positive integer, e.g. 9, 12, 16). No upper cap — Archi handles large sizes. Omit to leave the per-type default unchanged. Example: 14.

### `fontStyle`

Font style. Values: 'normal' (default), 'bold', 'italic', or 'bold-italic'. Omit to leave unchanged. Example: 'bold'.

### `gradient`

Shape fill gradient direction. Values: 'none' (Archi default — flat fill), 'top-bottom' (gradient starts at top), 'bottom-top', 'left-right', or 'right-left'. Applies to view objects (groups + ArchiMate elements + notes) — not accepted by the connection tools. Empty string clears to 'none'. Omit to leave unchanged. Example: 'top-bottom'.

### `borderType`

Note border type. Values: 'dogear' (Archi default — folded-corner note), 'rectangle' (plain rectangular border), or 'none' (no visible border). Applies ONLY to notes (add-note-to-view + update-view-object on a note) — silently ignored on groups and ArchiMate elements, refused by name on an image or a view reference, and not accepted by the connection tools. Distinct from figureType (which uses tabbed/rectangular vocabulary for groups). Empty string clears to 'dogear'. Omit to leave unchanged. Example: 'rectangle'.

### `deriveLineColor`

When true (Archi default), the element's outline colour is derived from its fill colour (typically a darker shade). When false, the explicit lineColor is used verbatim. Applies to view objects — not accepted by the connection tools. Omit to leave unchanged. Example: false (to honour an explicit lineColor regardless of fill).

### `outlineOpacity`

Outline (border line) opacity from 0 (fully transparent) to 255 (fully opaque). Archi default is 255. Distinct from 'opacity' (which controls fill opacity). Applies to view objects — not accepted by the connection tools. Omit to leave unchanged. Example: 128 (half-transparent outline).

### `lineStyle`

View-object outline (border) line style. Values: 'solid' (Archi default), 'dashed', 'dotted', or 'none' (no visible outline). Applies to view objects (elements, groups, notes) ONLY; on a view object, empty string clears to default and omitting it leaves it unchanged. On the connection tools ANY value is REJECTED with INVALID_PARAMETER rather than ignored — including the empty string, because there is no connection line style to clear: a connection's line style is determined by its ArchiMate relationship type and cannot be overridden on the view. Use lineColor and lineWidth there instead. Omit the parameter entirely on connection calls. Example: 'dashed'.

### `imagePath`

Archive image path from add-image-to-model. Set to empty string "" to remove image.

### `imagePosition`

Image position on element: top-left, top-centre, top-right (Archi default — AVOID: element type icon is shown here by default and will obscure custom images), middle-left, middle-centre, middle-right, bottom-left (recommended for icons), bottom-centre, bottom-right, fill

### `showIcon`

ArchiMate type icon visibility alongside custom image: if-no-image (default — show icon only when no custom image), always, never

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

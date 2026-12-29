# add-group-to-view

The full reference for `add-group-to-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Add a visual grouping rectangle to a view diagram. Groups are pure visual containers — they do not represent model elements. Use groups to visually organize elements on a diagram. After creating a group, use add-to-view with parentViewObjectId to nest elements inside it. Requires viewId and label; label may be an empty string, which creates an untitled group (Archi stores and renders one correctly). Prefer that over a placeholder when the source has no name for the container. Optional: x, y (both or neither for auto-placement), width, height (default 300x200), fillColor, lineColor, fontColor (#RRGGBB hex), opacity (0-255), lineWidth (1-3), figureType ('rectangular' = flat, or 'tabbed' = folder-tab — Archi default), textAlignment ('left' / 'centre' / 'right' — horizontal label alignment), verticalTextAlignment ('top' / 'centre' / 'bottom' — vertical label position within the figure). Optional typography: fontName, fontSize, fontStyle. Optional gradient ('none'/'top-bottom'/'bottom-top'/'left-right'/'right-left'). Optional deriveLineColor (boolean), outlineOpacity (0-255), lineStyle ('solid'/'dashed'/'dotted'/'none' — view-object outline style). NOTE: Groups constrain element positioning and reduce connection routing quality. Prefer groups on structure/overview views only. For views needing clean routed connections, use flat layout without groups. Returns viewObjectId — pass as parentViewObjectId to nest elements — plus label, resolved bounds, and parentViewObjectId: the container this group landed in, omitted when it sits on the view itself. That is the group's own parent, and it is read from the resolved container rather than echoed from your request, so a nested group says which container it is in and its bounds have a named origin. The group's children are still never echoed; use get-view-contents. Related: add-to-view (place elements inside group), get-view-contents (inspect view groups), update-view-object (resize/relabel group), archimate-view-patterns resource (styling completeness reference).

## Parameters

### `viewId`

ID of the view to place the group on

### `label`

Display label for the group. Common escape sequences (\n, \t, \r, \\) are automatically interpreted as their corresponding whitespace characters. Pass an empty string to create an untitled group — use that for a container the source material never named, rather than inventing a placeholder. The key itself is still required: omitting it is an error.

### `x`

Optional X coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `y`

Optional Y coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `width`

Optional width (default: 300). At most 100000.

### `height`

Optional height (default: 200). At most 100000.

### `parentViewObjectId`

Optional viewObjectId of a parent group or element to nest this group inside. NOTE: When a parent is specified, x/y coordinates are relative to the parent's origin (top-left corner), not absolute canvas coordinates. For example, x=30, y=30 places the group 30px from the left and 30px from the top of the parent. Omit to place at the top level of the view.

### `recede`

Optional. When this group is nested inside a parent group or element (via parentViewObjectId) whose fill colour is unauthored (never set by a caller), the parent's fill automatically recedes to a subtle backdrop so the nested view does not read as a flat single-colour blob; the shade differs from the fills of the parent's own parent and children, and the response reports it as recededParent. A parent with an authored fill is never touched. Set recede=false to suppress this for the call (default: true).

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

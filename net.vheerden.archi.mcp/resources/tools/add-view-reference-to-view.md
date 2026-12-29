# add-view-reference-to-view

The full reference for `add-view-reference-to-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Add a view-reference visual object to a view that embeds another ArchiMate view as a clickable thumbnail — the agent-driven equivalent of Archi GUI's drag-view-onto-view behaviour. Use to compose landscape views that embed each layer view as a thumbnail, build index views that link every viewpoint, or assemble cross-cutting documentation views that reference detail views. Requires viewId (TARGET) and referencedViewId (SOURCE) — both must be IDs of existing ArchiMate views in the same model. Optional: x, y (both or neither for auto-placement), width, height (default 185x80), parentViewObjectId (nest inside a group or element; x/y become parent-relative). Same visual styling surface as add-note-to-view: fillColor, lineColor, fontColor (#RRGGBB hex), opacity (0-255), lineWidth (1-3), fontName, fontSize, fontStyle ('normal'/'bold'/'italic'/'bold-italic'), gradient, deriveLineColor (boolean), outlineOpacity (0-255), lineStyle ('solid'/'dashed'/'dotted'/'none'), textAlignment ('left'/'centre'/'right'), verticalTextAlignment ('top'/'centre'/'bottom'). figureType and borderType are refused: a view reference has neither. Optional icon, as on add-note-to-view: imagePath (from add-image-to-model or list-model-images; refused unless it is in the model archive), imagePosition (e.g. 'top-left'), showIcon ('if-no-image'/'always'/'never'). The referenced view's name is NOT stored on the visual (Archi reads it dynamically at render time — renaming the referenced view auto-updates every embedding visual). Complement to add-note-to-view: notes are pure annotation, view-references are navigational links to other views. Returns viewObjectId, referencedViewId, the resolved x, y, width, height, the icon fields when set, and parentViewObjectId only when nested. ORDERING: place a view-reference after auto-route-connections, not before. A view-reference left in a corridor is worse than a note in the same place: a route crossing a note is disclosed as an accepted pass-through, while a route crossing a view-reference is counted as a genuine rated pass-through against the view. Place it once the routes exist, then re-run assess-layout. That ordering is necessary and NOT sufficient — after routing is exactly when there are corridors to land in. This call measures the resolved rectangle against the routes already on the view and returns an ANNOTATION_PLACED_IN_ROUTED_CORRIDOR structured warning naming every connection it crosses, on the immediate, batched and approval arms alike. Move it with update-view-object rather than re-routing around it. Related: get-views (find view IDs), update-view-object (resize or restyle an existing view-reference — it's an IDiagramModelObject), remove-from-view (delete the placement without affecting the referenced view), delete-view (delete the referenced view itself — cascades visual placeholders).

## Parameters

### `viewId`

ID of the TARGET view to place the view-reference on

### `referencedViewId`

ID of the SOURCE view being referenced (embedded as a thumbnail). Must be an existing ArchiMate view in the same model. Archi reads the referenced view's name dynamically at render time, so renaming the referenced view via update-view auto-updates every embedding visual without a separate mutation.

### `x`

Optional X coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `y`

Optional Y coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

### `width`

Optional width (default: 185). At most 100000.

### `height`

Optional height (default: 80). At most 100000.

### `parentViewObjectId`

Optional viewObjectId of a parent group or element to nest this view-reference inside. NOTE: When a parent is specified, x/y coordinates are relative to the parent's origin (top-left corner), not absolute canvas coordinates. Omit to place at the top level of the view.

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

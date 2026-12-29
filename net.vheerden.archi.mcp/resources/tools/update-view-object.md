# update-view-object

The full reference for `update-view-object`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Mutation] Update the visual position, size, styling, image, and/or label expression of a view object on a view: an element, group, note, image or view reference. Only provided fields are modified; unspecified fields remain unchanged. The underlying model element is not affected — only the visual representation on the diagram changes. At least one of x, y, width, height, text, styling, image, labelExpression or parentViewObjectId must be provided. Required: viewObjectId (string) — the view object ID (from get-view-contents: visualMetadata for an element, or the groups, notes, images or viewReferences array). Optional: x (integer), y (integer) — new position; width (integer), height (integer) — new size; text (string) — new label for groups or content for notes (rejected for elements, images and view references); labelExpression (string) — per-view-object dynamic label template, e.g. '${name}' or '${property:Owner}' (empty string clears, distinct from text which is the literal stored label); fillColor, lineColor, fontColor (#RRGGBB hex or empty to clear), opacity (0-255), lineWidth (1-3) — visual styling; figureType ('rectangular' or 'tabbed' — applies to native groups and the ArchiMate Grouping element only; silently ignored on notes and other ArchiMate element classes, refused on images and view references), textAlignment ('left' / 'centre' / 'right' — horizontal label alignment), verticalTextAlignment ('top' / 'centre' / 'bottom' — vertical label position within the figure); imagePath (string — from add-image-to-model, empty to remove), imagePosition (string — e.g. bottom-left), showIcon (string — if-no-image/always/never) — custom image on element/group/note/view reference; on a standalone image, imagePath replaces the picture it shows (empty is refused there). An image takes only opacity, outlineOpacity, lineWidth, lineStyle and imagePath, and a view reference every field but figureType and borderType: any other field sent to either is refused by name, the empty clear value included. When an image is set AND its stored bytes can be decoded, the response reports imageCoveragePercent — the percentage of the element's area the image actually PAINTS (0-100); both image fields are omitted if the image cannot be read, so treat their absence as 'unknown', not as 'no problem'. Archi CLIPS an image to the element box, so an image larger than its element is cut off at the edge rather than drawn outside it, and the figure counts only the pixels that render; a 'fill' image is scaled to the box and so always reads 100. Because the value is capped at 100, it does NOT tell you an image is oversized — imageCoverageWarning does, and it reports two independent problems: the image may obscure the element name (high coverage), and/or the image is larger than its element and will be rendered cut off (either can occur without the other — an oversized image on a short element is cut off while covering little of it). Fix a cut-off image by enlarging the element, using a smaller image, or setting imagePosition to 'fill'. Optional typography: fontName, fontSize, fontStyle ('normal'/'bold'/'italic'/'bold-italic'). Optional gradient ('none'/'top-bottom'/'bottom-top'/'left-right'/'right-left'). Optional borderType ('dogear'/'rectangle'/'none' — note-specific, silently ignored on groups and elements, refused on images and view references). Optional deriveLineColor (boolean — when false, lineColor is used verbatim instead of derived from fill). Optional outlineOpacity (0-255). Optional lineStyle ('solid'/'dashed'/'dotted'/'none' — view-object outline border style). Optional anchoring: anchorTarget (string — viewObjectId to anchor to; empty string clears), anchorEdge ('below' default / 'above' / 'right' / 'left'), anchorDx / anchorDy (integer offsets) — makes this object follow the target when it moves or grows (e.g. a note that stays below a group as the group grows), instead of a frozen absolute position. Anchor resolves at commit time. Respects approval mode (human-gated in Archi). All changes (including labelExpression, figureType, textAlignment, verticalTextAlignment, typography, gradient, borderType, deriveLineColor, outlineOpacity, lineStyle) execute as a single undo unit. RESPONSE: the returned x, y, width and height are the EFFECTIVE geometry the model holds after the write — Archi auto-fits a container to its children, so these can differ from the values you passed; treat the response, not your request, as the current state. 'parentViewObjectId' names the container this object sits in, omitted when it sits on the view itself — the same key get-view-contents publishes, and the origin the x and y above are relative to. 'resizedAncestors' names any container this update GREW underneath itself (the parent-fit cascade, which can run several levels up) and 'movedObjects' names any object ANCHORED to something this update moved or grew, each with the position or rectangle it landed at. Both are omitted when empty, and both report observations — an ancestor recomputed to an unchanged rectangle appears in neither. In a batch or pending approval nothing has executed, so no effective geometry or collateral is reported and the entity is nested under 'preview'. A container it grew that now overlaps a sibling it did not overlap before is named in structuredWarnings (code CASCADE_GROWN_INTO_SIBLING, the siblings in remediationViolatorIds); nothing is moved to make room. In a batch or pending approval it is measured against the view as it stands and says so. ORDERING: size a hub element — one carrying five or more connections — before auto-route-connections, so the router sees the larger perimeter and can spread its ports across the extra faces; a hub enlarged afterwards leaves every route computed against the old box. The same holds for any move or resize on a view that has already been routed: the stored bendpoints stay anchored to bounds that have since moved and the drawn polyline shears away from the stored one. Re-run auto-route-connections after such a change, and confirm assess-layout reports anchorDriftCount back at zero. Related: get-view-contents (inspect view + get viewObjectIds), add-to-view (place elements), add-image-to-model (import images), archimate-view-patterns (label expression + styling completeness reference).

## Parameters

### `viewObjectId`

ID of the view object to update: an element, group, note, image or view reference (the viewObjectId of a get-view-contents visualMetadata, groups, notes, images or viewReferences row)

### `x`

New X coordinate (optional, keeps current if omitted). For objects nested inside a group, this is RELATIVE to the parent group's top-left corner, not an absolute canvas coordinate. From -1000000 to 1000000.

### `y`

New Y coordinate (optional, keeps current if omitted). For objects nested inside a group, this is RELATIVE to the parent group's top-left corner, not an absolute canvas coordinate. From -1000000 to 1000000.

### `width`

New width (optional, keeps current if omitted). At most 100000.

### `height`

New height (optional, keeps current if omitted). EXCEPTION for a note: omitting height in a request that also changes the note's text, width, font (fontName, fontSize, fontStyle) or labelExpression re-fits the height to the text Archi then draws (the same auto-fit add-note-to-view applies), so it does not keep its current value. Supply height to pin a fixed size: one that cuts the note's text raises a NOTE_HEIGHT_TOO_SMALL structured warning whose requiredHeight is the height needed. A request that only moves or recolours the note never re-fits it. At most 100000.

### `text`

New text for groups (label) or notes (content). Only valid for group and note view objects — rejected for element view objects. Common escape sequences (\n, \t, \r, \\) are automatically interpreted as their corresponding whitespace characters. Omit to leave text unchanged; pass an empty string to clear it, which leaves a group untitled or a note empty. Omitted and empty are different requests. An empty string is still rejected for element view objects — use update-element to change an element's name.

### `labelExpression`

Archi label expression — a dynamic rendering template for this view object's label. Most common tokens: '${name}' renders the element's current name (so renaming the element updates every view); '${property:KEY}' renders the value of an element property named KEY (e.g. '${property:Owner}'). Unlike 'text' (which sets a literal stored label for groups and notes), 'labelExpression' is the COMPUTED rendering instruction stored on the diagram object. Archi evaluates the expression at render time. Set to a non-empty string to apply; set to empty string ("") to clear and fall back to the element's static name; omit to leave unchanged. Archi owns the grammar: a token it does not recognise is drawn literally, and a '${property:KEY}' whose object has no property KEY (an exact, case-sensitive match) is drawn as nothing. The call succeeds either way, and returns a LABEL_EXPRESSION_PROPERTY_MISSING structured warning naming each such key; only the unprefixed '${property:KEY}' is checked, not the prefixed forms ('$model{...}', '$parent{...}' and the rest) or '${properties:SEP:KEY}'. The one refusal is a literal HTML/XML entity (e.g. "&amp;", "&lt;", "&#160;") in the template — use the actual character instead. See the archimate-view-patterns reference for details.

### `parentViewObjectId`

Group or element on this view to move into, or the view's id. Keeps its absolute position (clamped to its top/left edge) unless given x/y; only a group grows to fit. Given x/y are relative to the new parent. Moved into a container it sits above or left of, it is placed at that container's top or left edge instead. The object keeps its id, children and connections, and one undo restores it. A group that would no longer hold it grows to fit (resizedAncestors); an element container does not grow. Refused for a destination that is the object itself, a container inside it, or a note, image or view reference; for an object on another view; inside bulk-mutate or an open begin-batch, beside anchorTarget, and for an object that is anchored or has objects anchored to it (clear the anchor first). Naming the object's current parent moves nothing, and with no other change is refused. The response reports the parentViewObjectId and x/y the model then holds.

### `anchorTarget`

Anchor this object's position to another view object (its viewObjectId) so it follows that target when the target moves or grows, instead of keeping a frozen absolute position. The anchored position is resolved from the target's current bounds plus anchorEdge/dx/dy. Set to a non-empty target id to anchor; set to empty string ("") to clear the anchor; omit to leave unchanged. The target and this object must share a coordinate space (both top-level, or both in the same group).

### `anchorEdge`

Which edge of the anchor target to track: 'below' (default) keeps this object below the target and follows its growing bottom; 'above', 'right', 'left' track the corresponding edge. Only meaningful with anchorTarget.

### `anchorDx`

Offset (px) along/against the anchor edge on the x axis; defaults to 0. Only meaningful with anchorTarget. From -1000000 to 1000000.

### `anchorDy`

Gap (px) from the anchor edge on the y axis; defaults to 0. Only meaningful with anchorTarget. From -1000000 to 1000000.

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

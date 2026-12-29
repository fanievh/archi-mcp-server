# Shared parameters

The longer form of parameter texts that several tools share, as the tool list carried them before it was shortened.

## `modelId`

Used by add-connection-to-view, add-group-to-view, add-image-to-model, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, adjust-view-spacing, apply-element-spacing-recommendations, apply-group-spacing-recommendations, apply-positions, apply-spacing-recommendations, arrange-groups, assess-layout, auto-connect-view, auto-layout-and-route, auto-route-connections, bulk-mutate, change-element-type, change-relationship-type, clear-view, clone-view, create-element, create-folder, create-relationship, create-specialization, create-view, delete-element, delete-folder, delete-relationship, delete-specialization, delete-view, find-concept-usage, get-element, get-folder-tree, get-folders, get-model-info, get-or-create-element, get-relationships, get-view-contents, get-views, layout-flat-view, layout-within-group, list-model-images, list-specializations, merge-elements, move-to-folder, optimize-group-order, redo, remove-from-view, resize-elements-to-fit, search-and-create, search-elements, search-relationships, undo, update-element, update-folder, update-model, update-relationship, update-specialization, update-view, update-view-connection, update-view-object.

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

## `x`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view.

Optional X coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

## `y`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view.

Optional Y coordinate. When parentViewObjectId is provided, this is RELATIVE to the parent's top-left corner. When no parent is specified, this is an absolute canvas coordinate. Both x and y must be provided together, or both omitted for auto-placement. From -1000000 to 1000000.

## `figureType`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Figure type. Values: 'rectangular' (flat) or 'tabbed' (folder-tab — Archi default). Applies ONLY to native groups (add-group-to-view) and the ArchiMate Grouping element (add-to-view with type='Grouping') — these are the only targets where the 'tabbed/rectangular' vocabulary is meaningful. Other ArchiMate elements (Actor, Component, Node, etc.) also have alternate figures via setType, but their alternates are element-specific (stick-vs-box, 3D-vs-flat, etc.) and not exposed through this surface; figureType is silently ignored on those targets. Notes use a separate border-type semantics (dogear/rectangle/none) — also out of scope. Refused by name on an image or a view reference, which have no figure type. Omit to leave the per-type default unchanged. Example: 'rectangular' to flatten a Group's folder-tab figure.

## `textAlignment`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Horizontal text alignment for the element/group/note label. Values: 'left', 'centre' (UK) / 'center' (US — accepted as a synonym), or 'right'. Applies to all view objects (groups, ArchiMate elements, notes — every IDiagramModelObject implements ITextAlignment). Omit to accept the type's default: this server writes 'left' at creation on a Grouping, a native group and a note — the three types whose Archi default is a fixed constant, so those match a hand-drawn object on any host — and leaves every other element at 'centre'. Archi derives a plain element's default from a user preference instead, so on a host where that preference was changed a hand-drawn element can differ from one placed here; pass this parameter explicitly when the alignment matters. Example: 'left' to left-align a plain element's label.

## `verticalTextAlignment`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Vertical position of the label inside the figure. Values: 'top', 'centre' (UK) / 'center' (US — accepted as a synonym), or 'bottom'. Applies to groups, notes, and ArchiMate elements (each implements ITextPosition). Omit to leave the per-type default unchanged (top — Archi's default; labels render in the top header band of the figure). Example: 'centre' to vertically centre a group label inside the group's bounding rectangle.

## `fontName`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Font family name (e.g. 'Segoe UI', 'Arial', 'Courier New'). Empty string sets the family of Archi's default view font. Omit to leave unchanged. On an object with no font yet, a family or size the call does not set is taken from Archi's default view font, so setting only the style keeps the label's face and size. Archi falls back at render time when the named font is not installed on the host system — the server does not pre-validate against installed fonts. Example: 'Comic Sans MS'.

## `gradient`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Shape fill gradient direction. Values: 'none' (Archi default — flat fill), 'top-bottom' (gradient starts at top), 'bottom-top', 'left-right', or 'right-left'. Applies to view objects (groups + ArchiMate elements + notes) — not accepted by the connection tools. Empty string clears to 'none'. Omit to leave unchanged. Example: 'top-bottom'.

## `borderType`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Note border type. Values: 'dogear' (Archi default — folded-corner note), 'rectangle' (plain rectangular border), or 'none' (no visible border). Applies ONLY to notes (add-note-to-view + update-view-object on a note) — silently ignored on groups and ArchiMate elements, refused by name on an image or a view reference, and not accepted by the connection tools. Distinct from figureType (which uses tabbed/rectangular vocabulary for groups). Empty string clears to 'dogear'. Omit to leave unchanged. Example: 'rectangle'.

## `deriveLineColor`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

When true (Archi default), the element's outline colour is derived from its fill colour (typically a darker shade). When false, the explicit lineColor is used verbatim. Applies to view objects — not accepted by the connection tools. Omit to leave unchanged. Example: false (to honour an explicit lineColor regardless of fill).

## `outlineOpacity`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Outline (border line) opacity from 0 (fully transparent) to 255 (fully opaque). Archi default is 255. Distinct from 'opacity' (which controls fill opacity). Applies to view objects — not accepted by the connection tools. Omit to leave unchanged. Example: 128 (half-transparent outline).

## `lineStyle`

Used by add-group-to-view, add-image-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

View-object outline (border) line style. Values: 'solid' (Archi default), 'dashed', 'dotted', or 'none' (no visible outline). Applies to view objects (elements, groups, notes) ONLY; on a view object, empty string clears to default and omitting it leaves it unchanged. On the connection tools ANY value is REJECTED with INVALID_PARAMETER rather than ignored — including the empty string, because there is no connection line style to clear: a connection's line style is determined by its ArchiMate relationship type and cannot be overridden on the view. Use lineColor and lineWidth there instead. Omit the parameter entirely on connection calls. Example: 'dashed'.

## `imagePosition`

Used by add-group-to-view, add-note-to-view, add-to-view, add-view-reference-to-view, update-view-object.

Image position on element: top-left, top-centre, top-right (Archi default — AVOID: element type icon is shown here by default and will obscure custom images), middle-left, middle-centre, middle-right, bottom-left (recommended for icons), bottom-centre, bottom-right, fill

## `fontName`

Used by add-connection-to-view, auto-connect-view, update-view-connection.

Font family name for the connection label (e.g. 'Segoe UI', 'Arial'). Empty string sets the family of Archi's default view font. Omit to leave unchanged. On a connection with no font yet, a family or size the call does not set is taken from Archi's default view font. Example: 'Verdana'.

## `filePath`

Used by add-image-to-model, add-image-to-model.images.

PREFERRED. Absolute path to a local image file (e.g., /Users/me/icons/aws-eks.png). Server reads the file directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions. Drawn as an icon on an element, group or note, the image renders at its own size: add-to-view, add-group-to-view, add-note-to-view and update-view-object take no width parameter. So author a corner icon at the size you want it drawn — 16x16 renders as a corner badge, 48x48 fills the element. add-image-to-view is the exception: it places a standalone image visual on the view rather than an icon on an object, and does take width and height.

## `url`

Used by add-image-to-model, add-image-to-model.images.

PREFERRED. HTTP or HTTPS URL to download the image from (e.g., https://example.com/icon.png). Server downloads directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. 10s connect timeout, 30s read timeout. Max 1MB. Redirects followed. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

## `imageData`

Used by add-image-to-model, add-image-to-model.images.

FALLBACK. Base64-encoded image data. Use filePath or url instead when possible — base64 data can be corrupted passing through LLM text channels. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB decoded. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

## `filename`

Used by add-image-to-model, add-image-to-model.images.

Filename hint for format detection (e.g., 'aws-lambda.png'). Only used with imageData. The extension determines format detection. Default: 'image.png'. The extension is the text after the LAST dot, so a dot earlier in the name captures the rest of it: 'v1.2/logo' yields '2/logo'. A derived extension containing a path separator or a NUL cannot name a file and is rejected with INVALID_PARAMETER rather than silently defaulted.

# add-image-to-model

The full reference for `add-image-to-model`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Images] Import an image (icon) into the model archive for use on view objects. Preferred: filePath (local file) or url (HTTP download) — these bypass LLM text channel and avoid base64 corruption. Fallback: imageData (base64). Provide exactly ONE of filePath, url, or imageData per image. Importing several images? Pass the 'images' array instead of calling this tool once per icon — one call imports up to 150 images and reports each one's archive path. This tool is deliberately NOT available inside bulk-mutate: an archive write is not undoable (Archi exposes no removal API), so it can neither be rolled back with a declined proposal nor deferred to execute time. Use the 'images' array for batching, and import before the bulk-mutate call that places the images. For the same reason this tool is unaffected by begin-batch: the import runs immediately even while a batch is open, it is not queued, and end-batch --rollback will not remove it. The imagePath it returns is usable at once. Returns the archive imagePath to pass to update-view-object, add-to-view, add-group-to-view, or add-note-to-view. Images are deduplicated — re-importing the same bytes returns the existing path. Use list-model-images to see images already in the model. NOTE: Archi displays the element type icon in the top-right corner by default. Avoid placing custom images at top-right — they will be obscured by the type icon. Use bottom-left (recommended for small icons) or another corner instead. To show both the type icon and a custom image, place them in different corners. To hide the type icon entirely, set showIcon='never' on the view object.

## Parameters

### `images`

BATCH FORM. Import many images in one call — each entry takes the same filePath / url / imageData / filename parameters as the single form, and exactly one source per entry. Use this instead of calling the tool once per icon. Max 150 entries (the same cap bulk-mutate uses); the 1MB limit still applies to each image. Mutually exclusive with the top-level filePath/url/imageData. Entries are independent: the response reports every image that landed with its archive path, and every entry that failed with its reason, so a partial batch never needs re-sending whole. Entries are imported one after another, and a url entry can wait out its connect and download timeouts before failing — so a large batch of urls is a long-running call. Prefer filePath, and download first, when importing many.

### `images.filePath`

PREFERRED. Absolute path to a local image file (e.g., /Users/me/icons/aws-eks.png). Server reads the file directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions. Drawn as an icon on an element, group or note, the image renders at its own size: add-to-view, add-group-to-view, add-note-to-view and update-view-object take no width parameter. So author a corner icon at the size you want it drawn — 16x16 renders as a corner badge, 48x48 fills the element. add-image-to-view is the exception: it places a standalone image visual on the view rather than an icon on an object, and does take width and height.

### `images.url`

PREFERRED. HTTP or HTTPS URL to download the image from (e.g., https://example.com/icon.png). Server downloads directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. 10s connect timeout, 30s read timeout. Max 1MB. Redirects followed. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

### `images.imageData`

FALLBACK. Base64-encoded image data. Use filePath or url instead when possible — base64 data can be corrupted passing through LLM text channels. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB decoded. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

### `images.filename`

Filename hint for format detection (e.g., 'aws-lambda.png'). Only used with imageData. The extension determines format detection. Default: 'image.png'. The extension is the text after the LAST dot, so a dot earlier in the name captures the rest of it: 'v1.2/logo' yields '2/logo'. A derived extension containing a path separator or a NUL cannot name a file and is rejected with INVALID_PARAMETER rather than silently defaulted.

### `filePath`

PREFERRED. Absolute path to a local image file (e.g., /Users/me/icons/aws-eks.png). Server reads the file directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions. Drawn as an icon on an element, group or note, the image renders at its own size: add-to-view, add-group-to-view, add-note-to-view and update-view-object take no width parameter. So author a corner icon at the size you want it drawn — 16x16 renders as a corner badge, 48x48 fills the element. add-image-to-view is the exception: it places a standalone image visual on the view rather than an icon on an object, and does take width and height.

### `url`

PREFERRED. HTTP or HTTPS URL to download the image from (e.g., https://example.com/icon.png). Server downloads directly — no base64 encoding needed. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. 10s connect timeout, 30s read timeout. Max 1MB. Redirects followed. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

### `imageData`

FALLBACK. Base64-encoded image data. Use filePath or url instead when possible — base64 data can be corrupted passing through LLM text channels. Supported formats: PNG, JPEG, GIF, BMP, ICO, TIFF. Max 1MB decoded. SVG is read by the host Archi's image loader, not by this server: Archi supports it from 5.10 onward and rejects it on every earlier release. A model carrying SVG images can lose them when it is opened and re-saved on an older Archi, so prefer PNG when the model must travel across Archi versions.

### `filename`

Filename hint for format detection (e.g., 'aws-lambda.png'). Only used with imageData. The extension determines format detection. Default: 'image.png'. The extension is the text after the LAST dot, so a dot earlier in the name captures the rest of it: 'v1.2/logo' yields '2/logo'. A derived extension containing a path separator or a NUL cannot name a file and is rejected with INVALID_PARAMETER rather than silently defaulted.

### `modelId`

The id of the open model this call acts on (get-models lists them). Optional while one model is open. With two or more open, a change that names none is refused, while a read follows the model active in Archi. Inside a batch it defaults to the batch's model; a change naming a different model is refused, while a read may name any open model.

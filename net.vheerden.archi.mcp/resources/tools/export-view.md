# export-view

The full reference for `export-view`: its description and every parameter text, in the longer form the tool list carried before it was shortened. The tool's own description keeps its purpose, its required parameters and its warnings; read this for the detail behind them.

## Description

[Rendering] Renders an ArchiMate view as an image in one of four formats: png (lossless raster), jpg (lossy raster, with quality knob), svg (vector text), pdf (vector, print-ready). Returns image data inline (default) or writes to file. Inline mode returns PNG/JPG as ImageContent, SVG as TextContent, PDF as EmbeddedResource(application/pdf). The 'jpeg' alias is accepted as a synonym for 'jpg'. The raster renderers (PNG/JPG) use Archi's native renderer which computes connection endpoint positions at element perimeter intersections (ChopboxAnchor) — the rendered image shows true visual attachment points, not the center-based reference coordinates returned by get-view-contents. SVG and PDF require the optional Archi SVG export plugin (ships with every supported Archi release; PDF is provided by the same bundle). Use for visual verification of layout changes and connection routing via LLM vision capabilities, and for embedding diagrams in reports/wikis. The response carries the model's monotonic mutation counter as modelVersion (inline mode: top-level field; file mode: in _meta). It is a decimal-encoded counter — compare it as an integer, not a string. Against a later assess-layout _meta.modelVersion: if the export's modelVersion is numerically lower, the model changed after this render and the image is stale — re-export before relying on it. Related: get-view-contents (reference vs rendered coords).

## Parameters

### `viewId`

The unique identifier of the view to export

### `format`

Output format: 'png' (lossless raster, default — ideal for LLM vision review), 'jpg' (lossy raster, smaller files; alias 'jpeg' is accepted), 'svg' (vector text, scales infinitely), or 'pdf' (vector, print-ready). SVG and PDF require the optional Archi SVG export plugin (ships with every supported Archi release).

### `scale`

Rendering scale factor (0.1 to 4.0). 0.5 = half size, 2.0 = double size. Applies to raster formats (PNG/JPG); vector formats (SVG/PDF) are resolution-independent and ignore scale. A scale inside this range is necessary but not sufficient for a raster export: PNG and JPG are rendered as ONE bitmap sized from the view's content bounds, so a large view can need more memory than the machine has free well before reaching 4.0. Such a request is refused before anything is allocated, and the error names the projected pixel dimensions, the byte estimate, the budget it was compared against, and the largest scale that would fit — retry at that scale, or use 'svg'/'pdf', which are resolution-independent and allocate no bitmap. Default: 1.0

### `quality`

JPEG encoding quality (1-100). Applies only to format 'jpg' — silently ignored for png/svg/pdf. Higher = better quality, larger file. Default: 90

### `inline`

Return image data in the response (true) or write to a file and return the path (false). Inline mode returns PNG/JPG as ImageContent for LLM vision analysis, SVG as TextContent (raw XML), and PDF as EmbeddedResource (application/pdf blob). An inline payload larger than 5242880 bytes (5 MiB) once encoded (base64 for PNG, JPG and PDF, UTF-8 for SVG) is refused with INVALID_PARAMETER, naming its size and a scale that would fit. Default: true

### `outputDirectory`

Absolute path to write the exported image file. Only used when inline is false. If omitted, files are written to a temporary directory. The directory is created if it does not exist. A path that cannot hold the file (it names a file, sits under one, or cannot be created or written) is refused with INVALID_PARAMETER before the view is rendered. A relative path resolves against Archi's working directory.

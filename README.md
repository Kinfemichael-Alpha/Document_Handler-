# DocForge v2a

Project layout (new and changed files are marked):

- settings.gradle.kts, build.gradle.kts (unchanged from v1)
- app/build.gradle.kts (changed: navigation, viewmodel-compose, documentfile)
- app/src/main/AndroidManifest.xml (unchanged)
- app/src/main/java/com/docforge/app/DocForgeApp.kt (unchanged)
- app/src/main/java/com/docforge/app/MainActivity.kt (unchanged)
- pdf/PdfTools.kt (replaced: merge writes to a user-chosen Uri, split writes to a chosen folder, nested resources closed)
- data/RecentStore.kt (new: persisted recent documents)
- data/DocumentRepository.kt (new: IO-dispatched wrapper over PdfTools)
- ui/DocumentViewModel.kt (new)
- ui/DocForgeRoot.kt (replaced: theme plus navigation host)
- ui/DocForgeNav.kt (new: routes and bottom navigation)
- ui/HomeScreen.kt (new: recents and open)
- ui/ToolsScreen.kt (new: merge and split with save/folder pickers)
- ui/PdfViewerScreen.kt (replaced: pinch zoom, thumbnails, paged/continuous, rotation, jump-to-page)

Delete from v1: none by path (the replaced files overwrite v1 files with the same names).

---

# DocForge v2b — Annotations System + Quick Wins

## Project structure (new and changed files)

New:
- `app/src/main/java/com/docforge/app/annotations/Annotation.kt` — annotation model, versioned sidecar codec, transforms
- `app/src/main/java/com/docforge/app/annotations/AnnotationStore.kt` — sidecar storage keyed by SHA-256 of the document URI
- `app/src/main/java/com/docforge/app/annotations/AnnotationFlattener.kt` — flatten pipeline (PdfBox content streams + embedded fonts)
- `app/src/main/java/com/docforge/app/annotations/TextLayout.kt` — PdfBox text extraction to normalized quads
- `app/src/main/java/com/docforge/app/annotations/FontCatalog.kt` — bundled font family names / asset paths
- `app/src/main/assets/fonts/*.ttf` + `LICENSE.txt` — Inter, Source Serif, JetBrains Mono (SIL OFL 1.1, latin subsets)
- `app/src/main/java/com/docforge/app/data/AppSettings.kt` — theme mode (System/Light/Dark) and recent colors
- `app/src/main/java/com/docforge/app/data/DocumentInfo.kt` — document info loader for the info sheet
- `app/src/main/java/com/docforge/app/ui/AnnotationEditor.kt` — `AnnotateTool`, `AnnotationEditorState` (selection, undo/redo, persistence)
- `app/src/main/java/com/docforge/app/ui/AnnotationLayer.kt` — page overlay: rendering, gestures (select/move/resize/rotate, draw, erase, text-hug drags)
- `app/src/main/java/com/docforge/app/ui/AnnotationControls.kt` — annotate toolbar, tool options bar, selection bar, style sheet, layers sheet, text editor dialog, note preview
- `app/src/main/java/com/docforge/app/ui/ColorPicker.kt` — preset color grid + recent colors
- `app/src/main/java/com/docforge/app/ui/Fonts.kt` — Compose FontFamily loading from assets
- `app/src/main/java/com/docforge/app/ui/ViewerSheets.kt` — document info bottom sheet

Changed (v2a files replaced in place):
- `app/src/main/java/com/docforge/app/ui/PdfViewerScreen.kt` — annotate mode, overlay per page, top bar icons + overflow (export flattened / export clean / jump / view mode / rotate), share, info
- `app/src/main/java/com/docforge/app/ui/HomeScreen.kt` — overflow menu (Clear recents, Appearance dialog)
- `app/src/main/java/com/docforge/app/ui/DocForgeRoot.kt` — manual theme mode
- `app/src/main/java/com/docforge/app/ui/DocForgeNav.kt` — incoming shared/opened PDF handling
- `app/src/main/java/com/docforge/app/MainActivity.kt` — ACTION_VIEW / ACTION_SEND intent handling
- `app/src/main/java/com/docforge/app/ui/DocumentViewModel.kt` — `clearRecents()`
- `app/src/main/java/com/docforge/app/data/RecentStore.kt` — `clear()`
- `app/src/main/java/com/docforge/app/data/DocumentRepository.kt` — text layout, flatten, copy, writeText, documentInfo
- `app/src/main/AndroidManifest.xml` — VIEW (content + application/pdf) and SEND (application/pdf) intent filters
- `app/build.gradle.kts` — explicit `androidx.compose.foundation:foundation` dependency

Deleted: none.

## Implementation notes

### 1. Text-hugging highlight (PdfBox TextPosition → canvas quads)
`PdfTextLayout.extract()` runs `PDFTextStripper` with a custom `writeString(text, positions)`. For each word run it
takes the union of every glyph box (`TextPosition.x/y/width/height`, which are page-rotation adjusted with 0,0 at
the upper-left of the displayed page), normalizes it by the displayed page size and stores it as a `Quad`.
On drag, the selection rectangle is intersected with these quads (with a small pad); all touched quads are saved in
annotation `metadata.quads`, one rect per word/line. Underline and strikethrough reuse the same quads.

### 2. Sidecar JSON storage and reopen persistence
Each document URI maps to `files/annotations/<sha256(uri)>.json`. The envelope is
`{ schemaVersion: 1, documentUri, annotations: [...] }`. Every annotation change calls `AnnotationStore.save()`;
interactive edits (move/resize/rotate/erase/freehand) update live and commit once on gesture end, so undo has one
step per gesture. Geometry specific to a type (quads, points, rotation) lives in the free-form `metadata` map, so a
new type needs no schema version bump; unknown types are skipped on load. Reopening the same URI loads the sidecar
and keeps the PDF untouched.

### 3. Flatten pipeline (annotation model → PDF content stream via PdfBox)
`AnnotationFlattener.flatten()` loads the source PDF with PdfBox. Per page, highlights are drawn into a **prepended**
content stream (`AppendMode.PREPEND`) so they sit behind text; everything else goes into an **appended** stream.
Display-normalized coordinates are mapped to PDF user space with the inverse of the page `/Rotate` transform.
Opacity uses `PDExtendedGraphicsState` alpha constants; text uses bundled fonts loaded as embedded `PDType0Font`
subsets (unsupported code points are skipped). Annotation rotation is applied with a PDF transform matrix around
the bounds centre. The result is written to a cache temp file and copied to the user-chosen `CreateDocument` Uri.

## Changelog — v2b
- Persistent annotation layer stored outside the PDF (versioned sidecar JSON, SHA-256 keyed)
- Text-hugging highlight, underline, strikethrough with per-word quads
- Sticky notes with note editor and preview popup (icon only when flattened)
- Freehand drawing with smooth paths and eraser that only removes annotations
- Editable text boxes with bundled Inter / Source Serif / JetBrains Mono, size, color, bold/italic/underline
- Shapes: rectangle, ellipse, line, arrow with stroke color, fill / no fill and width
- Long-press/select flow: selection frame, corner resize handles, rotate handle, context bar (edit, duplicate, style, delete)
- Undo / redo stack (50 steps) covering all annotation changes
- Layers sheet with per-type visibility and "No annotations yet" empty state
- Export flattened PDF and Export clean (original PDF + sidecar JSON)
- Document info bottom sheet (pages, size, created, title, author)
- Share button in viewer top bar (offline ACTION_SEND)
- Open / share PDFs into DocForge from other apps (VIEW + SEND intent filters)
- Clear recents action in Home overflow menu
- Appearance setting: System / Light / Dark
- Annotate mode toggle, compact icon-only toolbar, preset + recent color grid, 1–20 pt width slider

---

# DocForge v2c + v3 — Document Modification & Security

## Project structure (new and changed files)

New (v2c):
- `app/src/main/java/com/docforge/app/pdf/PdfIo.kt` — shared open/save/copy plumbing + `formatBytes`
- `app/src/main/java/com/docforge/app/pdf/PageTools.kt` — page edits on a working PDDocument (rotate, delete, duplicate, move, reverse, insert blank, extract)
- `app/src/main/java/com/docforge/app/ui/PageManagerScreen.kt` — reorderable page grid, multi-select, drag reorder, bottom action bar
- `app/src/main/java/com/docforge/app/pdf/CompressionTools.kt` — image stream re-encoding, downscale, unused image removal
- `app/src/main/java/com/docforge/app/ui/CompressScreen.kt` — presets + custom DPI/quality sliders, before/after size
- `app/src/main/java/com/docforge/app/pdf/WatermarkTools.kt` — text/image watermark drawing with /Rotate and crop box handling, page range parser
- `app/src/main/java/com/docforge/app/ui/WatermarkScreen.kt` — text/image watermark form with live preview of the first affected page
- `app/src/main/java/com/docforge/app/pdf/MetadataTools.kt` — read / write / scrub document information + XMP
- `app/src/main/java/com/docforge/app/ui/MetadataScreen.kt` — metadata editor with read-only fields and scrub action

New (v3):
- `app/src/main/java/com/docforge/app/annotations/SignatureAnnotation.kt` — signature model, normalization, annotation factory, app-private `SignatureStore` (`files/signatures.json`)
- `app/src/main/java/com/docforge/app/ui/SignatureScreen.kt` — signature library, draw canvas, typed script preview/creator, picker
- `app/src/main/assets/fonts/GreatVibes-Regular.ttf` — OFL script font for typed signatures (latin subset)
- `app/src/main/java/com/docforge/app/pdf/EncryptionTools.kt` — password strength, encrypt (standard security handler), decrypt
- `app/src/main/java/com/docforge/app/ui/EncryptionScreen.kt` — encrypt/remove password UI with permission presets and AES level
- `app/src/main/java/com/docforge/app/pdf/RedactionTools.kt` — structural redaction: content stream rewrite, form recursion, verification
- `app/src/main/java/com/docforge/app/ui/RedactionScreen.kt` — redaction summary, preview, apply + verify flow

Changed:
- `app/src/main/java/com/docforge/app/annotations/Annotation.kt` — new types `SIGNATURE`, `REDACTION`; metadata key `strokes`; helpers
- `app/src/main/java/com/docforge/app/annotations/AnnotationFlattener.kt` — flattens signatures (strokes or script text) and redaction boxes (solid black)
- `app/src/main/java/com/docforge/app/annotations/FontCatalog.kt` — `Great Vibes` family mapped to the single regular asset
- `app/src/main/java/com/docforge/app/ui/AnnotationEditor.kt` — `SIGNATURE`, `REDACTION` tools with style-option flags
- `app/src/main/java/com/docforge/app/ui/AnnotationLayer.kt` — signature placement tap, redaction drag box, drawing for both types
- `app/src/main/java/com/docforge/app/ui/AnnotationControls.kt` — icons for the new tools/types; no style button for signature/redaction
- `app/src/main/java/com/docforge/app/ui/PdfViewerScreen.kt` — signature picker dialog + placement callback
- `app/src/main/java/com/docforge/app/ui/ToolsScreen.kt` — cards for Page manager, Compress, Watermark, Metadata, Password protection, Redaction
- `app/src/main/java/com/docforge/app/ui/DocForgeNav.kt` — routes for the six new tool screens
- `app/build.gradle.kts` — versionCode 3, versionName 3.0.0
- `README.md` — this section

Deleted: none.

## Implementation notes

### True redaction (content-stream parsing + verification)
`RedactionTools.apply()` groups redaction annotations by page and converts each normalized display box into an
axis-aligned PDF user-space rect using the page crop box and `/Rotate`. The page content stream is tokenized with
`PDFStreamParser`. A small text-state machine tracks CTM, font, size, character/word spacing, horizontal scaling,
leading, rise, text matrix and line matrix (same formulas as PdfBox's engine: `cm`, `q/Q`, `Tf`, `Tc`, `Tw`, `Tz`,
`TL`, `Ts`, `Tm`, `Td`, `TD`, `T*`, `BT`, `ET`). For every text-showing operator (`Tj`, `TJ`, `'`, `"`) each glyph's
box in user space is computed from its text rendering matrix (baseline, advance, ascent, descent). Covered glyphs
are removed; their pen advance is preserved with an equivalent number inside a rewritten `TJ` array, so the remaining
text stays in place. Uncovered glyphs keep their original bytes (hex strings are written back). Images drawn with
`Do`: the image's unit square is mapped through the CTM; if it intersects a box the `Do` is dropped. Form XObjects
that intersect a box are processed recursively: the box is mapped into the form's coordinate space with the inverse
of the form placement matrix, the form stream is rewritten with the same engine and written back compressed. After
rewriting, a solid black rectangle is appended over every box. A verification pass reloads the saved temp file,
re-extracts glyph positions with `PDFTextStripper`, and fails (no output is written, the error is shown) if any glyph
centre inside a redaction box is still extractable. Inline images (`BI ... ID ... EI`) abort with a clear error; vector
artwork under a box is covered, not removed; link annotation appearances are not rewritten. The black box is drawn
in display space through `WatermarkTools.displayToPdf()` so it lands correctly on rotated pages.

### Encryption (how PdfBox handles permission sets)
`EncryptionTools.encrypt()` builds an `AccessPermission` for the selected preset (None clears every flag; Print only
sets print/faithful; Print + Copy adds content extraction and accessibility; Full sets modify, annotate, forms and
assemble as well), then creates `StandardProtectionPolicy(ownerPassword, userPassword, access)`. A random 32-character
owner password is generated per file and never stored, so the permission set cannot be bypassed with the user
password. `encryptionKeyLength` is 128 or 256; `preferAES` is set so 128-bit uses AES-128 and 256-bit uses AES-256.
`doc.protect(policy)` installs the standard security handler before `save()`. Removal loads the file with
`PDDocument.load(stream, password, ...)`; a wrong password throws `InvalidPasswordException` and is shown as
"Wrong password". `setAllSecurityToBeRemoved(true)` strips the handler on save.

### Compression (how image re-encoding preserves visual quality)
For each page, XObject names drawn by the content stream (`Do` operands) are collected. Image XObjects are decoded to
a Bitmap once (shared images are de-duplicated by identity), downscaled with filtering only when wider than the
page-width-based DPI target (`page width in inches × DPI`), and re-encoded: JPEG at the chosen quality for opaque
images, PNG for images with an alpha channel so transparency is kept. The new stream is only substituted when it is
smaller than the original or when downscaling happened, so high-quality presets never inflate an already optimised
image. Images never drawn by the page are removed from non-shared page resources. Text, fonts and vector graphics are
not touched, so text stays sharp at every preset.

## Changelog — v2c + v3
- Page manager: thumbnail grid with drag reorder, long-press multi-select, delete, rotate CW/CCW, duplicate, insert blank page (match neighbours / A4 / US Letter), extract selected pages, reverse order, page number badges, save via CreateDocument
- Compress PDF: High quality / Balanced / Small size presets plus custom DPI (72–300) and JPEG quality (30–100) sliders, before/after size report
- Watermark: text (font, size, color, opacity, rotation, Center/Tiled/Corner, page range) and image (pick PNG/JPEG, width, opacity, position, page range) with live preview of the first affected page
- Metadata editor: view Title, Author, Subject, Keywords, Creator, Producer, Created and Modified dates; edit the four editable fields; Scrub metadata clears all fields and XMP
- Signatures: draw on canvas or type in bundled Great Vibes script font; reusable app-private signature library; placed from the annotate toolbar with move/resize/rotate handles; flattened like other annotations
- Encryption: password with strength hint, permission presets (None / Print only / Print + Copy / Full), 128-bit AES or 256-bit AES, remove password with the correct password
- True redaction: redaction annotation type (solid black box in the viewer), structural content-stream text removal, intersecting image removal, recursive form XObject redaction, verification pass before saving
- Tools tab: new cards for all six tools; viewer annotate toolbar: Signature and Redaction tools

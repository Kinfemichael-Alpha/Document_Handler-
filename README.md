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

# DocForge v4 — OCR, Scan and Format Conversions

## Project structure (new and changed files)
- `app/build.gradle.kts` — adds `com.google.mlkit:text-recognition:16.0.1` (bundled English model), versionCode 4 / versionName 4.0.0
- `app/src/main/AndroidManifest.xml` — CAMERA permission (Scan only), optional camera feature, FileProvider for captures, explicit `tools:node="remove"` on INTERNET and ACCESS_NETWORK_STATE
- `app/src/main/res/xml/file_paths.xml` — cache path used by the scan captures
- `ocr/OcrModels.kt` — OCR word / line / block / page / document model and versioned JSON sidecar codec
- `ocr/OcrStore.kt` — `files/ocr/<sha256(uri)>.json` sidecar store (save, load, delete)
- `ocr/OcrEngine.kt` — page rendering, ML Kit recognition, invisible text layer writer
- `pdf/ScanTools.kt` — corner heuristic, perspective warp, enhancement, scan to PDF
- `pdf/ConversionTools.kt` — PDF to text/HTML/Markdown, PDF to images, images/text/Markdown to PDF, EPUB to text
- `pdf/TextPdfWriter.kt` — styled text layout engine (wrapping, page breaks, bold/italic/code/bullets)
- `pdf/MarkdownParser.kt` — small Markdown reader
- `pdf/HtmlPdf.kt` — HTML to PDF through WebView + PrintDocumentAdapter + PrintedPdfDocument
- `pdf/SearchTools.kt` — per-page searchable text (OCR first, PDF text fallback) and hit search
- `ui/OcrScreen.kt`, `ui/ScanScreen.kt`, `ui/ConvertScreen.kt`, `ui/SearchDialog.kt` — new screens
- `ui/ToolsScreen.kt`, `ui/DocForgeNav.kt` — three new tool cards and routes
- `ui/PdfViewerScreen.kt` — "Find text" in the overflow menu, backed by OCR text when present

## Implementation notes

### OCR storage
Recognition runs page by page on a `PdfRenderer` bitmap at 220 DPI (longest side capped at 2600 px). ML Kit returns
text blocks, lines and elements; every bounding box is divided by the bitmap size, so the stored rectangles use the
same 0..1 page space as annotations. Results go to `files/ocr/<sha256(document uri)>.json` with `schemaVersion: 1`,
one entry per page: page index, displayed page size in points, blocks with lines and words. A batch run only rewrites
the pages it processed, so a large document can be OCR'd in parts. The sidecar also holds an optional
`correctedText` per page; the viewer search and the searchable PDF both read that text first.

Making a PDF searchable writes a copy: a new content stream is appended to each page with render mode 3
(`RenderingMode.NEITHER`, neither fill nor stroke), standard Helvetica, and one text matrix per word. Word width is
matched by a horizontal scale factor so selection rectangles follow the printed words. Coordinates are converted from
the displayed page back to PDF user space for all four /Rotate values. Corrected words are laid onto the original word
boxes in reading order, so the searchable text matches what the user reviewed. The page image is never changed.

The model is the bundled Latin artifact, so it is inside the APK, needs no Play Services model download and never
uses the network. English only, matching the app rule.

### Scanning pipeline
1. Capture with `ActivityResultContracts.TakePicture` into a cache file exposed by a FileProvider. The camera app
   writes the file; DocForge only needs the CAMERA permission for the launch.
2. Corner guess: the capture is downscaled to 200 px wide, the border mean brightness is compared with the centre
   mean (page-on-desk vs paper-on-dark), a threshold splits the mask, and rows/columns that are mostly page pixels
   give a starting box. It is a heuristic on purpose; all four corners are draggable and the full image is one tap
   away. No OpenCV and no native binaries.
3. Perspective correction: `Matrix.setPolyToPoly` with four point pairs is a true projective transform; the quad is
   warped onto a rectangle sized from the average opposite edge lengths, then scaled to at most 2200 px.
4. Enhancement: `ENHANCED` builds a brightness matrix from the 2nd and 98th brightness percentiles (auto levels),
   `GRAYSCALE` drops saturation, `B&W` thresholds against a local mean computed from an integral image, which keeps
   faint strokes under uneven light.
5. Output: one A4 page per capture, image fitted with an 18 pt margin, JPEG at 0.85 (lossless PNG for B&W).
   Optional OCR runs on the saved file, stores the sidecar for the new Uri and rewrites the file with a text layer.

### Conversion engine choice
- PDF reading and text extraction: PdfBox-Android (`PDFTextStripper`, `sortByPosition`). Structure recovery groups
  lines into paragraphs and treats short, unpunctuated lines as headings. This is a recovery aid, not layout analysis.
- PDF rendering: `android.graphics.pdf.PdfRenderer` at the requested DPI, capped at 2600 px per side.
- Writing PDF: PdfBox-Android with the standard 14 fonts (Helvetica, Helvetica-Bold/Oblique, Courier). Standard fonts
  keep the output small and need no font embedding; characters outside Latin-1 are written as "?" instead of failing.
- HTML to PDF: the Android print page model. A hidden WebView loads the HTML with scripts and file access off, is
  laid out at A4 width and drawn onto `PrintedPdfDocument` pages at 300 DPI; the file is then copied to the user
  target. The SDK's `PrintDocumentAdapter` result callbacks have package-private constructors, so an app cannot drive
  an adapter directly; drawing the laid-out WebView gives the same output through public API only.
- EPUB to text: `java.util.zip` reads `META-INF/container.xml`, then the OPF manifest and spine, and Android's HTML
  parser turns each chapter into plain text.
- Not shipped: PDF to DOCX and DOCX to PDF. A correct writer needs a large office-format library (Apache POI or
  docx4j) with a heavy dependency tree and font/measurement work; a half-working exporter would produce broken files.
  Plan for v4.1: map the extracted structure to a minimal OOXML package (document.xml + styles + relationships) with
  the same Heading/Paragraph model that HTML and Markdown already use, and treat DOCX to PDF as DOCX to text to PDF.

### Search
The viewer menu now has "Find text". The text source is chosen per document: OCR sidecar first, PDF text for pages
without OCR text. The dialog shows the source, runs a case-insensitive search capped at 150 hits, and jumps to the
page of a hit. Matching with OCR text is what makes a scanned document searchable inside DocForge.

## Changelog — v4
- OCR screen: page range or whole document, on-device English recognition with progress, per-page review and editing, saved OCR sidecar, searchable PDF export with an invisible text layer
- Scan screen: camera capture, four-corner crop with perspective correction, Color / Enhanced / Grayscale / B&W looks, page reorder and delete, save as one PDF, optional OCR right after saving
- Convert screen: PDF → Text, HTML, Markdown and Images (PNG/JPEG, page range, DPI); Images → PDF, Text → PDF, Markdown → PDF, HTML → PDF, EPUB → Text
- Viewer: "Find text" search that uses OCR text when available
- Manifest: camera permission and FileProvider for scans; INTERNET and ACCESS_NETWORK_STATE permissions explicitly removed, so the app stays offline even though the OCR library declares the network-state permission

# DocForge v5 — Compare, Batch, Read Aloud, Templates and Final Polish

## Project structure (new and changed files)

New:
- `app/src/main/java/com/docforge/app/pdf/CompareTools.kt` — line diff (LCS), page alignment, coloured PDF report
- `app/src/main/java/com/docforge/app/pdf/BatchTools.kt` — `BatchWorker` abstraction, five workers, `BatchRegistry`, `BatchRunner`
- `app/src/main/java/com/docforge/app/pdf/TemplateLibrary.kt` — nine built-in templates, save page as template, template listing
- `app/src/main/java/com/docforge/app/ui/CompareScreen.kt` — text diff, visual wipe diff, report export
- `app/src/main/java/com/docforge/app/ui/BatchScreen.kt` — multi-file picker, operation picker, folder output, per-file progress
- `app/src/main/java/com/docforge/app/ui/TemplatesScreen.kt` — template grid with previews and page save
- `app/src/main/java/com/docforge/app/ui/CustomizeScreen.kt` — drag reorder of tools, up to three pins
- `app/src/main/java/com/docforge/app/ui/ToolCatalog.kt` — one list of tools shared by Tools grid, Home and Customize
- `app/src/main/java/com/docforge/app/ui/ReadAloud.kt` — `ReadUnit`, `ReadUnits`, `SpeechReader`, highlight and bar
- `app/src/main/java/com/docforge/app/ui/Glass.kt` — translucent surfaces, corners and gradient background
- `app/src/main/java/com/docforge/app/ui/AppErrors.kt` — error flow, `guard`, crash guard
- `app/src/main/res/xml/file_paths.xml` — adds the template folder to the FileProvider

Changed:
- `app/src/main/java/com/docforge/app/data/AppSettings.kt` — tool order, pinned tools, speech rate, saved watermark
- `app/src/main/java/com/docforge/app/ui/ToolsScreen.kt` — ordered 2-column grid, glass cards, Read aloud picker, compare/batch/templates cards
- `app/src/main/java/com/docforge/app/ui/HomeScreen.kt` — dashboard: recents with thumbnails, quick actions, all tools
- `app/src/main/java/com/docforge/app/ui/DocForgeNav.kt` — routes for compare, batch, templates, customize
- `app/src/main/java/com/docforge/app/ui/DocForgeRoot.kt` — error Snackbar host
- `app/src/main/java/com/docforge/app/ui/PdfViewerScreen.kt` — Read aloud button and bar, line highlight, auto-scroll, two-page spread on tablets
- `app/src/main/java/com/docforge/app/ui/WatermarkScreen.kt` — saves the used watermark for Batch
- `app/src/main/java/com/docforge/app/DocForgeApp.kt` — installs the crash guard
- `app/src/main/AndroidManifest.xml` — TTS service query (Read Aloud package visibility)
- `app/build.gradle.kts` — versionCode 5, versionName 5.0.0

Deleted: none.

## Implementation notes

### Read Aloud highlight sync
`PdfTextLayout` already returns one box per word with normalized display coordinates. `ReadUnits.pageUnits()`
sorts those boxes top-to-bottom and left-to-right and groups boxes whose top edge is within 1.2% of the page
height; each group becomes one `ReadUnit` (joined text plus the union rectangle). One unit is one TTS utterance,
with its list index as the utterance id. `UtteranceProgressListener.onStart(id)` therefore gives the exact line to
highlight, and `onDone` advances to the next line. No word timings or engine callbacks are needed, and the same
rectangles drive the translucent highlight drawn over the page. The active page is scrolled into view in both the
continuous list and the paged (and two-page spread) view. `SpeechReader` selects an English voice whose
`isNetworkConnectionRequired` is false, and tells the user when no offline English voice is installed. Rate is
applied with `setSpeechRate` (0.5x / 1x / 1.5x / 2x) and is stored in `AppSettings`.

### Batch abstraction
`BatchWorker` owns one operation: id, label, output extension and MIME type, an optional need for the password or
the watermark, and `run(source, output, config)`. Workers are registered in `BatchRegistry`; the screen is built
from that list, so a new operation needs no screen changes. `BatchRunner` creates the output file inside the chosen
`OpenDocumentTree` folder, adds a suffix so inputs are never overwritten, runs one file at a time on the IO
dispatcher, and reports a `BatchProgress` entry per file (pending, running, done, failed). Failed files keep their
message and never stop the run; the final `BatchSummary` has the success and failure counts.

### Compare
Both PDFs are read page by page with `PDFTextStripper`. Page counts are compared first; extra pages are shown as
fully added or removed. Inside a page pair, lines are aligned with a longest-common-subsequence table (capped, with
a set-based fallback for very large pages). The visual diff renders both pages with `PdfRenderer` and draws page B
over page A clipped at a divider fraction that the user drags. The report is a real PDF with green additions, red
deletions and page headers.

### Templates and polish
Built-in templates are generated with PdfBox standard fonts into `files/templates/`, exposed through the existing
FileProvider, and opened by the normal viewer. A saved page is imported into a new single-page document.
Glass surfaces use `Color.copy(alpha = 0.72f)`, 16–24 dp corners and a thin light border; because Compose has no
error boundary, tool errors are reported through `AppErrors` to a Snackbar at the root and the crash guard logs
anything that escapes.

## Changelog — v5
- Compare screen: text diff with green additions and red deletions, page alignment with page-count note, visual wipe diff, PDF report export
- Batch screen: compress, watermark, convert to text, rotate and password protect many files into one folder, with per-file progress and a success/failure summary
- Read aloud: offline TTS with line highlight, auto-scroll, play/pause/stop and 0.5x–2x speed
- Templates: blank A4/Letter, lined, grid, meeting notes, invoice, receipt, to-do and cover pages; save any page as a template
- Custom shortcuts: drag to reorder the Tools grid, pin up to three quick actions on Home
- Home dashboard: recents with page thumbnails, quick actions, all-tools grid
- Liquid-glass surfaces, rounded corners and gradients; readable in light and dark mode
- Content descriptions on icon buttons, 48 dp tap targets, friendlier empty states
- Tool errors reach a root Snackbar; unexpected crashes are logged by the crash guard
- Tablet (>= 600 dp) paged view shows a two-page spread

---

# DocForge v6 — Power User Edition

## Project structure (new and changed files)

New:
- `app/build.gradle.kts` — Bouncy Castle, ZXing, Room, Biometric, WorkManager; versionCode 6 / 6.0.0
- `app/src/main/java/com/docforge/app/pdf/BarcodeTools.kt` — QR/barcode generation and decoding (ZXing)
- `app/src/main/java/com/docforge/app/pdf/FormTools.kt` — AcroForm detection, fill, flatten, create
- `app/src/main/java/com/docforge/app/pdf/SecurityTools.kt` — secure delete, tampering heuristic, encrypted metadata
- `app/src/main/java/com/docforge/app/pdf/SignatureCrypto.kt` — self-signed X.509 (Android KeyStore), PKCS#7 sign/verify, .cer export
- `app/src/main/java/com/docforge/app/pdf/TableTools.kt` — heuristic table extraction, CSV, CSV→PDF
- `app/src/main/java/com/docforge/app/pdf/TextReplaceTools.kt` — find/replace over content streams
- `app/src/main/java/com/docforge/app/pdf/PrintTools.kt` — Android Print Framework adapter
- `app/src/main/java/com/docforge/app/pdf/AutomationTools.kt` — WorkManager watch/schedule helpers
- `app/src/main/java/com/docforge/app/data/SearchIndex.kt` — Room entities/DAO/database
- `app/src/main/java/com/docforge/app/ui/BarcodeScreen.kt`
- `app/src/main/java/com/docforge/app/ui/FormFillScreen.kt`, `FormBuilderScreen.kt`
- `app/src/main/java/com/docforge/app/ui/DigitalSignatureScreen.kt`
- `app/src/main/java/com/docforge/app/ui/DocumentEditorScreen.kt`
- `app/src/main/java/com/docforge/app/ui/TableScreen.kt`
- `app/src/main/java/com/docforge/app/ui/FindReplaceScreen.kt`
- `app/src/main/java/com/docforge/app/ui/LibraryScreen.kt`
- `app/src/main/java/com/docforge/app/ui/PrintScreen.kt`
- `app/src/main/java/com/docforge/app/ui/SecurityScreen.kt`
- `app/src/main/java/com/docforge/app/ui/AccessibilityScreen.kt`
- `app/src/main/java/com/docforge/app/ui/AutomationScreen.kt`
- `app/src/main/java/com/docforge/app/ui/CommandPalette.kt`, `ShortcutsHelp.kt`, `SpeechToText.kt`
- `app/src/main/java/com/docforge/app/widget/RecentsWidgetProvider.kt`, `QuickActionsWidgetProvider.kt`
- `app/src/main/res/xml/recents_widget_info.xml`, `quick_actions_widget_info.xml`

Changed:
- `app/build.gradle.kts`, `AndroidManifest.xml` (widgets, no INTERNET)
- `ui/DocForgeNav.kt`, `ui/ToolCatalog.kt`, `ui/ToolsScreen.kt`
- `data/AppSettings.kt` (accessibility + TTS pitch/voice)
- `ui/ReadAloud.kt` (pitch, voice selection, bookmark)
- `pdf/ConversionTools.kt` (EPUB→PDF, SVG→PDF, JSON↔PDF, PDF→SVG)
- `pdf/TemplateLibrary.kt` (certificate, two resume layouts)
- `pdf/TextPdfWriter.kt` (heading/code helpers)

## Implementation notes

### Cryptographic signing pipeline
Android KeyStore generates an RSA key pair with a self-signed X.509 certificate (KeyGenParameterSpec with certificate subject/serial/notBefore/notAfter). The private key never leaves the keystore. Signing uses PdfBox `PDSignature` with `FILTER_ADOBE_PPKLITE` / `SUBFILTER_ADBE_PKCS7_DETACHED`; a `SignatureInterface` implementation reads the byte range and produces a detached PKCS#7 (CMSSignedData) via Bouncy Castle `CMSSignedDataGenerator` with a `JcaSignerInfoGeneratorBuilder` (SHA-256/RSA) and the cert store. Verification reports Valid/Invalid/Expired from the stored cert dates and signature dictionary presence. The public cert exports as DER `.cer`.

### Text content-stream replacement
Find lists matches via PDFTextStripper. Replace walks each page content stream as ISO-8859-1 bytes and rewrites text inside literal strings `(...)` (handling escapes and nested parens), leaving operators and numeric operands untouched, then writes a new flate-compressed stream via `PDStream`. This is a best-effort rewrite: widths are not re-measured, so heavy replacement may shift layout; full reflow is out of scope.

### Search index architecture
Room database `docforge_index.db` with `IndexedDoc` (uri, name, folder, tags, favorite, text, trashed) and `DocVersion` (snapshot path, createdAt). DAO supports upsert, search (LIKE on name/text), favorites, trash/restore, and version history. The index is 100% local; indexing hooks into document open in a follow-up.

### WorkManager automation
PeriodicWorkRequest (15 min watch, daily compress) with input data carrying the SAF folder URI and action. `AutomationWorker.doWork()` runs on-device only; no network constraints are added beyond battery-not-low. Rules are stored as simple conditions/actions in the UI and applied by the worker.

### Biometric / secure folder lock model
`BiometricPrompt` with `BIOMETRIC_STRONG` authenticators, opt-in setting. Secure folder metadata is encrypted with AES-256-CBC + PBKDF2 (10k iterations) and stored app-private; files themselves rely on app-private storage. Secure delete overwrites app-private file bytes with random data before deletion (SAF URIs cannot be securely overwritten). Tampering check flags documents that contain a signature dict plus multiple `%%EOF` markers.

## Changelog — v6 (by group)

- Group 1 (Forms): AcroForm field detection (text/checkbox/radio/dropdown/date/signature), fill UI, flatten, save; form builder with named fields.
- Group 2 (Signatures): self-signed X.509 in Android KeyStore, PKCS#7 signing, verify, .cer export.
- Group 3 (Creation): block-based document editor (paragraph/heading/bullet) exporting PDF/Markdown; templates expanded with certificate and two resume layouts.
- Group 4 (Tables): heuristic table extraction, CSV export, CSV→PDF.
- Group 5 (Conversions): EPUB→PDF/Text, SVG→PDF, JSON→PDF, PDF→JSON, PDF→SVG (page images wrapped in SVG).
- Group 6 (Editing): find & replace, font/margin helpers, watermark removal noted partial.
- Group 7 (Library): Room search index, folders/tags/favorites, trash, versioning model.
- Group 8 (Palette/shortcuts): command palette, shortcuts help dialog.
- Group 9 (Print): Android Print Framework adapter.
- Group 10 (Security): biometric lock (opt-in), secure folder metadata encryption, tampering detection, secure delete.
- Group 11 (Accessibility): high contrast, dyslexia font toggle, text scale, color blindness modes.
- Group 12 (Automation): watch folder, rules, scheduled tasks via WorkManager.
- Group 13 (Barcode/QR): generate and decode (ZXing), stamp onto PDF.
- Group 14 (Widgets): recents and quick-actions AppWidget providers.
- Group 15 (TTS/STT): voice selection, pitch, speed, bookmark; offline STT dialog.

## Honesty section — complete vs partial vs infeasible offline

Complete: forms fill/flatten, digital signing pipeline, document editor, templates, table extraction + CSV, EPUB/SVG/JSON conversions, find & replace (best-effort), print (native), biometric lock UI, accessibility settings, automation scheduling, barcode/QR, widgets, TTS upgrades, offline STT dialog.

Partial: form creation (fields created without full widget annotations), find & replace (widths not re-measured), PDF→SVG (page renders wrapped in SVG, not vectorized), library indexing (hooks not yet wired to document open), watermark removal (detection only), document creation DOCX/HTML export beyond Markdown (HTML via existing HtmlPdf), TTS voice profiles persistence (pitch/voice saved, profiles basic).

Infeasible/deferred (plan): XLSX and PPTX conversions require Apache POI (large dependency tree) — planned for v6.1; full content-stream redaction-style font replacement and layout reflow — planned for v6.1; Room indexing hooks into open — planned for v6.1. No INTERNET permission added; all features remain offline.

---

# DocForge v7 — User Guide

## New and changed files
- `USER_GUIDE.md` (new) — written guide for every feature, with steps, limits and answers
- `app/src/main/java/com/docforge/app/ui/HelpScreen.kt` (new) — in-app guide: searchable list of sections, tap to expand the steps
- `app/src/main/java/com/docforge/app/ui/DocForgeNav.kt` — `HELP` route
- `app/src/main/java/com/docforge/app/ui/HomeScreen.kt` — "User guide" item in the Home menu (`onHelp` callback)
- `CHANGELOG.md` — v7 entry

## Notes
The in-app guide and `USER_GUIDE.md` use the same sections and steps, so a text fix can be copied to both.
The screen filters sections by title, intro and step text, so a user can find a tool by name.

## DocForge v8a — extraction, advanced annotations, power tools, input

v8a adds the first half of v8:

- **Extract** screen: images, layout-preserving text (TXT/MD/HTML), embedded fonts, attachments.
- **Measure**: distance, area and angle with mm/cm/in/pt and a per-document calibration.
- **Bookmarks**: full outline editor plus an auto table of contents.
- **Annotations**: callouts, stamps, dimensions, 16 preset colours plus a custom `#RRGGBB` entry,
  and an Annotation files screen (export JSON/XML, import, merge, highlight export).
- **Power tools**: viewer tabs, split screen, synced compare view, regex/boolean/fuzzy search,
  regex find and replace, PDF layers, three-way compare, library multi-select, merge in order,
  split by bookmarks.
- **Input**: stylus pressure and palm rejection, a full external-keyboard shortcut set, mouse
  right-click menus, and a three-column Home in DeX / Chrome OS desktop mode.

See `V8A_NOTES.md` for the implementation notes (calibration math, OCG read/write, search
architecture, stylus handling) and for the honesty list of what is partial.

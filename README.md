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

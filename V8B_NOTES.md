# DocForge v8b — Advanced OCR, Smart Redaction, Document Utilities, Polish

Version 8.1.0 (versionCode 9). Same rules as v8a: offline, English only, no INTERNET
permission, no AI, no API, no gradlew.

## New files

### OCR (group 5)
- `ocr/Handwriting.kt` — handwriting recognition, sidecar merge of recognized text
- `ocr/BatchOcr.kt` — folder-to-folder OCR with per-file results
- `ui/HandwritingScreen.kt` — ink pad, recognize, copy, save into a document's OCR text
- `ui/BatchOcrScreen.kt` — two folder pickers, progress, per-file summary

### Smart redaction (group 6)
- `assets/redaction_patterns.json` — 11 bundled patterns (name, regex, example)
- `pdf/SmartRedaction.kt` — detect, map text ranges to boxes, redact, tag value
- `data/RedactionPatternStore.kt` — custom patterns, enabled set, found-tag per document
- `ui/SmartRedactionScreen.kt` — pattern toggles, findings list, custom pattern editor

### Document utilities (group 7)
- `pdf/PageNumberTools.kt` — numbering styles, custom format, start value, range
- `pdf/HeaderFooterTools.kt` — header/footer slots with variables
- `pdf/PortfolioBuilder.kt` — cover + contents + caption pages + imported documents
- `data/LocalStores.kt` — reading list, notes, portfolios, watermark templates,
  imported fonts, reading stats, voice profiles
- `ui/PageNumbersScreen.kt`, `ui/HeaderFooterScreen.kt`, `ui/ReadingListScreen.kt`,
  `ui/PortfolioScreen.kt`

### Polish (group 8)
- `pdf/MetadataDetect.kt` — title/author detection without writing to the PDF
- `pdf/BarcodeContent.kt` — URL, text, vCard, Wi-Fi, email, SMS, geo, event payloads
- `pdf/ExtraTemplates.kt` — 10 more templates (3 resumes, flyer, card, letterhead,
  Cornell notes, sketch grid, daily planner, 2 certificates)
- `pdf/CertificateInspector.kt` — X.509 chain read from the signature dictionaries
- `ui/FontsScreen.kt`, `ui/ReadingStatsScreen.kt`, `ui/V8bCommon.kt`

## Changed files
- `pdf/ScanTools.kt` — new filters: magic color, unsharp mask, denoise, shadow removal,
  and the `MAGIC_SHARP` preset
- `ui/ScanScreen.kt` — continuous capture, page counter, auto-crop switch
- `ui/OcrScreen.kt` — Handwriting entry point
- `ui/WatermarkScreen.kt` — saved templates (quick pick, save, manage)
- `ui/BarcodeScreen.kt` — content types with forms, stamp on a PDF page
- `ui/DigitalSignatureScreen.kt` — certificate chain with inspect
- `ui/ViewerSheets.kt` — info sheet with Notes tab, detected metadata, sensitive-data
  warning, reading-list shortcut
- `ui/PdfViewerScreen.kt` — share page as image/text, reading list, reading stats,
  voice profiles, persistent undo wiring
- `ui/AnnotationEditor.kt` — optional `AnnotationHistoryStore`, history restore/persist
- `annotations/AnnotationFlattener.kt` — imported fonts embedded on export
- `pdf/WatermarkTools.kt` — imported fonts for text watermarks
- `pdf/TemplateLibrary.kt` — extra templates included in the gallery
- `ui/ToolCatalog.kt`, `ui/DocForgeNav.kt` — 9 new tool entries and routes
- `MainActivity.kt`, `AndroidManifest.xml` — `ACTION_DROP` for drag and drop
- `app/build.gradle.kts` — 8.1.0 / versionCode 9

## No new dependencies
Nothing was added to `build.gradle.kts`. The digital-ink artifact would need a Play
services download, so handwriting uses the bundled text recognizer (see honesty).

## Implementation notes

### Handwriting OCR
The ink pad keeps strokes as point lists. On Recognize the strokes are drawn into a white
`Bitmap` in memory and passed to `OcrEngine.recognizeBitmap`, which uses the bundled ML Kit
text recognizer. Recognized text goes to an editable field; it can be copied, or merged into
the OCR sidecar of a page (`Handwriting.saveToSidecar`), where the normal OCR flow writes the
invisible text layer.

### Smart redaction
`PdfTextLayout` gives word boxes in normalized display space. The page text is rebuilt from
those boxes with single spaces, so a regex match range maps back to the boxes it covers.
The union of those boxes becomes a redaction annotation; `RedactionTools.apply` then removes
the text and the pixels under each box and re-reads the page to verify the value is gone.

### Custom font embedding
An imported font is validated by `PDType0Font.load` on import. On export, `fontFor` looks the
family up in `UserFontStore` when it is not one of the bundled families and embeds it as a
subset, the same way bundled fonts are embedded. A missing or broken file falls back to the
default family instead of failing the export.

### Persistent undo
Every snapshot is an annotation list. `AnnotationHistoryStore` writes both stacks as JSON
(one file per document, keyed by the SHA-256 of the URI), capped at 50 entries each. On open
the stacks are restored and the flags updated; undo history therefore survives a restart.
The selection id is not restored.

## Changelog by group
See `CHANGELOG.md` — "8.1.0 (v8b)".

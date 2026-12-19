# DocForge v8a — implementation notes

This file holds the four requested notes, the file list, and the honesty section.

## New files

| File | Purpose |
| --- | --- |
| `pdf/ExtractionTools.kt` | Image, text, font and attachment extraction |
| `pdf/BookmarkTools.kt` | Outline read/write, split by bookmark, auto TOC |
| `pdf/LayerTools.kt` | PDF layers (OCG) read/write |
| `pdf/AdvancedSearch.kt` | Regex, boolean and fuzzy search |
| `pdf/Compare3Tools.kt` | Three-way text comparison and report |
| `pdf/MergeOrderTools.kt` | Ordered merge with page interleave |
| `annotations/MeasureMath.kt` | Units, calibration, distance/area/angle math |
| `annotations/StampLibrary.kt` | Preset and custom stamps |
| `annotations/AnnotationTransfer.kt` | JSON / XML export, import, merge, highlight export |
| `data/MeasureStore.kt` | Per-document calibration storage |
| `data/TabStore.kt` | Open viewer tabs across sessions |
| `ui/ExtractScreen.kt` | Extraction suite UI |
| `ui/BookmarkManagerScreen.kt` | Bookmark editor and auto TOC |
| `ui/LayersScreen.kt` | Layer list, visibility and rename |
| `ui/Compare3Screen.kt` | Three-way compare UI |
| `ui/MergeOrderScreen.kt` | Ordered merge UI |
| `ui/SplitBookmarkScreen.kt` | Split by bookmark UI |
| `ui/AnnotationTransferScreen.kt` | Annotation files UI |
| `ui/SplitViewerScreen.kt` | Two documents at once |
| `ui/ViewerV8Tools.kt` | Tab strip, measure bar, stamp picker, calibration dialog, measure config |
| `ui/InputSupport.kt` | Pen / keyboard / mouse detection and the hotkey bus |

Files changed: `annotations/Annotation.kt`, `annotations/AnnotationFlattener.kt`,
`annotations/AnnotationEditor.kt` (tool enum), `ui/AnnotationLayer.kt`, `ui/AnnotationControls.kt`,
`ui/ColorPicker.kt`, `ui/PdfViewerScreen.kt`, `ui/DocForgeNav.kt`, `ui/ToolCatalog.kt`,
`ui/HomeScreen.kt`, `ui/LibraryScreen.kt`, `ui/CompareScreen.kt`, `ui/FindReplaceScreen.kt`,
`ui/SearchDialog.kt`, `ui/HelpScreen.kt`, `ui/ShortcutsHelp.kt`, `pdf/TextReplaceTools.kt`,
`app/build.gradle.kts` (version 8.0.0).

No files were deleted. `AndroidManifest.xml` did not change: no new permission is needed.

## 1. Measure calibration math

A PDF page is measured in points, and one point is 1/72 inch. Calibration is a single scale:

```
unitsPerPoint = knownLength / drawnLengthInPoints
length(displayUnit) = lengthInPoints * unitsPerPoint * (displayUnit.perInch / calibrationUnit.perInch)
area(displayUnit)    = areaInPointsSquared * (scale to displayUnit)^2
```

* The user draws a line on a known length; the drawn length in points comes from the normalized
  tap points multiplied by the page size in points (`MeasyMath.toPagePoints`).
* The calibration is stored per document in `filesDir/measure/<sha256(uri)>.json`, so the same file
  gets the same scale next time. Nothing is written into the PDF.
* Distance uses the polyline length, area uses the shoelace formula on the closed polygon, and the
  angle is `acos` of the normalized dot product at the middle point.
* Dimensions reuse the same scale. A horizontal or vertical dimension reports the offset between
  its extension lines, not the drawn length, which is what a drawing convention expects.
* The label is computed when the annotation is made and stored in the `value` metadata field, so
  the flattener can print it without the viewer.
* Limit: changing the unit later does not re-label old measurements. New ones use the new unit.

## 2. PDF layers (OCG) in PdfBox

Reading uses the raw catalog entries, because the typed API hides the visibility arrays:

```
catalog /OCProperties /OCGs [ dict, dict, ... ]      one dictionary per layer, /Name is the title
catalog /OCProperties /D << /ON [ ... ] /OFF [ ... ] >>   default configuration
```

A layer is visible by default when it is in `ON`, hidden when it is in `OFF`, and visible when it is
in neither (the common case). Renaming writes `/Name` in place; visibility rewrites `ON` and `OFF`
with the dictionaries of the chosen layers. The page content streams and their `/OC` markers are
never rewritten, so the layer membership the producer wrote stays intact. PdfBox has no higher
level "set default visibility" call, so writing the two arrays is the supported route.

## 3. Regex / boolean / fuzzy search

One function, three parsers, one result type:

```
AdvancedSearch.search(pages: List<String>, query: String, mode: SearchMode): List<SearchHit>
```

* The input is the same `List<String>` of page texts the plain search already uses: PDF text with
  OCR text substituted where the OCR sidecar has it. The Room index is not required, so the modes
  also work on a document that was never indexed. The Library passes the indexed document text.
* Regex: `Regex(pattern, IGNORE_CASE)`, `findAll`, empty matches skipped. A bad pattern returns an
  error string from `validate()`, which the dialog shows under the box.
* Boolean: the query is split on whitespace while quotes are open, then on `OR`. Each group is an
  AND of positive terms with `NOT`/`-` terms excluded. A page matches when one group matches.
* Fuzzy: page text is split into words; a word matches when its Levenshtein distance to the query
  is at most 1 for queries up to 4 letters and at most 2 above that, with an early exit when the
  distance is already too large.
* Results are capped at 150 hits so the dialog stays responsive on long documents.

## 4. Stylus handling

* Pressure: `PointerInputChange.pressure` is tracked during a freehand stroke. The peak pressure
  scales the stroke width by `0.55 + 1.35 * pressure` when the value is between 0.01 and 0.99;
  a finger or a device that reports a constant pressure keeps the width the user picked.
* Palm rejection: the first pointer of the gesture is inspected. When it is a stylus or an eraser,
  `PenState.stylusDown` is set and a finger that lands while the pen is down is ignored for that
  gesture. The flag is cleared when the pen gesture ends.
* Bluetooth pen: `SOURCE_BLUETOOTH_STYLUS` (`0x00000402`) is detected through the input device
  list and reported by `rememberPenSupport()`. Compose reports these pens as `PointerType.Stylus`,
  so pressure and palm rejection work the same way.
* Tilt is **not** implemented: the Compose pointer API does not expose `AXIS_TILT`. The plan is a
  small `MotionEvent`-forwarding view that reports tilt per pointer, with the stroke width scaled
  by `cos(tilt)`; that needs a custom `AndroidView` overlay and is left for v8b.
* Pen button: also not exposed by Compose. The plan is the same `AndroidView` bridge
  (`BUTTON_STYLUS_PRIMARY`), used to toggle annotate mode.

## Honesty section

Implemented and reachable from the UI, but NOT tested on a real device in this environment:

* Everything below compiles. No screen was run on a phone, emulator or browser here.

Partly implemented, with the reason:

* **Image extraction** decodes every image with PdfBox and writes PNG. A JPEG in the PDF is
  re-encoded as PNG, so the original JPEG bytes are not reproduced. Images that use a codec the
  bundled PdfBox cannot decode (some JBIG2 files) are counted and reported, not silently dropped.
* **Text layout** uses `sortByPosition` and `addMoreFormatting`. Column order is much better than
  plain extraction, but a two-column page with interleaved lines can still merge columns in the
  middle of the page.
* **Auto TOC** is heuristic: font size, bold flag and numbering patterns. Documents that use size
  changes for decoration will produce extra entries. It is a preview-first tool for that reason.
* **Measure units** apply to new measurements only; old labels are stored text.
* **Tabs** are remembered across sessions, and a swipe on the tab strip changes tab. Swiping the
  page itself still scrolls the page, so the swipe lives on the strip.
* **Split screen** gives each pane page navigation and the Select / Draw / Highlight tools. The
  full annotation toolbar (stamps, measure, signatures) is only in the single-document viewer.
* **Compare sync** works in the new side-by-side mode of the visual diff (shared offset and zoom).
  The classic wipe view is one page shown twice, so it is always in sync.
* **Three-way compare** aligns lines by position, not by a diff algorithm. An inserted line at the
  top of a page shifts the rest of that page. The report states the approach.
* **Library multi-select** offers compress, merge, tag, trash and share. "Move to folder" is not
  implemented: the Room index has no folder column, and adding one is a schema migration.
* **DeX layout** turns on when the smallest width is at least 600 dp and a hardware keyboard is
  attached. Window resize keeps state because the layout is one composable with a branch.
* **Stylus pressure** is per stroke, not per point: the annotation model stores one width per
  annotation.
* **Tilt and pen button** are not implemented (see the plan above).

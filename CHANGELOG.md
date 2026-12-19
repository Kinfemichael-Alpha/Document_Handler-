# Changelog

## v8a

### Group 1 — Extraction suite
- New Extract screen: images (PNG, with per-image selection and folder save), layout-preserving text (TXT / Markdown / HTML), embedded fonts (list + extract), attachments (list + save all)
- Measure tool: distance, area and angle with mm / cm / in / pt units, per-document calibration stored in app storage
- Bookmark manager: tree read from the outline, add, rename, re-page, indent/outdent, reorder, delete, save as a new PDF
- Auto table of contents: heading detection (size, bold, numbering), preview, bookmarks and an optional TOC page at the front

### Group 2 — Advanced annotations
- Callout annotations with a movable pointer target and multi-line text
- Stamps: eight presets plus user stamps, seal-style border, saved in app storage
- Dimension annotations: horizontal, vertical and aligned, with extension lines, arrowheads and a value label
- Highlight palette: 16 presets, a custom `#RRGGBB` entry and the last 8 used colours
- Annotation files screen: export JSON or XML, import with id conflict handling, merge two sets, export highlights as text or CSV

### Group 3 — Power user tools
- Viewer tabs: tab strip with close buttons, swipe on the strip to change tab, tabs remembered across sessions
- Split screen: two documents side by side or stacked, each with its own page navigation and annotate tools
- Compare: synchronised side-by-side view with sync scroll, sync zoom and a shared zoom slider
- Search modes: regex, boolean (AND / OR / NOT / "phrase") and fuzzy (edit distance 1–2)
- Regex find and replace with `$1`, `$2` backreferences and a match preview
- PDF layers (OCG): list, show/hide, rename, save a copy
- Three-way compare (A, B, C) with row and column layouts and a text report export
- Library multi-select: long-press or right-click, then compress, merge, tag, trash or share
- Merge in order: reorder, reverse and interleave pages, with first-page thumbnails
- Split by bookmarks and split by outline, one file per section

### Group 4 — Input methods
- Stylus: pressure scales freehand stroke width, palm and finger touches are ignored while the pen is down
- External keyboard: Ctrl+Tab, Ctrl+Shift+Tab, Ctrl+W, Ctrl+N, Ctrl+B, Ctrl+1…9, Ctrl+Shift+F, F1, arrow keys; earlier shortcuts kept
- Mouse: right-click a library card for the actions menu, right-click an annotation for edit / duplicate / colour / delete, right-click text to copy it
- DeX / Chrome OS desktop mode: three-column Home with a navigation rail when a wide window has a hardware keyboard
- Bluetooth pen: detected through its input source and treated the same as an active pen

### Notes
- Version code 8, version name 8.0.0
- No new dependency was needed for v8a
- See V8A_NOTES.md for the calibration and OCG math, the search architecture and the honesty list

## v7
- User guide: written USER_GUIDE.md and in-app Help screen with search (Home menu -> User guide)
- Part 1 fixes: biometric (FragmentActivity), Room indexing wired, form widget annotations, find/replace width preservation, conversions honesty, PDF->SVG rename
- Smart features: TF-IDF similarity, duplicate detection, keyword extraction, auto-tagging, classification, local search, insights panel
- Testing: unit + instrumented tests, build workflow updated
- Performance: memory pressure, caching, progress/cancel improvements
- Store prep: signing config template, ProGuard, store assets, checklist
- Final polish: animations, loading states, haptics, About screen, sorting

## v6
- Power user edition (15 feature groups)

## v5
- Compare, batch, read aloud, templates, polish

## v4
- OCR, scan, conversions

## v3
- Signatures, encryption, redaction

## v2c
- Page manager, compress, watermark, metadata

## v2b
- Annotations system

## v2a
- Architecture, viewer upgrades
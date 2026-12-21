# Changelog

## 10.0.0 (v10) — UI/UX overhaul

Every feature from v2 to v9 is still here. This release changes where features live and how they
look. No dependency, permission or offline rule changed.

### Part A — Design system (`ui/design/`)
- Type scale of seven tokens (Display, Headline, Title, BodyLarge, Body, Label, Caption), applied
  to every screen through `DocForgeTheme`
- Spacing, corner radius, elevation, icon and motion tokens (`Dimens`, `DocForgeShapes`,
  `Elevations`, `DocForgeIcons`, `Motion`)
- Semantic colours with light, dark and high-contrast variants (success, warning, error, info,
  card surfaces, subtle dividers, three text levels)
- Haptic wrapper (`tap`, `success`, `error`, `longPress`, `complete`) and a press-scale button
- Shared components: top bar, section header, card, button, chip, empty state, mode toggle,
  skeleton loader, info sheet, first-use hint, badge, row, settings section

### Part B — Navigation
- Bottom bar with five tabs: Home, Docs, Inbox, Tools, More, with an Inbox badge
- One top-bar pattern on every screen: back or nothing, title, at most two actions
- Tools tab is a category grid of eight categories with a search box and the six recent tools
- Tool screens opened from Tools get the shared template: header with help, first-use hint,
  full-width action

### Part C — Screens
- Home: greeting, Continue working hero card, four quick actions, recent document row, recipes
  ready, and one empty state when nothing is saved
- Docs: search, filter chips (All, Favorites, Recent, Tagged, Trash), sort chips with direction,
  grid or list, page thumbnails in grid mode, multi-select bar with compress, merge, tag, trash
  and share
- Inbox: tab destination, "1 of N" progress, inbox-zero empty state
- Viewer: Read | Annotate | Edit mode toggle; voice, read aloud, document info and share moved into
  the overflow menu; search icon in the bar
- Settings: grouped sections (Appearance, Reading, Smart features, Privacy, Storage, About),
  theme, text size, high contrast, tutorial replay, cache size and clear cache
- More tab: Workflow, Reading and App rows that open the existing screens

### Part D — Onboarding and empty states
- Three-page skippable first-launch onboarding, stored in settings, replayable from Settings
- One-line first-use hint per tool, "Got it" to dismiss, resettable in Settings
- Empty states for Home, Docs (all, favourites, trash, search), Inbox, Recipes, Bundles and the
  reading list

### Part E — Command palette
- Full-screen palette with instant filter, grouped results (recent actions, smart suggestions,
  recipes, every tool by category) and long-press details

### Part F — Accessibility and polish
- 48 dp touch targets and content descriptions in the new components
- Text scale, high contrast and animation-off support from the theme wrapper
- Staggered list entry, press feedback, shared corner radius and sheet style

### Part G — Preserved
- Every v2–v9 route, hotkey, gesture binding, launcher shortcut and tool entry still works
- Merge, split and read aloud still start with the file picker

Version 10.0.0, versionCode 10.

## 9.0.0 (v9) — Smart Workflow Assistant

### Group 1 — Workflow recipes (flagship)
- Record mode captures actions as steps; stop and save them as a named recipe
- Recipe library with step count, last run and run count; run, edit, duplicate, export, delete
- Step editor: reorder, delete, add any of 18 step types, edit parameters
- Parameter prompt when a run starts (preset, password, folder, tags, page range, pattern)
- Run with progress per step and one save dialog for the result
- Recipe JSON import and export, and a run history screen (time, document, result per step)

### Group 2 — Smart suggestions
- Local action log (kind, label and document URI only) and learned patterns in local JSON
- Eight suggestion types: repeated steps, tag inheritance, folder habit, empty title, similar files, not-yet-tagged, large file, scanned document
- One quiet bar with Accept, Not now and Never; three dismissals turn a type off
- Settings screen with a master switch per type, dismiss counts and "what the app has learned"

### Group 3 — Document Inbox and triage
- Inbox as a new destination, fed by share, open, drag and drop and (opt-in) other sources
- Triage view with page 1 preview, detected type, suggested action, tag, folder, compress, OCR, bundle, done and skip
- Process all with multi-select, inbox-zero state, Inbox badge on Home
- Per-source opt-outs in Workflow settings

### Group 4 — Document bundles
- Named bundles with description, cover title, subtitle, colour and optional logo image
- Five templates: case file, invoice set, project folder, receipt batch, contract package
- Add and remove documents, open all as tabs, share all, search inside the bundle
- Export as one PDF: cover, contents with real page numbers, a divider before each document
- Bundle manifest import and export

### Group 5 — Cross-document operations
- In-app clipboard for a page, an annotation or a text selection (never the OS clipboard)
- Copy a page into another document at a chosen position, append pages, extract pages, remove pages
- Paste an annotation or text as a text box into another document's sidecar

### Group 6 — Background, recovery and resume
- Long operations (compress, OCR, convert, recipe, bundle export) run on WorkManager with a foreground progress notification and a Cancel button
- Operation history with status, duration, result file, save and share
- Session restore (tabs, document, page) and 30-second editing checkpoints
- "Continue working" on Home, and a recovery card in Workflow settings

### Group 7 — Universal quick access
- Command palette lists recent actions, recipes, Inbox, suggestions and every tool
- Four dynamic launcher shortcuts: last document, scan, run a recipe, Inbox
- Offline voice commands with a confirmation step before the action runs
- Gesture bindings with sensitivity, drawn S/X shape matching and two/three-finger gestures

### Group 8 — Auto-naming and organisation
- Content-based file name suggestion: type, first date and entity from the document
- Naming templates (three built-in, user templates saved)
- Batch rename with a live before/after preview and automatic _1, _2 conflict names
- Auto-folder rules: five conditions, four actions, priority order, enable/disable

### Settings and diagnostics
- Workflow settings: Inbox sources, background operations, recovery, diagnostic bundle
- Diagnostic bundle: one ZIP of every app-private JSON/XML state file plus a summary

## 8.1.0 (v8b)

### Group 5 — Advanced OCR
- Handwriting pad: write with a finger or stylus, recognize on device, edit, copy, or merge into a page's OCR text
- Batch OCR: pick an input and an output folder, OCR every PDF, per-file progress and a succeeded/failed summary
- Continuous scan: the camera reopens after each capture, with a page counter and Done (Save PDF)
- Auto-crop switch: corner detection can be turned off, and the corner editor still refines any page
- New scan filters: Magic color, Unsharp mask, Denoise, Shadow removal, and the Magic + sharp preset

### Group 6 — Smart redaction
- 11 bundled patterns (cards, SSN, email, phone, IBAN, passport, dates of birth, IP, URLs with query, zip, SWIFT)
- Detection lists every hit with page, preview and pattern; each hit can be toggled individually
- Redact selected runs the v3 redaction pipeline and its verification pass
- Custom pattern editor with name, regex, test text and live match preview; patterns can be deleted
- Documents remember which pattern types were found and the info sheet warns about them

### Group 7 — Document utilities
- Page numbers: Arabic, Roman upper/lower, letters upper/lower, custom format, start value, prefix/suffix, range, position, size
- Header & footer: left/center/right slots for both, variables {page} {total} {date} {title} {author} {filename}
- Reading list: add from the viewer or the menu, reorder, mark read, remove, page progress, tap to open
- Document notes: a Notes tab in the info sheet, saved per document
- Barcode content types: URL, text, vCard, Wi-Fi, email, SMS, geo and calendar event, each with a form, stampable on a page
- Persistent undo: the last 50 undo and redo steps are stored per document and restored on open
- Portfolios: collections with a caption per document, rendered as cover + contents + caption pages + documents
- Watermark templates: save, quick pick, manage and delete

### Group 8 — Polish
- Imported fonts: pick a TTF/OTF, validated with PdfBox, listed with a sample line, deletable, embedded on export
- 10 more templates: 3 resume layouts, flyer, business card, letterhead, Cornell notes, sketch grid, daily planner, 2 certificates
- Metadata detection: title from the first line, author from a "by …" line, shown as (detected) with an accept action
- Share the current page as a PNG image, or its text as plain text
- Drag and drop: a PDF dropped from another app opens in the viewer (ACTION_DROP)
- Certificate chain: signer and issuer CN, validity dates, key algorithm, serial, status and a raw-field view
- Reading stats: pages, minutes and documents per day with a 30-day bar chart and a reset action
- Voice profiles: named voice/pitch/speed settings, applied per document, the last one remembered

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
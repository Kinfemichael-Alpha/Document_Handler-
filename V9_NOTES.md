# DocForge v9 — Smart Workflow Assistant: implementation notes

Version 9.0.0 (versionCode 10). Still 100% offline, English only, no INTERNET permission,
no AI and no network API. All "smart" behaviour is counting and pattern matching on local JSON.

New package: `com.docforge.app.workflow`. New screens sit in `com.docforge.app.ui`.

## Group 1 — Workflow Recipes

* `RecipeModels.kt` — `Recipe`, `RecipeStep`, `RecipeStepType` (18 step types) and JSON.
* `RecipeStore.kt` — one file per recipe in `files/recipes/<uuid>.json`, import/export, and
  `RecipeHistoryStore` for every run (`files/recipe_runs.json`).
* `RecipeRunner.kt` — runs the chain. PDF steps read and write **cache files** passed as
  `file://` Uris, so one save dialog at the end covers the whole run. Tag, folder and rename
  steps act on the Room library index. Compress, watermark, OCR, convert, encrypt/decrypt,
  redaction, rotate, reorder, blank page, delete pages, header/footer and page numbers all use
  the existing v2–v8b tools.
* `ActionRecorder.kt` — the central recorder. `ActionRecorder.record(context, type, label, uri,
  params)` is called by tools; while recording is on, the same call appends a `RecipeStep`.
* `RecipesScreen.kt` — library, record toggle, run with one parameter pass, step editor
  (reorder, delete, add), import/export, run history.

Honest limit: recording captures the calls the app makes through `ActionRecorder` (viewer
share/rotate, Inbox actions, tool screens that call it), not every possible tap inside every
tool. A step for a tool that does not call the recorder can still be added by hand in the editor.

## Group 2 — Smart Suggestions

* `ActionLogStore` — rolling 300 entries of action kind, label, document URI and timestamp.
  No document text is stored.
* `SuggestionEngine.learn()` updates `files/learned.json`: tag habits, folder habits,
  compression count, recent tags.
* `suggest(context, SuggestionContext)` returns **at most one** suggestion from eight rules
  (repeat recipe, tag inheritance, folder habit, auto title, similar files, not-yet-tagged,
  compress large, OCR scan).
* `SuggestionSettings` — master switch, one switch per type, per-type dismissal count. Three
  dismissals turn a type off; turning it back on clears the count.
* UI: `SuggestionBar` in `WorkflowCommon.kt`, shown in the viewer only, with Accept / Not now /
  Never. `SuggestionsScreen.kt` holds the switches and the "what the app has learned" list.

Honest limit: the "similar files" rule has a switch and a label but is not generated yet, because
it needs the v7 TF-IDF vectors to be built first. It is off by default in practice (never fires).

## Group 3 — Document Inbox

* `InboxStore.kt` — `files/inbox.json`, sources (share, open, scan, drop, first open) and
  per-source opt-outs in `InboxSettings`.
* `DocumentIntake.accept()` is the single entry point: adds to the Inbox, indexes the document,
  applies auto-folder rules and logs the action.
* `InboxScreen.kt` — one document at a time with page 1 thumbnail, detected type, a suggested
  action line, tag/folder/compress/OCR/bundle actions, Mark as done, Skip, Process all and an
  Inbox-zero state.
* Home shows an Inbox badge and "Continue working".

Honest limit: a scan saved from the Scan screen is not added to the Inbox automatically; the
scan screen already saves through its own picker and was not changed in v9.

## Group 4 — Document Bundles

* `Bundles.kt` — `Bundle`, `BundleDoc`, five templates, `BundleStore` (files/bundles.json,
  manifest import/export) and `BundleBuilder` (cover with logo and colour, contents page with
  real page numbers, divider page per document).
* `BundlesScreen.kt` — create from a template, add/remove documents, open all as tabs, share all
  with `ACTION_SEND_MULTIPLE`, export as one PDF (runs as a background operation), search inside
  the bundle, edit the cover.
* Auto-suggested bundles from TF-IDF similarity are not built (same reason as the similar-files
  suggestion).

## Group 5 — Cross-document operations

* `CrossDocument.kt` — `CrossClip` (page, annotation, text) and `CrossClipboard`, a private
  clipboard that never touches the OS clipboard, plus insert page, append pages, extract pages,
  remove pages and annotation/text paste into the target sidecar.
* `CrossDocScreen.kt` — source and target pickers, page range, insert position, annotation list,
  copy page to the in-app clipboard, paste text as a text box.

Honest limits: dragging page thumbnails between tabs is not implemented; the same result is one
tap away in the Cross-document screen. Drag-to-compare and drag-to-merge are not added either —
the Library menus already cover compare and merge.

## Group 6 — Background, recovery, resume

* `OperationQueue.kt` — WorkManager `CoroutineWorker` with a foreground notification, progress
  and a Cancel action (`OperationCancelReceiver`). History and queue in `files/operations.json`;
  results in `files/operations/<id>.<ext>`. Supported kinds: compress, OCR, convert, recipe,
  bundle export. `resumePending()` re-queues records left in a running state at app start.
* `SessionStore.kt` — session file (tabs, document, page, tool), a foreground marker for crash
  detection, and 30-second checkpoints from the viewer. `ContinueWorking` builds the three
  "continue working" entries.
* `OperationsScreen.kt` — running and finished operations, save or share the result, cancel,
  clear.

Honest limits: the crash dialog is replaced by the "Continue working" list plus the recovery card
in Workflow settings (no modal on start). A killed recipe run is resumed by WorkManager only if
the work request survived; a recipe that was mid-step restarts from step 1.

## Group 7 — Universal quick access

* Command palette (Tools screen and the gesture "open palette" action) now lists recent actions,
  saved recipes, the Inbox and every tool.
* `Shortcuts.kt` — four dynamic launcher shortcuts: open last document, scan, run a recipe,
  Inbox.
* `VoiceCommands.kt` — `VoiceCommands.parse()` maps a sentence to an action; the dialog shows the
  recognised text before it runs. Uses the device offline recogniser only.
* `Gestures.kt` + `GestureHost.kt` — gesture bindings, sensitivity, resampled shape matching for
  drawn S and X, and multi-finger detection (two-finger swipe, three-finger tap and swipe).
* `QuickAccessScreen.kt` — recent actions, a drawing pad that matches and reports the bound
  action, binding editor, sensitivity slider and the voice command list.

Honest limits: multi-finger gestures run on the navigation host; the drawn S/X gestures work in
the pad and report the binding, but they are not drawn over the PDF page itself (the page already
uses one-finger gestures for panning and text selection).

## Group 8 — Auto-naming and organisation

* `AutoNaming.kt` — `NamePatterns` (`{type} {date} {entity} {title} {pages} {counter}
  {original}`), `AutoNamer` (type from the v7 auto-tagger, first ISO/slash date, entity from the
  top lines), naming templates (3 built-in, saved per user), `AutoFolderRule` with five
  conditions and four actions, and `BatchRenamer` with a live preview and `_1`, `_2` conflicts.
* `AutoNamingScreen.kt` — content-based name suggestion (rename or save a copy), templates,
  batch rename with preview, rule editor with enable/disable and priority up/down.
* Rules run from `DocumentIntake` and after edits, in priority order; the first match wins.

Honest limits: renaming works only when the document's provider allows it (`DocumentsContract
.renameDocument`). Otherwise the screen says so and offers "Save copy as…". Folder rules change
the library folder field; DocForge never moves a real file between SAF folders.

## New dependencies

None. WorkManager, Room, PdfBox, ML Kit, Bouncy Castle and ZXing were already present.

## Manifest changes

`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, the WorkManager
foreground service with `foregroundServiceType="dataSync"`, the cancel receiver, and a
`RecognitionService` query for the offline speech engine. INTERNET and ACCESS_NETWORK_STATE stay
removed.

## Diagnostic bundle

`Diagnostics.export()` writes one ZIP with every app-private JSON/XML file plus a summary.
Workflow settings → Diagnostic bundle → Export ZIP. Document bytes and annotation sidecars are
not included.

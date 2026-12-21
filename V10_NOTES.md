# DocForge v10 — UI/UX Overhaul: implementation notes

v10 keeps every feature from v2 through v9 and changes how the app looks and how a user reaches
those features. No feature was removed, no dependency was added, no permission was changed.

## New package: `ui/design/`

| File | What it holds |
|------|---------------|
| `Typography.kt` | `DocForgeTypography`: Display 32 / Headline 24 / Title 20 / BodyLarge 16 / Body 14 / Label 14 / Caption 12, plus `typography(fontFamily, scale)` that maps the tokens onto Material 3 names. |
| `Dimensions.kt` | `Dimens`: xs…xxl, screenPadding, cardPadding, sectionGap, listItemGap, touchTarget, icon sizes. |
| `Shapes.kt` | `DocForgeShapes`: small 8, medium 16, large 24, extraLarge 28, pill, sheet (top-only 24). |
| `Elevation.kt` | `Elevations`: flat, card, raised, floating, overlay. |
| `Colors.kt` | `DocForgeColors` (semantic light + dark), `SemanticColors`, `LocalSemanticColors`, `DocForgeTheme.colors`, light and dark `ColorScheme`, high-contrast variants. |
| `Icons.kt` | `DocForgeIcons` + `CategoryIcons`: one Material icon per meaning. |
| `Motion.kt` | `Motion` durations, `rememberAnimationsEnabled()` (reads `ANIMATOR_DURATION_SCALE`), `Modifier.listEntry(index)` stagger. |
| `Haptics.kt` | `Haptics` (tap, success, error, longPress, complete) and `rememberHaptics()`. |
| `Theme.kt` | `DocForgeTheme(darkTheme, highContrast, textScale, fontFamily)`. |
| `Components.kt` | `DocForgeTopBar`, `SectionHeader`, `DocForgeCard`, `DocForgeButton`, `DocForgeChip`, `EmptyState`, `ModeToggle`, `LoadingSkeleton`, `InfoSheet`, `FirstUseHint`, `DocForgeSnackbarHost`, `DocForgeDivider`, `DocForgeBadge`, `DocForgeRow`, `SettingsSection`. |

### How the tokens reach every screen

`DocForgeRoot` wraps the whole app in `DocForgeTheme`. The wrapper installs:

- the Material `ColorScheme` from `lightScheme()` / `darkScheme()` (plus the high-contrast tweak),
- `DocForgeTypography.typography(fontFamily, textScale)`,
- `DocForgeShapes.material`,
- `LocalSemanticColors`, read with `DocForgeTheme.colors.success` and so on.

Screens keep using `MaterialTheme.typography.*`, so the 66 existing files that already call it now
receive the new scale without a single edit. New screens use `Dimens`, `DocForgeShapes`,
`DocForgeCard`, `DocForgeButton` and the rest of the components directly.

v6 accessibility settings are applied in the wrapper: high contrast and text scale change the
theme at once (a settings change bumps a version counter in `DocForgeRoot`). The dyslexia setting
still has no bundled font asset (same as v6); when one is added to `assets/fonts`, the wrapper
picks it up by name.

## Tool-screen template: before / after

Every tool screen already used one shared `ToolScaffold`. v10 upgrades that one function, so all
35 screens that call it get the new header, the ⓘ help sheet and the first-use hint at once.

Before:

```kotlin
ToolScaffold(title = "Compress PDF", onBack = onBack) { padding ->
    Column(Modifier.padding(padding).padding(16.dp)) {
        // fields …
        Button(onClick = { ... }, modifier = Modifier.fillMaxWidth()) { Text("Compress and save") }
    }
}
```

After (`CompressScreen.kt` is the reference):

```kotlin
ToolScaffold(
    title = "Compress PDF",
    onBack = onBack,
    help = "Compress re-encodes page images at the DPI and JPEG quality you pick…",
    hint = "Smaller file, same content. Pick a preset, then save a copy.",
    primaryAction = {
        DocForgeButton(
            text = if (busy) "Compressing…" else "Compress and save",
            onClick = { ... },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        )
    }
) { padding ->
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.screenPadding)) {
        // form fields only, no button
    }
}
```

`primaryAction` sits in the scaffold's `bottomBar`: full width, sticky, one action, no FAB.

## Mode-based viewer

The viewer top bar is now two rows:

1. `← Title` + Search + `⋮` (voice command, read aloud, document info, share, find, go to page,
   reading list, voice profiles, continuous view, rotate, exports — all kept, moved into the menu),
2. a `ModeToggle` with **Read | Annotate | Edit** and the page counter.

- **Read** sets `annotateMode = false`: page view, thumbnail strip, reading bar when active.
- **Annotate** sets `annotateMode = true`: the v8a annotation toolbar and bottom bars appear.
- **Edit** opens the existing page manager (`Routes.PAGES`: rotate, crop, delete, duplicate,
  reorder, insert, extract).

The v9 suggestion bar, voice dialog and 30-second checkpoint are unchanged.

## Command palette

`CommandPalette` is now a full-screen overlay. It takes `PaletteAction(label, group, detail, run)`
and groups them in this order:

1. **Recent actions** — `ActionLogStore.recent(5)`, opens Quick access to repeat one.
2. **Smart suggestions** — `SuggestionEngine.suggest(...)` for the last document; runs by opening it.
3. **Recipes** — `RecipeStore.load()`, opens Recipes.
4. **Every tool**, grouped by the eight tool categories, plus Inbox and Settings.

Typing filters instantly across the label, the detail and the group. A tap runs the action, a
long press shows a detail dialog with a Run button.

## Navigation

- Bottom bar: **Home | Docs | Inbox | Tools | More**, with a badge on Inbox from `InboxStore.count()`.
- `Routes.DOCS` is the new top-level library route; `Routes.LIBRARY` is an alias so the tool
  catalog entry still works.
- `Routes.INBOX` is now a tab; `InboxScreen.onBack` is nullable and the screen hides its back arrow
  on the tab.
- `Routes.MORE` opens `MoreScreen`; `Routes.SETTINGS` opens `SettingsScreen`.
- All v2–v9 routes and hotkeys (`Ctrl+1…9`, `F1`, gestures, launcher shortcuts) still work.

## Parts

- A — design system: done (`ui/design/`).
- B — navigation done; tool template done at the shared scaffold; Convert/Edit/Annotate category
  tool screens are reached from Tools, not from the bottom bar.
- C — Home, Docs, Inbox, Viewer top bar, Settings, dialog/sheet shapes: done.
- D — onboarding, first-use hints, empty states for Home, Docs (all/favourites/trash/search),
  Inbox, Recipes, Bundles, Reading list: done.
- E — command palette: done (search icon in Home, Tools, More, viewer).
- F — 48 dp targets in the new components, content descriptions on new icons and buttons,
  text scale, high contrast, animations-off support: done in the new components.
- G — order followed: design system, navigation, tabs, template, onboarding/empty states,
  palette, accessibility.

## Honesty: what was NOT redesigned

1. **Most individual tool screens were not restructured by hand.** They got the new header, ⓘ help
   and first-use hint through the shared `ToolScaffold`, but their primary button is still inside
   the scrolling content, not in the sticky bottom slot. `CompressScreen` shows the finished
   template; the other 34 can be moved one file at a time with the same two-step change.
2. **Viewer "Edit" mode opens the page manager screen** instead of showing page operations in a
   bottom sheet inside the viewer. The viewer zoom pill, floating page-counter pill and reading
   progress line from the brief were not added; the page counter sits under the title bar.
3. **Command palette has no bottom-edge swipe.** It opens from the search icon (Home, Tools, More,
   viewer) and from the existing gesture binding (`GestureAction.COMMAND_PALETTE`).
4. **Docs cards show the real page-1 thumbnail in grid mode**; list mode and very large libraries
   fall back to the document icon. Similarity sort is not offered; sort is Name / Date / Pages.
5. **Home has no suggestion card.** v9 suggestions still appear in the viewer bar and in the
   palette; the Home layout (continue working, quick actions, recents, recipes) has no slot for one.
6. **Dyslexia font** still has no bundled font file, so the setting does not change the family.
7. **Empty states not covered:** Tags and Favorites exist only as filters inside Docs (which do
   have their own empty states); the separate "Recents" list is the Home recent row, so its empty
   case is the Home empty state.
8. **Contrast and TalkBack** were checked by construction (semantic colours, content descriptions,
   headings), not with a contrast calculator or a device screen reader.
9. **The DeX/Chrome OS three-column Home layout was replaced** by the single adaptive dashboard.
10. Nothing was tested on a device or emulator. The only check is the Gradle build.

## Next step

v10.1: device testing of the new navigation, the eight tabs' screens, mode toggle and palette;
fix what the redesign surfaces. Then v11: final polish, release signing, Play Store submission.

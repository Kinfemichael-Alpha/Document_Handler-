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

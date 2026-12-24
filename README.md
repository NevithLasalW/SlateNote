# SlateNote

A lightweight, offline-first Android note-taking app built with Kotlin, `AppCompat`, and `SQLiteOpenHelper` (WAL + FTS4).

## Features
- **Notes & Organization:** Pinning, archiving, 30-day auto-purging trash, tag filtering, multi-select batch actions, and instant FTS4 prefix search.
- **Editor:** 500ms debounced auto-save, `onPause()` flush, 30-step word-grouped undo/redo, plain-text `[ ]` / `[x]` checklists, and `ACTION_SEND` share/receive.
- **Blackboard Sketching:** Hybrid bitmap + smoothed `Path` canvas with Pen, Highlighter, Line, Stroke/Pixel Eraser, 4 board surfaces, 4 guide grids, 40-step undo/redo, and PNG export.
- **Built-in PDF Tools:** Note-to-PDF, Image-to-PDF (with camera capture, drag-and-drop reorder, rotate/flip, and color filters), Merge, Split/Extract, Compress, PDF-to-Images, and a lazy 3-page-cached PDF Viewer.
- **Themes & Privacy:** System, Light, Dark, AMOLED Black, Warm Sepia, and Midnight Blue themes; zero-permission JSON backup/restore via Storage Access Framework; optional daily anonymous usage ping.

## Build Setup
1. Copy `local.properties.example` to `local.properties` and set `sdk.dir` to your Android SDK path.
2. (Optional) Set `PING_URL` in `local.properties` if you want to enable the daily anonymous counter.
3. Open the project in Android Studio and run or build (`minSdk 26`, `targetSdk 34`).

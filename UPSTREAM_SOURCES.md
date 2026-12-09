# Upstream Open-Source Launcher Mapping (`forkyhome-launcher` & `Fossify/Launcher`)

This file documents the accurate file-by-file and feature-by-feature mapping between **AeroLauncher** (Jetpack Compose) and its two upstream Kotlin open-source reference launchers:

1. **`forkyhome-launcher`** — <https://github.com/azagramac/forkyhome-launcher> *(Jetpack Compose)*
2. **`FossifyOrg/Launcher`** — <https://github.com/FossifyOrg/Launcher> *(Android View/XML, package `org.fossify.home` — concepts adapted to Jetpack Compose)*

Whenever either upstream project pushes a bug fix (e.g., OEM WindowManager quirks, Android 15/16/17 gesture fixes, `AppWidgetHost` changes, or `LauncherApps` API updates), use the table below to locate the corresponding file in **AeroLauncher**.

---

## 1. File-by-File Mapping Table

| AeroLauncher File | Upstream Repository | Upstream File Path | Status & Ported/Adapted Patterns |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/example/widgets/WidgetController.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/widgets/WidgetController.kt` | **Ported**: `ResetSafeWidgetHost` (catches `DeadSystemException` / `TransactionTooLargeException` / binder `RuntimeException` on Android 13–16), `LongPressHostView` (long-press + drag + `onPressHoldChange` pager lock), `WidgetController` (`startListeningAsync`, `stopListeningAsync`, `getOrCreateView`, `request`, `onActivityResult`, `canReconfigure`, `reconfigure`, `delete`). |
| `app/src/main/java/com/example/ui/WidgetsUi.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/WidgetsUi.kt` | **Ported**: `WidgetView` (hosts `LongPressHostView` via `AndroidView`, locks `HorizontalPager` on press-hold, launches resize frame or drag), `TrebuchetWidgetResizeFrame` (4-edge handles + Reconfigure/Remove pill), `WidgetPickerSheet`. |
| `app/src/main/java/com/example/ui/DragAndDropController.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/AppIcon.kt` | **Adapted to Compose Root Tracking**: `TileCoordsHolder` (zero-recomposition `LayoutCoordinates` holder), `DragOverlayState` (`@Stable` state holder separating `fingerPos` to `graphicsLayer` render phase), `detectLauncherTileGestures` (`awaitFirstDown` -> `awaitLongPressOrCancellation` -> `onPressHoldChange(true)` -> `12.dp` drag threshold -> pointer handoff to root `HomeScreen` `Box`). |
| `app/src/main/java/com/example/ui/components/DesktopTiles.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/AppIcon.kt` | **Adapted**: `AppIconTile`, `CompactFolderTile`, `LargeFolderCard` (`FilterQuality.Low` bitmap rendering, `iconCacheVersion` key stability, `TileCoordsHolder`, single `pointerInput` with `12.dp` drag threshold). |
| `app/src/main/java/com/example/ui/HomeScreen.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../ui/HomeScreen.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/home/views/HomeScreenGrid.kt` | **Adapted**: Root-level `PointerEventPass.Initial` drag tracking + watchdog (survives `HorizontalPager(beyondViewportPageCount = 1)` across any number of pages), zero-recomposition `DragFloatingOverlay` (`graphicsLayer` translation), 50ms cross-page edge dwell polling, background-only empty-cell gesture catcher, `expandSystemNotificationsPanel`. |
| `app/src/main/java/com/example/MainActivity.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../MainActivity.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/home/activities/MainActivity.kt` | **Ported & Improved**: `LauncherApps.Callback` with 400ms debounce (replacing legacy `BroadcastReceiver`), `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS` on decorView (eliminating Autofill spam on every touch), peak refresh rate lock (only when a strictly higher mode exists), `onNewIntent` overlay dismissal, async `WidgetController` lifecycle. |
| `app/src/main/AndroidManifest.xml` & `app/src/main/res/values/themes.xml` | **forkyhome-launcher** | `app/src/main/AndroidManifest.xml` & `app/src/main/res/values/themes.xml` | **Ported**: `launchMode="singleTask"`, `stateNotNeeded="true"`, `resumeWhilePausing="true"`, `taskAffinity=""`, full `configChanges`, `Theme.DeviceDefault.Wallpaper.NoTitleBar` with `windowAnimationStyle = @null` and `windowShowWallpaper = true`. |
| `app/src/main/java/com/example/data/AppRepository.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../data/AppListRepository.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/home/helpers/DBHelper.kt` | **Adapted**: `LauncherApps.startMainActivity`, off-thread density-matched `ConcurrentHashMap<String, ImageBitmap>` icon cache (`preloadIcons`), `openAppInfo`, `uninstallApp`. |
| `app/src/main/java/com/example/data/LauncherStorage.kt` & `app/src/main/java/com/example/ui/LauncherSettingsOverlay.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../data/PreferencesRepository.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/home/activities/SettingsActivity.kt` & `HiddenIconsActivity.kt` | **Adapted**: JSON Backup & Restore via Android SAF, Hidden Apps Manager, Lock Desktop, Show/Hide Labels, Swipe Down for Notifications, Status/Navigation Bar toggles. |

---

## 2. AeroLauncher-Specific Features & Diagnostics

1. **5×6 Home Grid + 5-Slot Transparent Dock + Realme UI 2×2 Large Folder Card** (`GridPacker.kt` & `DesktopTiles.kt`):
   - Direct-launch for the first 8 apps inside a 2×2 Large Folder (and 9th slot overflow cluster to expand the modal).
2. **Rootless Floating Window Engine** (`FloatingWindowAccessibilityService.kt` & `FreeformLauncher.kt`):
   - Invisible corner/edge swipe gesture trigger, Realme UI Smart Recents auto-float, and Android 12–16 `Bundle`-based Freeform launcher (no hidden-API reflection on API 31+).
3. **Debug Diagnostic Marker (`MY_BUG`)** (`app/src/main/java/com/example/util/MyBugLog.kt`):
   - All debug-only logs are gated on `BuildConfig.DEBUG` and tagged `MY_BUG` (`adb logcat -s MY_BUG`) so another engineer or AI can inspect or strip them cleanly.

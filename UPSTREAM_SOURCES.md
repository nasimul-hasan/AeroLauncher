# Upstream Open-Source Launcher Mapping (`forkyhome-launcher`, `Fossify/Launcher`, `Kvaesitso`, & `Lawnchair`)

This file documents the accurate file-by-file and feature-by-feature mapping between **AeroLauncher** (Jetpack Compose) and its upstream Kotlin open-source reference launchers:

1. **`forkyhome-launcher`** — <https://github.com/azagramac/forkyhome-launcher> *(Jetpack Compose)*
2. **`FossifyOrg/Launcher`** — <https://github.com/FossifyOrg/Launcher> *(Android View/XML, package `org.fossify.home` — concepts adapted to Jetpack Compose)*
3. **`MM2-0/Kvaesitso`** — <https://github.com/MM2-0/Kvaesitso> *(Jetpack Compose Material 3 transitions, Android 12+ blur scrims, keyboard-first search sheet)*
4. **`LawnchairLauncher/lawnchair`** — <https://github.com/LawnchairLauncher/lawnchair> *(Pixel-style spring physics feel, wallpaper parallax offset scrolling)*

Whenever an upstream project pushes a bug fix (e.g., OEM WindowManager quirks, Android 15/16/17 gesture fixes, `AppWidgetHost` changes, or `LauncherApps` API updates), use the table below to locate the corresponding file in **AeroLauncher**.

---

## 1. File-by-File Mapping Table

| AeroLauncher File | Upstream Repository | Upstream File Path | Status & Ported/Adapted Patterns |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/example/widgets/WidgetController.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/widgets/WidgetController.kt` | **Ported**: `ResetSafeWidgetHost` (catches `DeadSystemException` / `TransactionTooLargeException` / binder `RuntimeException` on Android 13–16), `LongPressHostView` (long-press + drag + `onPressHoldChange` pager lock), `WidgetController` (`startListeningAsync`, `stopListeningAsync`, `getOrCreateView`, `request`, `onActivityResult`, `canReconfigure`, `reconfigure`, `delete`, `destroy`). |
| `app/src/main/java/com/example/ui/WidgetsUi.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/WidgetsUi.kt` | **Ported**: `WidgetView` (hosts `LongPressHostView` via `AndroidView`, locks `HorizontalPager` on press-hold, launches resize frame or drag), `TrebuchetWidgetResizeFrame` (4-edge handles + 48dp Reconfigure/Remove pill), `WidgetPickerSheet` (reuses `AppRepository` icon cache). |
| `app/src/main/java/com/example/ui/DragAndDropController.kt` | **forkyhome-launcher** & **Lawnchair** | `forkyhome`: `.../ui/AppIcon.kt`<br>`Lawnchair`: drag spring snap-back physics | **Adapted to Compose Root Tracking**: `TileCoordsHolder`, `DragOverlayState`, `SnapBackAnimationState` (spring drop snap-back `dampingRatio = 0.78f, stiffness = 420f`), `detectLauncherTileGestures` (1st-tap-safe state machine, `onPressedChange` tactile bounce hook, `12.dp` drag threshold, root pointer handoff). |
| `app/src/main/java/com/example/ui/components/DesktopTiles.kt` | **forkyhome-launcher** & **Lawnchair** | `forkyhome`: `.../ui/AppIcon.kt`<br>`Lawnchair`: tactile icon press scale & crisp haptics | **Adapted**: `AppIconTile`, `CompactFolderTile`, `LargeFolderCard` (`FilterQuality.Low`, hoisted shapes/text styles, GPU-only `0.93f` tactile press-down spring bounce, `HapticFeedbackConstants.LONG_PRESS`). |
| `app/src/main/java/com/example/ui/HomeScreen.kt` | **forkyhome-launcher**, **Kvaesitso**, & **Lawnchair** | `forkyhome`: `.../ui/HomeScreen.kt`<br>`Kvaesitso`: Android 12+ live blur scrim on desktop<br>`Lawnchair`: `WallpaperManager.setWallpaperOffsets` parallax | **Adapted**: Zero-mid-swipe-recomposition `HorizontalPager` with per-page `graphicsLayer` isolation, `WallpaperManager` parallax scroll via `snapshotFlow`, Android 12+ (API 31+) `Modifier.blur(18.dp)` behind Expanded Folder / App Drawer / Search, spring drop snap-back overlay, live 1×1 neighbor reflow via `animateIntOffsetAsState(dampingRatio = 0.82f, stiffness = 450f)`, native crisp haptics (`LONG_PRESS`, `CLOCK_TICK`, `CONFIRM`). |
| `app/src/main/java/com/example/ui/LauncherOverlays.kt` & `app/src/main/java/com/example/ui/T9SearchOverlay.kt` | **MM2-0/Kvaesitso** | `app/ui/src/main/java/de/mm20/launcher2/ui/launcher/sheets/...` | **Adapted to Compose**: Spring scale (`0.88f -> 1f`) + fade transitions (`dampingRatio = 0.82f, stiffness = 380f`), Android 12+ blur-aware scrims, keyboard-first auto-focused App Search overlay with `imePadding()` and optional T9 keypad. |
| `app/src/main/java/com/example/data/GridPacker.kt` | **AeroLauncher** & **Lawnchair** | Custom 5×6 packer + collision-safe 1×1 reflow preview | **Implemented**: 5×6 desktop occupancy engine, 2×2 Large Folder collision safety, `previewReflowOffsets` for live drag reflow without disturbing 2×2 folders or widgets. |
| `app/src/main/java/com/example/MainActivity.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../MainActivity.kt`<br>`Fossify`: `.../activities/MainActivity.kt` | **Ported & Improved**: `LauncherApps.Callback` with 400ms debounce & stale icon invalidation, `IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS`, peak refresh rate lock, `onNewIntent` overlay dismissal, async `WidgetController` lifecycle + `destroy()`. |
| `app/src/main/java/com/example/data/AppRepository.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../data/AppListRepository.kt`<br>`Fossify`: `.../helpers/DBHelper.kt` | **Adapted**: `LauncherApps.startMainActivity`, 180-slot density-optimized `LruCache<String, ImageBitmap>` off-thread icon preloading (`96px` max), `invalidateIcon`, `openAppInfo`, `uninstallApp`. |
| `app/src/main/java/com/example/data/LauncherStorage.kt` & `app/src/main/java/com/example/ui/LauncherSettingsOverlay.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `.../data/PreferencesRepository.kt`<br>`Fossify`: `SettingsActivity.kt` & `HiddenIconsActivity.kt` | **Adapted**: Serialized IO persistence, JSON Backup & Restore via Android SAF, Hidden Apps Manager, Lock Desktop, Show/Hide Labels, Swipe Down for Notifications, Status/Navigation Bar toggles. |

---

## 2. AeroLauncher-Specific Features & Diagnostics

1. **5×6 Home Grid + 5-Slot Transparent Dock + Realme UI 2×2 Large Folder Card** (`GridPacker.kt` & `DesktopTiles.kt`):
   - Direct-launch for the first 8 apps inside a 2×2 Large Folder (and 9th slot overflow cluster to expand the modal).
2. **Rootless Floating Window Engine** (`FloatingWindowAccessibilityService.kt` & `FreeformLauncher.kt`):
   - Invisible corner/edge swipe gesture trigger (ignores self-overlay accessibility events to prevent blinking), Realme UI Smart Recents auto-float, and Android 12–16 `Bundle`-based Freeform launcher.
3. **Debug Diagnostic Marker (`MY_BUG`)** (`app/src/main/java/com/example/util/MyBugLog.kt`):
   - All debug-only logs are gated on `BuildConfig.DEBUG` and tagged `MY_BUG` (`adb logcat -s MY_BUG`); automatically stripped by R8 in release builds.

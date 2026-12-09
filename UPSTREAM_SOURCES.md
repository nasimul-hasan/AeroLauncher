# Upstream Open-Source Launcher Mapping (`forkyhome-launcher` & `Fossify/Launcher`)

This file documents the exact file-by-file and function-by-function mapping between **AeroLauncher** and its two upstream Kotlin open-source reference launchers:

1. **`forkyhome-launcher`** — <https://github.com/azagramac/forkyhome-launcher>
2. **`FossifyOrg/Launcher`** — <https://github.com/FossifyOrg/Launcher>

Whenever either upstream project pushes a bug fix (e.g., OEM WindowManager quirks, Android 15/16/17 gesture fixes, AppWidgetHost changes, or LauncherApps API updates), use the mapping table below to locate the corresponding file and function in **AeroLauncher** and port the fix directly.

---

## 1. File-by-File Mapping Table

| AeroLauncher File | Upstream Repository | Upstream File Path | Ported Classes / Functions & Purpose |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/example/widgets/WidgetController.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/widgets/WidgetController.kt` | **`ResetSafeWidgetHost`** (catches `DeadSystemException` / `TransactionTooLargeException` on Android 13–16), **`WidgetController`** (`startListeningAsync`, `stopListeningAsync`, `createView`, `request`, `onActivityResult`, `canReconfigure`, `reconfigure`, `delete`, `getInstalledProviders`, `updateWidgetSize`). |
| `app/src/main/java/com/example/ui/WidgetsUi.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/WidgetsUi.kt` | **`WidgetView`** (hosts `AppWidgetHostView` via `AndroidView`, intercepts long-press on `Initial` pointer pass without breaking scrollable widgets, and triggers resize frame or drag), **`TrebuchetWidgetResizeFrame`** (4-edge drag handles + Reconfigure/Remove action pill), **`WidgetPickerSheet`** (grouped widget picker bottom sheet). |
| `app/src/main/java/com/example/ui/DragAndDropController.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/AppIcon.kt` (`AppIcon`, `FolderIcon`, `AppIconRef`) | **`TileCoordsHolder`** (zero-recomposition mutable `LayoutCoordinates` holder), **`detectLauncherTileGestures`** (`awaitFirstDown(requireUnconsumed = false)` -> `awaitLongPressOrCancellation(down.id)` -> `onPressHoldChange(true)` to lock `HorizontalPager` immediately -> `movedDist > dragThresholdPx` local distance check -> `try/finally` guaranteed drop/release). |
| `app/src/main/java/com/example/ui/components/DesktopTiles.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/ui/AppIcon.kt` | **`AppIconTile`**, **`CompactFolderTile`**, **`LargeFolderCard`** (uses `FilterQuality.Low` bitmap rendering, `TileCoordsHolder`, and a single `pointerInput` gesture detector with 5.dp drag threshold `< touchSlop`). |
| `app/src/main/java/com/example/ui/HomeScreen.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `app/src/main/java/dev/azagra/forkyhome/ui/HomeScreen.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/launcher/views/HomeScreenGrid.kt` | **Cross-page drag polling loop** (`LaunchedEffect(isDraggingActive)` polling every 50ms, waiting while `pagerState.isScrollInProgress`, 500ms edge dwell timer), **Background-only empty-cell gesture catcher** (verifies `if (occupied) return@awaitEachGesture` before handling empty long-press or vertical swipe for App Drawer / Notification Shade), **Top-level unclipped drag overlay**, **`expandSystemNotificationsPanel`** (reflection on `android.app.StatusBarManager`). |
| `app/src/main/java/com/example/MainActivity.kt` | **forkyhome-launcher** | `app/src/main/java/dev/azagra/forkyhome/MainActivity.kt` | **`lockNativeHighRefreshRate()`** (locks `window.attributes.preferredDisplayModeId` once in `onCreate` to native 90Hz/120Hz without toggling in `onStop`), **`onNewIntent`** (`CATEGORY_HOME` / `ACTION_MAIN` closes open folder/drawer/settings overlays cleanly), **`onStart` / `onStop`** asynchronous `WidgetController` lifecycle. |
| `app/src/main/AndroidManifest.xml` & `app/src/main/res/values/themes.xml` | **forkyhome-launcher** | `app/src/main/AndroidManifest.xml` & `app/src/main/res/values/themes.xml` | **`launchMode="singleTask"`**, **`stateNotNeeded="true"`**, **`resumeWhilePausing="true"`**, **`taskAffinity=""`**, **`configChanges="orientation\|screenSize\|smallestScreenSize\|screenLayout\|keyboard\|keyboardHidden\|navigation\|uiMode\|density\|fontScale"`**, **`Theme.DeviceDefault.Wallpaper.NoTitleBar`** with `windowAnimationStyle = @null` and `windowShowWallpaper = true` (prevents ColorOS/Realme UI freeze when system animations are disabled). |
| `app/src/main/java/com/example/data/AppRepository.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `app/src/main/java/dev/azagra/forkyhome/data/AppListRepository.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/launcher/helpers/LauncherHelper.kt` | **`launchApp`** (`LauncherApps.startMainActivity`), off-thread density-matched `ConcurrentHashMap<String, ImageBitmap>` icon cache (`preloadIcons`), `openAppInfo`, `uninstallApp`. |
| `app/src/main/java/com/example/data/LauncherStorage.kt` & `app/src/main/java/com/example/ui/LauncherSettingsOverlay.kt` | **forkyhome-launcher** & **Fossify/Launcher** | `forkyhome`: `app/src/main/java/dev/azagra/forkyhome/data/PreferencesRepository.kt`<br>`Fossify`: `app/src/main/kotlin/org/fossify/launcher/activities/SettingsActivity.kt` & `HiddenIconsActivity.kt` | **JSON Backup & Restore** (`exportBackupJson`, `importBackupJson` via Android SAF `CreateDocument` / `OpenDocument`), **Hidden Apps Manager**, **Lock Desktop**, **Show/Hide App Labels**, **Swipe Down for Notifications**, **Status Bar / Navigation Bar toggles**. |

---

## 2. Intentional Customizations Retained for AeroLauncher

While the core launcher engine, gesture detector, widget host, and window configuration are ported from `forkyhome-launcher` and `Fossify/Launcher`, the following AeroLauncher-specific features are preserved intact:

1. **5x6 Home Grid + 5-Slot Transparent Dock + Realme UI 2x2 Large Folder Card** (`GridPacker.kt` & `DesktopTiles.kt`):
   - Direct-launch for the first 8 apps inside a 2x2 Large Folder (and 9th slot overflow cluster to expand the modal).
2. **Rootless Floating Window Engine** (`FloatingWindowAccessibilityService.kt` & `FreeformLauncher.kt`):
   - Invisible corner/edge swipe gesture trigger and Realme UI Smart Recents auto-float.

---

## 3. How to Port Future Upstream Fixes

1. **AppWidget / Android 15–17 Host Fixes**:
   - Check recent commits in `azagramac/forkyhome-launcher` -> `widgets/WidgetController.kt` and `ui/WidgetsUi.kt`.
   - Apply the corresponding changes directly to `app/src/main/java/com/example/widgets/WidgetController.kt` and `app/src/main/java/com/example/ui/WidgetsUi.kt`.
2. **Compose Pointer Input / Pager Drag Fixes**:
   - Check recent commits in `azagramac/forkyhome-launcher` -> `ui/AppIcon.kt` and `ui/HomeScreen.kt`.
   - Apply the corresponding changes to `detectLauncherTileGestures` in `app/src/main/java/com/example/ui/DragAndDropController.kt` and the cross-page polling `LaunchedEffect` in `app/src/main/java/com/example/ui/HomeScreen.kt`.
3. **OEM Window / Refresh Rate / App Launch Fixes**:
   - Check recent commits in `azagramac/forkyhome-launcher` -> `MainActivity.kt` and `AndroidManifest.xml`, or `FossifyOrg/Launcher` -> `MainActivity.kt`.
   - Apply the corresponding changes to `app/src/main/java/com/example/MainActivity.kt` and `app/src/main/java/com/example/data/AppRepository.kt`.

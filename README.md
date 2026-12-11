<div align="center">

# AeroLauncher

### Flagship Polish. Featherweight Footprint.

**A blazing-fast, privacy-first Android home screen launcher built 100% in Kotlin & Jetpack Compose — packed into a ~1.7 MB APK with zero internet permission.**

<p>
  <img src="https://img.shields.io/badge/APK%20Size-~1.7%20MB-00C853?style=for-the-badge" alt="APK Size ~1.7 MB" />
  <img src="https://img.shields.io/badge/Internet%20Permission-NONE-2979FF?style=for-the-badge" alt="Zero Internet Permission" />
  <img src="https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="100% Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024--36)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
</p>

<p>
  <a href="#-download">Download APK</a> •
  <a href="#-standout-features">Features</a> •
  <a href="#-engineered-for-speed--low-ram">Performance</a> •
  <a href="#-permissions--privacy">Privacy</a> •
  <a href="#-build-from-source">Build from Source</a>
</p>

</div>

---

## Why AeroLauncher?

Modern Android launchers often ship 30–80 MB binaries stuffed with news feeds, telemetry SDKs, subscriptions, and background services. **AeroLauncher** takes the opposite path: combining the clean desktop elegance of **Realme UI / ColorOS**, the tactile physics of **Pixel & Lawnchair**, and the customization power of **Nova & Kvaesitso** — in a single **~1.7 MB**, 100% offline Jetpack Compose app.

| Metric | AeroLauncher | Typical Feature-Rich Launcher |
| :--- | :---: | :---: |
| **Release APK Size** | **~1.7 MB** | 25 – 80 MB |
| **`INTERNET` Permission** | **Not Requested (100% Offline)** | Always Required |
| **Ads, Analytics & Cloud Bloat** | **Zero** | Common |
| **Idle Memory Footprint** | **~14 – 18 MB Heap** | 60 – 150+ MB |
| **UI Stack** | **100% Kotlin & Jetpack Compose (M3)** | Legacy XML + Hybrid Views |
| **2×2 Large Folders + Widgets + Icon Packs** | **Built-in & Free** | Often Paywalled |

---

## Standout Features

### Desktop, Layout & Fluid Physics
- **Clean 5×6 Grid & Transparent 5-Slot Dock** — Edge-to-edge live system wallpaper with generous spacing and zero visual clutter.
- **Realme UI–Style 2×2 Large Folders** — Switch any folder between `1×1` and `2×2` with one tap. Launch the first 8 apps directly from the home screen, or tap the 9th overflow cluster to expand.
- **60/120Hz Physics Drag & Drop** — Root-tracked dragging with spring drop snap-back, live `1×1` neighbor reflow, hold-to-merge folder creation, cross-page edge flipping, and a top action bar (*Remove / App Info / Uninstall*).
- **Pinch-to-Overview Edit Mode** — Pinch in with two fingers anywhere on the desktop for quick access to Wallpaper, Widgets, and Settings.
- **Wallpaper Intelligence** — Smooth horizontal wallpaper parallax, Android 11+ hardware wallpaper zoom-out when opening overlays, and automatic light/dark text & status-bar contrast adaptation.

### Deep Customization & Material You
- **Third-Party Icon Pack Engine** — Full support for **ADW, Nova, and Go** icon packs, complete with off-thread `appfilter.xml` parsing, dynamic calendar icons, and `iconback` / `iconmask` / `iconupon` layer compositing.
- **Unified Icon Shapes** — Switch seamlessly between *Realme Squircle*, *Rounded Square*, *Circle*, *Teardrop*, or *System Default*.
- **Material You Dynamic Color & Themed Icons** — Adapts accents to your wallpaper on Android 12+ and supports Android 13+ monochrome themed icons.
- **Native Android AppWidgets** — Crash-safe `AppWidgetHost` with 4-edge drag resizing and in-place widget reconfiguration.
- **Native App Shortcuts & PWA Pinning** — Long-press any icon for anchored Android App Shortcuts with 1-tap Pin-to-Home, plus seamless browser *"Add to Home screen"* pinning without restarting the desktop.

### Speed, Search & Everyday Gestures
- **Standard Mode or App Drawer** — Keep every app directly on Home pages by default, or enable an alphabet-scrubber App Drawer with a **Frequently Used Apps** row.
- **Instant Keyboard / T9 Search + Quick Math** — Jump to any app by name or T9 keypad, and evaluate math expressions (`245*18`, `(120+45)/3`, `15%*200`) right inside the search bar.
- **Thoughtful Gestures & Controls** — Swipe Up anywhere for Drawer/Search, Swipe Down for the Notification Shade, Double-Tap empty space to Lock Screen, Hide Apps, Custom App Renaming, Lock Desktop, and Status/Navigation bar visibility toggles.

### Rootless Floating Window Gesture
- **Swipe-to-Float Handle** — An optional Accessibility-powered corner/edge gesture handle (styled or 100% invisible) lets you pop your active foreground app into a **Floating / Freeform Window** without root, with dedicated Realme UI / ColorOS Smart Recents and Android 12–16 Freeform support.

### Local Backup & Privacy-Safe Badges
- **Zero-Text Notification Badges** — Optional *Dot* or *Count* badges (with automatic folder aggregation) that only track active notification counts and **never** read, store, or log message content.
- **Full JSON Backup & Restore** — Export and restore your entire layout, folders, dock, hidden apps, custom app names, and visual settings as a single local JSON file.

---

## Engineered for Speed & Low RAM

AeroLauncher is tuned on real mid-range hardware for locked frame pacing and minimal battery/memory impact:

- **Tiered Icon Memory Pipeline** — Desktop & Dock icons stay pinned in fast RAM while Drawer-only icons use a bounded `LruCache` trimmed automatically on background `onTrimMemory`, keeping idle heap remarkably low.
- **Zero-Allocation Hot Paths** — Icon shapes are pre-masked off-thread into bitmaps (eliminating 30+ Skia clip-path passes per page), horizontal page swipes avoid full-screen offscreen alpha layers, and wallpaper IPC runs conflated on `Dispatchers.IO`.
- **R8 Full Shrinking** — Release APKs strip unused code, metadata, and debug logs automatically, delivering a **~1.7 MB** installable binary.

---

## Download

AeroLauncher builds signed APKs automatically on every push via GitHub Actions:

1. **GitHub Releases *(Recommended)*:** Open the **[Releases](../../releases/latest)** page and download **`AeroLauncher-release.apk`**.
2. **GitHub Actions Artifacts:** Open the **[Actions](../../actions)** tab, select the latest successful **Build AeroLauncher APK** run, and download **`AeroLauncher-Release-APK`**.

> **Tip:** After installing, open **Settings → Apps → Default apps → Home app** and select **AeroLauncher**.

---

## Permissions & Privacy

AeroLauncher is **100% offline**. It **does not request `android.permission.INTERNET`**, contains zero analytics, zero crash trackers, and zero cloud SDKs.

| Permission | Required? | Why It's Used |
| :--- | :---: | :--- |
| `INTERNET` | **Not Requested** | AeroLauncher never connects to the internet. |
| `QUERY_ALL_PACKAGES` | Core | Lists installed apps and icon packs for the launcher desktop & drawer. |
| `REQUEST_DELETE_PACKAGES` | Optional | Lets you uninstall apps from the icon long-press menu or top drag bar. |
| `VIBRATE` | Core | Crisp haptic feedback for page snaps, folder merges, and drag-and-drop. |
| `SYSTEM_ALERT_WINDOW` | Optional | Draws the optional edge gesture handle for Floating Windows. |
| `AccessibilityService` | Optional | Powers Double-Tap to Lock Screen and Rootless Floating Window gestures. |
| `NotificationListenerService` | Optional | Counts active notifications for icon/folder badges (never reads text). |

---

## Build from Source

### Prerequisites
- **JDK 21**
- **Android SDK 36** (Gradle 9.3.1 wrapper included)

### Commands

```bash
# Clone the repository
git clone https://github.com/<your-username>/AeroLauncher.git
cd AeroLauncher

# Run all local Robolectric & unit tests (no emulator required)
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug

# Build Release APK (R8 minified & resource-shrunk)
./gradlew assembleRelease
```

---

## Tech Stack & Open-Source Credits

- **Language:** Kotlin (100%)
- **UI:** Jetpack Compose & Material Design 3
- **Async:** Kotlin Coroutines & `StateFlow`
- **Testing:** JUnit 4 + Robolectric JVM test suite
- **CI/CD:** GitHub Actions (automated signed Debug & Release builds)

AeroLauncher draws architectural inspiration and select adapted patterns from great open-source Android launchers — including **forkyhome-launcher**, **Fossify/Launcher**, **Kvaesitso**, and **Lawnchair**. See [`UPSTREAM_SOURCES.md`](UPSTREAM_SOURCES.md) for the complete attribution mapping.

---

<div align="center">

**If you enjoy a fast, private, ~1.7 MB Android launcher, consider giving AeroLauncher a ⭐ on GitHub!**

Issues, feature ideas, and pull requests are always welcome.

</div>

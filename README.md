# AeroLauncher

![Status](https://img.shields.io/badge/Status-Discontinued-red)
![Language](https://img.shields.io/badge/Kotlin-100%25-purple)
![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-blue)

An ultra-lightweight, zero-bloat Android home screen launcher built with modern Kotlin and Jetpack Compose, inspired by the clean layout and 2×2 Large Folders of Realme UI / ColorOS.

> **⚠️ Project Status: Discontinued**
>
> I originally built this launcher for my own personal phone. However, due to Android and OEM restrictions without root, the floating window feature did not work reliably enough for my daily workflow, so I decided to discontinue the project.
>
> Many more features could have been added, but I stopped development since it no longer serves my personal needs, and **no further updates will be released**. Because it is built on a modern, advanced Kotlin & Jetpack Compose codebase, anyone is welcome to **fork this repository** to continue development or download the APK directly to try it out.

## ✨ Features Included
* **Modern Architecture:** 100% Kotlin with Jetpack Compose (Material 3) and zero cloud, AI, or tracking bloat.
* **Clean 5×6 Desktop:** Transparent live system wallpaper background with a compact 5×6 multi-page grid and a seamless 5-slot dock.
* **Realme UI–Style 2×2 Large Folders:** Switch between 1×1 and 2×2 folders with direct one-tap launching for the first 8 apps inside an enlarged folder.
* **Standard Mode & Optional App Drawer:** Shows all installed apps directly on the home screen by default, with a toggleable App Drawer in settings.
* **Local Persistence:** Stores home pages, folders, dock slots, and preferences locally on-device.
* **Experimental Floating Window Trigger:** Rootless Accessibility-based swipe handle to trigger floating windows *(experimental and inconsistent across OEMs)*.
* **Automated Cloud Builds:** Includes a ready-to-run GitHub Actions workflow to compile debug APKs automatically.

## 📥 Download & Fork
* **Direct APK:** Download the `.apk` from the **Releases** section (if available), or open the **Actions** tab, select the latest successful build, and download the debug APK from **Artifacts**.
* **Fork & Customize:** Anyone can fork this repository, add missing features (such as drag-and-drop or extra animations), and push changes—GitHub Actions will automatically compile a new APK.

## 🛠️ Tech Stack
* **Language:** Kotlin (100%)
* **UI Framework:** Jetpack Compose & Material 3
* **Build & CI:** Gradle (Kotlin DSL) + GitHub Actions

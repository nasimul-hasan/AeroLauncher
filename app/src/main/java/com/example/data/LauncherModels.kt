package com.example.data

import androidx.compose.runtime.Immutable

const val GRID_COLUMNS = 5
const val GRID_ROWS = 6
const val MIN_GRID_COLUMNS = 4
const val MAX_GRID_COLUMNS = 5
const val MIN_GRID_ROWS = 5
const val MAX_GRID_ROWS = 7
const val PAGE_ONE_HEADER_ROWS = 2
const val MAX_DOCK_APPS = 5

@Immutable
enum class HomeGridPreset(val columns: Int, val rows: Int, val label: String) {
    COMPACT_4X5(4, 5, "4 × 5"),
    STANDARD_5X6(5, 6, "5 × 6"),
    DENSE_5X7(5, 7, "5 × 7")
}

enum class HandlePosition(val label: String) {
    BOTTOM_RIGHT("Bottom-Right"),
    BOTTOM_LEFT("Bottom-Left"),
    RIGHT("Right Edge"),
    LEFT("Left Edge"),
    BOTTOM("Bottom Center")
}

enum class FloatingMode(val label: String, val description: String) {
    SMART_RECENTS(
        label = "Realme Native Floating (Turbo)",
        description = "Recommended — triggers Realme UI's own optimized Floating Window via invisible gesture"
    ),
    ANDROID_FREEFORM(
        label = "Android Freeform API",
        description = "Basic stock Android freeform box (windowingMode=5)"
    )
}

enum class IconShape(val label: String) {
    SYSTEM_DEFAULT("Original"),
    REALME_SQUIRCLE("Realme Squircle"),
    ROUNDED_SQUARE("Rounded Square"),
    CIRCLE("Circle"),
    TEARDROP("Teardrop")
}

enum class NotificationBadgeMode(val label: String) {
    DOT_ONLY("Dot Only"),
    NUMBER_COUNT("Number Count")
}

@Immutable
data class IconPackInfo(
    val packageName: String,
    val label: String
)

@Immutable
data class AppShortcutItem(
    val packageName: String,
    val shortcutId: String,
    val label: String
)

@Immutable
data class AppEntry(
    val packageName: String,
    val componentName: String,
    val label: String
)

@Immutable
sealed interface DesktopItem {
    val id: String
    val page: Int
    val col: Int
    val row: Int
    val colSpan: Int
    val rowSpan: Int

    @Immutable
    data class AppShortcut(
        override val id: String,
        val packageName: String,
        override val page: Int,
        override val col: Int,
        override val row: Int
    ) : DesktopItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
    }

    /**
     * Pinned shortcut on the Home Grid (browser web apps / PWAs, Gmail compose,
     * WhatsApp direct chat, Chrome bookmarks, or any Android ShortcutInfo pinned via LauncherApps).
     */
    @Immutable
    data class PinnedShortcut(
        override val id: String,
        val packageName: String,
        val shortcutId: String,
        val label: String,
        override val page: Int,
        override val col: Int,
        override val row: Int
    ) : DesktopItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
    }

    @Immutable
    data class FolderItem(
        override val id: String,
        val name: String,
        val appPackages: List<String>,
        val isLarge: Boolean,
        override val page: Int,
        override val col: Int,
        override val row: Int
    ) : DesktopItem {
        override val colSpan: Int get() = if (isLarge) 2 else 1
        override val rowSpan: Int get() = if (isLarge) 2 else 1
    }

    @Immutable
    data class WidgetItem(
        override val id: String,
        val appWidgetId: Int,
        val providerPackage: String,
        val label: String,
        override val page: Int,
        override val col: Int,
        override val row: Int,
        override val colSpan: Int,
        override val rowSpan: Int
    ) : DesktopItem
}

@Immutable
data class LauncherSettings(
    val appDrawerEnabled: Boolean = false,
    val showClockHeader: Boolean = false,
    val gridColumns: Int = GRID_COLUMNS,
    val gridRows: Int = GRID_ROWS,
    val iconScale: Float = 1.0f,
    val showStatusBar: Boolean = true,
    val showNavigationBar: Boolean = true,
    val showHomeLabels: Boolean = true,
    val lockDesktop: Boolean = false,
    val swipeDownNotifications: Boolean = true,
    val doubleTapToLock: Boolean = true,
    val hiddenApps: Set<String> = emptySet(),
    val customAppLabels: Map<String, String> = emptyMap(),
    val iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    val iconPackPackage: String? = null,
    val dynamicColorEnabled: Boolean = true,
    val themedIconsEnabled: Boolean = false,
    val notificationBadgesEnabled: Boolean = true,
    val notificationBadgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    val floatingHandleEnabled: Boolean = true,
    val invisibleHandle: Boolean = true,
    val handlePosition: HandlePosition = HandlePosition.BOTTOM_RIGHT,
    val handleSizeDp: Float = 88f,
    val handleOpacity: Float = 0.35f,
    val floatingMode: FloatingMode = FloatingMode.SMART_RECENTS,
    val fastDirectRecents: Boolean = true,
    val recentsDelayMs: Int = 280,
    val fallbackTapXPercent: Float = 0.73f,
    val fallbackTapYPercent: Float = 0.14f
)

@Immutable
data class PersistedLayout(
    val items: List<DesktopItem>,
    val dockPackages: List<String>,
    val pageCount: Int
)

@Immutable
data class SystemPermissionStatus(
    val hasOverlayPermission: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isFreeformFeatureSupported: Boolean = false,
    val isFreeformDeveloperSettingEnabled: Boolean = false,
    val isDefaultHome: Boolean = false,
    val hasNotificationListenerPermission: Boolean = false
)

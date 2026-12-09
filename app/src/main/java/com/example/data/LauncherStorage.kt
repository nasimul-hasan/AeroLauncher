package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight local JSON persistence over SharedPreferences.
 * Stores home pages, 2x2 large folders, AppWidgets, dock apps, bar visibility,
 * hidden apps, and floating gesture settings across reboots.
 */
class LauncherStorage(context: Context) {

    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateIfNeeded()
    }

    private fun migrateIfNeeded() {
        val version = prefs.getInt(KEY_PREFS_VERSION, 1)
        if (version < 4) {
            prefs.edit()
                .putBoolean(KEY_INVISIBLE_HANDLE, true)
                .putString(KEY_HANDLE_POSITION, HandlePosition.BOTTOM_RIGHT.name)
                .putString(KEY_FLOATING_MODE, FloatingMode.SMART_RECENTS.name)
                .putBoolean(KEY_FAST_DIRECT_RECENTS, true)
                .putInt(KEY_RECENTS_DELAY_MS, 280)
                .putFloat(KEY_FALLBACK_TAP_X, 0.73f)
                .putFloat(KEY_FALLBACK_TAP_Y, 0.14f)
                .putInt(KEY_PREFS_VERSION, CURRENT_PREFS_VERSION)
                .apply()
        } else if (version < CURRENT_PREFS_VERSION) {
            prefs.edit()
                .putInt(KEY_PREFS_VERSION, CURRENT_PREFS_VERSION)
                .apply()
        }
    }

    fun hasSavedLayout(): Boolean = prefs.contains(KEY_LAYOUT_JSON)

    fun loadLayout(): PersistedLayout? {
        val raw = prefs.getString(KEY_LAYOUT_JSON, null) ?: return null
        return runCatching {
            deserializeLayoutJson(raw)
        }.getOrNull()
    }

    fun deserializeLayoutJson(raw: String): PersistedLayout {
        val root = JSONObject(raw)
        val dockArray = root.optJSONArray("dock") ?: JSONArray()
        val dockList = buildList {
            for (i in 0 until dockArray.length()) {
                val pkg = dockArray.optString(i)
                if (pkg.isNotBlank()) add(pkg)
            }
        }
        val itemsArray = root.optJSONArray("items") ?: JSONArray()
        val itemsList = buildList<DesktopItem> {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val type = obj.optString("type")
                val id = obj.optString("id")
                val page = obj.optInt("page", 0)
                val col = obj.optInt("col", 0)
                val row = obj.optInt("row", 0)
                when (type) {
                    "app" -> {
                        val pkg = obj.optString("packageName")
                        if (pkg.isNotBlank()) {
                            add(DesktopItem.AppShortcut(id, pkg, page, col, row))
                        }
                    }
                    "pinned_shortcut" -> {
                        val pkg = obj.optString("packageName")
                        val shortcutId = obj.optString("shortcutId")
                        val label = obj.optString("label", "Shortcut")
                        if (pkg.isNotBlank() && shortcutId.isNotBlank()) {
                            add(
                                DesktopItem.PinnedShortcut(
                                    id = id.ifBlank { "pin_${pkg}_$shortcutId" },
                                    packageName = pkg,
                                    shortcutId = shortcutId,
                                    label = label,
                                    page = page,
                                    col = col,
                                    row = row
                                )
                            )
                        }
                    }
                    "folder" -> {
                        val name = obj.optString("name", "Folder")
                        val isLarge = obj.optBoolean("isLarge", false)
                        val appsJson = obj.optJSONArray("apps") ?: JSONArray()
                        val apps = buildList {
                            for (j in 0 until appsJson.length()) {
                                val p = appsJson.optString(j)
                                if (p.isNotBlank()) add(p)
                            }
                        }
                        add(DesktopItem.FolderItem(id, name, apps, isLarge, page, col, row))
                    }
                    "widget" -> {
                        val appWidgetId = obj.optInt("appWidgetId", -1)
                        val providerPackage = obj.optString("providerPackage", "")
                        val label = obj.optString("label", "Widget")
                        val colSpan = obj.optInt("colSpan", 2).coerceIn(1, GRID_COLUMNS)
                        val rowSpan = obj.optInt("rowSpan", 2).coerceIn(1, GRID_ROWS)
                        if (appWidgetId != -1) {
                            add(
                                DesktopItem.WidgetItem(
                                    id = id.ifBlank { "widget_$appWidgetId" },
                                    appWidgetId = appWidgetId,
                                    providerPackage = providerPackage,
                                    label = label,
                                    page = page,
                                    col = col,
                                    row = row,
                                    colSpan = colSpan,
                                    rowSpan = rowSpan
                                )
                            )
                        }
                    }
                }
            }
        }
        val pageCount = root.optInt("pageCount", GridPacker.computePageCount(itemsList))
        return PersistedLayout(items = itemsList, dockPackages = dockList, pageCount = maxOf(1, pageCount))
    }

    fun serializeLayoutJson(layout: PersistedLayout): String {
        val root = JSONObject()
        val dockArray = JSONArray()
        layout.dockPackages.take(MAX_DOCK_APPS).forEach { dockArray.put(it) }
        root.put("dock", dockArray)
        root.put("pageCount", maxOf(1, layout.pageCount))

        val itemsArray = JSONArray()
        layout.items.forEach { item ->
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("page", item.page)
            obj.put("col", item.col)
            obj.put("row", item.row)
            when (item) {
                is DesktopItem.AppShortcut -> {
                    obj.put("type", "app")
                    obj.put("packageName", item.packageName)
                }
                is DesktopItem.PinnedShortcut -> {
                    obj.put("type", "pinned_shortcut")
                    obj.put("packageName", item.packageName)
                    obj.put("shortcutId", item.shortcutId)
                    obj.put("label", item.label)
                }
                is DesktopItem.FolderItem -> {
                    obj.put("type", "folder")
                    obj.put("name", item.name)
                    obj.put("isLarge", item.isLarge)
                    val appsArr = JSONArray()
                    item.appPackages.forEach { appsArr.put(it) }
                    obj.put("apps", appsArr)
                }
                is DesktopItem.WidgetItem -> {
                    obj.put("type", "widget")
                    obj.put("appWidgetId", item.appWidgetId)
                    obj.put("providerPackage", item.providerPackage)
                    obj.put("label", item.label)
                    obj.put("colSpan", item.colSpan)
                    obj.put("rowSpan", item.rowSpan)
                }
            }
            itemsArray.put(obj)
        }
        root.put("items", itemsArray)
        return root.toString()
    }

    fun saveLayout(layout: PersistedLayout) {
        prefs.edit().putString(KEY_LAYOUT_JSON, serializeLayoutJson(layout)).apply()
    }

    fun clearLayout() {
        prefs.edit().remove(KEY_LAYOUT_JSON).apply()
    }

    fun loadSettings(): LauncherSettings {
        val posName = prefs.getString(KEY_HANDLE_POSITION, HandlePosition.BOTTOM_RIGHT.name)
        val pos = runCatching { HandlePosition.valueOf(posName ?: HandlePosition.BOTTOM_RIGHT.name) }
            .getOrDefault(HandlePosition.BOTTOM_RIGHT)
        val modeName = prefs.getString(KEY_FLOATING_MODE, FloatingMode.SMART_RECENTS.name)
        val mode = runCatching { FloatingMode.valueOf(modeName ?: FloatingMode.SMART_RECENTS.name) }
            .getOrDefault(FloatingMode.SMART_RECENTS)
        val shapeName = prefs.getString(KEY_ICON_SHAPE, IconShape.REALME_SQUIRCLE.name)
        val iconShape = runCatching { IconShape.valueOf(shapeName ?: IconShape.REALME_SQUIRCLE.name) }
            .getOrDefault(IconShape.REALME_SQUIRCLE)
        val badgeModeName = prefs.getString(KEY_NOTIF_BADGE_MODE, NotificationBadgeMode.DOT_ONLY.name)
        val badgeMode = runCatching {
            NotificationBadgeMode.valueOf(badgeModeName ?: NotificationBadgeMode.DOT_ONLY.name)
        }.getOrDefault(NotificationBadgeMode.DOT_ONLY)
        val iconPackPkg = prefs.getString(KEY_ICON_PACK_PKG, null)?.takeIf { it.isNotBlank() }
        val hiddenSet = prefs.getStringSet(KEY_HIDDEN_APPS, emptySet())?.toSet() ?: emptySet()
        val customLabels = parseStringMapJson(prefs.getString(KEY_CUSTOM_APP_LABELS, null))

        return LauncherSettings(
            appDrawerEnabled = prefs.getBoolean(KEY_APP_DRAWER, false),
            showClockHeader = prefs.getBoolean(KEY_CLOCK_HEADER, false),
            showStatusBar = prefs.getBoolean(KEY_SHOW_STATUS_BAR, true),
            showNavigationBar = prefs.getBoolean(KEY_SHOW_NAV_BAR, true),
            showHomeLabels = prefs.getBoolean(KEY_SHOW_HOME_LABELS, true),
            lockDesktop = prefs.getBoolean(KEY_LOCK_DESKTOP, false),
            swipeDownNotifications = prefs.getBoolean(KEY_SWIPE_DOWN_NOTIF, true),
            doubleTapToLock = prefs.getBoolean(KEY_DOUBLE_TAP_LOCK, true),
            hiddenApps = hiddenSet,
            customAppLabels = customLabels,
            iconShape = iconShape,
            iconPackPackage = iconPackPkg,
            dynamicColorEnabled = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            themedIconsEnabled = prefs.getBoolean(KEY_THEMED_ICONS, false),
            notificationBadgesEnabled = prefs.getBoolean(KEY_NOTIF_BADGES_ENABLED, true),
            notificationBadgeMode = badgeMode,
            floatingHandleEnabled = prefs.getBoolean(KEY_FLOATING_HANDLE, true),
            invisibleHandle = prefs.getBoolean(KEY_INVISIBLE_HANDLE, true),
            handlePosition = pos,
            handleSizeDp = prefs.getFloat(KEY_HANDLE_SIZE, 88f).coerceIn(56f, 160f),
            handleOpacity = prefs.getFloat(KEY_HANDLE_OPACITY, 0.35f).coerceIn(0.05f, 0.90f),
            floatingMode = mode,
            fastDirectRecents = prefs.getBoolean(KEY_FAST_DIRECT_RECENTS, true),
            recentsDelayMs = prefs.getInt(KEY_RECENTS_DELAY_MS, 280).coerceIn(160, 850),
            fallbackTapXPercent = prefs.getFloat(KEY_FALLBACK_TAP_X, 0.73f).coerceIn(0.10f, 0.95f),
            fallbackTapYPercent = prefs.getFloat(KEY_FALLBACK_TAP_Y, 0.14f).coerceIn(0.05f, 0.65f)
        )
    }

    fun saveSettings(settings: LauncherSettings) {
        prefs.edit()
            .putBoolean(KEY_APP_DRAWER, settings.appDrawerEnabled)
            .putBoolean(KEY_CLOCK_HEADER, settings.showClockHeader)
            .putBoolean(KEY_SHOW_STATUS_BAR, settings.showStatusBar)
            .putBoolean(KEY_SHOW_NAV_BAR, settings.showNavigationBar)
            .putBoolean(KEY_SHOW_HOME_LABELS, settings.showHomeLabels)
            .putBoolean(KEY_LOCK_DESKTOP, settings.lockDesktop)
            .putBoolean(KEY_SWIPE_DOWN_NOTIF, settings.swipeDownNotifications)
            .putBoolean(KEY_DOUBLE_TAP_LOCK, settings.doubleTapToLock)
            .putStringSet(KEY_HIDDEN_APPS, settings.hiddenApps)
            .putString(KEY_CUSTOM_APP_LABELS, serializeStringMapJson(settings.customAppLabels))
            .putString(KEY_ICON_SHAPE, settings.iconShape.name)
            .putString(KEY_ICON_PACK_PKG, settings.iconPackPackage ?: "")
            .putBoolean(KEY_DYNAMIC_COLOR, settings.dynamicColorEnabled)
            .putBoolean(KEY_THEMED_ICONS, settings.themedIconsEnabled)
            .putBoolean(KEY_NOTIF_BADGES_ENABLED, settings.notificationBadgesEnabled)
            .putString(KEY_NOTIF_BADGE_MODE, settings.notificationBadgeMode.name)
            .putBoolean(KEY_FLOATING_HANDLE, settings.floatingHandleEnabled)
            .putBoolean(KEY_INVISIBLE_HANDLE, settings.invisibleHandle)
            .putString(KEY_HANDLE_POSITION, settings.handlePosition.name)
            .putFloat(KEY_HANDLE_SIZE, settings.handleSizeDp)
            .putFloat(KEY_HANDLE_OPACITY, settings.handleOpacity)
            .putString(KEY_FLOATING_MODE, settings.floatingMode.name)
            .putBoolean(KEY_FAST_DIRECT_RECENTS, settings.fastDirectRecents)
            .putInt(KEY_RECENTS_DELAY_MS, settings.recentsDelayMs)
            .putFloat(KEY_FALLBACK_TAP_X, settings.fallbackTapXPercent)
            .putFloat(KEY_FALLBACK_TAP_Y, settings.fallbackTapYPercent)
            .putInt(KEY_PREFS_VERSION, CURRENT_PREFS_VERSION)
            .apply()
    }

    fun exportBackupJson(layout: PersistedLayout, settings: LauncherSettings): String {
        val root = JSONObject()
        root.put("version", CURRENT_PREFS_VERSION)
        root.put("layout", JSONObject(serializeLayoutJson(layout)))
        val sObj = JSONObject().apply {
            put("appDrawerEnabled", settings.appDrawerEnabled)
            put("showClockHeader", settings.showClockHeader)
            put("showStatusBar", settings.showStatusBar)
            put("showNavigationBar", settings.showNavigationBar)
            put("showHomeLabels", settings.showHomeLabels)
            put("lockDesktop", settings.lockDesktop)
            put("swipeDownNotifications", settings.swipeDownNotifications)
            put("doubleTapToLock", settings.doubleTapToLock)
            put("hiddenApps", JSONArray(settings.hiddenApps.toList()))
            put("customAppLabels", JSONObject(settings.customAppLabels))
            put("iconShape", settings.iconShape.name)
            put("iconPackPackage", settings.iconPackPackage ?: "")
            put("dynamicColorEnabled", settings.dynamicColorEnabled)
            put("themedIconsEnabled", settings.themedIconsEnabled)
            put("notificationBadgesEnabled", settings.notificationBadgesEnabled)
            put("notificationBadgeMode", settings.notificationBadgeMode.name)
            put("floatingHandleEnabled", settings.floatingHandleEnabled)
            put("invisibleHandle", settings.invisibleHandle)
            put("handlePosition", settings.handlePosition.name)
            put("handleSizeDp", settings.handleSizeDp.toDouble())
            put("handleOpacity", settings.handleOpacity.toDouble())
            put("floatingMode", settings.floatingMode.name)
            put("fastDirectRecents", settings.fastDirectRecents)
            put("recentsDelayMs", settings.recentsDelayMs)
            put("fallbackTapXPercent", settings.fallbackTapXPercent.toDouble())
            put("fallbackTapYPercent", settings.fallbackTapYPercent.toDouble())
        }
        root.put("settings", sObj)
        return root.toString(2)
    }

    fun importBackupJson(rawJson: String): Pair<PersistedLayout, LauncherSettings>? {
        return runCatching {
            val root = JSONObject(rawJson)
            val layoutObj = root.getJSONObject("layout")
            val layout = deserializeLayoutJson(layoutObj.toString())
            val sObj = root.optJSONObject("settings") ?: JSONObject()
            val hiddenArr = sObj.optJSONArray("hiddenApps") ?: JSONArray()
            val hiddenSet = buildSet {
                for (i in 0 until hiddenArr.length()) {
                    val pkg = hiddenArr.optString(i)
                    if (pkg.isNotBlank()) add(pkg)
                }
            }
            val pos = runCatching {
                HandlePosition.valueOf(sObj.optString("handlePosition", HandlePosition.BOTTOM_RIGHT.name))
            }.getOrDefault(HandlePosition.BOTTOM_RIGHT)
            val mode = runCatching {
                FloatingMode.valueOf(sObj.optString("floatingMode", FloatingMode.SMART_RECENTS.name))
            }.getOrDefault(FloatingMode.SMART_RECENTS)
            val iconShape = runCatching {
                IconShape.valueOf(sObj.optString("iconShape", IconShape.REALME_SQUIRCLE.name))
            }.getOrDefault(IconShape.REALME_SQUIRCLE)
            val badgeMode = runCatching {
                NotificationBadgeMode.valueOf(
                    sObj.optString("notificationBadgeMode", NotificationBadgeMode.DOT_ONLY.name)
                )
            }.getOrDefault(NotificationBadgeMode.DOT_ONLY)
            val iconPackPkg = sObj.optString("iconPackPackage", "").takeIf { it.isNotBlank() }
            val customLabelsObj = sObj.optJSONObject("customAppLabels")
            val customLabels = buildMap {
                if (customLabelsObj != null) {
                    val keys = customLabelsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = customLabelsObj.optString(k).trim()
                        if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                    }
                }
            }

            val settings = LauncherSettings(
                appDrawerEnabled = sObj.optBoolean("appDrawerEnabled", false),
                showClockHeader = sObj.optBoolean("showClockHeader", false),
                showStatusBar = sObj.optBoolean("showStatusBar", true),
                showNavigationBar = sObj.optBoolean("showNavigationBar", true),
                showHomeLabels = sObj.optBoolean("showHomeLabels", true),
                lockDesktop = sObj.optBoolean("lockDesktop", false),
                swipeDownNotifications = sObj.optBoolean("swipeDownNotifications", true),
                doubleTapToLock = sObj.optBoolean("doubleTapToLock", true),
                hiddenApps = hiddenSet,
                customAppLabels = customLabels,
                iconShape = iconShape,
                iconPackPackage = iconPackPkg,
                dynamicColorEnabled = sObj.optBoolean("dynamicColorEnabled", true),
                themedIconsEnabled = sObj.optBoolean("themedIconsEnabled", false),
                notificationBadgesEnabled = sObj.optBoolean("notificationBadgesEnabled", true),
                notificationBadgeMode = badgeMode,
                floatingHandleEnabled = sObj.optBoolean("floatingHandleEnabled", true),
                invisibleHandle = sObj.optBoolean("invisibleHandle", true),
                handlePosition = pos,
                handleSizeDp = sObj.optDouble("handleSizeDp", 88.0).toFloat().coerceIn(56f, 160f),
                handleOpacity = sObj.optDouble("handleOpacity", 0.35).toFloat().coerceIn(0.05f, 0.90f),
                floatingMode = mode,
                fastDirectRecents = sObj.optBoolean("fastDirectRecents", true),
                recentsDelayMs = sObj.optInt("recentsDelayMs", 280).coerceIn(160, 850),
                fallbackTapXPercent = sObj.optDouble("fallbackTapXPercent", 0.73).toFloat().coerceIn(0.10f, 0.95f),
                fallbackTapYPercent = sObj.optDouble("fallbackTapYPercent", 0.14).toFloat().coerceIn(0.05f, 0.65f)
            )
            saveLayout(layout)
            saveSettings(settings)
            layout to settings
        }.getOrNull()
    }

    fun triggerPreviewTapDot() {
        prefs.edit().putLong(KEY_PREVIEW_TAP_TRIGGER, System.currentTimeMillis()).apply()
    }

    fun triggerFloatAfterLaunch(packageName: String) {
        prefs.edit()
            .putString(KEY_FLOAT_TARGET_PKG, packageName)
            .putLong(KEY_FLOAT_LAUNCH_TRIGGER, System.currentTimeMillis())
            .apply()
    }

    fun getFloatTargetPackage(): String? = prefs.getString(KEY_FLOAT_TARGET_PKG, null)

    fun triggerLockScreen() {
        prefs.edit().putLong(KEY_LOCK_SCREEN_TRIGGER, System.currentTimeMillis()).apply()
    }

    private fun parseStringMapJson(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k).trim()
                    if (k.isNotBlank() && v.isNotBlank()) put(k, v)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun serializeStringMapJson(map: Map<String, String>): String {
        if (map.isEmpty()) return ""
        val obj = JSONObject()
        map.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) obj.put(k, v)
        }
        return obj.toString()
    }

    companion object {
        const val PREFS_NAME = "aero_launcher_prefs"
        const val CURRENT_PREFS_VERSION = 7
        const val KEY_PREFS_VERSION = "prefs_version"
        const val KEY_LAYOUT_JSON = "layout_json"
        const val KEY_APP_DRAWER = "app_drawer_enabled"
        const val KEY_CLOCK_HEADER = "show_clock_header"
        const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        const val KEY_SHOW_NAV_BAR = "show_nav_bar"
        const val KEY_SHOW_HOME_LABELS = "show_home_labels"
        const val KEY_LOCK_DESKTOP = "lock_desktop"
        const val KEY_SWIPE_DOWN_NOTIF = "swipe_down_notif"
        const val KEY_DOUBLE_TAP_LOCK = "double_tap_to_lock"
        const val KEY_HIDDEN_APPS = "hidden_apps"
        const val KEY_CUSTOM_APP_LABELS = "custom_app_labels"
        const val KEY_ICON_SHAPE = "icon_shape"
        const val KEY_ICON_PACK_PKG = "icon_pack_package"
        const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"
        const val KEY_THEMED_ICONS = "themed_icons_enabled"
        const val KEY_NOTIF_BADGES_ENABLED = "notif_badges_enabled"
        const val KEY_NOTIF_BADGE_MODE = "notif_badge_mode"
        const val KEY_FLOATING_HANDLE = "floating_handle_enabled"
        const val KEY_INVISIBLE_HANDLE = "invisible_handle"
        const val KEY_HANDLE_POSITION = "handle_position"
        const val KEY_HANDLE_SIZE = "handle_size_dp"
        const val KEY_HANDLE_OPACITY = "handle_opacity"
        const val KEY_FLOATING_MODE = "floating_mode"
        const val KEY_FAST_DIRECT_RECENTS = "fast_direct_recents"
        const val KEY_RECENTS_DELAY_MS = "recents_delay_ms"
        const val KEY_FALLBACK_TAP_X = "fallback_tap_x"
        const val KEY_FALLBACK_TAP_Y = "fallback_tap_y"
        const val KEY_PREVIEW_TAP_TRIGGER = "preview_tap_trigger"
        const val KEY_FLOAT_TARGET_PKG = "float_target_pkg"
        const val KEY_FLOAT_LAUNCH_TRIGGER = "float_launch_trigger"
        const val KEY_LOCK_SCREEN_TRIGGER = "lock_screen_trigger"
    }
}

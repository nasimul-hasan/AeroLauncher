package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight local JSON persistence over SharedPreferences.
 * Stores home pages, 2x2 large folders, dock apps, bar visibility, and floating gesture settings across reboots.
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
                    }
                }
            }
            val pageCount = root.optInt("pageCount", GridPacker.computePageCount(itemsList))
            PersistedLayout(items = itemsList, dockPackages = dockList, pageCount = maxOf(1, pageCount))
        }.getOrNull()
    }

    fun saveLayout(layout: PersistedLayout) {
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
                is DesktopItem.FolderItem -> {
                    obj.put("type", "folder")
                    obj.put("name", item.name)
                    obj.put("isLarge", item.isLarge)
                    val appsArr = JSONArray()
                    item.appPackages.forEach { appsArr.put(it) }
                    obj.put("apps", appsArr)
                }
            }
            itemsArray.put(obj)
        }
        root.put("items", itemsArray)
        prefs.edit().putString(KEY_LAYOUT_JSON, root.toString()).apply()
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

        return LauncherSettings(
            appDrawerEnabled = prefs.getBoolean(KEY_APP_DRAWER, false),
            showClockHeader = prefs.getBoolean(KEY_CLOCK_HEADER, false),
            showStatusBar = prefs.getBoolean(KEY_SHOW_STATUS_BAR, true),
            showNavigationBar = prefs.getBoolean(KEY_SHOW_NAV_BAR, true),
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

    companion object {
        const val PREFS_NAME = "aero_launcher_prefs"
        const val CURRENT_PREFS_VERSION = 5
        const val KEY_PREFS_VERSION = "prefs_version"
        const val KEY_LAYOUT_JSON = "layout_json"
        const val KEY_APP_DRAWER = "app_drawer_enabled"
        const val KEY_CLOCK_HEADER = "show_clock_header"
        const val KEY_SHOW_STATUS_BAR = "show_status_bar"
        const val KEY_SHOW_NAV_BAR = "show_nav_bar"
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
    }
}

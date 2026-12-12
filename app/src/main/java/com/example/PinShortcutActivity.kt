package com.example

import android.app.Activity
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.Bundle
import com.example.data.AppRepository
import com.example.data.DesktopItem
import com.example.data.GridPacker
import com.example.data.LauncherStorage
import com.example.data.PersistedLayout
import com.example.util.MyBugLog

/**
 * Process-local bridge so [PinShortcutActivity] can hand newly accepted system shortcuts
 * directly to a live [com.example.viewmodel.LauncherViewModel] without destroying or
 * recreating [MainActivity] (since Android launches `CONFIRM_PIN_SHORTCUT` with
 * `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`).
 */
object PinShortcutBridge {
    @Volatile
    var onLiveShortcutPinned: ((ShortcutInfo) -> Unit)? = null

    /**
     * Safely appends a pinned shortcut onto an existing persisted layout without ever
     * disturbing existing Home items or the 5-slot Dock. Used when [MainActivity] is not
     * currently alive in memory (cold background pin) and verified by unit tests.
     */
    fun persistPinnedShortcutSafely(
        storage: LauncherStorage,
        packageName: String,
        shortcutId: String,
        label: String
    ): PersistedLayout {
        val settings = storage.loadSettings()
        val existing = storage.loadLayout() ?: PersistedLayout(
            items = emptyList(),
            dockPackages = emptyList(),
            pageCount = 1
        )
        val updatedItems = GridPacker.placePinnedShortcutAtPage(
            items = existing.items,
            packageName = packageName,
            shortcutId = shortcutId,
            label = label,
            preferredPage = 0,
            showClockHeader = settings.showClockHeader,
            gridCols = settings.gridColumns,
            gridRows = settings.gridRows
        )
        val updatedLayout = PersistedLayout(
            items = updatedItems,
            dockPackages = existing.dockPackages,
            pageCount = GridPacker.computePageCount(updatedItems)
        )
        storage.saveLayout(updatedLayout)
        return updatedLayout
    }
}

/**
 * Lightweight, translucent, separate-task receiver for `ACTION_CONFIRM_PIN_SHORTCUT`.
 *
 * Keeping this intent filter off [MainActivity] prevents Android's
 * `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK` (`0x10008000`) from destroying the
 * live Home launcher Activity and racing against ViewModel startup (which previously wiped
 * the Dock on disk and caused a 600ms relaunch freeze).
 */
class PinShortcutActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handlePinRequest()
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun handlePinRequest() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val incoming = intent ?: return
        if (incoming.action != LauncherApps.ACTION_CONFIRM_PIN_SHORTCUT) return

        val service = getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        val request = runCatching { service.getPinItemRequest(incoming) }.getOrNull() ?: return
        if (request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) return

        val info = request.shortcutInfo ?: return
        val accepted = runCatching { request.accept() }.getOrDefault(false)
        if (!accepted) return

        MyBugLog.d("SHORTCUT") { "PinShortcutActivity accepted pkg=${info.`package`} id=${info.id}" }

        val liveHandler = PinShortcutBridge.onLiveShortcutPinned
        if (liveHandler != null) {
            liveHandler(info)
            return
        }

        // Cold fallback when MainActivity/LauncherViewModel is not alive in memory
        val pkg = info.`package`.take(LauncherStorage.MAX_IDENTIFIER_LEN)
        val shortcutId = info.id.take(LauncherStorage.MAX_IDENTIFIER_LEN)
        val label = (info.shortLabel ?: info.longLabel ?: pkg)
            .toString()
            .trim()
            .take(LauncherStorage.MAX_LABEL_LEN)
            .ifBlank { "Shortcut" }
        val storage = LauncherStorage(applicationContext)
        val updated = PinShortcutBridge.persistPinnedShortcutSafely(
            storage = storage,
            packageName = pkg,
            shortcutId = shortcutId,
            label = label
        )
        val pinnedIdsForPkg = updated.items
            .filterIsInstance<DesktopItem.PinnedShortcut>()
            .filter { it.packageName == pkg }
            .map { it.shortcutId }
        AppRepository(applicationContext).syncPinnedShortcutsForPackage(pkg, pinnedIdsForPkg)
    }
}

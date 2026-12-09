package com.example.viewmodel

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppEntry
import com.example.data.AppRepository
import com.example.data.DesktopItem
import com.example.data.FloatingMode
import com.example.data.GridPacker
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.data.MAX_DOCK_APPS
import com.example.data.PersistedLayout
import com.example.data.SystemPermissionStatus
import com.example.data.T9AppIndex
import com.example.service.FreeformLauncher
import com.example.util.MyBugLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
data class LauncherUiState(
    val isLoading: Boolean = true,
    val installedApps: List<AppEntry> = emptyList(),
    val appMap: Map<String, AppEntry> = emptyMap(),
    val t9Index: T9AppIndex = T9AppIndex.EMPTY,
    val items: List<DesktopItem> = emptyList(),
    val dockPackages: List<String> = emptyList(),
    val pageCount: Int = 1,
    val iconCacheVersion: Int = 0,
    val settings: LauncherSettings = LauncherSettings(),
    val permissionStatus: SystemPermissionStatus = SystemPermissionStatus(),
    val expandedFolderId: String? = null,
    val isDrawerOpen: Boolean = false,
    val isT9SearchOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val drawerQuery: String = "",
    val statusToast: String? = null
)

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val storage = LauncherStorage(appContext)
    private val repository = AppRepository(appContext)

    private val _uiState = MutableStateFlow(LauncherUiState())
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    // Coalesced off-thread loader for any uncached icon requested by Compose
    private val pendingIconPackages = ConcurrentHashMap.newKeySet<String>()
    private var iconBatchJob: Job? = null
    private var backgroundWarmJob: Job? = null
    private val persistMutex = Mutex()

    init {
        refreshAll()
    }

    /**
     * Called by LauncherApps.Callback when packages are added/updated/removed.
     * Invalidates stale icons for updated packages before refreshing the desktop & T9 index.
     */
    fun onPackagesChanged(changedPackages: Collection<String>) {
        changedPackages.forEach { pkg -> repository.invalidateIcon(pkg) }
        refreshAll()
    }

    fun refreshAll() {
        backgroundWarmJob?.cancel()
        viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            val settings = withContext(Dispatchers.IO) { storage.loadSettings() }
            val apps = withContext(Dispatchers.IO) { repository.loadInstalledApps() }
            val appMap = apps.associateBy { it.packageName }
            val visibleApps = apps.filterNot { it.packageName in settings.hiddenApps }
            val t9Index = withContext(Dispatchers.Default) { T9AppIndex.build(visibleApps) }
            val layout = withContext(Dispatchers.IO) {
                val saved = storage.loadLayout()
                val reconciled = if (saved == null) {
                    val defaultDock = repository.pickDefaultDockApps(visibleApps)
                    GridPacker.packInitialApps(
                        apps = visibleApps,
                        dockPackages = defaultDock,
                        showClockHeader = settings.showClockHeader
                    )
                } else {
                    GridPacker.reconcileWithInstalledApps(
                        layout = saved,
                        installedApps = visibleApps,
                        showClockHeader = settings.showClockHeader,
                        appDrawerEnabled = settings.appDrawerEnabled
                    )
                }
                persistMutex.withLock { storage.saveLayout(reconciled) }
                reconciled
            }

            // Pre-warm Page 0 + Dock icons off the main thread BEFORE showing the desktop so
            // the very first frame renders at full 60/120fps with zero PackageManager jank!
            val priorityPackages = collectPackagesForPages(layout.items, layout.dockPackages, setOf(0))
            repository.preloadIcons(priorityPackages)

            val perms = FreeformLauncher.queryPermissionStatus(appContext)
            MyBugLog.d("VM") {
                "refreshAll ready in ${SystemClock.elapsedRealtime() - t0}ms apps=${apps.size} items=${layout.items.size} pages=${layout.pageCount} priorityIcons=${priorityPackages.size} cached=${repository.cachedIconCount()}"
            }

            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    installedApps = apps,
                    appMap = appMap,
                    t9Index = t9Index,
                    items = layout.items,
                    dockPackages = layout.dockPackages,
                    pageCount = layout.pageCount,
                    iconCacheVersion = current.iconCacheVersion + 1,
                    settings = settings,
                    permissionStatus = perms
                )
            }

            // Gently pre-warm ONLY visible remaining desktop pages + drawer apps ONCE in small chunks
            // on Dispatchers.Default (skips hidden apps to save RAM) so page swipes decode ZERO icons!
            backgroundWarmJob = viewModelScope.launch(Dispatchers.Default) {
                val remainingDesktopPages = (1 until layout.pageCount).toSet()
                val remainingDesktopPkgs = collectPackagesForPages(layout.items, emptyList(), remainingDesktopPages)
                    .filterNot { it in priorityPackages || it in settings.hiddenApps || repository.getCachedIcon(it) != null }
                val drawerOnlyPkgs = visibleApps.asSequence()
                    .map { it.packageName }
                    .filterNot { it in priorityPackages || it in remainingDesktopPkgs || repository.getCachedIcon(it) != null }
                    .toList()
                val queue = remainingDesktopPkgs + drawerOnlyPkgs
                if (queue.isEmpty()) return@launch

                val t1 = SystemClock.elapsedRealtime()
                var totalLoaded = 0
                queue.chunked(18).forEach { chunk ->
                    val loaded = repository.preloadIcons(chunk)
                    totalLoaded += loaded
                    if (loaded > 0) {
                        _uiState.update { it.copy(iconCacheVersion = it.iconCacheVersion + 1) }
                    }
                    delay(16L)
                }
                MyBugLog.d("VM") {
                    "backgroundWarmIcons loaded=$totalLoaded in ${SystemClock.elapsedRealtime() - t1}ms cached=${repository.cachedIconCount()}"
                }
            }
        }
    }

    private fun collectPackagesForPages(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        pages: Set<Int>
    ): Set<String> = buildSet {
        addAll(dockPackages)
        items.forEach { item ->
            if (item.page in pages) {
                when (item) {
                    is DesktopItem.AppShortcut -> add(item.packageName)
                    is DesktopItem.FolderItem -> addAll(item.appPackages.take(12))
                    is DesktopItem.WidgetItem -> Unit
                }
            }
        }
    }

    /**
     * Fast no-op when icons are already warm (99.9% of swipes). Only decodes genuinely
     * uncached packages off-thread without ever bumping iconCacheVersion unnecessarily.
     */
    fun preloadAroundPage(pageIndex: Int) {
        val state = _uiState.value
        val targetPages = setOf(
            (pageIndex - 1).coerceAtLeast(0),
            pageIndex,
            pageIndex + 1
        )
        val missing = collectPackagesForPages(state.items, emptyList(), targetPages)
            .filter { repository.getCachedIcon(it) == null }
        if (missing.isEmpty()) return

        viewModelScope.launch(Dispatchers.Default) {
            val loaded = repository.preloadIcons(missing)
            if (loaded > 0) {
                _uiState.update { it.copy(iconCacheVersion = it.iconCacheVersion + 1) }
            }
        }
    }

    /**
     * Releases off-screen icon bitmaps ONLY under critical low-memory pressure so normal
     * app switches (TRIM_MEMORY_UI_HIDDEN = 20) never evict Home icons or cause re-decode lag!
     */
    fun onTrimMemory(level: Int) {
        if (level != ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL &&
            level < ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            return
        }
        val state = _uiState.value
        val keep = collectPackagesForPages(state.items, state.dockPackages, setOf(0))
        repository.trimIconCache(keep)
        MyBugLog.d("MEM") { "ViewModel.onTrimMemory critical level=$level kept=${keep.size} cached=${repository.cachedIconCount()}" }
    }

    fun lockScreenOnDoubleTap() {
        val state = _uiState.value
        if (!state.settings.doubleTapToLock) return
        if (FreeformLauncher.isAccessibilityServiceEnabled(appContext)) {
            MyBugLog.d("GESTURE") { "Double-tap empty space -> triggerLockScreen()" }
            storage.triggerLockScreen()
        } else {
            _uiState.update {
                it.copy(statusToast = "Enable AeroLauncher Accessibility Service in Settings for double-tap lock")
            }
        }
    }

    fun refreshPermissions() {
        viewModelScope.launch(Dispatchers.IO) {
            val perms = FreeformLauncher.queryPermissionStatus(appContext)
            _uiState.update { it.copy(permissionStatus = perms) }
        }
    }

    fun closeOverlaysIfOpen() {
        val cur = _uiState.value
        if (cur.expandedFolderId != null || cur.isDrawerOpen || cur.isT9SearchOpen || cur.isSettingsOpen) {
            _uiState.update {
                it.copy(
                    expandedFolderId = null,
                    isDrawerOpen = false,
                    isT9SearchOpen = false,
                    isSettingsOpen = false,
                    drawerQuery = ""
                )
            }
        }
    }

    /**
     * Strict O(1) non-blocking icon lookup for Compose. If an icon is not yet cached,
     * queues it for batched off-thread decoding so PackageManager NEVER blocks the UI thread.
     */
    fun getAppIcon(packageName: String): ImageBitmap? {
        val cached = repository.getCachedIcon(packageName)
        if (cached != null) return cached
        if (pendingIconPackages.add(packageName)) {
            schedulePendingIconBatch()
        }
        return null
    }

    private fun schedulePendingIconBatch() {
        if (iconBatchJob?.isActive == true) return
        iconBatchJob = viewModelScope.launch(Dispatchers.Default) {
            delay(45L)
            val batch = pendingIconPackages.toList()
            pendingIconPackages.removeAll(batch.toSet())
            if (batch.isNotEmpty()) {
                val loaded = repository.preloadIcons(batch)
                if (loaded > 0) {
                    _uiState.update { it.copy(iconCacheVersion = it.iconCacheVersion + 1) }
                }
            }
            if (pendingIconPackages.isNotEmpty()) {
                schedulePendingIconBatch()
            }
        }
    }

    fun launchApp(packageName: String, sourceBounds: android.graphics.Rect? = null) {
        if (_uiState.value.expandedFolderId != null || _uiState.value.isDrawerOpen || _uiState.value.isT9SearchOpen) {
            _uiState.update { it.copy(expandedFolderId = null, isDrawerOpen = false, isT9SearchOpen = false) }
        }
        repository.launchApp(packageName, sourceBounds)
    }

    fun launchAppFloating(packageName: String) {
        if (_uiState.value.expandedFolderId != null || _uiState.value.isDrawerOpen || _uiState.value.isT9SearchOpen) {
            _uiState.update { it.copy(expandedFolderId = null, isDrawerOpen = false, isT9SearchOpen = false) }
        }
        val state = _uiState.value
        val accessibilityReady = FreeformLauncher.isAccessibilityServiceEnabled(appContext)
        com.example.util.MyBugLog.d("FLOAT") {
            "launchAppFloating pkg=$packageName mode=${state.settings.floatingMode} accessibilityReady=$accessibilityReady"
        }
        if (state.settings.floatingMode == FloatingMode.SMART_RECENTS && accessibilityReady) {
            if (repository.launchApp(packageName)) {
                storage.triggerFloatAfterLaunch(packageName)
            }
        } else {
            if (state.settings.floatingMode == FloatingMode.SMART_RECENTS && !accessibilityReady) {
                com.example.util.MyBugLog.w("FLOAT") {
                    "SMART_RECENTS requested but AccessibilityService is OFF -> falling back to FreeformLauncher"
                }
            }
            FreeformLauncher.launchInFloatingWindow(appContext, packageName)
        }
    }

    fun openAppInfo(packageName: String) {
        repository.openAppInfo(packageName)
    }

    fun uninstallApp(packageName: String) {
        repository.uninstallApp(packageName)
    }

    fun openFolder(folderId: String) {
        _uiState.update { it.copy(expandedFolderId = folderId) }
    }

    fun closeFolder() {
        if (_uiState.value.expandedFolderId != null) {
            _uiState.update { it.copy(expandedFolderId = null) }
        }
    }

    fun setDrawerOpen(open: Boolean) {
        if (_uiState.value.isDrawerOpen != open) {
            _uiState.update {
                it.copy(
                    isDrawerOpen = open,
                    isT9SearchOpen = if (open) false else it.isT9SearchOpen,
                    drawerQuery = if (!open) "" else it.drawerQuery
                )
            }
        }
    }

    fun setT9SearchOpen(open: Boolean) {
        if (_uiState.value.isT9SearchOpen != open) {
            _uiState.update {
                it.copy(
                    isT9SearchOpen = open,
                    isDrawerOpen = if (open) false else it.isDrawerOpen
                )
            }
        }
    }

    fun updateDrawerQuery(query: String) {
        _uiState.update { it.copy(drawerQuery = query) }
    }

    fun setSettingsOpen(open: Boolean) {
        if (open) refreshPermissions()
        _uiState.update { it.copy(isSettingsOpen = open) }
    }

    fun clearStatusToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    // -------------------------------------------------------------------------
    // Drag-and-Drop Mutations (All persist immediately to local storage)
    // -------------------------------------------------------------------------

    fun onDropGridItemOnCell(itemId: String, targetPage: Int, targetCol: Int, targetRow: Int) {
        MyBugLog.d("VM") { "onDropGridItemOnCell id=$itemId -> p=$targetPage ($targetCol,$targetRow)" }
        val state = _uiState.value
        val updated = GridPacker.dropGridItemOnCell(
            items = state.items,
            itemId = itemId,
            targetPage = targetPage,
            targetCol = targetCol,
            targetRow = targetRow,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(updated, state.dockPackages, null)
    }

    fun onDropExternalAppOnGrid(
        packageName: String,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int
    ) {
        MyBugLog.d("VM") { "onDropExternalAppOnGrid pkg=$packageName fromFolder=$sourceFolderId fromDock=$isFromDock -> p=$targetPage ($targetCol,$targetRow)" }
        val state = _uiState.value
        val (updatedItems, updatedDock) = GridPacker.dropExternalAppOnGrid(
            items = state.items,
            dockPackages = state.dockPackages,
            draggedPackage = packageName,
            sourceFolderId = sourceFolderId,
            isFromDock = isFromDock,
            targetPage = targetPage,
            targetCol = targetCol,
            targetRow = targetRow,
            showClockHeader = state.settings.showClockHeader
        )
        _uiState.update { it.copy(expandedFolderId = null) }
        persistAndEmit(updatedItems, updatedDock, null)
    }

    fun onMergeAppsIntoFolder(
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetShortcutId: String
    ) {
        MyBugLog.d("VM") { "onMergeAppsIntoFolder pkg=$draggedPackage targetShortcut=$targetShortcutId" }
        val state = _uiState.value
        val (updatedItems, updatedDock) = GridPacker.mergeAppsIntoFolder(
            items = state.items,
            dockPackages = state.dockPackages,
            draggedPackage = draggedPackage,
            sourceItemId = sourceItemId,
            sourceFolderId = sourceFolderId,
            isFromDock = isFromDock,
            targetShortcutId = targetShortcutId
        )
        _uiState.update { it.copy(expandedFolderId = null) }
        persistAndEmit(updatedItems, updatedDock, "Created Folder")
    }

    fun onDropAppIntoFolder(
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetFolderId: String
    ) {
        MyBugLog.d("VM") { "onDropAppIntoFolder pkg=$draggedPackage -> folder=$targetFolderId" }
        val state = _uiState.value
        val (updatedItems, updatedDock) = GridPacker.addDraggedAppToFolder(
            items = state.items,
            dockPackages = state.dockPackages,
            draggedPackage = draggedPackage,
            sourceItemId = sourceItemId,
            sourceFolderId = sourceFolderId,
            isFromDock = isFromDock,
            targetFolderId = targetFolderId
        )
        _uiState.update { it.copy(expandedFolderId = null) }
        persistAndEmit(updatedItems, updatedDock, null)
    }

    fun onDropAppOnDock(
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        sourceDockIndex: Int?,
        targetDockSlot: Int,
        fallbackPage: Int
    ) {
        MyBugLog.d("VM") { "onDropAppOnDock pkg=$draggedPackage srcSlot=$sourceDockIndex -> dstSlot=$targetDockSlot" }
        val state = _uiState.value
        val (updatedItems, updatedDock) = GridPacker.dropAppOnDock(
            items = state.items,
            dockPackages = state.dockPackages,
            draggedPackage = draggedPackage,
            sourceItemId = sourceItemId,
            sourceFolderId = sourceFolderId,
            sourceDockIndex = sourceDockIndex,
            targetDockSlot = targetDockSlot,
            fallbackPage = fallbackPage,
            showClockHeader = state.settings.showClockHeader
        )
        _uiState.update { it.copy(expandedFolderId = null) }
        persistAndEmit(updatedItems, updatedDock, null)
    }

    // -------------------------------------------------------------------------
    // Standard Launcher Actions
    // -------------------------------------------------------------------------

    fun toggleDock(packageName: String) {
        val state = _uiState.value
        val currentDock = state.dockPackages.toMutableList()
        var items = state.items.toMutableList()
        val showHeader = state.settings.showClockHeader

        if (packageName in currentDock) {
            currentDock.remove(packageName)
            val alreadyExists = items.any {
                (it is DesktopItem.AppShortcut && it.packageName == packageName) ||
                    (it is DesktopItem.FolderItem && packageName in it.appPackages)
            }
            if (!alreadyExists) {
                val (p, c, r) = GridPacker.findNextFreeSpot(items, 0, 1, 1, showHeader)
                items.add(DesktopItem.AppShortcut("app_$packageName", packageName, p, c, r))
            }
            persistAndEmit(items, currentDock, "Removed from Dock")
        } else {
            if (currentDock.size >= MAX_DOCK_APPS) {
                _uiState.update { it.copy(statusToast = "Dock is full ($MAX_DOCK_APPS slots). Remove one app first.") }
                return
            }
            currentDock.add(packageName)
            items = items.filterNot {
                it is DesktopItem.AppShortcut && it.packageName == packageName
            }.toMutableList()
            persistAndEmit(items, currentDock, "Added to Dock")
        }
    }

    fun createFolder(
        name: String,
        appPackages: List<String>,
        isLarge: Boolean,
        preferredPage: Int
    ) {
        if (appPackages.isEmpty()) return
        val state = _uiState.value
        val updatedItems = GridPacker.createFolderAtPage(
            items = state.items,
            name = name,
            appPackages = appPackages,
            isLarge = isLarge,
            preferredPage = preferredPage,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(
            items = updatedItems,
            dockPackages = state.dockPackages,
            toast = if (isLarge) "Created 2x2 Large Folder" else "Created Folder"
        )
    }

    fun addAppToFolder(packageName: String, folderId: String) {
        val state = _uiState.value
        val updated = state.items
            .filterNot { it is DesktopItem.AppShortcut && it.packageName == packageName }
            .map { item ->
                if (item is DesktopItem.FolderItem && item.id == folderId) {
                    item.copy(appPackages = (item.appPackages + packageName).distinct())
                } else {
                    item
                }
            }
        persistAndEmit(updated, state.dockPackages, "Moved to folder")
    }

    fun addAppShortcutToHome(packageName: String, preferredPage: Int) {
        val state = _uiState.value
        val exists = state.items.any { it is DesktopItem.AppShortcut && it.packageName == packageName }
        if (exists) {
            _uiState.update { it.copy(statusToast = "Already on Home screen") }
            return
        }
        val (p, c, r) = GridPacker.findNextFreeSpot(
            items = state.items,
            startPage = preferredPage,
            colSpan = 1,
            rowSpan = 1,
            showClockHeader = state.settings.showClockHeader
        )
        val updated = state.items + DesktopItem.AppShortcut("app_$packageName", packageName, p, c, r)
        persistAndEmit(updated, state.dockPackages, "Added to Home screen")
    }

    fun toggleFolderSize(folderId: String) {
        val state = _uiState.value
        val folder = state.items.filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == folderId } ?: return
        val makeLarge = !folder.isLarge
        val updated = GridPacker.toggleFolderSize(
            items = state.items,
            folderId = folderId,
            makeLarge = makeLarge,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(
            items = updated,
            dockPackages = state.dockPackages,
            toast = if (makeLarge) "Folder enlarged to 2x2" else "Folder shrunk to 1x1"
        )
    }

    fun renameFolder(folderId: String, newName: String) {
        val cleaned = newName.trim().ifBlank { "Folder" }
        val state = _uiState.value
        val updated = state.items.map { item ->
            if (item is DesktopItem.FolderItem && item.id == folderId) {
                item.copy(name = cleaned)
            } else {
                item
            }
        }
        persistAndEmit(updated, state.dockPackages, null)
    }

    fun updateFolderApps(folderId: String, selectedPackages: List<String>) {
        val state = _uiState.value
        val folder = state.items.filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == folderId } ?: return

        if (selectedPackages.isEmpty()) {
            removeFolder(folderId)
            return
        }

        val distinctNew = selectedPackages.distinct()
        val removedFromFolder = folder.appPackages.filter { it !in distinctNew }
        val addedToFolder = distinctNew.filter { it !in folder.appPackages }.toSet()

        val updated = state.items
            .filterNot { it is DesktopItem.AppShortcut && it.packageName in addedToFolder }
            .map { item ->
                if (item is DesktopItem.FolderItem && item.id == folderId) {
                    item.copy(appPackages = distinctNew)
                } else {
                    item
                }
            }
            .toMutableList()

        if (!state.settings.appDrawerEnabled) {
            val dockSet = state.dockPackages.toSet()
            removedFromFolder.filter { it !in dockSet }.forEach { pkg ->
                val alreadyOnHome = updated.any {
                    (it is DesktopItem.AppShortcut && it.packageName == pkg) ||
                        (it is DesktopItem.FolderItem && pkg in it.appPackages)
                }
                if (!alreadyOnHome) {
                    val (p, c, r) = GridPacker.findNextFreeSpot(
                        items = updated,
                        startPage = folder.page,
                        colSpan = 1,
                        rowSpan = 1,
                        showClockHeader = state.settings.showClockHeader
                    )
                    updated.add(DesktopItem.AppShortcut("app_$pkg", pkg, p, c, r))
                }
            }
        }

        persistAndEmit(updated, state.dockPackages, "Updated folder apps")
    }

    fun removeFolder(folderId: String) {
        val state = _uiState.value
        val updated = GridPacker.removeFolderAndRestoreApps(
            items = state.items,
            folderId = folderId,
            dockPackages = state.dockPackages,
            showClockHeader = state.settings.showClockHeader
        )
        _uiState.update { it.copy(expandedFolderId = null) }
        persistAndEmit(updated, state.dockPackages, "Folder removed")
    }

    fun moveItemToPage(itemId: String, targetPage: Int) {
        val state = _uiState.value
        val updated = GridPacker.moveItemToPage(
            items = state.items,
            itemId = itemId,
            targetPage = targetPage,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(updated, state.dockPackages, "Moved to Page ${targetPage + 1}")
    }

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val oldState = _uiState.value
        val newSettings = transform(oldState.settings)
        persistSettingsAsync(newSettings)

        val needsReconcile = oldState.settings.showClockHeader != newSettings.showClockHeader ||
            oldState.settings.appDrawerEnabled != newSettings.appDrawerEnabled ||
            oldState.settings.hiddenApps != newSettings.hiddenApps

        if (needsReconcile) {
            val visibleApps = oldState.installedApps.filterNot { it.packageName in newSettings.hiddenApps }
            val currentLayout = PersistedLayout(oldState.items, oldState.dockPackages, oldState.pageCount)
            val reconciled = GridPacker.reconcileWithInstalledApps(
                layout = currentLayout,
                installedApps = visibleApps,
                showClockHeader = newSettings.showClockHeader,
                appDrawerEnabled = newSettings.appDrawerEnabled
            )
            persistLayoutAsync(reconciled)
            val updatedT9 = if (oldState.settings.hiddenApps != newSettings.hiddenApps) {
                T9AppIndex.build(visibleApps)
            } else {
                oldState.t9Index
            }
            _uiState.update {
                it.copy(
                    settings = newSettings,
                    t9Index = updatedT9,
                    items = reconciled.items,
                    dockPackages = reconciled.dockPackages,
                    pageCount = reconciled.pageCount,
                    isDrawerOpen = if (!newSettings.appDrawerEnabled) false else it.isDrawerOpen
                )
            }
        } else {
            _uiState.update { it.copy(settings = newSettings) }
        }
    }

    fun addWidgetToHome(
        appWidgetId: Int,
        providerPackage: String,
        label: String,
        colSpan: Int,
        rowSpan: Int,
        preferredPage: Int
    ) {
        val state = _uiState.value
        val updated = GridPacker.placeWidgetAtPage(
            items = state.items,
            appWidgetId = appWidgetId,
            providerPackage = providerPackage,
            label = label,
            colSpan = colSpan,
            rowSpan = rowSpan,
            preferredPage = preferredPage,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(updated, state.dockPackages, "Widget added")
    }

    fun resizeWidget(
        widgetId: String,
        newCol: Int,
        newRow: Int,
        newColSpan: Int,
        newRowSpan: Int
    ) {
        val state = _uiState.value
        val updated = GridPacker.resizeWidget(
            items = state.items,
            widgetId = widgetId,
            newCol = newCol,
            newRow = newRow,
            newColSpan = newColSpan,
            newRowSpan = newRowSpan,
            showClockHeader = state.settings.showClockHeader
        )
        persistAndEmit(updated, state.dockPackages, null)
    }

    fun removeWidget(widgetId: String) {
        val state = _uiState.value
        val updated = state.items.filterNot { it.id == widgetId }
        persistAndEmit(updated, state.dockPackages, "Widget removed")
    }

    fun toggleHideApp(packageName: String) {
        updateSettings { current ->
            val nextHidden = if (packageName in current.hiddenApps) {
                current.hiddenApps - packageName
            } else {
                current.hiddenApps + packageName
            }
            current.copy(hiddenApps = nextHidden)
        }
    }

    fun exportBackupJson(): String {
        val state = _uiState.value
        val layout = PersistedLayout(state.items, state.dockPackages, state.pageCount)
        return storage.exportBackupJson(layout, state.settings)
    }

    fun importBackupJson(rawJson: String): Boolean {
        val restored = storage.importBackupJson(rawJson)
        if (restored == null) {
            _uiState.update { it.copy(statusToast = "Invalid backup file") }
            return false
        }
        val (layout, settings) = restored
        val state = _uiState.value
        val visibleApps = state.installedApps.filterNot { it.packageName in settings.hiddenApps }
        val reconciled = GridPacker.reconcileWithInstalledApps(
            layout = layout,
            installedApps = visibleApps,
            showClockHeader = settings.showClockHeader,
            appDrawerEnabled = settings.appDrawerEnabled
        )
        persistLayoutAsync(reconciled)
        _uiState.update {
            it.copy(
                settings = settings,
                t9Index = T9AppIndex.build(visibleApps),
                items = reconciled.items,
                dockPackages = reconciled.dockPackages,
                pageCount = reconciled.pageCount,
                statusToast = "Backup restored successfully"
            )
        }
        return true
    }

    fun resetLayoutToDefault() {
        val state = _uiState.value
        val visibleApps = state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
        val defaultDock = repository.pickDefaultDockApps(visibleApps)
        val fresh = GridPacker.packInitialApps(
            apps = visibleApps,
            dockPackages = defaultDock,
            showClockHeader = state.settings.showClockHeader
        )
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                storage.clearLayout()
                storage.saveLayout(fresh)
            }
        }
        _uiState.update {
            it.copy(
                items = fresh.items,
                dockPackages = fresh.dockPackages,
                pageCount = fresh.pageCount,
                expandedFolderId = null,
                statusToast = "Home layout reset"
            )
        }
    }

    fun openOverlaySettings() = FreeformLauncher.openOverlayPermissionSettings(appContext)
    fun openAccessibilitySettings() = FreeformLauncher.openAccessibilitySettings(appContext)
    fun openDefaultHomeSettings() = FreeformLauncher.openDefaultHomeSettings(appContext)
    fun openDeveloperOptions() = FreeformLauncher.openDeveloperOptions(appContext)
    fun previewTapDotOnScreen() {
        storage.triggerPreviewTapDot()
        _uiState.update {
            it.copy(statusToast = "Tap dot shown at ${(it.settings.fallbackTapXPercent * 100).toInt()}%, ${(it.settings.fallbackTapYPercent * 100).toInt()}%")
        }
    }

    private fun persistLayoutAsync(layout: PersistedLayout) {
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock { storage.saveLayout(layout) }
        }
    }

    private fun persistSettingsAsync(settings: LauncherSettings) {
        viewModelScope.launch(Dispatchers.IO) {
            persistMutex.withLock { storage.saveSettings(settings) }
        }
    }

    private fun persistAndEmit(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        toast: String?
    ) {
        val pageCount = GridPacker.computePageCount(items)
        val layout = PersistedLayout(items, dockPackages, pageCount)
        persistLayoutAsync(layout)
        _uiState.update {
            it.copy(
                items = items,
                dockPackages = dockPackages,
                pageCount = pageCount,
                statusToast = toast ?: it.statusToast
            )
        }
    }
}

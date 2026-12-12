package com.example.viewmodel

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.pm.ShortcutInfo
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppEntry
import com.example.data.AppRepository
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.FloatingMode
import com.example.data.GridPacker
import com.example.data.IconPackInfo
import com.example.data.IconRenderConfig
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.data.MAX_DOCK_APPS
import com.example.data.PersistedLayout
import com.example.data.SystemPermissionStatus
import com.example.data.T9AppIndex
import com.example.service.AeroNotificationListenerService
import com.example.service.FreeformLauncher
import com.example.PinShortcutBridge
import com.example.util.MyBugLog
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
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
data class PopupShortcutsUiState(
    val shortcuts: List<AppShortcutItem> = emptyList(),
    val shortcutIconVersion: Int = 0
)

@Immutable
data class LauncherUiState(
    val isLoading: Boolean = true,
    val installedApps: List<AppEntry> = emptyList(),
    val appMap: Map<String, AppEntry> = emptyMap(),
    val frequentPackages: List<String> = emptyList(),
    val installedIconPacks: List<IconPackInfo> = emptyList(),
    val notificationCounts: Map<String, Int> = emptyMap(),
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

    // Isolated popup-shortcut flow so pre-long-press loading and drag-start cleanup NEVER
    // recompose MainActivity, HomeScreen, HorizontalPager, or desktop tiles.
    private val _popupShortcutsState = MutableStateFlow(PopupShortcutsUiState())
    val popupShortcutsState: StateFlow<PopupShortcutsUiState> = _popupShortcutsState.asStateFlow()

    // Isolated icon-load tick read ONLY by uncached placeholder tiles in AppIconImage,
    // eliminating full-launcher recompositions while scrolling App Drawer or warming pages.
    private val _iconLoadTick = mutableIntStateOf(0)
    val iconLoadTick: State<Int> = _iconLoadTick

    // Coalesced off-thread loader for any uncached icon requested by Compose
    private val pendingIconPackages = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var isDrawerScrolling: Boolean = false
    private var iconBatchJob: Job? = null
    private var backgroundWarmJob: Job? = null
    private var drawerWarmJob: Job? = null
    private var shortcutLoadJob: Job? = null
    private var t9BuildJob: Job? = null
    private var activeShortcutPackage: String? = null
    private var rawInstalledApps: List<AppEntry> = emptyList()
    private val launchCounts = ConcurrentHashMap<String, Int>()
    private val persistMutex = Mutex()
    private val initialLoadReady = CompletableDeferred<Unit>()
    private val pinShortcutHandler: (ShortcutInfo) -> Unit = { info -> pinSystemShortcutInfo(info) }

    init {
        PinShortcutBridge.onLiveShortcutPinned = pinShortcutHandler
        observeNotificationBadges()
        refreshAll()
    }

    override fun onCleared() {
        storage.flushPendingSaves()
        if (PinShortcutBridge.onLiveShortcutPinned === pinShortcutHandler) {
            PinShortcutBridge.onLiveShortcutPinned = null
        }
        super.onCleared()
    }

    fun flushPendingWrites() {
        storage.flushPendingSaves()
    }

    private fun observeNotificationBadges() {
        viewModelScope.launch {
            AeroNotificationListenerService.badgeCounts.collect { counts ->
                _uiState.update { cur ->
                    if (cur.notificationCounts == counts) cur else cur.copy(notificationCounts = counts)
                }
            }
        }
    }

    /**
     * Called by LauncherApps.Callback when packages are added/updated/removed.
     * Invalidates stale icons for updated packages before refreshing the desktop.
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
            val rawApps = withContext(Dispatchers.IO) { repository.loadInstalledApps() }
            rawInstalledApps = rawApps
            val apps = applyCustomLabels(rawApps, settings.customAppLabels)
            val appMap = apps.associateBy { it.packageName }
            val visibleApps = apps.filterNot { it.packageName in settings.hiddenApps }
            val iconPacks = if (_uiState.value.isSettingsOpen) {
                withContext(Dispatchers.IO) { repository.queryInstalledIconPacks() }
            } else {
                _uiState.value.installedIconPacks
            }

            // Configure unified icon shape / pack / Material You monochrome pipeline off-thread
            repository.configureIconPipeline(
                config = IconRenderConfig(
                    iconShape = settings.iconShape,
                    iconPackPackage = settings.iconPackPackage,
                    themedIconsEnabled = settings.themedIconsEnabled
                ),
                installedPackages = appMap.keys
            )

            // Only load & track launch counts when App Drawer is enabled (0 disk I/O in Standard Mode)
            val topFrequent = if (settings.appDrawerEnabled) {
                val savedCounts = withContext(Dispatchers.IO) { storage.loadLaunchCounts() }
                launchCounts.clear()
                launchCounts.putAll(savedCounts)
                computeFrequentPackages(appMap.keys, settings.hiddenApps)
            } else {
                launchCounts.clear()
                emptyList()
            }

            val layout = withContext(Dispatchers.IO) {
                val saved = storage.loadLayout()
                val reconciled = if (saved == null) {
                    val defaultDock = repository.pickDefaultDockApps(visibleApps)
                    GridPacker.packInitialApps(
                        apps = visibleApps,
                        dockPackages = defaultDock,
                        showClockHeader = settings.showClockHeader,
                        gridCols = settings.gridColumns,
                        gridRows = settings.gridRows
                    )
                } else {
                    GridPacker.reconcileWithInstalledApps(
                        layout = saved,
                        installedApps = visibleApps,
                        showClockHeader = settings.showClockHeader,
                        appDrawerEnabled = settings.appDrawerEnabled,
                        gridCols = settings.gridColumns,
                        gridRows = settings.gridRows
                    )
                }
                // Only write layout to disk on startup when first boot or layout actually changed
                if (saved == null || reconciled != saved) {
                    persistMutex.withLock { storage.saveLayout(reconciled) }
                }
                reconciled
            }

            // Pin ONLY Desktop + Dock packages in Tier-1 RAM cache; Drawer-only apps use bounded LruCache!
            val allDesktopPages = (0 until layout.pageCount).toSet()
            val allDesktopPkgs = collectPackagesForPages(layout.items, layout.dockPackages, allDesktopPages)
            repository.setPinnedPackages(allDesktopPkgs)

            // Pre-warm Page 0 + Dock + Pinned Shortcut icons off the main thread BEFORE first frame
            val priorityPackages = collectPackagesForPages(layout.items, layout.dockPackages, setOf(0))
            repository.preloadIcons(priorityPackages)
            val pinnedShortcuts = layout.items.filterIsInstance<DesktopItem.PinnedShortcut>()
            if (pinnedShortcuts.isNotEmpty()) {
                repository.preloadPinnedShortcutIcons(pinnedShortcuts)
            }

            val perms = FreeformLauncher.queryPermissionStatus(appContext)
            // Keep T9AppIndex lazy (only built when search is open) to save idle RAM!
            val updatedIndex = if (_uiState.value.isT9SearchOpen) {
                withContext(Dispatchers.Default) { T9AppIndex.build(visibleApps) }
            } else {
                T9AppIndex.EMPTY
            }

            MyBugLog.d("VM") {
                "refreshAll ready in ${SystemClock.elapsedRealtime() - t0}ms apps=${apps.size} packs=${iconPacks.size} items=${layout.items.size} pages=${layout.pageCount}"
            }

            _uiState.update { current ->
                current.copy(
                    isLoading = false,
                    installedApps = apps,
                    appMap = appMap,
                    frequentPackages = topFrequent,
                    installedIconPacks = iconPacks,
                    t9Index = updatedIndex,
                    items = layout.items,
                    dockPackages = layout.dockPackages,
                    pageCount = layout.pageCount,
                    iconCacheVersion = current.iconCacheVersion + 1,
                    settings = settings,
                    permissionStatus = perms
                )
            }
            initialLoadReady.complete(Unit)

            scheduleBackgroundIconWarmup(layout, priorityPackages, settings.hiddenApps)
        }
    }

    private fun scheduleBackgroundIconWarmup(
        layout: PersistedLayout,
        priorityPackages: Set<String>,
        hiddenApps: Set<String>
    ) {
        backgroundWarmJob?.cancel()
        backgroundWarmJob = viewModelScope.launch(Dispatchers.Default) {
            // Let Frame 1 settle & display cleanly before decoding remaining desktop pages
            delay(280L)
            // Only pre-warm remaining Home Desktop pages — NEVER eagerly decode all drawer-only apps
            // into RAM at startup! Drawer icons load lazily on-demand into the bounded LruCache.
            val remainingDesktopPages = (1 until layout.pageCount).toSet()
            val queue = collectPackagesForPages(layout.items, emptyList(), remainingDesktopPages)
                .filterNot { it in priorityPackages || it in hiddenApps || repository.getCachedIcon(it) != null }
            if (queue.isEmpty()) return@launch

            var totalLoaded = 0
            queue.chunked(12).forEach { chunk ->
                totalLoaded += repository.preloadIcons(chunk)
                delay(16L)
            }
            if (totalLoaded > 0) {
                bumpIconLoadTick()
            }
        }
    }

    private fun reloadIconsForVisualConfigChange(newSettings: LauncherSettings) {
        backgroundWarmJob?.cancel()
        viewModelScope.launch(Dispatchers.Default) {
            val installedPkgs = _uiState.value.appMap.keys
            val changed = repository.configureIconPipeline(
                config = IconRenderConfig(
                    iconShape = newSettings.iconShape,
                    iconPackPackage = newSettings.iconPackPackage,
                    themedIconsEnabled = newSettings.themedIconsEnabled
                ),
                installedPackages = installedPkgs
            )
            if (!changed) return@launch
            val state = _uiState.value
            val layout = PersistedLayout(state.items, state.dockPackages, state.pageCount)
            val priorityPackages = collectPackagesForPages(state.items, state.dockPackages, setOf(0))
            repository.preloadIcons(priorityPackages)
            val pinned = state.items.filterIsInstance<DesktopItem.PinnedShortcut>()
            if (pinned.isNotEmpty()) {
                repository.preloadPinnedShortcutIcons(pinned)
            }
            _uiState.update { it.copy(iconCacheVersion = it.iconCacheVersion + 1) }

            scheduleBackgroundIconWarmup(layout, priorityPackages, newSettings.hiddenApps)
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
                    is DesktopItem.PinnedShortcut -> add(item.packageName)
                    is DesktopItem.FolderItem -> addAll(item.appPackages.take(12))
                    is DesktopItem.WidgetItem -> Unit
                }
            }
        }
    }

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
                bumpIconLoadTick()
            }
        }
    }

    fun onTrimMemory(level: Int) {
        if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
        ) {
            // Evict non-pinned drawer/search bitmaps when leaving Home while keeping Home + Dock hot!
            repository.trimDrawerIconCache()
            return
        }
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) {
            val state = _uiState.value
            val keep = collectPackagesForPages(state.items, state.dockPackages, setOf(0))
            val keepShortcuts = state.items
                .filterIsInstance<DesktopItem.PinnedShortcut>()
                .map { repository.shortcutCacheKey(it.packageName, it.shortcutId) }
                .toSet()
            repository.trimIconCache(keep, keepShortcuts)
        }
    }

    private fun computeFrequentPackages(
        installedPackages: Set<String>,
        hiddenApps: Set<String>
    ): List<String> {
        return launchCounts.entries
            .asSequence()
            .filter { it.value > 0 && it.key in installedPackages && it.key !in hiddenApps }
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key }
            .toList()
    }

    private fun recordAppLaunch(packageName: String) {
        if (!_uiState.value.settings.appDrawerEnabled) return
        viewModelScope.launch(Dispatchers.Default) {
            delay(450L)
            val state = _uiState.value
            if (!state.settings.appDrawerEnabled) return@launch
            val next = (launchCounts[packageName] ?: 0) + 1
            launchCounts[packageName] = next
            val updatedFrequent = computeFrequentPackages(state.appMap.keys, state.settings.hiddenApps)
            if (updatedFrequent != state.frequentPackages) {
                _uiState.update { it.copy(frequentPackages = updatedFrequent) }
            }
            val snapshot = HashMap(launchCounts)
            withContext(Dispatchers.IO) {
                storage.saveLaunchCounts(snapshot)
            }
        }
    }

    fun lockScreenOnDoubleTap() {
        val state = _uiState.value
        if (!state.settings.doubleTapToLock) return
        if (FreeformLauncher.isAccessibilityServiceEnabled(appContext)) {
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
            val packs = repository.queryInstalledIconPacks()
            _uiState.update { cur ->
                if (cur.permissionStatus == perms && cur.installedIconPacks == packs) cur
                else cur.copy(permissionStatus = perms, installedIconPacks = packs)
            }
        }
    }

    fun hasAnyWidgets(): Boolean = _uiState.value.items.any { it is DesktopItem.WidgetItem }

    fun closeOverlaysIfOpen() {
        val cur = _uiState.value
        if (cur.expandedFolderId != null || cur.isDrawerOpen || cur.isT9SearchOpen || cur.isSettingsOpen) {
            if (cur.isDrawerOpen) {
                drawerWarmJob?.cancel()
                isDrawerScrolling = false
            }
            _uiState.update {
                it.copy(
                    expandedFolderId = null,
                    isDrawerOpen = false,
                    isT9SearchOpen = false,
                    isSettingsOpen = false,
                    t9Index = T9AppIndex.EMPTY,
                    drawerQuery = ""
                )
            }
        }
    }

    fun getAppIcon(packageName: String): ImageBitmap? {
        val cached = repository.getCachedIcon(packageName)
        if (cached != null) return cached
        if (!repository.isIconLoading(packageName) && pendingIconPackages.add(packageName)) {
            schedulePendingIconBatch()
        }
        return null
    }

    fun getShortcutIcon(packageName: String, shortcutId: String): ImageBitmap? {
        return repository.getCachedShortcutIcon(packageName, shortcutId)
    }

    private suspend fun bumpIconLoadTick() {
        withContext(Dispatchers.Main.immediate) {
            _iconLoadTick.intValue += 1
        }
    }

    fun setDrawerScrolling(scrolling: Boolean) {
        if (isDrawerScrolling == scrolling) return
        isDrawerScrolling = scrolling
        if (!scrolling && pendingIconPackages.isNotEmpty()) {
            schedulePendingIconBatch(immediate = true)
        }
    }

    private fun schedulePendingIconBatch(immediate: Boolean = false) {
        if (isDrawerScrolling) return
        if (iconBatchJob?.isActive == true) return
        iconBatchJob = viewModelScope.launch(Dispatchers.Default) {
            delay(if (immediate) 16L else 60L)
            if (isDrawerScrolling) return@launch
            val batch = pendingIconPackages.toList()
            pendingIconPackages.removeAll(batch.toSet())
            if (batch.isNotEmpty()) {
                val chunks = batch.chunked(6)
                for (chunkIdx in chunks.indices) {
                    if (isDrawerScrolling) {
                        for (rem in chunkIdx until chunks.size) {
                            pendingIconPackages.addAll(chunks[rem])
                        }
                        break
                    }
                    val loaded = repository.preloadIcons(chunks[chunkIdx])
                    if (loaded > 0) {
                        bumpIconLoadTick()
                    }
                    if (chunkIdx < chunks.lastIndex) {
                        delay(20L)
                    }
                }
            }
            if (!isDrawerScrolling && pendingIconPackages.isNotEmpty()) {
                schedulePendingIconBatch(immediate = false)
            }
        }
    }

    // -------------------------------------------------------------------------
    // App Shortcuts & Browser Web-App Pinning
    // -------------------------------------------------------------------------

    fun loadShortcutsForApp(packageName: String) {
        // Zero-latency cache hit: update isolated popup flow without touching LauncherUiState.
        val cached = repository.getCachedAppShortcuts(packageName)
        if (cached != null) {
            shortcutLoadJob?.cancel()
            activeShortcutPackage = packageName
            _popupShortcutsState.update { cur ->
                if (cur.shortcuts == cached) cur
                else cur.copy(shortcuts = cached)
            }
            return
        }
        // Deduplicate: if 160ms pre-long-press hint already launched an in-flight load for this
        // exact package, let it finish instead of cancelling and restarting at 400ms!
        if (activeShortcutPackage == packageName && shortcutLoadJob?.isActive == true) {
            return
        }
        shortcutLoadJob?.cancel()
        activeShortcutPackage = packageName
        if (_popupShortcutsState.value.shortcuts.isNotEmpty()) {
            _popupShortcutsState.update { it.copy(shortcuts = emptyList()) }
        }
        shortcutLoadJob = viewModelScope.launch {
            val shortcuts = repository.loadAppShortcuts(packageName)
            if (activeShortcutPackage == packageName) {
                _popupShortcutsState.update { cur ->
                    cur.copy(
                        shortcuts = shortcuts,
                        shortcutIconVersion = if (shortcuts.isNotEmpty()) cur.shortcutIconVersion + 1 else cur.shortcutIconVersion
                    )
                }
            }
        }
    }

    fun clearPopupShortcuts() {
        shortcutLoadJob?.cancel()
        activeShortcutPackage = null
        if (_popupShortcutsState.value.shortcuts.isNotEmpty()) {
            _popupShortcutsState.update { it.copy(shortcuts = emptyList()) }
        }
    }

    fun launchShortcut(
        packageName: String,
        shortcutId: String,
        sourceBounds: android.graphics.Rect? = null,
        anchorView: android.view.View? = null
    ) {
        if (_uiState.value.expandedFolderId != null || _uiState.value.isDrawerOpen || _uiState.value.isT9SearchOpen) {
            drawerWarmJob?.cancel()
            isDrawerScrolling = false
            _uiState.update { it.copy(expandedFolderId = null, isDrawerOpen = false, isT9SearchOpen = false) }
        }
        repository.launchShortcut(packageName, shortcutId, sourceBounds, anchorView)
    }

    fun pinAppShortcutToHome(shortcut: AppShortcutItem, preferredPage: Int) {
        val state = _uiState.value
        val updated = GridPacker.placePinnedShortcutAtPage(
            items = state.items,
            packageName = shortcut.packageName,
            shortcutId = shortcut.shortcutId,
            label = shortcut.label,
            preferredPage = preferredPage,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
        )
        val pinnedIdsForPkg = updated.filterIsInstance<DesktopItem.PinnedShortcut>()
            .filter { it.packageName == shortcut.packageName }
            .map { it.shortcutId }
        viewModelScope.launch(Dispatchers.IO) {
            repository.syncPinnedShortcutsForPackage(shortcut.packageName, pinnedIdsForPkg)
        }
        persistAndEmit(updated, state.dockPackages, "Pinned \"${shortcut.label}\" to Home")
    }

    fun pinAppShortcutAtCell(
        shortcut: AppShortcutItem,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int
    ) {
        val state = _uiState.value
        val updated = GridPacker.placePinnedShortcutAtCell(
            items = state.items,
            packageName = shortcut.packageName,
            shortcutId = shortcut.shortcutId,
            label = shortcut.label,
            targetPage = targetPage,
            targetCol = targetCol,
            targetRow = targetRow,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
        )
        val pinnedIdsForPkg = updated.filterIsInstance<DesktopItem.PinnedShortcut>()
            .filter { it.packageName == shortcut.packageName }
            .map { it.shortcutId }
        viewModelScope.launch(Dispatchers.IO) {
            repository.syncPinnedShortcutsForPackage(shortcut.packageName, pinnedIdsForPkg)
        }
        persistAndEmit(updated, state.dockPackages, "Pinned \"${shortcut.label}\" to Home")
    }

    /**
     * Handles system `ACTION_CONFIRM_PIN_SHORTCUT` requests from browsers (Chrome, Brave, Firefox PWAs),
     * Gmail, WhatsApp, Files, etc., placing the pinned shortcut directly onto the Home Grid.
     */
    fun pinSystemShortcutInfo(info: ShortcutInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val pkg = info.`package`
        val shortcutId = info.id
        val label = (info.shortLabel ?: info.longLabel ?: pkg).toString().trim().ifBlank { "Shortcut" }
        viewModelScope.launch(Dispatchers.IO) {
            // CRITICAL: Always wait until initial disk layout & Dock have loaded before mutating
            initialLoadReady.await()
            repository.cacheShortcutIconFromInfo(info)
            val state = _uiState.value
            val updated = GridPacker.placePinnedShortcutAtPage(
                items = state.items,
                packageName = pkg,
                shortcutId = shortcutId,
                label = label,
                preferredPage = 0,
                showClockHeader = state.settings.showClockHeader,
                gridCols = state.settings.gridColumns,
                gridRows = state.settings.gridRows
            )
            val pinnedIdsForPkg = updated.filterIsInstance<DesktopItem.PinnedShortcut>()
                .filter { it.packageName == pkg }
                .map { it.shortcutId }
            repository.syncPinnedShortcutsForPackage(pkg, pinnedIdsForPkg)
            persistAndEmit(updated, state.dockPackages, "Added \"$label\" to Home")
            _uiState.update { it.copy(iconCacheVersion = it.iconCacheVersion + 1) }
        }
    }

    fun removePinnedShortcut(itemId: String) {
        val state = _uiState.value
        val target = state.items.filterIsInstance<DesktopItem.PinnedShortcut>()
            .firstOrNull { it.id == itemId } ?: return
        val updated = state.items.filterNot { it.id == itemId }
        val remainingIdsForPkg = updated.filterIsInstance<DesktopItem.PinnedShortcut>()
            .filter { it.packageName == target.packageName }
            .map { it.shortcutId }
        viewModelScope.launch(Dispatchers.IO) {
            repository.syncPinnedShortcutsForPackage(target.packageName, remainingIdsForPkg)
        }
        persistAndEmit(updated, state.dockPackages, "Shortcut removed")
    }

    fun removeAppFromHome(itemId: String?, packageName: String?, isFromDock: Boolean) {
        val state = _uiState.value
        val updatedItems = if (itemId != null) {
            state.items.filterNot { it.id == itemId }
        } else {
            state.items
        }
        val updatedDock = if (isFromDock && packageName != null) {
            state.dockPackages.filterNot { it == packageName }
        } else {
            state.dockPackages
        }
        if (updatedItems.size != state.items.size || updatedDock.size != state.dockPackages.size) {
            persistAndEmit(updatedItems, updatedDock, "Removed from Home")
        }
    }

    fun launchApp(
        packageName: String,
        sourceBounds: android.graphics.Rect? = null,
        anchorView: android.view.View? = null
    ) {
        if (_uiState.value.expandedFolderId != null || _uiState.value.isDrawerOpen || _uiState.value.isT9SearchOpen) {
            drawerWarmJob?.cancel()
            isDrawerScrolling = false
            _uiState.update { it.copy(expandedFolderId = null, isDrawerOpen = false, isT9SearchOpen = false) }
        }
        if (repository.launchApp(packageName, sourceBounds, anchorView)) {
            recordAppLaunch(packageName)
        }
    }

    fun launchAppFloating(packageName: String) {
        if (_uiState.value.expandedFolderId != null || _uiState.value.isDrawerOpen || _uiState.value.isT9SearchOpen) {
            drawerWarmJob?.cancel()
            isDrawerScrolling = false
            _uiState.update { it.copy(expandedFolderId = null, isDrawerOpen = false, isT9SearchOpen = false) }
        }
        val state = _uiState.value
        val accessibilityReady = FreeformLauncher.isAccessibilityServiceEnabled(appContext)
        if (state.settings.floatingMode == FloatingMode.SMART_RECENTS && accessibilityReady) {
            if (repository.launchApp(packageName)) {
                storage.triggerFloatAfterLaunch(packageName)
            }
        } else {
            FreeformLauncher.launchInFloatingWindow(appContext, packageName)
        }
    }

    fun openAppInfo(packageName: String) = repository.openAppInfo(packageName)
    fun uninstallApp(packageName: String) = repository.uninstallApp(packageName)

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
            drawerWarmJob?.cancel()
            if (!open) {
                isDrawerScrolling = false
            }
            _uiState.update {
                it.copy(
                    isDrawerOpen = open,
                    isT9SearchOpen = if (open) false else it.isT9SearchOpen,
                    drawerQuery = if (!open) "" else it.drawerQuery
                )
            }
            if (open) {
                val cur = _uiState.value
                val hidden = cur.settings.hiddenApps
                val initialVisible = cur.installedApps
                    .asSequence()
                    .map { it.packageName }
                    .filterNot { it in hidden }
                    .take(35)
                    .filter { repository.getCachedIcon(it) == null }
                    .toList()
                if (initialVisible.isNotEmpty()) {
                    drawerWarmJob = viewModelScope.launch(Dispatchers.Default) {
                        // Let the drawer open spring animate cleanly before hitting PackageManager
                        delay(120L)
                        val chunks = initialVisible.chunked(6)
                        for (chunkIdx in chunks.indices) {
                            if (isDrawerScrolling) {
                                for (rem in chunkIdx until chunks.size) {
                                    pendingIconPackages.addAll(chunks[rem])
                                }
                                break
                            }
                            val loaded = repository.preloadIcons(chunks[chunkIdx])
                            if (loaded > 0) {
                                bumpIconLoadTick()
                            }
                            if (chunkIdx < chunks.lastIndex) {
                                delay(20L)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Lazy-builds the search index off the Main thread ONLY while Search is open and releases it on close to save RAM.
     */
    fun setT9SearchOpen(open: Boolean) {
        if (_uiState.value.isT9SearchOpen == open) return
        t9BuildJob?.cancel()
        if (open) {
            drawerWarmJob?.cancel()
            isDrawerScrolling = false
            val cur = _uiState.value
            val installedSnapshot = cur.installedApps
            val hiddenSnapshot = cur.settings.hiddenApps
            _uiState.update {
                it.copy(
                    isT9SearchOpen = true,
                    isDrawerOpen = false
                )
            }
            t9BuildJob = viewModelScope.launch(Dispatchers.Default) {
                val visibleApps = installedSnapshot.filterNot { it.packageName in hiddenSnapshot }
                val index = T9AppIndex.build(visibleApps)
                _uiState.update { latest ->
                    if (!latest.isT9SearchOpen) latest
                    else latest.copy(t9Index = index)
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    isT9SearchOpen = false,
                    t9Index = T9AppIndex.EMPTY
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
    // Drag-and-Drop Mutations
    // -------------------------------------------------------------------------

    fun onDropGridItemOnCell(itemId: String, targetPage: Int, targetCol: Int, targetRow: Int) {
        val state = _uiState.value
        val updated = GridPacker.dropGridItemOnCell(
            items = state.items,
            itemId = itemId,
            targetPage = targetPage,
            targetCol = targetCol,
            targetRow = targetRow,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
                val (p, c, r) = GridPacker.findNextFreeSpot(
                    items = items,
                    startPage = 0,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showHeader,
                    gridCols = state.settings.gridColumns,
                    gridRows = state.settings.gridRows
                )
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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

    fun reorderAppInFolder(folderId: String, packageName: String, delta: Int) {
        val state = _uiState.value
        val folder = state.items.filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == folderId } ?: return
        val fromIdx = folder.appPackages.indexOf(packageName)
        if (fromIdx < 0) return
        val toIdx = (fromIdx + delta).coerceIn(0, folder.appPackages.lastIndex)
        if (toIdx == fromIdx) return
        val reordered = folder.appPackages.toMutableList().apply {
            val moved = removeAt(fromIdx)
            add(toIdx, moved)
        }
        val updated = state.items.map { item ->
            if (item is DesktopItem.FolderItem && item.id == folderId) {
                item.copy(appPackages = reordered)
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
                        showClockHeader = state.settings.showClockHeader,
                        gridCols = state.settings.gridColumns,
                        gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
        )
        persistAndEmit(updated, state.dockPackages, "Moved to Page ${targetPage + 1}")
    }

    fun batchMoveItemsToPage(itemIds: Set<String>, targetPage: Int) {
        if (itemIds.isEmpty()) return
        val state = _uiState.value
        val updated = GridPacker.batchMoveItemsToPage(
            items = state.items,
            itemIds = itemIds,
            targetPage = targetPage,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
        )
        val movedCount = state.items.count { it.id in itemIds }
        persistAndEmit(updated, state.dockPackages, "Moved $movedCount item${if (movedCount == 1) "" else "s"} to Page ${targetPage + 1}")
    }

    fun batchCreateFolderFromItems(
        itemIds: Set<String>,
        name: String,
        isLarge: Boolean,
        preferredPage: Int
    ) {
        val state = _uiState.value
        val packages = state.items
            .filter { it.id in itemIds }
            .filterIsInstance<DesktopItem.AppShortcut>()
            .map { it.packageName }
            .distinct()
        if (packages.isEmpty()) {
            _uiState.update { it.copy(statusToast = "Select at least 1 app icon to create a folder") }
            return
        }
        val updated = GridPacker.createFolderAtPage(
            items = state.items,
            name = name,
            appPackages = packages,
            isLarge = isLarge,
            preferredPage = preferredPage,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
        )
        persistAndEmit(
            items = updated,
            dockPackages = state.dockPackages,
            toast = "Created \"$name\" (${packages.size} apps)"
        )
    }

    fun batchRemoveItemsFromHome(itemIds: Set<String>) {
        if (itemIds.isEmpty()) return
        val state = _uiState.value
        val drawerEnabled = state.settings.appDrawerEnabled
        val removedShortcuts = state.items
            .filterIsInstance<DesktopItem.PinnedShortcut>()
            .filter { it.id in itemIds }
        val updated = state.items.filterNot { item ->
            item.id in itemIds && (
                item is DesktopItem.PinnedShortcut ||
                    (drawerEnabled && item is DesktopItem.AppShortcut)
                )
        }
        val removedCount = state.items.size - updated.size
        if (removedCount <= 0) {
            _uiState.update { it.copy(statusToast = "Enable App Drawer in Settings to remove apps from Home") }
            return
        }
        if (removedShortcuts.isNotEmpty()) {
            val affectedPkgs = removedShortcuts.map { it.packageName }.toSet()
            viewModelScope.launch(Dispatchers.IO) {
                affectedPkgs.forEach { pkg ->
                    val remaining = updated.filterIsInstance<DesktopItem.PinnedShortcut>()
                        .filter { it.packageName == pkg }
                        .map { it.shortcutId }
                    repository.syncPinnedShortcutsForPackage(pkg, remaining)
                }
            }
        }
        persistAndEmit(updated, state.dockPackages, "Removed $removedCount item${if (removedCount == 1) "" else "s"} from Home")
    }

    fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        val oldState = _uiState.value
        val newSettings = transform(oldState.settings)
        persistSettingsAsync(newSettings)

        val iconVisualChanged = oldState.settings.iconShape != newSettings.iconShape ||
            oldState.settings.iconPackPackage != newSettings.iconPackPackage ||
            oldState.settings.themedIconsEnabled != newSettings.themedIconsEnabled

        val needsReconcile = oldState.settings.showClockHeader != newSettings.showClockHeader ||
            oldState.settings.appDrawerEnabled != newSettings.appDrawerEnabled ||
            oldState.settings.hiddenApps != newSettings.hiddenApps ||
            oldState.settings.gridColumns != newSettings.gridColumns ||
            oldState.settings.gridRows != newSettings.gridRows

        if (needsReconcile) {
            val visibleApps = oldState.installedApps.filterNot { it.packageName in newSettings.hiddenApps }
            val currentLayout = PersistedLayout(oldState.items, oldState.dockPackages, oldState.pageCount)
            val reconciled = GridPacker.reconcileWithInstalledApps(
                layout = currentLayout,
                installedApps = visibleApps,
                showClockHeader = newSettings.showClockHeader,
                appDrawerEnabled = newSettings.appDrawerEnabled,
                gridCols = newSettings.gridColumns,
                gridRows = newSettings.gridRows
            )
            persistLayoutAsync(reconciled)
            val updatedT9 = if (oldState.isT9SearchOpen && oldState.settings.hiddenApps != newSettings.hiddenApps) {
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

        if (oldState.settings.appDrawerEnabled != newSettings.appDrawerEnabled) {
            if (newSettings.appDrawerEnabled) {
                viewModelScope.launch(Dispatchers.IO) {
                    val savedCounts = storage.loadLaunchCounts()
                    launchCounts.clear()
                    launchCounts.putAll(savedCounts)
                    val cur = _uiState.value
                    val freq = computeFrequentPackages(cur.appMap.keys, cur.settings.hiddenApps)
                    _uiState.update { it.copy(frequentPackages = freq) }
                }
            } else {
                launchCounts.clear()
                _uiState.update { it.copy(frequentPackages = emptyList()) }
            }
        }

        if (iconVisualChanged) {
            reloadIconsForVisualConfigChange(newSettings)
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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

    fun renameApp(packageName: String, newLabel: String?) {
        val curState = _uiState.value
        val cleaned = newLabel?.trim().orEmpty()
        val defaultLabel = rawInstalledApps.firstOrNull { it.packageName == packageName }?.label
        val nextLabels = curState.settings.customAppLabels.toMutableMap()
        val isReset = cleaned.isBlank() || (defaultLabel != null && cleaned == defaultLabel)
        if (isReset) {
            nextLabels.remove(packageName)
        } else {
            nextLabels[packageName] = cleaned
        }
        val newSettings = curState.settings.copy(customAppLabels = nextLabels)
        persistSettingsAsync(newSettings)
        val baseApps = rawInstalledApps.ifEmpty { curState.installedApps }
        val updatedApps = applyCustomLabels(baseApps, nextLabels)
        val updatedMap = updatedApps.associateBy { it.packageName }
        val visibleApps = updatedApps.filterNot { it.packageName in newSettings.hiddenApps }
        _uiState.update { cur ->
            cur.copy(
                settings = newSettings,
                installedApps = updatedApps,
                appMap = updatedMap,
                t9Index = if (cur.isT9SearchOpen) T9AppIndex.build(visibleApps) else cur.t9Index,
                statusToast = if (isReset) "App name restored" else "Renamed to \"$cleaned\""
            )
        }
    }

    private fun applyCustomLabels(
        rawApps: List<AppEntry>,
        customLabels: Map<String, String>
    ): List<AppEntry> {
        if (customLabels.isEmpty()) return rawApps
        return rawApps.map { app ->
            val custom = customLabels[app.packageName]?.trim()
            if (!custom.isNullOrBlank()) app.copy(label = custom) else app
        }.sortedBy { it.label.lowercase() }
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
        val baseApps = rawInstalledApps.ifEmpty { state.installedApps }
        val updatedApps = applyCustomLabels(baseApps, settings.customAppLabels)
        val updatedMap = updatedApps.associateBy { it.packageName }
        val visibleApps = updatedApps.filterNot { it.packageName in settings.hiddenApps }
        val reconciled = GridPacker.reconcileWithInstalledApps(
            layout = layout,
            installedApps = visibleApps,
            showClockHeader = settings.showClockHeader,
            appDrawerEnabled = settings.appDrawerEnabled,
            gridCols = settings.gridColumns,
            gridRows = settings.gridRows
        )
        persistLayoutAsync(reconciled)
        _uiState.update {
            it.copy(
                settings = settings,
                installedApps = updatedApps,
                appMap = updatedMap,
                t9Index = if (it.isT9SearchOpen) T9AppIndex.build(visibleApps) else T9AppIndex.EMPTY,
                items = reconciled.items,
                dockPackages = reconciled.dockPackages,
                pageCount = reconciled.pageCount,
                statusToast = "Backup restored successfully"
            )
        }
        reloadIconsForVisualConfigChange(settings)
        return true
    }

    fun resetLayoutToDefault() {
        val state = _uiState.value
        val visibleApps = state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
        val defaultDock = repository.pickDefaultDockApps(visibleApps)
        val fresh = GridPacker.packInitialApps(
            apps = visibleApps,
            dockPackages = defaultDock,
            showClockHeader = state.settings.showClockHeader,
            gridCols = state.settings.gridColumns,
            gridRows = state.settings.gridRows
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
    fun openNotificationListenerSettings() = FreeformLauncher.openNotificationListenerSettings(appContext)
    fun openDefaultHomeSettings() = FreeformLauncher.openDefaultHomeSettings(appContext)
    fun openDeveloperOptions() = FreeformLauncher.openDeveloperOptions(appContext)
    fun previewTapDotOnScreen() {
        storage.triggerPreviewTapDot()
        _uiState.update {
            it.copy(statusToast = "Tap dot shown at ${(it.settings.fallbackTapXPercent * 100).toInt()}%, ${(it.settings.fallbackTapYPercent * 100).toInt()}%")
        }
    }

    private fun persistLayoutAsync(layout: PersistedLayout) {
        storage.saveLayoutDebounced(layout)
    }

    private fun persistSettingsAsync(settings: LauncherSettings) {
        storage.saveSettingsDebounced(settings)
    }

    private fun persistAndEmit(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        toast: String?
    ) {
        if (_uiState.value.isLoading) {
            MyBugLog.w("VM") { "Blocked persistAndEmit while initial layout is still loading" }
            return
        }
        // Auto-dissolve empty folders cleanly (matches Pixel / One UI / Realme UI)
        val cleanedItems = items.filterNot { it is DesktopItem.FolderItem && it.appPackages.isEmpty() }
        val pageCount = GridPacker.computePageCount(cleanedItems)
        val layout = PersistedLayout(cleanedItems, dockPackages, pageCount)
        val pinned = collectPackagesForPages(cleanedItems, dockPackages, (0 until pageCount).toSet())
        repository.setPinnedPackages(pinned)
        persistLayoutAsync(layout)
        _uiState.update { current ->
            val stillHasExpanded = current.expandedFolderId != null &&
                cleanedItems.any { it is DesktopItem.FolderItem && it.id == current.expandedFolderId }
            current.copy(
                items = cleanedItems,
                dockPackages = dockPackages,
                pageCount = pageCount,
                expandedFolderId = if (stillHasExpanded) current.expandedFolderId else null,
                statusToast = toast ?: current.statusToast
            )
        }
    }
}

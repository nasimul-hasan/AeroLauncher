package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Rect as AndroidRect
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppEntry
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.NotificationBadgeMode
import com.example.viewmodel.LauncherUiState
import com.example.viewmodel.PopupShortcutsUiState
import com.example.widgets.WidgetController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal data class FolderMenuTarget(
    val folder: DesktopItem.FolderItem,
    val anchorBounds: Rect? = null
)

internal data class PinnedShortcutMenuTarget(
    val shortcut: DesktopItem.PinnedShortcut,
    val anchorBounds: Rect? = null
)

internal fun Rect?.toAndroidRect(): AndroidRect? = this?.let {
    AndroidRect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
}

internal fun launchWallpaperPicker(context: Context) {
    runCatching {
        val intent = Intent(Intent.ACTION_SET_WALLPAPER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Choose Wallpaper"))
    }
}

/**
 * Isolates transient modal, context-menu, and multi-select state into a dedicated holder
 * so opening/closing dialogs never invalidates [HomeScreen] or its [HorizontalPager].
 */
@Stable
internal class HomeModalState {
    var appMenuTarget by mutableStateOf<AppMenuTarget?>(null)
    var folderMenuTarget by mutableStateOf<FolderMenuTarget?>(null)
    var pinnedShortcutMenuTarget by mutableStateOf<PinnedShortcutMenuTarget?>(null)
    var showDesktopMenu by mutableStateOf(false)
    var showWidgetPicker by mutableStateOf(false)
    var activeResizeWidgetId by mutableStateOf<String?>(null)

    var showCreateFolderDialog by mutableStateOf(false)
    var createFolderPreselectedPkg by mutableStateOf<String?>(null)
    var addToFolderPkg by mutableStateOf<String?>(null)
    var renameFolderTarget by mutableStateOf<DesktopItem.FolderItem?>(null)
    var renameAppTarget by mutableStateOf<AppEntry?>(null)
    var manageFolderTarget by mutableStateOf<DesktopItem.FolderItem?>(null)
    var movePageItemId by mutableStateOf<String?>(null)
    var expandedFolderOriginBounds by mutableStateOf<Rect?>(null)

    var multiSelectMode by mutableStateOf(false)
    var selectedItemIds by mutableStateOf<Set<String>>(emptySet())
    var showBatchMovePageDialog by mutableStateOf(false)
    var showBatchCreateFolderDialog by mutableStateOf(false)

    fun dismissTransientMenusForDrag() {
        appMenuTarget = null
        folderMenuTarget = null
        pinnedShortcutMenuTarget = null
        showDesktopMenu = false
        activeResizeWidgetId = null
    }

    fun clearMultiSelect() {
        multiSelectMode = false
        selectedItemIds = emptySet()
    }
}

@Immutable
internal data class HomeOverlayCallbacks(
    val iconProvider: (String) -> ImageBitmap?,
    val shortcutIconProvider: (String, String) -> ImageBitmap?,
    val onStartDragFolderApp: (PointerId?, DragSourceItem.ExpandedFolderApp, Offset, Offset, Rect) -> Unit,
    val onCloseFolder: () -> Unit,
    val onLaunchApp: (String, AndroidRect?, View?) -> Unit,
    val onRenameFolder: (String, String) -> Unit,
    val onReorderAppInFolder: (String, String, Int) -> Unit,
    val onToggleFolderSize: (String) -> Unit,
    val onUpdateDrawerQuery: (String) -> Unit,
    val onDrawerScrollingChanged: (Boolean) -> Unit,
    val onDrawerSettledOpaqueChange: (Boolean) -> Unit = {},
    val onSettingsSettledOpaqueChange: (Boolean) -> Unit = {},
    val onSetDrawerOpen: (Boolean) -> Unit,
    val onSetT9SearchOpen: (Boolean) -> Unit,
    val onSetSettingsOpen: (Boolean) -> Unit,
    val onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    val onToggleHideApp: (String) -> Unit,
    val onExportBackupJson: () -> String,
    val onImportBackupJson: (String) -> Unit,
    val onOpenOverlaySettings: () -> Unit,
    val onOpenAccessibilitySettings: () -> Unit,
    val onOpenNotificationListenerSettings: () -> Unit,
    val onOpenDefaultHomeSettings: () -> Unit,
    val onOpenDeveloperOptions: () -> Unit,
    val onPreviewTapDot: () -> Unit,
    val onRefreshPermissions: () -> Unit,
    val onResetLayout: () -> Unit
)

@Immutable
internal data class HomeDialogCallbacks(
    val iconProvider: (String) -> ImageBitmap?,
    val shortcutIconProvider: (String, String) -> ImageBitmap?,
    val onScrollToPage: suspend (Int) -> Unit,
    val onLoadShortcutsForApp: (String) -> Unit,
    val onClearPopupShortcuts: () -> Unit,
    val onStartDragShortcut: (PointerId?, AppShortcutItem, Offset, Offset, Rect) -> Unit,
    val onLaunchShortcut: (String, String, AndroidRect?, View?) -> Unit,
    val onPinShortcutToHome: (AppShortcutItem, Int) -> Unit,
    val onRemovePinnedShortcut: (String) -> Unit,
    val onLaunchAppFloating: (String) -> Unit,
    val onOpenAppInfo: (String) -> Unit,
    val onUninstallApp: (String) -> Unit,
    val onCreateFolder: (String, List<String>, Boolean, Int) -> Unit,
    val onAddAppToFolder: (String, String) -> Unit,
    val onAddAppShortcutToHome: (String, Int) -> Unit,
    val onToggleFolderSize: (String) -> Unit,
    val onRenameFolder: (String, String) -> Unit,
    val onUpdateFolderApps: (String, List<String>) -> Unit,
    val onRemoveFolder: (String) -> Unit,
    val onMoveItemToPage: (String, Int) -> Unit,
    val onBatchMoveItemsToPage: (Set<String>, Int) -> Unit,
    val onBatchCreateFolder: (Set<String>, String, Boolean, Int) -> Unit,
    val onToggleHideApp: (String) -> Unit,
    val onRenameApp: (String, String?) -> Unit
)

/**
 * Full-screen launcher overlays split into small focused sub-hosts so ART compiles each
 * composable with minimal memory (<1MB) and zero JIT stall frames.
 */
@Composable
internal fun BoxScope.HomeOverlaysHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    dragState: DragOverlayState,
    rootBoundsProvider: () -> Rect?,
    gridBoundsProvider: () -> Rect?,
    topActionBoundsMap: MutableMap<DragTopAction, Rect>,
    currentPageProvider: () -> Int,
    pageCount: Int,
    activeIconShape: IconShape,
    activeBadgeMode: NotificationBadgeMode,
    activeNotificationCounts: Map<String, Int>,
    activeGridCols: Int,
    activeGridRows: Int,
    activeIconSize: Dp,
    widgetController: WidgetController?,
    context: Context,
    view: View,
    callbacks: HomeOverlayCallbacks
) {
    ExpandedFolderOverlayHost(
        state = state,
        modalState = modalState,
        dragState = dragState,
        rootBoundsProvider = rootBoundsProvider,
        activeIconShape = activeIconShape,
        activeBadgeMode = activeBadgeMode,
        activeNotificationCounts = activeNotificationCounts,
        view = view,
        callbacks = callbacks
    )

    DragTopActionBarHost(
        dragState = dragState,
        appDrawerEnabled = state.settings.appDrawerEnabled,
        topActionBoundsMap = topActionBoundsMap,
        modifier = Modifier.align(Alignment.TopCenter)
    )

    DragFloatingOverlay(
        dragState = dragState,
        rootBounds = rootBoundsProvider(),
        gridBounds = gridBoundsProvider(),
        appMap = state.appMap,
        iconCacheVersion = state.iconCacheVersion,
        iconShape = activeIconShape,
        iconProvider = callbacks.iconProvider,
        shortcutIconProvider = callbacks.shortcutIconProvider,
        showHomeLabels = state.settings.showHomeLabels,
        gridCols = activeGridCols,
        gridRows = activeGridRows,
        iconSize = activeIconSize
    )

    DrawerAndSearchOverlaysHost(
        state = state,
        modalState = modalState,
        activeIconShape = activeIconShape,
        activeBadgeMode = activeBadgeMode,
        activeNotificationCounts = activeNotificationCounts,
        view = view,
        callbacks = callbacks
    )

    SettingsAndWidgetOverlaysHost(
        state = state,
        modalState = modalState,
        widgetController = widgetController,
        context = context,
        callbacks = callbacks
    )

    DesktopOverviewEditHost(
        lockDesktop = state.settings.lockDesktop,
        modalState = modalState,
        currentPageProvider = currentPageProvider,
        pageCount = pageCount,
        context = context,
        onSetSettingsOpen = callbacks.onSetSettingsOpen
    )
}

@Composable
private fun ExpandedFolderOverlayHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    dragState: DragOverlayState,
    rootBoundsProvider: () -> Rect?,
    activeIconShape: IconShape,
    activeBadgeMode: NotificationBadgeMode,
    activeNotificationCounts: Map<String, Int>,
    view: View,
    callbacks: HomeOverlayCallbacks
) {
    val expandedFolder = remember(state.items, state.expandedFolderId) {
        val targetId = state.expandedFolderId ?: return@remember null
        state.items.firstOrNull { it is DesktopItem.FolderItem && it.id == targetId } as? DesktopItem.FolderItem
    } ?: return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val draggingOutside = dragState.activeSource is DragSourceItem.ExpandedFolderApp &&
                    dragState.hasExitedExpandedFolder
                alpha = if (draggingOutside) 0f else 1f
            }
    ) {
        ExpandedFolderOverlay(
            folder = expandedFolder,
            appMap = state.appMap,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            notificationCounts = activeNotificationCounts,
            badgeMode = activeBadgeMode,
            originBounds = modalState.expandedFolderOriginBounds,
            rootBounds = rootBoundsProvider(),
            draggedOutPackage = (dragState.activeSource as? DragSourceItem.ExpandedFolderApp)?.packageName,
            onCardBoundsChanged = { bounds -> dragState.expandedFolderCardBounds = bounds },
            onStartDragFolderApp = if (state.settings.lockDesktop) null else { ptrId, pkg, fingerPos, grabOffset, bounds ->
                callbacks.onStartDragFolderApp(
                    ptrId,
                    DragSourceItem.ExpandedFolderApp(expandedFolder.id, pkg),
                    fingerPos,
                    grabOffset,
                    bounds
                )
            },
            onDismiss = callbacks.onCloseFolder,
            onLaunchApp = { pkg, bounds -> callbacks.onLaunchApp(pkg, bounds.toAndroidRect(), view) },
            onLongPressApp = { pkg, bounds ->
                modalState.appMenuTarget = AppMenuTarget(
                    packageName = pkg,
                    itemId = null,
                    isInDock = pkg in state.dockPackages,
                    anchorBounds = bounds
                )
            },
            onRenameClick = { modalState.renameFolderTarget = expandedFolder },
            onRenameInline = { newName -> callbacks.onRenameFolder(expandedFolder.id, newName) },
            onReorderApp = { pkg, delta -> callbacks.onReorderAppInFolder(expandedFolder.id, pkg, delta) },
            onManageAppsClick = { modalState.manageFolderTarget = expandedFolder },
            onToggleLargeClick = { callbacks.onToggleFolderSize(expandedFolder.id) }
        )
    }
}

@Composable
private fun DrawerAndSearchOverlaysHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    activeIconShape: IconShape,
    activeBadgeMode: NotificationBadgeMode,
    activeNotificationCounts: Map<String, Int>,
    view: View,
    callbacks: HomeOverlayCallbacks
) {
    if (state.isDrawerOpen && state.settings.appDrawerEnabled) {
        val drawerApps = remember(state.installedApps, state.settings.hiddenApps) {
            state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
        }
        val frequentApps = remember(state.frequentPackages, state.appMap, state.settings.hiddenApps) {
            state.frequentPackages
                .filterNot { it in state.settings.hiddenApps }
                .mapNotNull { state.appMap[it] }
        }
        val onDismissDrawer = remember(callbacks) { { callbacks.onSetDrawerOpen(false) } }
        val onLaunchDrawerApp = remember(callbacks, view) {
            { pkg: String, bounds: Rect? -> callbacks.onLaunchApp(pkg, bounds.toAndroidRect(), view) }
        }
        val onLongPressDrawerApp = remember(modalState, state.dockPackages) {
            { app: AppEntry, bounds: Rect? ->
                modalState.appMenuTarget = AppMenuTarget(
                    packageName = app.packageName,
                    itemId = null,
                    isInDock = app.packageName in state.dockPackages,
                    anchorBounds = bounds
                )
            }
        }
        val onOpenT9FromDrawer = remember(callbacks) {
            {
                callbacks.onSetDrawerOpen(false)
                callbacks.onSetT9SearchOpen(true)
            }
        }
        AppDrawerOverlay(
            apps = drawerApps,
            frequentApps = frequentApps,
            query = state.drawerQuery,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            notificationCounts = activeNotificationCounts,
            badgeMode = activeBadgeMode,
            onQueryChange = callbacks.onUpdateDrawerQuery,
            onDrawerScrollingChanged = callbacks.onDrawerScrollingChanged,
            onSettledOpaqueChange = callbacks.onDrawerSettledOpaqueChange,
            onDismiss = onDismissDrawer,
            onLaunchApp = onLaunchDrawerApp,
            onLongPressApp = onLongPressDrawerApp,
            onOpenT9Search = onOpenT9FromDrawer
        )
    }

    if (state.isT9SearchOpen) {
        val visibleApps = remember(state.installedApps, state.settings.hiddenApps) {
            state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
        }
        T9SearchOverlay(
            t9Index = state.t9Index,
            fallbackApps = visibleApps,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            onDismiss = { callbacks.onSetT9SearchOpen(false) },
            onLaunchApp = { pkg, bounds ->
                callbacks.onSetT9SearchOpen(false)
                callbacks.onLaunchApp(pkg, bounds.toAndroidRect(), view)
            },
            onLongPressApp = { app, bounds ->
                modalState.appMenuTarget = AppMenuTarget(
                    packageName = app.packageName,
                    itemId = null,
                    isInDock = app.packageName in state.dockPackages,
                    anchorBounds = bounds
                )
            }
        )
    }
}

@Composable
private fun SettingsAndWidgetOverlaysHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    widgetController: WidgetController?,
    context: Context,
    callbacks: HomeOverlayCallbacks
) {
    if (modalState.showWidgetPicker && widgetController != null) {
        WidgetPickerSheet(
            controller = widgetController,
            iconProvider = callbacks.iconProvider,
            onPick = { info ->
                modalState.showWidgetPicker = false
                widgetController.request(info)
            },
            onDismiss = { modalState.showWidgetPicker = false }
        )
    }

    if (state.isSettingsOpen) {
        LauncherSettingsOverlay(
            settings = state.settings,
            permissionStatus = state.permissionStatus,
            allApps = state.installedApps,
            installedIconPacks = state.installedIconPacks,
            iconProvider = callbacks.iconProvider,
            onSettledOpaqueChange = callbacks.onSettingsSettledOpaqueChange,
            onDismiss = { callbacks.onSetSettingsOpen(false) },
            onUpdateSettings = callbacks.onUpdateSettings,
            onToggleHideApp = callbacks.onToggleHideApp,
            onOpenWidgets = { modalState.showWidgetPicker = true },
            onChangeWallpaper = { launchWallpaperPicker(context) },
            onExportBackupJson = callbacks.onExportBackupJson,
            onImportBackupJson = callbacks.onImportBackupJson,
            onOpenOverlaySettings = callbacks.onOpenOverlaySettings,
            onOpenAccessibilitySettings = callbacks.onOpenAccessibilitySettings,
            onOpenNotificationListenerSettings = callbacks.onOpenNotificationListenerSettings,
            onOpenDefaultHomeSettings = callbacks.onOpenDefaultHomeSettings,
            onOpenDeveloperOptions = callbacks.onOpenDeveloperOptions,
            onPreviewTapDot = callbacks.onPreviewTapDot,
            onRefreshPermissions = callbacks.onRefreshPermissions,
            onCreateFolder = {
                callbacks.onSetSettingsOpen(false)
                modalState.createFolderPreselectedPkg = null
                modalState.showCreateFolderDialog = true
            },
            onResetLayout = callbacks.onResetLayout
        )
    }
}

@Composable
private fun DesktopOverviewEditHost(
    lockDesktop: Boolean,
    modalState: HomeModalState,
    currentPageProvider: () -> Int,
    pageCount: Int,
    context: Context,
    onSetSettingsOpen: (Boolean) -> Unit
) {
    if (!modalState.showDesktopMenu) return
    HomeOverviewEditOverlay(
        currentPage = currentPageProvider(),
        pageCount = pageCount,
        onDone = { modalState.showDesktopMenu = false },
        onEnterMultiSelect = if (lockDesktop) null else {
            {
                modalState.showDesktopMenu = false
                modalState.selectedItemIds = emptySet()
                modalState.multiSelectMode = true
            }
        },
        onOpenWidgets = {
            modalState.showDesktopMenu = false
            modalState.showWidgetPicker = true
        },
        onCreateFolder = {
            modalState.showDesktopMenu = false
            modalState.createFolderPreselectedPkg = null
            modalState.showCreateFolderDialog = true
        },
        onChangeWallpaper = {
            modalState.showDesktopMenu = false
            launchWallpaperPicker(context)
        },
        onOpenSettings = {
            modalState.showDesktopMenu = false
            onSetSettingsOpen(true)
        },
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * Context menus and modal dialogs split into tiny sub-hosts so ART compiles cleanly
 * and popup shortcut state updates NEVER recompose the Home desktop.
 */
@Composable
internal fun HomeDialogsHost(
    state: LauncherUiState,
    popupShortcutsFlow: StateFlow<PopupShortcutsUiState>,
    modalState: HomeModalState,
    rootBoundsProvider: () -> Rect?,
    currentPageProvider: () -> Int,
    activeIconShape: IconShape,
    view: View,
    coroutineScope: CoroutineScope,
    callbacks: HomeDialogCallbacks
) {
    AppAndItemContextMenusHost(
        state = state,
        popupShortcutsFlow = popupShortcutsFlow,
        modalState = modalState,
        rootBoundsProvider = rootBoundsProvider,
        currentPageProvider = currentPageProvider,
        activeIconShape = activeIconShape,
        view = view,
        callbacks = callbacks
    )

    FolderManagementDialogsHost(
        state = state,
        modalState = modalState,
        currentPageProvider = currentPageProvider,
        activeIconShape = activeIconShape,
        callbacks = callbacks
    )

    MoveAndBatchDialogsHost(
        pageCount = state.pageCount,
        modalState = modalState,
        currentPageProvider = currentPageProvider,
        coroutineScope = coroutineScope,
        callbacks = callbacks
    )
}

@Composable
private fun AppAndItemContextMenusHost(
    state: LauncherUiState,
    popupShortcutsFlow: StateFlow<PopupShortcutsUiState>,
    modalState: HomeModalState,
    rootBoundsProvider: () -> Rect?,
    currentPageProvider: () -> Int,
    activeIconShape: IconShape,
    view: View,
    callbacks: HomeDialogCallbacks
) {
    LaunchedEffect(modalState.appMenuTarget?.packageName) {
        val pkg = modalState.appMenuTarget?.packageName
        if (pkg != null) {
            callbacks.onLoadShortcutsForApp(pkg)
        } else {
            callbacks.onClearPopupShortcuts()
        }
    }

    modalState.appMenuTarget?.let { target ->
        val app = state.appMap[target.packageName]
        if (app != null) {
            AppContextMenuDialogHost(
                app = app,
                target = target,
                state = state,
                popupShortcutsFlow = popupShortcutsFlow,
                modalState = modalState,
                rootBoundsProvider = rootBoundsProvider,
                currentPageProvider = currentPageProvider,
                activeIconShape = activeIconShape,
                view = view,
                callbacks = callbacks
            )
        }
    }

    modalState.pinnedShortcutMenuTarget?.let { target ->
        val pinned = target.shortcut
        PinnedShortcutContextMenuDialog(
            shortcut = pinned,
            anchorBounds = target.anchorBounds,
            rootBounds = rootBoundsProvider(),
            onDismiss = { modalState.pinnedShortcutMenuTarget = null },
            onOpen = {
                val anchor = target.anchorBounds.toAndroidRect()
                modalState.pinnedShortcutMenuTarget = null
                callbacks.onLaunchShortcut(pinned.packageName, pinned.shortcutId, anchor, view)
            },
            onMovePage = {
                modalState.pinnedShortcutMenuTarget = null
                modalState.movePageItemId = pinned.id
            },
            onRemove = {
                modalState.pinnedShortcutMenuTarget = null
                callbacks.onRemovePinnedShortcut(pinned.id)
            }
        )
    }

    modalState.folderMenuTarget?.let { target ->
        val folder = target.folder
        FolderContextMenuDialog(
            folder = folder,
            anchorBounds = target.anchorBounds,
            rootBounds = rootBoundsProvider(),
            onDismiss = { modalState.folderMenuTarget = null },
            onToggleSize = {
                modalState.folderMenuTarget = null
                callbacks.onToggleFolderSize(folder.id)
            },
            onRename = {
                modalState.folderMenuTarget = null
                modalState.renameFolderTarget = folder
            },
            onManageApps = {
                modalState.folderMenuTarget = null
                modalState.manageFolderTarget = folder
            },
            onMovePage = {
                modalState.folderMenuTarget = null
                modalState.movePageItemId = folder.id
            },
            onRemoveFolder = {
                modalState.folderMenuTarget = null
                callbacks.onRemoveFolder(folder.id)
            }
        )
    }
}

@Composable
private fun AppContextMenuDialogHost(
    app: AppEntry,
    target: AppMenuTarget,
    state: LauncherUiState,
    popupShortcutsFlow: StateFlow<PopupShortcutsUiState>,
    modalState: HomeModalState,
    rootBoundsProvider: () -> Rect?,
    currentPageProvider: () -> Int,
    activeIconShape: IconShape,
    view: View,
    callbacks: HomeDialogCallbacks
) {
    // Only collects popup shortcuts while the anchored popup is actually open!
    val popupShortcuts by popupShortcutsFlow.collectAsStateWithLifecycle()
    AppContextMenuDialog(
        app = app,
        anchorBounds = target.anchorBounds,
        rootBounds = rootBoundsProvider(),
        appIconProvider = callbacks.iconProvider,
        iconShape = activeIconShape,
        iconCacheVersion = state.iconCacheVersion,
        shortcuts = popupShortcuts.shortcuts,
        shortcutIconVersion = popupShortcuts.shortcutIconVersion,
        shortcutIconProvider = callbacks.shortcutIconProvider,
        isHidden = app.packageName in state.settings.hiddenApps,
        canMovePage = target.itemId != null,
        showAddToHome = state.settings.appDrawerEnabled && target.itemId == null && !target.isInDock,
        onDismiss = { modalState.appMenuTarget = null },
        onLaunchShortcut = { shortcut ->
            val anchor = target.anchorBounds.toAndroidRect()
            modalState.appMenuTarget = null
            callbacks.onLaunchShortcut(shortcut.packageName, shortcut.shortcutId, anchor, view)
        },
        onPinShortcutToHome = { shortcut ->
            modalState.appMenuTarget = null
            callbacks.onPinShortcutToHome(shortcut, currentPageProvider())
        },
        onStartDragShortcut = if (state.settings.lockDesktop || state.isDrawerOpen || state.isT9SearchOpen) {
            null
        } else { ptrId, shortcut, rootPos, grabOffset, bounds ->
            callbacks.onStartDragShortcut(ptrId, shortcut, rootPos, grabOffset, bounds)
        },
        onLaunchFloating = {
            modalState.appMenuTarget = null
            callbacks.onLaunchAppFloating(app.packageName)
        },
        onAppInfo = {
            modalState.appMenuTarget = null
            callbacks.onOpenAppInfo(app.packageName)
        },
        onEditApp = {
            modalState.appMenuTarget = null
            modalState.renameAppTarget = app
        },
        onAddToFolder = {
            modalState.appMenuTarget = null
            modalState.addToFolderPkg = app.packageName
        },
        onMovePage = {
            val id = target.itemId
            modalState.appMenuTarget = null
            if (id != null) modalState.movePageItemId = id
        },
        onAddToHome = {
            modalState.appMenuTarget = null
            callbacks.onAddAppShortcutToHome(app.packageName, currentPageProvider())
        },
        onToggleHideApp = {
            modalState.appMenuTarget = null
            callbacks.onToggleHideApp(app.packageName)
        },
        onUninstall = {
            modalState.appMenuTarget = null
            callbacks.onUninstallApp(app.packageName)
        }
    )
}

@Composable
private fun FolderManagementDialogsHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    currentPageProvider: () -> Int,
    activeIconShape: IconShape,
    callbacks: HomeDialogCallbacks
) {
    modalState.addToFolderPkg?.let { pkg ->
        val folders = state.items.filterIsInstance<DesktopItem.FolderItem>()
        PickOrCreateFolderDialog(
            appLabel = state.appMap[pkg]?.label ?: pkg,
            existingFolders = folders,
            onDismiss = { modalState.addToFolderPkg = null },
            onPickFolder = { folderId ->
                modalState.addToFolderPkg = null
                callbacks.onAddAppToFolder(pkg, folderId)
            },
            onCreateNewFolder = {
                modalState.addToFolderPkg = null
                modalState.createFolderPreselectedPkg = pkg
                modalState.showCreateFolderDialog = true
            }
        )
    }

    if (modalState.showCreateFolderDialog) {
        CreateFolderDialog(
            installedApps = state.installedApps,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            preselectedPackages = listOfNotNull(modalState.createFolderPreselectedPkg),
            onDismiss = { modalState.showCreateFolderDialog = false },
            onConfirm = { name, selected, isLarge ->
                modalState.showCreateFolderDialog = false
                callbacks.onCreateFolder(name, selected, isLarge, currentPageProvider())
            }
        )
    }

    modalState.renameFolderTarget?.let { folder ->
        RenameFolderDialog(
            currentName = folder.name,
            onDismiss = { modalState.renameFolderTarget = null },
            onConfirm = { newName ->
                modalState.renameFolderTarget = null
                callbacks.onRenameFolder(folder.id, newName)
            }
        )
    }

    modalState.renameAppTarget?.let { app ->
        RenameAppDialog(
            currentName = app.label,
            hasCustomLabel = app.packageName in state.settings.customAppLabels,
            onDismiss = { modalState.renameAppTarget = null },
            onConfirm = { newName ->
                modalState.renameAppTarget = null
                callbacks.onRenameApp(app.packageName, newName)
            },
            onResetDefault = {
                modalState.renameAppTarget = null
                callbacks.onRenameApp(app.packageName, null)
            }
        )
    }

    modalState.manageFolderTarget?.let { folder ->
        ManageFolderAppsDialog(
            folderName = folder.name,
            installedApps = state.installedApps,
            initialSelected = folder.appPackages,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            onDismiss = { modalState.manageFolderTarget = null },
            onConfirm = { selected ->
                modalState.manageFolderTarget = null
                callbacks.onUpdateFolderApps(folder.id, selected)
            }
        )
    }
}

@Composable
private fun MoveAndBatchDialogsHost(
    pageCount: Int,
    modalState: HomeModalState,
    currentPageProvider: () -> Int,
    coroutineScope: CoroutineScope,
    callbacks: HomeDialogCallbacks
) {
    modalState.movePageItemId?.let { itemId ->
        MoveToPageDialog(
            pageCount = pageCount.coerceAtLeast(1),
            onDismiss = { modalState.movePageItemId = null },
            onSelectPage = { targetPage ->
                modalState.movePageItemId = null
                callbacks.onMoveItemToPage(itemId, targetPage)
                coroutineScope.launch {
                    delay(60L)
                    callbacks.onScrollToPage(targetPage)
                }
            }
        )
    }

    if (modalState.showBatchMovePageDialog) {
        MoveToPageDialog(
            pageCount = pageCount.coerceAtLeast(1),
            onDismiss = { modalState.showBatchMovePageDialog = false },
            onSelectPage = { targetPage ->
                modalState.showBatchMovePageDialog = false
                callbacks.onBatchMoveItemsToPage(modalState.selectedItemIds, targetPage)
                modalState.clearMultiSelect()
                coroutineScope.launch {
                    delay(60L)
                    callbacks.onScrollToPage(targetPage)
                }
            }
        )
    }

    if (modalState.showBatchCreateFolderDialog) {
        RenameFolderDialog(
            currentName = "Folder",
            onDismiss = { modalState.showBatchCreateFolderDialog = false },
            onConfirm = { folderName ->
                modalState.showBatchCreateFolderDialog = false
                callbacks.onBatchCreateFolder(modalState.selectedItemIds, folderName, false, currentPageProvider())
                modalState.clearMultiSelect()
            }
        )
    }
}

@Composable
private fun DragTopActionBarHost(
    dragState: DragOverlayState,
    appDrawerEnabled: Boolean,
    topActionBoundsMap: MutableMap<DragTopAction, Rect>,
    modifier: Modifier = Modifier
) {
    val activeTopBarSource = dragState.activeSource ?: return
    if (!dragState.hasExitedExpandedFolder) return
    // Defer top bar by 1 frame so Frame 0 of drag-start ONLY lifts the lightweight DragFloatingOverlay
    // instead of simultaneously unmounting AppContextMenu + mounting DragFloatingOverlay + DragTopActionBar!
    var barReady by remember(activeTopBarSource) { mutableStateOf(false) }
    LaunchedEffect(activeTopBarSource) {
        withFrameNanos { }
        barReady = true
    }
    if (!barReady) return
    val hoveredTopAction by remember {
        derivedStateOf { (dragState.hoverTarget as? DragHoverTarget.TopAction)?.action }
    }
    DragTopActionBar(
        source = activeTopBarSource,
        appDrawerEnabled = appDrawerEnabled,
        hoveredAction = hoveredTopAction,
        onActionBoundsChanged = { action, bounds ->
            topActionBoundsMap[action] = bounds
        },
        modifier = modifier
    )
}

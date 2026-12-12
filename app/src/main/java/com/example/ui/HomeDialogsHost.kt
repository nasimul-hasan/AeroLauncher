package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Rect as AndroidRect
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.unit.Dp
import com.example.data.AppEntry
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.NotificationBadgeMode
import com.example.viewmodel.LauncherUiState
import com.example.widgets.WidgetController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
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

/**
 * Full-screen launcher overlays extracted out of [HomeScreen] so [HomeScreen] stays well below
 * Android ART's 16,384 DEX instruction JIT/AOT compiler threshold and recomposition stays scoped.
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
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    widgetController: WidgetController?,
    context: Context,
    view: View,
    onStartDragFolderApp: (PointerId?, DragSourceItem.ExpandedFolderApp, Offset, Offset, Rect) -> Unit,
    onCloseFolder: () -> Unit,
    onLaunchApp: (String, AndroidRect?, View?) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onReorderAppInFolder: (String, String, Int) -> Unit,
    onToggleFolderSize: (String) -> Unit,
    onUpdateDrawerQuery: (String) -> Unit,
    onSetDrawerOpen: (Boolean) -> Unit,
    onSetT9SearchOpen: (Boolean) -> Unit,
    onSetSettingsOpen: (Boolean) -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onToggleHideApp: (String) -> Unit,
    onExportBackupJson: () -> String,
    onImportBackupJson: (String) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onResetLayout: () -> Unit
) {
    // Expanded Folder Overlay (origin-anchored zoom morph; stays mounted invisibly
    // if user drags an app outside its boundary while root Box tracks pointer until drop!)
    val expandedFolder = remember(state.items, state.expandedFolderId) {
        val targetId = state.expandedFolderId ?: return@remember null
        state.items.firstOrNull { it is DesktopItem.FolderItem && it.id == targetId } as? DesktopItem.FolderItem
    }
    if (expandedFolder != null) {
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
                iconProvider = iconProvider,
                iconCacheVersion = state.iconCacheVersion,
                iconShape = activeIconShape,
                notificationCounts = activeNotificationCounts,
                badgeMode = activeBadgeMode,
                originBounds = modalState.expandedFolderOriginBounds,
                rootBounds = rootBoundsProvider(),
                draggedOutPackage = (dragState.activeSource as? DragSourceItem.ExpandedFolderApp)?.packageName,
                onCardBoundsChanged = { bounds -> dragState.expandedFolderCardBounds = bounds },
                onStartDragFolderApp = if (state.settings.lockDesktop) null else { ptrId, pkg, fingerPos, grabOffset, bounds ->
                    onStartDragFolderApp(
                        ptrId,
                        DragSourceItem.ExpandedFolderApp(expandedFolder.id, pkg),
                        fingerPos,
                        grabOffset,
                        bounds
                    )
                },
                onDismiss = onCloseFolder,
                onLaunchApp = { pkg, bounds -> onLaunchApp(pkg, bounds.toAndroidRect(), view) },
                onLongPressApp = { pkg, bounds ->
                    modalState.appMenuTarget = AppMenuTarget(
                        packageName = pkg,
                        itemId = null,
                        isInDock = pkg in state.dockPackages,
                        anchorBounds = bounds
                    )
                },
                onRenameClick = { modalState.renameFolderTarget = expandedFolder },
                onRenameInline = { newName -> onRenameFolder(expandedFolder.id, newName) },
                onReorderApp = { pkg, delta -> onReorderAppInFolder(expandedFolder.id, pkg, delta) },
                onManageAppsClick = { modalState.manageFolderTarget = expandedFolder },
                onToggleLargeClick = { onToggleFolderSize(expandedFolder.id) }
            )
        }
    }

    // Pixel / Realme UI / Nova style Top Drag-to-Action Pill Bar (isolated so drag start never recomposes HomeOverlaysHost)
    DragTopActionBarHost(
        dragState = dragState,
        appDrawerEnabled = state.settings.appDrawerEnabled,
        topActionBoundsMap = topActionBoundsMap,
        modifier = Modifier.align(Alignment.TopCenter)
    )

    // Top-Level 60/120fps Zero-Recomposition Drag Overlay Layer (graphicsLayer translation only!)
    DragFloatingOverlay(
        dragState = dragState,
        rootBounds = rootBoundsProvider(),
        gridBounds = gridBoundsProvider(),
        appMap = state.appMap,
        iconCacheVersion = state.iconCacheVersion,
        iconShape = activeIconShape,
        iconProvider = iconProvider,
        shortcutIconProvider = shortcutIconProvider,
        showHomeLabels = state.settings.showHomeLabels,
        gridCols = activeGridCols,
        gridRows = activeGridRows,
        iconSize = activeIconSize
    )

    // Optional App Drawer Sheet
    if (state.isDrawerOpen && state.settings.appDrawerEnabled) {
        val drawerApps = remember(state.installedApps, state.settings.hiddenApps) {
            state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
        }
        val frequentApps = remember(state.frequentPackages, state.appMap, state.settings.hiddenApps) {
            state.frequentPackages
                .filterNot { it in state.settings.hiddenApps }
                .mapNotNull { state.appMap[it] }
        }
        AppDrawerOverlay(
            apps = drawerApps,
            frequentApps = frequentApps,
            query = state.drawerQuery,
            iconProvider = iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            notificationCounts = activeNotificationCounts,
            badgeMode = activeBadgeMode,
            onQueryChange = onUpdateDrawerQuery,
            onDismiss = { onSetDrawerOpen(false) },
            onLaunchApp = { pkg, bounds -> onLaunchApp(pkg, bounds.toAndroidRect(), view) },
            onLongPressApp = { app, bounds ->
                modalState.appMenuTarget = AppMenuTarget(
                    packageName = app.packageName,
                    itemId = null,
                    isInDock = app.packageName in state.dockPackages,
                    anchorBounds = bounds
                )
            },
            onOpenT9Search = {
                onSetDrawerOpen(false)
                onSetT9SearchOpen(true)
            }
        )
    }

    // Instant T9 App Search Overlay
    if (state.isT9SearchOpen) {
        T9SearchOverlay(
            t9Index = state.t9Index,
            iconProvider = iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            onDismiss = { onSetT9SearchOpen(false) },
            onLaunchApp = { pkg, bounds ->
                onSetT9SearchOpen(false)
                onLaunchApp(pkg, bounds.toAndroidRect(), view)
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

    // Widget Picker Sheet (reuses AppRepository icon cache!)
    if (modalState.showWidgetPicker && widgetController != null) {
        WidgetPickerSheet(
            controller = widgetController,
            iconProvider = iconProvider,
            onPick = { info ->
                modalState.showWidgetPicker = false
                widgetController.request(info)
            },
            onDismiss = { modalState.showWidgetPicker = false }
        )
    }

    // Launcher Settings Sheet
    if (state.isSettingsOpen) {
        LauncherSettingsOverlay(
            settings = state.settings,
            permissionStatus = state.permissionStatus,
            allApps = state.installedApps,
            installedIconPacks = state.installedIconPacks,
            iconProvider = iconProvider,
            onDismiss = { onSetSettingsOpen(false) },
            onUpdateSettings = onUpdateSettings,
            onToggleHideApp = onToggleHideApp,
            onOpenWidgets = { modalState.showWidgetPicker = true },
            onChangeWallpaper = { launchWallpaperPicker(context) },
            onExportBackupJson = onExportBackupJson,
            onImportBackupJson = onImportBackupJson,
            onOpenOverlaySettings = onOpenOverlaySettings,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
            onOpenDefaultHomeSettings = onOpenDefaultHomeSettings,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onPreviewTapDot = onPreviewTapDot,
            onRefreshPermissions = onRefreshPermissions,
            onCreateFolder = {
                onSetSettingsOpen(false)
                modalState.createFolderPreselectedPkg = null
                modalState.showCreateFolderDialog = true
            },
            onResetLayout = onResetLayout
        )
    }

    // Realme UI / One UI Home Overview Edit Mode (triggered by empty long-press)
    if (modalState.showDesktopMenu) {
        HomeOverviewEditOverlay(
            currentPage = currentPageProvider(),
            pageCount = pageCount,
            onDone = { modalState.showDesktopMenu = false },
            onEnterMultiSelect = if (state.settings.lockDesktop) null else {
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
}

/**
 * Context menus and modal dialogs extracted out of [HomeScreen] so ART compiles every
 * composable cleanly and menu/dialog toggles never recompose the desktop pager.
 */
@Composable
internal fun HomeDialogsHost(
    state: LauncherUiState,
    modalState: HomeModalState,
    rootBoundsProvider: () -> Rect?,
    currentPageProvider: () -> Int,
    activeIconShape: IconShape,
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    view: View,
    coroutineScope: CoroutineScope,
    onScrollToPage: suspend (Int) -> Unit,
    onLoadShortcutsForApp: (String) -> Unit,
    onClearPopupShortcuts: () -> Unit,
    onStartDragShortcut: (PointerId?, AppShortcutItem, Offset, Offset, Rect) -> Unit,
    onLaunchShortcut: (String, String, AndroidRect?, View?) -> Unit,
    onPinShortcutToHome: (AppShortcutItem, Int) -> Unit,
    onRemovePinnedShortcut: (String) -> Unit,
    onLaunchAppFloating: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onCreateFolder: (String, List<String>, Boolean, Int) -> Unit,
    onAddAppToFolder: (String, String) -> Unit,
    onAddAppShortcutToHome: (String, Int) -> Unit,
    onToggleFolderSize: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onUpdateFolderApps: (String, List<String>) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onMoveItemToPage: (String, Int) -> Unit,
    onBatchMoveItemsToPage: (Set<String>, Int) -> Unit,
    onBatchCreateFolder: (Set<String>, String, Boolean, Int) -> Unit,
    onToggleHideApp: (String) -> Unit,
    onRenameApp: (String, String?) -> Unit
) {
    // Load Android App Shortcuts off-thread whenever an App Context Menu opens
    LaunchedEffect(modalState.appMenuTarget?.packageName) {
        val pkg = modalState.appMenuTarget?.packageName
        if (pkg != null) {
            onLoadShortcutsForApp(pkg)
        } else {
            onClearPopupShortcuts()
        }
    }

    // Compact Anchored App Context Menu (opens right above/below the pressed app icon)
    modalState.appMenuTarget?.let { target ->
        val app = state.appMap[target.packageName]
        if (app != null) {
            AppContextMenuDialog(
                app = app,
                anchorBounds = target.anchorBounds,
                rootBounds = rootBoundsProvider(),
                appIconProvider = iconProvider,
                iconShape = activeIconShape,
                iconCacheVersion = state.iconCacheVersion,
                shortcuts = state.activePopupShortcuts,
                shortcutIconProvider = shortcutIconProvider,
                isHidden = app.packageName in state.settings.hiddenApps,
                canMovePage = target.itemId != null,
                showAddToHome = state.settings.appDrawerEnabled && target.itemId == null && !target.isInDock,
                onDismiss = { modalState.appMenuTarget = null },
                onLaunchShortcut = { shortcut ->
                    val anchor = target.anchorBounds.toAndroidRect()
                    modalState.appMenuTarget = null
                    onLaunchShortcut(shortcut.packageName, shortcut.shortcutId, anchor, view)
                },
                onPinShortcutToHome = { shortcut ->
                    modalState.appMenuTarget = null
                    onPinShortcutToHome(shortcut, currentPageProvider())
                },
                onStartDragShortcut = if (state.settings.lockDesktop || state.isDrawerOpen || state.isT9SearchOpen) {
                    null
                } else { ptrId, shortcut, rootPos, grabOffset, bounds ->
                    onStartDragShortcut(ptrId, shortcut, rootPos, grabOffset, bounds)
                },
                onLaunchFloating = {
                    modalState.appMenuTarget = null
                    onLaunchAppFloating(app.packageName)
                },
                onAppInfo = {
                    modalState.appMenuTarget = null
                    onOpenAppInfo(app.packageName)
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
                    onAddAppShortcutToHome(app.packageName, currentPageProvider())
                },
                onToggleHideApp = {
                    modalState.appMenuTarget = null
                    onToggleHideApp(app.packageName)
                },
                onUninstall = {
                    modalState.appMenuTarget = null
                    onUninstallApp(app.packageName)
                }
            )
        }
    }

    // Compact Anchored Pinned Shortcut Context Menu (Web Apps / PWAs / Pinned App Actions)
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
                onLaunchShortcut(pinned.packageName, pinned.shortcutId, anchor, view)
            },
            onMovePage = {
                modalState.pinnedShortcutMenuTarget = null
                modalState.movePageItemId = pinned.id
            },
            onRemove = {
                modalState.pinnedShortcutMenuTarget = null
                onRemovePinnedShortcut(pinned.id)
            }
        )
    }

    // Compact Anchored Folder Context Menu
    modalState.folderMenuTarget?.let { target ->
        val folder = target.folder
        FolderContextMenuDialog(
            folder = folder,
            anchorBounds = target.anchorBounds,
            rootBounds = rootBoundsProvider(),
            onDismiss = { modalState.folderMenuTarget = null },
            onToggleSize = {
                modalState.folderMenuTarget = null
                onToggleFolderSize(folder.id)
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
                onRemoveFolder(folder.id)
            }
        )
    }

    // Add / Move App to Folder Dialog
    modalState.addToFolderPkg?.let { pkg ->
        val folders = state.items.filterIsInstance<DesktopItem.FolderItem>()
        PickOrCreateFolderDialog(
            appLabel = state.appMap[pkg]?.label ?: pkg,
            existingFolders = folders,
            onDismiss = { modalState.addToFolderPkg = null },
            onPickFolder = { folderId ->
                modalState.addToFolderPkg = null
                onAddAppToFolder(pkg, folderId)
            },
            onCreateNewFolder = {
                modalState.addToFolderPkg = null
                modalState.createFolderPreselectedPkg = pkg
                modalState.showCreateFolderDialog = true
            }
        )
    }

    // Create New Folder Dialog
    if (modalState.showCreateFolderDialog) {
        CreateFolderDialog(
            installedApps = state.installedApps,
            iconProvider = iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            preselectedPackages = listOfNotNull(modalState.createFolderPreselectedPkg),
            onDismiss = { modalState.showCreateFolderDialog = false },
            onConfirm = { name, selected, isLarge ->
                modalState.showCreateFolderDialog = false
                onCreateFolder(name, selected, isLarge, currentPageProvider())
            }
        )
    }

    // Rename Folder Dialog
    modalState.renameFolderTarget?.let { folder ->
        RenameFolderDialog(
            currentName = folder.name,
            onDismiss = { modalState.renameFolderTarget = null },
            onConfirm = { newName ->
                modalState.renameFolderTarget = null
                onRenameFolder(folder.id, newName)
            }
        )
    }

    // Rename App Dialog
    modalState.renameAppTarget?.let { app ->
        RenameAppDialog(
            currentName = app.label,
            hasCustomLabel = app.packageName in state.settings.customAppLabels,
            onDismiss = { modalState.renameAppTarget = null },
            onConfirm = { newName ->
                modalState.renameAppTarget = null
                onRenameApp(app.packageName, newName)
            },
            onResetDefault = {
                modalState.renameAppTarget = null
                onRenameApp(app.packageName, null)
            }
        )
    }

    // Manage Folder Apps Multi-Select Dialog
    modalState.manageFolderTarget?.let { folder ->
        ManageFolderAppsDialog(
            folderName = folder.name,
            installedApps = state.installedApps,
            initialSelected = folder.appPackages,
            iconProvider = iconProvider,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            onDismiss = { modalState.manageFolderTarget = null },
            onConfirm = { selected ->
                modalState.manageFolderTarget = null
                onUpdateFolderApps(folder.id, selected)
            }
        )
    }

    // Move Item to Page Picker
    modalState.movePageItemId?.let { itemId ->
        MoveToPageDialog(
            pageCount = state.pageCount.coerceAtLeast(1),
            onDismiss = { modalState.movePageItemId = null },
            onSelectPage = { targetPage ->
                modalState.movePageItemId = null
                onMoveItemToPage(itemId, targetPage)
                coroutineScope.launch {
                    delay(60L)
                    onScrollToPage(targetPage)
                }
            }
        )
    }

    // Multi-Select Batch Move to Page Picker
    if (modalState.showBatchMovePageDialog) {
        MoveToPageDialog(
            pageCount = state.pageCount.coerceAtLeast(1),
            onDismiss = { modalState.showBatchMovePageDialog = false },
            onSelectPage = { targetPage ->
                modalState.showBatchMovePageDialog = false
                onBatchMoveItemsToPage(modalState.selectedItemIds, targetPage)
                modalState.clearMultiSelect()
                coroutineScope.launch {
                    delay(60L)
                    onScrollToPage(targetPage)
                }
            }
        )
    }

    // Multi-Select Batch Create Folder Name Prompt
    if (modalState.showBatchCreateFolderDialog) {
        RenameFolderDialog(
            currentName = "Folder",
            onDismiss = { modalState.showBatchCreateFolderDialog = false },
            onConfirm = { folderName ->
                modalState.showBatchCreateFolderDialog = false
                onBatchCreateFolder(modalState.selectedItemIds, folderName, false, currentPageProvider())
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

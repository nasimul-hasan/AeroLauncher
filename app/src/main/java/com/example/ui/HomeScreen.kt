package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.data.GRID_COLUMNS
import com.example.data.GRID_ROWS
import com.example.data.GridPacker
import com.example.data.LauncherSettings
import com.example.data.MAX_DOCK_APPS
import com.example.data.PAGE_ONE_HEADER_ROWS
import com.example.ui.components.AppIconTile
import com.example.ui.components.ClockDateHeader
import com.example.ui.components.CompactFolderTile
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.components.HOME_TILE_VISUAL_HEIGHT
import com.example.ui.components.LargeFolderCard
import com.example.ui.components.TileDragCallbacks
import com.example.ui.theme.ActivePageDot
import com.example.ui.theme.FolderGlassSurface
import com.example.ui.theme.InactivePageDot
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.LauncherUiState
import com.example.widgets.WidgetController
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class AppMenuTarget(
    val packageName: String,
    val itemId: String? = null,
    val isInDock: Boolean = false
)

private val DRAG_GHOST_COLOR = Color(0x33FFFFFF)

@SuppressLint("WrongConstant")
private fun expandSystemNotificationsPanel(context: Context) {
    runCatching {
        val statusBarService = context.getSystemService("statusbar") ?: return
        val statusBarManager = Class.forName("android.app.StatusBarManager")
        val expand = statusBarManager.getMethod("expandNotificationsPanel")
        expand.isAccessible = true
        expand.invoke(statusBarService)
    }
}

private fun launchWallpaperPicker(context: Context) {
    runCatching {
        val intent = Intent(Intent.ACTION_SET_WALLPAPER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Choose Wallpaper"))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: LauncherUiState,
    iconProvider: (String) -> ImageBitmap?,
    widgetController: WidgetController? = null,
    onLaunchApp: (String) -> Unit,
    onLaunchAppFloating: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onToggleDock: (String) -> Unit,
    onCreateFolder: (name: String, apps: List<String>, isLarge: Boolean, page: Int) -> Unit,
    onAddAppToFolder: (pkg: String, folderId: String) -> Unit,
    onAddAppShortcutToHome: (pkg: String, page: Int) -> Unit,
    onOpenFolder: (String) -> Unit,
    onCloseFolder: () -> Unit,
    onToggleFolderSize: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onUpdateFolderApps: (String, List<String>) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onMoveItemToPage: (String, Int) -> Unit,
    onDropGridItemOnCell: (itemId: String, targetPage: Int, targetCol: Int, targetRow: Int) -> Unit,
    onDropExternalAppOnGrid: (pkg: String, sourceFolderId: String?, isFromDock: Boolean, targetPage: Int, targetCol: Int, targetRow: Int) -> Unit,
    onMergeAppsIntoFolder: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, isFromDock: Boolean, targetShortcutId: String) -> Unit,
    onDropAppIntoFolder: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, isFromDock: Boolean, targetFolderId: String) -> Unit,
    onDropAppOnDock: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, sourceDockIndex: Int?, targetDockSlot: Int, fallbackPage: Int) -> Unit,
    onResizeWidget: (itemId: String, col: Int, row: Int, colSpan: Int, rowSpan: Int) -> Unit = { _, _, _, _, _ -> },
    onRemoveWidget: (itemId: String) -> Unit = {},
    onToggleHideApp: (String) -> Unit = {},
    onExportBackupJson: () -> String = { "" },
    onImportBackupJson: (String) -> Unit = {},
    onSetDrawerOpen: (Boolean) -> Unit,
    onUpdateDrawerQuery: (String) -> Unit,
    onSetSettingsOpen: (Boolean) -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onResetLayout: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onClearToast: () -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Extra blank page becomes available automatically during an active drag session
    var extraDragPages by remember { mutableIntStateOf(0) }
    val pageCount = (state.pageCount.coerceAtLeast(1) + extraDragPages).coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    var appMenuTarget by remember { mutableStateOf<AppMenuTarget?>(null) }
    var folderMenuTarget by remember { mutableStateOf<DesktopItem.FolderItem?>(null) }
    var showDesktopMenu by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var activeResizeWidgetId by remember { mutableStateOf<String?>(null) }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var createFolderPreselectedPkg by remember { mutableStateOf<String?>(null) }
    var addToFolderPkg by remember { mutableStateOf<String?>(null) }
    var renameFolderTarget by remember { mutableStateOf<DesktopItem.FolderItem?>(null) }
    var manageFolderTarget by remember { mutableStateOf<DesktopItem.FolderItem?>(null) }
    var movePageItemId by remember { mutableStateOf<String?>(null) }

    // -------------------------------------------------------------------------
    // High-FPS Drag-and-Drop Overlay State (60/120fps)
    // -------------------------------------------------------------------------
    var activeDragSource by remember { mutableStateOf<DragSourceItem?>(null) }
    var isTileLongPressed by remember { mutableStateOf(false) }
    var dragFingerX by remember { mutableFloatStateOf(0f) }
    var dragFingerY by remember { mutableFloatStateOf(0f) }
    var dragGrabOffsetX by remember { mutableFloatStateOf(0f) }
    var dragGrabOffsetY by remember { mutableFloatStateOf(0f) }
    var dragTileWidthPx by remember { mutableFloatStateOf(160f) }
    var dragTileHeightPx by remember { mutableFloatStateOf(180f) }
    var dragHoverTarget by remember { mutableStateOf<DragHoverTarget?>(null) }
    var hasExitedExpandedFolder by remember { mutableStateOf(true) }

    var hoveringAppShortcutId by remember { mutableStateOf<String?>(null) }
    var mergeRingReady by remember { mutableStateOf(false) }

    var rootBounds by remember { mutableStateOf<Rect?>(null) }
    var gridBounds by remember { mutableStateOf<Rect?>(null) }
    var dockBounds by remember { mutableStateOf<Rect?>(null) }

    // 350ms hover timer for Drag-to-Create Folder ring preview
    LaunchedEffect(hoveringAppShortcutId) {
        mergeRingReady = false
        val targetId = hoveringAppShortcutId ?: return@LaunchedEffect
        delay(350L)
        if (hoveringAppShortcutId == targetId) {
            mergeRingReady = true
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val currentTarget = dragHoverTarget
            if (currentTarget is DragHoverTarget.MergeWithApp &&
                currentTarget.targetShortcut.id == targetId
            ) {
                dragHoverTarget = currentTarget.copy(isReadyToMerge = true)
            }
        }
    }

    fun evaluateHoverTarget(fingerPos: Offset) {
        val source = activeDragSource ?: return
        if (!hasExitedExpandedFolder) {
            dragHoverTarget = null
            hoveringAppShortcutId = null
            return
        }

        val dBounds = dockBounds
        val gBounds = gridBounds
        val currentPage = pagerState.currentPage

        // 1. Check 5-slot Dock Bar (only 1x1 apps can enter the Dock)
        if (source.packageNameOrNull != null && dBounds != null &&
            fingerPos.y >= dBounds.top - 12f && fingerPos.y <= dBounds.bottom + 24f &&
            dBounds.width > 0f
        ) {
            val relX = (fingerPos.x - dBounds.left).coerceIn(0f, dBounds.width - 1f)
            val slot = ((relX / dBounds.width) * GRID_COLUMNS).toInt().coerceIn(0, GRID_COLUMNS - 1)
            hoveringAppShortcutId = null
            dragHoverTarget = DragHoverTarget.DockSlot(slotIndex = slot)
            return
        }

        // 2. Check 5x6 Home Grid
        if (gBounds != null && gBounds.width > 0f && gBounds.height > 0f) {
            val cellW = gBounds.width / GRID_COLUMNS
            val cellH = gBounds.height / GRID_ROWS
            val relX = (fingerPos.x - gBounds.left).coerceIn(0f, gBounds.width - 1f)
            val relY = (fingerPos.y - gBounds.top).coerceIn(0f, gBounds.height - 1f)

            val rawCol = (relX / cellW).toInt().coerceIn(0, GRID_COLUMNS - 1)
            val rawRow = (relY / cellH).toInt().coerceIn(0, GRID_ROWS - 1)

            val minRow = GridPacker.minRowForPage(currentPage, state.settings.showClockHeader)
            val clampedCol = rawCol.coerceIn(0, GRID_COLUMNS - source.colSpan)
            val clampedRow = rawRow.coerceIn(minRow, GRID_ROWS - source.rowSpan)

            val draggedPkg = source.packageNameOrNull
            if (draggedPkg != null) {
                val occupant = GridPacker.itemAtCell(
                    items = state.items,
                    page = currentPage,
                    col = rawCol,
                    row = rawRow,
                    ignoreItemId = source.itemIdOrNull
                )

                // Dropping a 1x1 app onto an existing 1x1 or 2x2 Large Folder adds it immediately
                if (occupant is DesktopItem.FolderItem) {
                    val cellCenterX = gBounds.left + (rawCol + 0.5f) * cellW
                    val cellCenterY = gBounds.top + (rawRow + 0.5f) * cellH
                    val dist = hypot(fingerPos.x - cellCenterX, fingerPos.y - cellCenterY)
                    if (occupant.isLarge || dist < minOf(cellW, cellH) * 0.44f) {
                        hoveringAppShortcutId = null
                        dragHoverTarget = DragHoverTarget.AddToExistingFolder(
                            folderId = occupant.id,
                            page = occupant.page,
                            col = occupant.col,
                            row = occupant.row,
                            colSpan = occupant.colSpan,
                            rowSpan = occupant.rowSpan
                        )
                        return
                    }
                }

                // Hovering over the center of another 1x1 app icon -> 350ms folder merge preview
                if (occupant is DesktopItem.AppShortcut && occupant.packageName != draggedPkg) {
                    val cellCenterX = gBounds.left + (occupant.col + 0.5f) * cellW
                    val cellCenterY = gBounds.top + (occupant.row + 0.5f) * cellH
                    val dist = hypot(fingerPos.x - cellCenterX, fingerPos.y - cellCenterY)
                    val mergeRadius = minOf(cellW, cellH) * 0.34f
                    if (dist <= mergeRadius) {
                        if (hoveringAppShortcutId != occupant.id) {
                            hoveringAppShortcutId = occupant.id
                        }
                        dragHoverTarget = DragHoverTarget.MergeWithApp(
                            targetShortcut = occupant,
                            isReadyToMerge = mergeRingReady && hoveringAppShortcutId == occupant.id
                        )
                        return
                    }
                }
            }

            hoveringAppShortcutId = null
            dragHoverTarget = DragHoverTarget.GridCell(
                page = currentPage,
                col = clampedCol,
                row = clampedRow,
                colSpan = source.colSpan,
                rowSpan = source.rowSpan
            )
        }
    }

    // -------------------------------------------------------------------------
    // Cross-Page Dragging (forkyhome-launcher non-blocking polling loop):
    // - Polls every 50ms while activeDragSource != null.
    // - Waits while pagerState.isScrollInProgress.
    // - Requires 500ms dwell within 28.dp of left/right edge, then animates 1 page
    //   with haptic feedback and resets the dwell clock so it never freezes or loops!
    // -------------------------------------------------------------------------
    val edgeThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }
    val isDraggingActive = activeDragSource != null
    LaunchedEffect(isDraggingActive) {
        if (!isDraggingActive) return@LaunchedEffect
        var holdDir = 0
        var holdStartMs = 0L
        while (activeDragSource != null) {
            delay(50L)
            val rBounds = rootBounds
            if (activeDragSource == null || !hasExitedExpandedFolder ||
                rBounds == null || rBounds.width <= 0f || pagerState.isScrollInProgress
            ) {
                holdDir = 0
                continue
            }
            val dir = when {
                dragFingerX - rBounds.left <= edgeThresholdPx -> -1
                rBounds.right - dragFingerX <= edgeThresholdPx -> 1
                else -> 0
            }
            val now = SystemClock.uptimeMillis()
            if (dir == 0) {
                holdDir = 0
            } else if (dir != holdDir) {
                holdDir = dir
                holdStartMs = now
            } else if (now - holdStartMs >= 500L) {
                val cur = pagerState.currentPage
                if (dir < 0 && cur > 0) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    runCatching { pagerState.animateScrollToPage(cur - 1) }
                    evaluateHoverTarget(Offset(dragFingerX, dragFingerY))
                    holdStartMs = SystemClock.uptimeMillis() + 250L
                } else if (dir > 0) {
                    val maxBasePages = state.pageCount.coerceAtLeast(1)
                    if (cur + 1 >= maxBasePages + extraDragPages && extraDragPages < 1) {
                        extraDragPages = 1
                    }
                    val maxAllowedPage = maxBasePages + extraDragPages - 1
                    val targetPage = (cur + 1).coerceAtMost(maxAllowedPage)
                    if (targetPage > cur) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        runCatching { pagerState.animateScrollToPage(targetPage) }
                        evaluateHoverTarget(Offset(dragFingerX, dragFingerY))
                    }
                    holdStartMs = SystemClock.uptimeMillis() + 250L
                }
            }
        }
    }

    fun startDragSession(
        source: DragSourceItem,
        fingerPos: Offset,
        grabOffset: Offset,
        tileBounds: Rect,
        requiresFolderExitFirst: Boolean = false
    ) {
        if (state.settings.lockDesktop) return
        // Immediately dismiss any open context menu or resize frame on 12.dp movement
        appMenuTarget = null
        folderMenuTarget = null
        showDesktopMenu = false
        activeResizeWidgetId = null

        activeDragSource = source
        dragFingerX = fingerPos.x
        dragFingerY = fingerPos.y
        dragGrabOffsetX = grabOffset.x
        dragGrabOffsetY = grabOffset.y
        dragTileWidthPx = tileBounds.width.coerceAtLeast(120f)
        dragTileHeightPx = tileBounds.height.coerceAtLeast(120f)
        hasExitedExpandedFolder = !requiresFolderExitFirst
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        evaluateHoverTarget(fingerPos)
    }

    fun moveDragSession(fingerPos: Offset) {
        dragFingerX = fingerPos.x
        dragFingerY = fingerPos.y
        evaluateHoverTarget(fingerPos)
    }

    fun finishDragSession(commitDrop: Boolean) {
        val source = activeDragSource
        val target = dragHoverTarget
        activeDragSource = null
        isTileLongPressed = false
        dragHoverTarget = null
        hoveringAppShortcutId = null
        mergeRingReady = false
        hasExitedExpandedFolder = true

        if (!commitDrop || source == null || target == null) {
            extraDragPages = 0
            return
        }

        val currentPage = pagerState.currentPage
        when (target) {
            is DragHoverTarget.MergeWithApp -> {
                val draggedPkg = source.packageNameOrNull
                if (draggedPkg != null && target.isReadyToMerge) {
                    onMergeAppsIntoFolder(
                        draggedPkg,
                        source.itemIdOrNull,
                        (source as? DragSourceItem.ExpandedFolderApp)?.folderId,
                        source is DragSourceItem.DockApp,
                        target.targetShortcut.id
                    )
                } else {
                    when (source) {
                        is DragSourceItem.GridApp -> onDropGridItemOnCell(
                            source.shortcut.id,
                            target.targetShortcut.page,
                            target.targetShortcut.col,
                            target.targetShortcut.row
                        )
                        is DragSourceItem.DockApp -> onDropExternalAppOnGrid(
                            source.packageName,
                            null,
                            true,
                            target.targetShortcut.page,
                            target.targetShortcut.col,
                            target.targetShortcut.row
                        )
                        is DragSourceItem.ExpandedFolderApp -> onDropExternalAppOnGrid(
                            source.packageName,
                            source.folderId,
                            false,
                            target.targetShortcut.page,
                            target.targetShortcut.col,
                            target.targetShortcut.row
                        )
                        is DragSourceItem.GridFolder, is DragSourceItem.GridWidget -> Unit
                    }
                }
            }

            is DragHoverTarget.AddToExistingFolder -> {
                val draggedPkg = source.packageNameOrNull
                if (draggedPkg != null) {
                    onDropAppIntoFolder(
                        draggedPkg,
                        source.itemIdOrNull,
                        (source as? DragSourceItem.ExpandedFolderApp)?.folderId,
                        source is DragSourceItem.DockApp,
                        target.folderId
                    )
                }
            }

            is DragHoverTarget.DockSlot -> {
                val draggedPkg = source.packageNameOrNull
                if (draggedPkg != null) {
                    onDropAppOnDock(
                        draggedPkg,
                        source.itemIdOrNull,
                        (source as? DragSourceItem.ExpandedFolderApp)?.folderId,
                        (source as? DragSourceItem.DockApp)?.slotIndex,
                        target.slotIndex,
                        currentPage
                    )
                }
            }

            is DragHoverTarget.GridCell -> {
                when (source) {
                    is DragSourceItem.GridApp -> onDropGridItemOnCell(
                        source.shortcut.id,
                        target.page,
                        target.col,
                        target.row
                    )
                    is DragSourceItem.GridFolder -> onDropGridItemOnCell(
                        source.folder.id,
                        target.page,
                        target.col,
                        target.row
                    )
                    is DragSourceItem.GridWidget -> onDropGridItemOnCell(
                        source.widget.id,
                        target.page,
                        target.col,
                        target.row
                    )
                    is DragSourceItem.DockApp -> onDropExternalAppOnGrid(
                        source.packageName,
                        null,
                        true,
                        target.page,
                        target.col,
                        target.row
                    )
                    is DragSourceItem.ExpandedFolderApp -> onDropExternalAppOnGrid(
                        source.packageName,
                        source.folderId,
                        false,
                        target.page,
                        target.col,
                        target.row
                    )
                }
            }
        }

        extraDragPages = 0
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearToast()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    rootBounds = coords.boundsInRoot()
                }
            }
            .background(Color.Transparent)
    ) {
        if (state.isLoading) {
            CircularProgressIndicator(
                color = SkyAccent,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (state.settings.showStatusBar) Modifier.statusBarsPadding() else Modifier)
                    .then(if (state.settings.showNavigationBar) Modifier.navigationBarsPadding() else Modifier)
            ) {
                // Tight 5x6 Multi-Page Home Grid directly below status bar.
                // Lock userScrollEnabled immediately when isTileLongPressed or activeDragSource != null
                // (exact forkyhome-launcher pattern) so HorizontalPager never steals icon drags!
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isTileLongPressed &&
                        activeDragSource == null &&
                        activeResizeWidgetId == null,
                    beyondViewportPageCount = state.pageCount.coerceIn(1, 5),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("home_horizontal_pager")
                ) { pageIndex ->
                    val pageItems = remember(state.items, pageIndex) {
                        state.items.filter { it.page == pageIndex }
                    }
                    DesktopPageGrid(
                        pageIndex = pageIndex,
                        isCurrentPage = pageIndex == pagerState.currentPage,
                        items = pageItems,
                        appMap = state.appMap,
                        showClockHeader = state.settings.showClockHeader,
                        showHomeLabels = state.settings.showHomeLabels,
                        lockDesktop = state.settings.lockDesktop,
                        iconCacheVersion = state.iconCacheVersion,
                        iconProvider = iconProvider,
                        widgetController = widgetController,
                        activeResizeWidgetId = activeResizeWidgetId,
                        activeDragSource = activeDragSource,
                        dragHoverTarget = dragHoverTarget,
                        onUpdateGridBounds = { bounds -> gridBounds = bounds },
                        onPressHoldChange = { held -> isTileLongPressed = held },
                        onStartDragItem = { source, fingerPos, grabOffset, bounds ->
                            startDragSession(source, fingerPos, grabOffset, bounds)
                        },
                        onMoveDragItem = { fingerPos -> moveDragSession(fingerPos) },
                        onEndDragItem = { finishDragSession(commitDrop = true) },
                        onCancelDragItem = { finishDragSession(commitDrop = false) },
                        onSelectResizeWidget = { widgetId -> activeResizeWidgetId = widgetId },
                        onResizeWidget = onResizeWidget,
                        onRemoveWidget = { widgetId ->
                            val item = state.items.filterIsInstance<DesktopItem.WidgetItem>()
                                .firstOrNull { it.id == widgetId }
                            if (item != null) {
                                widgetController?.delete(item.appWidgetId)
                            }
                            activeResizeWidgetId = null
                            onRemoveWidget(widgetId)
                        },
                        onLaunchApp = onLaunchApp,
                        onLongPressApp = { shortcut ->
                            appMenuTarget = AppMenuTarget(
                                packageName = shortcut.packageName,
                                itemId = shortcut.id,
                                isInDock = shortcut.packageName in state.dockPackages
                            )
                        },
                        onOpenFolder = onOpenFolder,
                        onLongPressFolder = { folder ->
                            folderMenuTarget = folder
                        },
                        onEmptyTap = {
                            if (activeResizeWidgetId != null) {
                                activeResizeWidgetId = null
                            }
                        },
                        onEmptyLongPress = {
                            activeResizeWidgetId = null
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showDesktopMenu = true
                        },
                        onSwipeUpEmpty = {
                            if (state.settings.appDrawerEnabled) {
                                onSetDrawerOpen(true)
                            }
                        },
                        onSwipeDownEmpty = {
                            if (state.settings.swipeDownNotifications) {
                                expandSystemNotificationsPanel(context)
                            }
                        },
                        onHeaderCreateFolder = {
                            createFolderPreselectedPkg = null
                            showCreateFolderDialog = true
                        },
                        onHeaderOpenSettings = { onSetSettingsOpen(true) }
                    )
                }

                // Optional subtle App Drawer chevron when Drawer Mode is enabled
                if (state.settings.appDrawerEnabled) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetDrawerOpen(true) }
                            .padding(vertical = 2.dp)
                            .testTag("open_app_drawer_pill")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Open App Drawer",
                            tint = TextPrimary.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Minimal 6dp Page Indicator Dots directly above the transparent dock
                PageIndicatorDots(
                    pageCount = pageCount,
                    currentPage = pagerState.currentPage,
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showDesktopMenu = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 14.dp)
                )

                // Seamless Transparent 5-slot Bottom Dock Bar aligned with the 5 columns above
                PersistentDockBar(
                    dockPackages = state.dockPackages,
                    appMap = state.appMap,
                    lockDesktop = state.settings.lockDesktop,
                    iconCacheVersion = state.iconCacheVersion,
                    iconProvider = iconProvider,
                    activeDragSource = activeDragSource,
                    hoveredDockSlot = (dragHoverTarget as? DragHoverTarget.DockSlot)?.slotIndex,
                    onUpdateDockBounds = { bounds -> dockBounds = bounds },
                    onPressHoldChange = { held -> isTileLongPressed = held },
                    onStartDragDockApp = { pkg, slotIdx, fingerPos, grabOffset, bounds ->
                        startDragSession(
                            source = DragSourceItem.DockApp(pkg, slotIdx),
                            fingerPos = fingerPos,
                            grabOffset = grabOffset,
                            tileBounds = bounds
                        )
                    },
                    onMoveDragDockApp = { fingerPos -> moveDragSession(fingerPos) },
                    onEndDragDockApp = { finishDragSession(commitDrop = true) },
                    onCancelDragDockApp = { finishDragSession(commitDrop = false) },
                    onLaunchApp = onLaunchApp,
                    onLongPressApp = { pkg ->
                        appMenuTarget = AppMenuTarget(
                            packageName = pkg,
                            itemId = null,
                            isInDock = true
                        )
                    },
                    onEmptyLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        showDesktopMenu = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .padding(bottom = 14.dp)
                )
            }
        }

        // Expanded Folder Overlay (stays mounted invisibly if user drags an app outside its boundary
        // so the active pointer gesture continues smoothly until drop!)
        val expandedFolder = state.items
            .filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == state.expandedFolderId }
        if (expandedFolder != null) {
            val isDraggingOutsideFolder = activeDragSource is DragSourceItem.ExpandedFolderApp &&
                hasExitedExpandedFolder
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isDraggingOutsideFolder) 0f else 1f)
            ) {
                ExpandedFolderOverlay(
                    folder = expandedFolder,
                    appMap = state.appMap,
                    iconProvider = iconProvider,
                    draggedOutPackage = (activeDragSource as? DragSourceItem.ExpandedFolderApp)?.packageName,
                    onStartDragFolderApp = if (state.settings.lockDesktop) null else { pkg, fingerPos, grabOffset, bounds ->
                        startDragSession(
                            source = DragSourceItem.ExpandedFolderApp(expandedFolder.id, pkg),
                            fingerPos = fingerPos,
                            grabOffset = grabOffset,
                            tileBounds = bounds,
                            requiresFolderExitFirst = true
                        )
                    },
                    onMoveDragFolderApp = { fingerPos, isOutsideCard ->
                        if (isOutsideCard && !hasExitedExpandedFolder) {
                            hasExitedExpandedFolder = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        moveDragSession(fingerPos)
                    },
                    onEndDragFolderApp = {
                        if (hasExitedExpandedFolder) {
                            finishDragSession(commitDrop = true)
                        } else {
                            finishDragSession(commitDrop = false)
                        }
                    },
                    onCancelDragFolderApp = {
                        finishDragSession(commitDrop = false)
                    },
                    onDismiss = onCloseFolder,
                    onLaunchApp = onLaunchApp,
                    onLongPressApp = { pkg ->
                        appMenuTarget = AppMenuTarget(
                            packageName = pkg,
                            itemId = null,
                            isInDock = pkg in state.dockPackages
                        )
                    },
                    onRenameClick = { renameFolderTarget = expandedFolder },
                    onManageAppsClick = { manageFolderTarget = expandedFolder },
                    onToggleLargeClick = { onToggleFolderSize(expandedFolder.id) }
                )
            }
        }

        // Top-Level 60/120fps Drag Overlay Layer (never clipped by grid cells or pages;
        // scale = 1.12f, alpha = 0.9f)
        val dragSource = activeDragSource
        if (dragSource != null) {
            val rLeft = rootBounds?.left ?: 0f
            val rTop = rootBounds?.top ?: 0f
            val widthDp = with(density) { dragTileWidthPx.toDp() }
            val heightDp = with(density) { dragTileHeightPx.toDp() }
            val gBounds = gridBounds
            val cellWidthDp = if (gBounds != null && gBounds.width > 0f) {
                with(density) { (gBounds.width / GRID_COLUMNS).toDp() }
            } else {
                72.dp
            }
            val cellHeightDp = if (gBounds != null && gBounds.height > 0f) {
                with(density) { (gBounds.height / GRID_ROWS).toDp() }
            } else {
                104.dp
            }
            val topInsetDp = ((cellHeightDp - HOME_TILE_VISUAL_HEIGHT) / 2f).coerceAtLeast(2.dp)

            Box(
                modifier = Modifier
                    .zIndex(100f)
                    .offset {
                        IntOffset(
                            x = (dragFingerX - rLeft - dragGrabOffsetX).roundToInt(),
                            y = (dragFingerY - rTop - dragGrabOffsetY).roundToInt()
                        )
                    }
                    .size(width = widthDp, height = heightDp)
                    .graphicsLayer {
                        scaleX = 1.12f
                        scaleY = 1.12f
                        alpha = 0.9f
                    }
            ) {
                when (dragSource) {
                    is DragSourceItem.GridApp -> {
                        val app = state.appMap[dragSource.shortcut.packageName]
                        if (app != null) {
                            AppIconTile(
                                app = app,
                                iconProvider = iconProvider,
                                showLabel = state.settings.showHomeLabels,
                                iconSize = HOME_ICON_SIZE,
                                topInset = topInsetDp,
                                onClick = {},
                                onLongClick = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    is DragSourceItem.DockApp -> {
                        val app = state.appMap[dragSource.packageName]
                        if (app != null) {
                            AppIconTile(
                                app = app,
                                iconProvider = iconProvider,
                                showLabel = false,
                                iconSize = HOME_ICON_SIZE,
                                onClick = {},
                                onLongClick = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    is DragSourceItem.ExpandedFolderApp -> {
                        val app = state.appMap[dragSource.packageName]
                        if (app != null) {
                            AppIconTile(
                                app = app,
                                iconProvider = iconProvider,
                                showLabel = true,
                                iconSize = HOME_ICON_SIZE,
                                onClick = {},
                                onLongClick = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    is DragSourceItem.GridFolder -> {
                        val folder = dragSource.folder
                        if (folder.isLarge) {
                            LargeFolderCard(
                                folder = folder,
                                appMap = state.appMap,
                                iconProvider = iconProvider,
                                cellWidth = cellWidthDp,
                                cellHeight = cellHeightDp,
                                topInset = topInsetDp,
                                onLaunchApp = {},
                                onOpenFolder = {},
                                onLongClickFolder = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            CompactFolderTile(
                                folder = folder,
                                appMap = state.appMap,
                                iconProvider = iconProvider,
                                topInset = topInsetDp,
                                onOpenFolder = {},
                                onLongClick = {},
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    is DragSourceItem.GridWidget -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(20.dp))
                                .background(FolderGlassSurface)
                                .border(1.5.dp, SkyAccent, RoundedCornerShape(20.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "Widget (${dragSource.widget.colSpan}×${dragSource.widget.rowSpan})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Optional App Drawer Sheet
        if (state.isDrawerOpen && state.settings.appDrawerEnabled) {
            val drawerApps = remember(state.installedApps, state.settings.hiddenApps) {
                state.installedApps.filterNot { it.packageName in state.settings.hiddenApps }
            }
            AppDrawerOverlay(
                apps = drawerApps,
                query = state.drawerQuery,
                iconProvider = iconProvider,
                onQueryChange = onUpdateDrawerQuery,
                onDismiss = { onSetDrawerOpen(false) },
                onLaunchApp = onLaunchApp,
                onLongPressApp = { app ->
                    appMenuTarget = AppMenuTarget(
                        packageName = app.packageName,
                        itemId = null,
                        isInDock = app.packageName in state.dockPackages
                    )
                }
            )
        }

        // Widget Picker Sheet (forkyhome-launcher AppWidget picker)
        if (showWidgetPicker && widgetController != null) {
            WidgetPickerSheet(
                controller = widgetController,
                onPick = { info ->
                    showWidgetPicker = false
                    widgetController.request(info)
                },
                onDismiss = { showWidgetPicker = false }
            )
        }

        // Launcher Settings Sheet
        if (state.isSettingsOpen) {
            LauncherSettingsOverlay(
                settings = state.settings,
                permissionStatus = state.permissionStatus,
                allApps = state.installedApps,
                iconProvider = iconProvider,
                onDismiss = { onSetSettingsOpen(false) },
                onUpdateSettings = onUpdateSettings,
                onToggleHideApp = onToggleHideApp,
                onOpenWidgets = { showWidgetPicker = true },
                onChangeWallpaper = { launchWallpaperPicker(context) },
                onExportBackupJson = onExportBackupJson,
                onImportBackupJson = onImportBackupJson,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenDefaultHomeSettings = onOpenDefaultHomeSettings,
                onOpenDeveloperOptions = onOpenDeveloperOptions,
                onPreviewTapDot = onPreviewTapDot,
                onRefreshPermissions = onRefreshPermissions,
                onCreateFolder = {
                    onSetSettingsOpen(false)
                    createFolderPreselectedPkg = null
                    showCreateFolderDialog = true
                },
                onResetLayout = onResetLayout
            )
        }

        // App Icon Long-Press Dark Popup Menu (Non-blocking so 12.dp movement can dismiss & drag!)
        appMenuTarget?.let { target ->
            val app = state.appMap[target.packageName]
            if (app != null) {
                AppContextMenuDialog(
                    app = app,
                    isInDock = target.isInDock,
                    isHidden = app.packageName in state.settings.hiddenApps,
                    canMovePage = target.itemId != null,
                    showAddToHome = state.settings.appDrawerEnabled && target.itemId == null && !target.isInDock,
                    onDismiss = { appMenuTarget = null },
                    onOpenLauncherSettings = {
                        appMenuTarget = null
                        onSetSettingsOpen(true)
                    },
                    onLaunchFloating = {
                        appMenuTarget = null
                        onLaunchAppFloating(app.packageName)
                    },
                    onAppInfo = {
                        appMenuTarget = null
                        onOpenAppInfo(app.packageName)
                    },
                    onAddToFolder = {
                        appMenuTarget = null
                        addToFolderPkg = app.packageName
                    },
                    onToggleDock = {
                        appMenuTarget = null
                        onToggleDock(app.packageName)
                    },
                    onMovePage = {
                        val id = target.itemId
                        appMenuTarget = null
                        if (id != null) movePageItemId = id
                    },
                    onAddToHome = {
                        appMenuTarget = null
                        onAddAppShortcutToHome(app.packageName, pagerState.currentPage)
                    },
                    onToggleHideApp = {
                        appMenuTarget = null
                        onToggleHideApp(app.packageName)
                    },
                    onUninstall = {
                        appMenuTarget = null
                        onUninstallApp(app.packageName)
                    }
                )
            }
        }

        // Folder Long-Press Dark Popup Menu
        folderMenuTarget?.let { folder ->
            FolderContextMenuDialog(
                folder = folder,
                onDismiss = { folderMenuTarget = null },
                onToggleSize = {
                    folderMenuTarget = null
                    onToggleFolderSize(folder.id)
                },
                onRename = {
                    folderMenuTarget = null
                    renameFolderTarget = folder
                },
                onManageApps = {
                    folderMenuTarget = null
                    manageFolderTarget = folder
                },
                onMovePage = {
                    folderMenuTarget = null
                    movePageItemId = folder.id
                },
                onRemoveFolder = {
                    folderMenuTarget = null
                    onRemoveFolder(folder.id)
                }
            )
        }

        // Desktop Empty Space Long-Press Menu
        if (showDesktopMenu) {
            DesktopContextMenuDialog(
                onDismiss = { showDesktopMenu = false },
                onOpenWidgets = {
                    showDesktopMenu = false
                    showWidgetPicker = true
                },
                onCreateFolder = {
                    showDesktopMenu = false
                    createFolderPreselectedPkg = null
                    showCreateFolderDialog = true
                },
                onChangeWallpaper = {
                    showDesktopMenu = false
                    launchWallpaperPicker(context)
                },
                onOpenSettings = {
                    showDesktopMenu = false
                    onSetSettingsOpen(true)
                },
                onSetDefaultHome = {
                    showDesktopMenu = false
                    onOpenDefaultHomeSettings()
                }
            )
        }

        // Add / Move App to Folder Dialog
        addToFolderPkg?.let { pkg ->
            val folders = state.items.filterIsInstance<DesktopItem.FolderItem>()
            PickOrCreateFolderDialog(
                appLabel = state.appMap[pkg]?.label ?: pkg,
                existingFolders = folders,
                onDismiss = { addToFolderPkg = null },
                onPickFolder = { folderId ->
                    addToFolderPkg = null
                    onAddAppToFolder(pkg, folderId)
                },
                onCreateNewFolder = {
                    addToFolderPkg = null
                    createFolderPreselectedPkg = pkg
                    showCreateFolderDialog = true
                }
            )
        }

        // Create New Folder Dialog
        if (showCreateFolderDialog) {
            CreateFolderDialog(
                installedApps = state.installedApps,
                iconProvider = iconProvider,
                preselectedPackages = listOfNotNull(createFolderPreselectedPkg),
                onDismiss = { showCreateFolderDialog = false },
                onConfirm = { name, selected, isLarge ->
                    showCreateFolderDialog = false
                    onCreateFolder(name, selected, isLarge, pagerState.currentPage)
                }
            )
        }

        // Rename Folder Dialog
        renameFolderTarget?.let { folder ->
            RenameFolderDialog(
                currentName = folder.name,
                onDismiss = { renameFolderTarget = null },
                onConfirm = { newName ->
                    renameFolderTarget = null
                    onRenameFolder(folder.id, newName)
                }
            )
        }

        // Manage Folder Apps Multi-Select Dialog
        manageFolderTarget?.let { folder ->
            ManageFolderAppsDialog(
                folderName = folder.name,
                installedApps = state.installedApps,
                initialSelected = folder.appPackages,
                iconProvider = iconProvider,
                onDismiss = { manageFolderTarget = null },
                onConfirm = { selected ->
                    manageFolderTarget = null
                    onUpdateFolderApps(folder.id, selected)
                }
            )
        }

        // Move Item to Page Picker
        movePageItemId?.let { itemId ->
            MoveToPageDialog(
                pageCount = state.pageCount.coerceAtLeast(1),
                onDismiss = { movePageItemId = null },
                onSelectPage = { targetPage ->
                    movePageItemId = null
                    onMoveItemToPage(itemId, targetPage)
                    coroutineScope.launch {
                        delay(60L)
                        pagerState.animateScrollToPage(targetPage)
                    }
                }
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp, start = 20.dp, end = 20.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = PopupGlassSurface,
                contentColor = TextPrimary,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopPageGrid(
    pageIndex: Int,
    isCurrentPage: Boolean,
    items: List<DesktopItem>,
    appMap: Map<String, AppEntry>,
    showClockHeader: Boolean,
    showHomeLabels: Boolean,
    lockDesktop: Boolean,
    iconCacheVersion: Int,
    iconProvider: (String) -> ImageBitmap?,
    widgetController: WidgetController?,
    activeResizeWidgetId: String?,
    activeDragSource: DragSourceItem?,
    dragHoverTarget: DragHoverTarget?,
    onUpdateGridBounds: (Rect) -> Unit,
    onPressHoldChange: (Boolean) -> Unit,
    onStartDragItem: (DragSourceItem, Offset, Offset, Rect) -> Unit,
    onMoveDragItem: (Offset) -> Unit,
    onEndDragItem: () -> Unit,
    onCancelDragItem: () -> Unit,
    onSelectResizeWidget: (String?) -> Unit,
    onResizeWidget: (itemId: String, col: Int, row: Int, colSpan: Int, rowSpan: Int) -> Unit,
    onRemoveWidget: (itemId: String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (DesktopItem.AppShortcut) -> Unit,
    onOpenFolder: (String) -> Unit,
    onLongPressFolder: (DesktopItem.FolderItem) -> Unit,
    onEmptyTap: () -> Unit,
    onEmptyLongPress: () -> Unit,
    onSwipeUpEmpty: () -> Unit,
    onSwipeDownEmpty: () -> Unit,
    onHeaderCreateFolder: () -> Unit,
    onHeaderOpenSettings: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .onGloballyPositioned { coords ->
                if (isCurrentPage && coords.isAttached) {
                    onUpdateGridBounds(coords.boundsInRoot())
                }
            }
    ) {
        val cellWidth = maxWidth / GRID_COLUMNS
        val cellHeight = maxHeight / GRID_ROWS
        val topInset = ((cellHeight - HOME_TILE_VISUAL_HEIGHT) / 2f).coerceAtLeast(2.dp)

        // Background-only empty-space gesture catcher (like forkyhome-launcher):
        // explicitly verifies no app icon, folder, or widget occupies the touched cell
        // so it NEVER steals icon long-press or drag!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(pageIndex, items) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val startPos = down.position
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val col = ((startPos.x / w) * GRID_COLUMNS).toInt().coerceIn(0, GRID_COLUMNS - 1)
                        val row = ((startPos.y / h) * GRID_ROWS).toInt().coerceIn(0, GRID_ROWS - 1)
                        val occupied = items.any { item ->
                            col >= item.col && col < item.col + item.colSpan &&
                                row >= item.row && row < item.row + item.rowSpan
                        }
                        if (occupied) return@awaitEachGesture
                        val lp = awaitLongPressOrCancellation(down.id)
                        if (lp != null) {
                            lp.consume()
                            onEmptyLongPress()
                        } else {
                            var lastPos = currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: startPos
                            while (true) {
                                val change = currentEvent.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                lastPos = change.position
                                val next = awaitPointerEvent()
                                val nextChange = next.changes.firstOrNull { it.id == down.id }
                                if (nextChange != null) lastPos = nextChange.position
                                if (nextChange == null || !nextChange.pressed) break
                            }
                            val dy = lastPos.y - startPos.y
                            val dx = kotlin.math.abs(lastPos.x - startPos.x)
                            if (dy < -85f && kotlin.math.abs(dy) > dx * 1.3f) {
                                onSwipeUpEmpty()
                            } else if (dy > 95f && kotlin.math.abs(dy) > dx * 1.3f) {
                                onSwipeDownEmpty()
                            } else if ((lastPos - startPos).getDistance() <= viewConfiguration.touchSlop) {
                                onEmptyTap()
                            }
                        }
                    }
                }
        )

        if (pageIndex == 0 && showClockHeader) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cellHeight * PAGE_ONE_HEADER_ROWS)
            ) {
                ClockDateHeader(
                    onCreateFolderClick = onHeaderCreateFolder,
                    onOpenSettingsClick = onHeaderOpenSettings
                )
            }
        }

        // Translucent rounded highlight ghost (#33FFFFFF) on the target grid cell underneath the finger
        if (isCurrentPage && dragHoverTarget != null) {
            when (dragHoverTarget) {
                is DragHoverTarget.GridCell -> {
                    if (dragHoverTarget.page == pageIndex) {
                        GridHighlightGhost(
                            col = dragHoverTarget.col,
                            row = dragHoverTarget.row,
                            colSpan = dragHoverTarget.colSpan,
                            rowSpan = dragHoverTarget.rowSpan,
                            cellWidth = cellWidth,
                            cellHeight = cellHeight
                        )
                    }
                }
                is DragHoverTarget.AddToExistingFolder -> {
                    if (dragHoverTarget.page == pageIndex) {
                        GridHighlightGhost(
                            col = dragHoverTarget.col,
                            row = dragHoverTarget.row,
                            colSpan = dragHoverTarget.colSpan,
                            rowSpan = dragHoverTarget.rowSpan,
                            cellWidth = cellWidth,
                            cellHeight = cellHeight
                        )
                    }
                }
                is DragHoverTarget.MergeWithApp -> {
                    if (dragHoverTarget.targetShortcut.page == pageIndex) {
                        GridHighlightGhost(
                            col = dragHoverTarget.targetShortcut.col,
                            row = dragHoverTarget.targetShortcut.row,
                            colSpan = 1,
                            rowSpan = 1,
                            cellWidth = cellWidth,
                            cellHeight = cellHeight
                        )
                    }
                }
                is DragHoverTarget.DockSlot -> Unit
            }
        }

        items.forEach { item ->
            key(item.id) {
                val isBeingDragged = activeDragSource?.itemIdOrNull == item.id
                val xOffset = cellWidth * item.col
                val yOffset = cellHeight * item.row
                val itemW = cellWidth * item.colSpan
                val itemH = cellHeight * item.rowSpan

                Box(
                    modifier = Modifier
                        .offset(x = xOffset, y = yOffset)
                        .size(width = itemW, height = itemH)
                        .alpha(if (isBeingDragged) 0.18f else 1f)
                ) {
                    when (item) {
                        is DesktopItem.AppShortcut -> {
                            val app = appMap[item.packageName]
                            if (app != null) {
                                val mergeTarget = dragHoverTarget as? DragHoverTarget.MergeWithApp
                                val showMergeRing = mergeTarget?.targetShortcut?.id == item.id
                                val isRingReady = showMergeRing && (mergeTarget?.isReadyToMerge == true)

                                val dragCallbacks = if (lockDesktop) null else TileDragCallbacks(
                                    onPressHoldChange = onPressHoldChange,
                                    onDragStart = { fingerPos, grabOffset, bounds ->
                                        onStartDragItem(DragSourceItem.GridApp(item), fingerPos, grabOffset, bounds)
                                    },
                                    onDragMove = onMoveDragItem,
                                    onDragEnd = onEndDragItem,
                                    onDragCancel = onCancelDragItem
                                )

                                AppIconTile(
                                    app = app,
                                    iconProvider = { pkg ->
                                        @Suppress("UNUSED_EXPRESSION")
                                        iconCacheVersion
                                        iconProvider(pkg)
                                    },
                                    showLabel = showHomeLabels,
                                    iconSize = HOME_ICON_SIZE,
                                    topInset = topInset,
                                    showFolderMergeRing = showMergeRing,
                                    isMergeRingReady = isRingReady,
                                    dragCallbacks = dragCallbacks,
                                    onClick = { onLaunchApp(app.packageName) },
                                    onLongClick = { onLongPressApp(item) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        is DesktopItem.FolderItem -> {
                            val isFolderHighlighted =
                                (dragHoverTarget as? DragHoverTarget.AddToExistingFolder)?.folderId == item.id
                            val dragCallbacks = if (lockDesktop) null else TileDragCallbacks(
                                onPressHoldChange = onPressHoldChange,
                                onDragStart = { fingerPos, grabOffset, bounds ->
                                    onStartDragItem(DragSourceItem.GridFolder(item), fingerPos, grabOffset, bounds)
                                },
                                onDragMove = onMoveDragItem,
                                onDragEnd = onEndDragItem,
                                onDragCancel = onCancelDragItem
                            )

                            if (item.isLarge) {
                                LargeFolderCard(
                                    folder = item,
                                    appMap = appMap,
                                    iconProvider = { pkg ->
                                        @Suppress("UNUSED_EXPRESSION")
                                        iconCacheVersion
                                        iconProvider(pkg)
                                    },
                                    cellWidth = cellWidth,
                                    cellHeight = cellHeight,
                                    topInset = topInset,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onLaunchApp = onLaunchApp,
                                    onOpenFolder = { onOpenFolder(item.id) },
                                    onLongClickFolder = { onLongPressFolder(item) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                CompactFolderTile(
                                    folder = item,
                                    appMap = appMap,
                                    iconProvider = { pkg ->
                                        @Suppress("UNUSED_EXPRESSION")
                                        iconCacheVersion
                                        iconProvider(pkg)
                                    },
                                    topInset = topInset,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onOpenFolder = { onOpenFolder(item.id) },
                                    onLongClick = { onLongPressFolder(item) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        is DesktopItem.WidgetItem -> {
                            if (widgetController != null) {
                                WidgetView(
                                    id = item.appWidgetId,
                                    controller = widgetController,
                                    isBeingDragged = isBeingDragged,
                                    onActivateResizeFrame = {
                                        if (!lockDesktop) {
                                            onSelectResizeWidget(item.id)
                                        }
                                    },
                                    onStartDrag = { startRootPos, touchOffsetInWidget, bounds ->
                                        if (!lockDesktop) {
                                            onStartDragItem(
                                                DragSourceItem.GridWidget(item),
                                                startRootPos,
                                                touchOffsetInWidget,
                                                bounds
                                            )
                                        }
                                    },
                                    onDrag = onMoveDragItem,
                                    onEndDrag = onEndDragItem,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Trebuchet Widget Resize Frame overlay when a widget is long-pressed
        val resizingWidget = items.filterIsInstance<DesktopItem.WidgetItem>()
            .firstOrNull { it.id == activeResizeWidgetId }
        if (resizingWidget != null && widgetController != null) {
            var gridOrigin by remember { mutableStateOf(Offset.Zero) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { c ->
                        if (c.isAttached) gridOrigin = c.boundsInRoot().topLeft
                    }
            ) {
                TrebuchetWidgetResizeFrame(
                    item = resizingWidget,
                    cw = cellWidth,
                    ch = cellHeight,
                    gridOriginInRoot = gridOrigin,
                    canReconfigure = widgetController.canReconfigure(resizingWidget.appWidgetId),
                    onReconfigure = {
                        widgetController.reconfigure(resizingWidget.appWidgetId)
                    },
                    onRemove = {
                        onRemoveWidget(resizingWidget.id)
                    },
                    onResize = { newCol, newRow, newColSpan, newRowSpan ->
                        onResizeWidget(resizingWidget.id, newCol, newRow, newColSpan, newRowSpan)
                    },
                    onStartMoveDrag = { startRootPos, touchOffsetInWidget, bounds ->
                        onStartDragItem(
                            DragSourceItem.GridWidget(resizingWidget),
                            startRootPos,
                            touchOffsetInWidget,
                            bounds
                        )
                    },
                    onMoveDrag = onMoveDragItem,
                    onEndMoveDrag = onEndDragItem,
                    onDismiss = {
                        onSelectResizeWidget(null)
                    }
                )
            }
        }
    }
}

@Composable
private fun GridHighlightGhost(
    col: Int,
    row: Int,
    colSpan: Int,
    rowSpan: Int,
    cellWidth: Dp,
    cellHeight: Dp
) {
    val corner = if (colSpan > 1 || rowSpan > 1) 24.dp else 18.dp
    Box(
        modifier = Modifier
            .offset(x = cellWidth * col, y = cellHeight * row)
            .size(width = cellWidth * colSpan, height = cellHeight * rowSpan)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(corner))
            .background(DRAG_GHOST_COLOR)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageIndicatorDots(
    pageCount: Int,
    currentPage: Int,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = {},
                onLongClick = onLongPress
            )
            .testTag("page_indicator_dots")
    ) {
        for (i in 0 until pageCount) {
            val isSelected = i == currentPage
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) ActivePageDot else InactivePageDot)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PersistentDockBar(
    dockPackages: List<String>,
    appMap: Map<String, AppEntry>,
    lockDesktop: Boolean,
    iconCacheVersion: Int,
    iconProvider: (String) -> ImageBitmap?,
    activeDragSource: DragSourceItem?,
    hoveredDockSlot: Int?,
    onUpdateDockBounds: (Rect) -> Unit,
    onPressHoldChange: (Boolean) -> Unit,
    onStartDragDockApp: (pkg: String, slotIndex: Int, fingerPos: Offset, grabOffset: Offset, bounds: Rect) -> Unit,
    onMoveDragDockApp: (Offset) -> Unit,
    onEndDragDockApp: () -> Unit,
    onCancelDragDockApp: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (String) -> Unit,
    onEmptyLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onUpdateDockBounds(coords.boundsInRoot())
                }
            }
            .testTag("persistent_dock_bar")
    ) {
        val slots = dockPackages.take(MAX_DOCK_APPS)
        if (slots.isEmpty() && hoveredDockSlot == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HOME_ICON_SIZE)
                    .combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onClick = {},
                        onLongClick = onEmptyLongPress
                    )
            ) {
                Text(
                    text = "Long-press an app to pin to Dock",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary.copy(alpha = 0.65f)
                )
            }
        } else {
            for (slotIndex in 0 until GRID_COLUMNS) {
                val pkg = slots.getOrNull(slotIndex)
                val app = pkg?.let { appMap[it] }
                val isSlotHovered = hoveredDockSlot == slotIndex
                val isBeingDraggedFromDock =
                    (activeDragSource as? DragSourceItem.DockApp)?.packageName == pkg && pkg != null

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isSlotHovered) {
                        Box(
                            modifier = Modifier
                                .size(HOME_ICON_SIZE + 10.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(DRAG_GHOST_COLOR)
                        )
                    }
                    if (app != null) {
                        val dragCallbacks = if (lockDesktop) null else TileDragCallbacks(
                            onPressHoldChange = onPressHoldChange,
                            onDragStart = { fingerPos, grabOffset, bounds ->
                                onStartDragDockApp(app.packageName, slotIndex, fingerPos, grabOffset, bounds)
                            },
                            onDragMove = onMoveDragDockApp,
                            onDragEnd = onEndDragDockApp,
                            onDragCancel = onCancelDragDockApp
                        )
                        AppIconTile(
                            app = app,
                            iconProvider = { p ->
                                @Suppress("UNUSED_EXPRESSION")
                                iconCacheVersion
                                iconProvider(p)
                            },
                            showLabel = false,
                            iconSize = HOME_ICON_SIZE,
                            dragCallbacks = dragCallbacks,
                            onClick = { onLaunchApp(app.packageName) },
                            onLongClick = { onLongPressApp(app.packageName) },
                            modifier = Modifier.alpha(if (isBeingDraggedFromDock) 0.18f else 1f)
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .size(HOME_ICON_SIZE)
                                .combinedClickable(
                                    interactionSource = null,
                                    indication = null,
                                    onClick = {},
                                    onLongClick = onEmptyLongPress
                                )
                        )
                    }
                }
            }
        }
    }
}

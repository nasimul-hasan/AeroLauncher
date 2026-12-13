package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect as AndroidRect
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.GridPacker
import com.example.data.LauncherSettings
import com.example.data.MAX_DOCK_APPS
import com.example.data.MAX_GRID_COLUMNS
import com.example.data.MAX_GRID_ROWS
import com.example.data.MIN_GRID_COLUMNS
import com.example.data.MIN_GRID_ROWS
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.components.LocalWallpaperIsLight
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.TextPrimary
import com.example.util.MyBugLog
import com.example.viewmodel.LauncherUiState
import com.example.viewmodel.PopupShortcutsUiState
import com.example.widgets.WidgetController
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

data class AppMenuTarget(
    val packageName: String,
    val itemId: String? = null,
    val isInDock: Boolean = false,
    val anchorBounds: Rect? = null
)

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

private fun evaluateHomeHoverTarget(
    dragState: DragOverlayState,
    fingerPos: Offset,
    curState: LauncherUiState,
    currentPageItems: List<DesktopItem>,
    currentPage: Int,
    gridBounds: Rect?,
    dockBounds: Rect?,
    topActionBoundsMap: Map<DragTopAction, Rect>,
    view: View
) {
    val source = dragState.activeSource ?: return
    if (!dragState.hasExitedExpandedFolder) {
        if (dragState.hoverTarget != null) dragState.hoverTarget = null
        dragState.hoveringAppShortcutId = null
        return
    }

    fun setTarget(newTarget: DragHoverTarget?) {
        if (dragState.hoverTarget != newTarget) {
            dragState.hoverTarget = newTarget
            MyBugLog.d("DRAG") { "hoverTarget -> $newTarget" }
        }
    }

    // 0. Check Top Drag-to-Action Pill Bar (App Info / Remove / Uninstall)
    val topBarMargin = 26f
    for ((action, rect) in topActionBoundsMap) {
        if (fingerPos.x in (rect.left - topBarMargin)..(rect.right + topBarMargin) &&
            fingerPos.y in (rect.top - topBarMargin)..(rect.bottom + topBarMargin)
        ) {
            if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
            val nextTarget = DragHoverTarget.TopAction(action)
            if (dragState.hoverTarget != nextTarget) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            setTarget(nextTarget)
            return
        }
    }

    // 1. Check 5-slot Dock Bar (only 1x1 apps can enter the Dock)
    if (source.packageNameOrNull != null && dockBounds != null &&
        fingerPos.y >= dockBounds.top - 12f && fingerPos.y <= dockBounds.bottom + 24f &&
        dockBounds.width > 0f
    ) {
        val relX = (fingerPos.x - dockBounds.left).coerceIn(0f, dockBounds.width - 1f)
        val slot = ((relX / dockBounds.width) * MAX_DOCK_APPS).toInt().coerceIn(0, MAX_DOCK_APPS - 1)
        if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
        setTarget(DragHoverTarget.DockSlot(slotIndex = slot))
        return
    }

    // 2. Check dynamic Home Grid (4x5 / 5x6 / 5x7)
    val gridCols = curState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
    val gridRows = curState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
    if (gridBounds != null && gridBounds.width > 0f && gridBounds.height > 0f) {
        val cellW = gridBounds.width / gridCols
        val cellH = gridBounds.height / gridRows
        val relX = (fingerPos.x - gridBounds.left).coerceIn(0f, gridBounds.width - 1f)
        val relY = (fingerPos.y - gridBounds.top).coerceIn(0f, gridBounds.height - 1f)

        val rawCol = (relX / cellW).toInt().coerceIn(0, gridCols - 1)
        val rawRow = (relY / cellH).toInt().coerceIn(0, gridRows - 1)
        val minRow = GridPacker.minRowForPage(currentPage, curState.settings.showClockHeader)

        // Anchor multi-cell items (2x2 Large Folders & Widgets) to their visual top-left
        val clampedCol: Int
        val clampedRow: Int
        if (source.colSpan > 1 || source.rowSpan > 1) {
            val itemCenterX = (fingerPos.x - dragState.grabOffset.x) + dragState.tileWidthPx * 0.5f
            val itemCenterY = (fingerPos.y - dragState.grabOffset.y) + dragState.tileHeightPx * 0.5f
            val topLeftRelX = itemCenterX - (source.colSpan * cellW) * 0.5f - gridBounds.left
            val topLeftRelY = itemCenterY - (source.rowSpan * cellH) * 0.5f - gridBounds.top
            clampedCol = (topLeftRelX / cellW).roundToInt().coerceIn(0, (gridCols - source.colSpan).coerceAtLeast(0))
            clampedRow = (topLeftRelY / cellH).roundToInt().coerceIn(minRow, (gridRows - source.rowSpan).coerceAtLeast(minRow))
        } else {
            clampedCol = rawCol.coerceIn(0, (gridCols - source.colSpan).coerceAtLeast(0))
            clampedRow = rawRow.coerceIn(minRow, (gridRows - source.rowSpan).coerceAtLeast(minRow))
        }

        val draggedPkg = source.packageNameOrNull
        if (draggedPkg != null) {
            val occupant = GridPacker.itemAtCell(
                items = currentPageItems,
                page = currentPage,
                col = rawCol,
                row = rawRow,
                ignoreItemId = source.itemIdOrNull
            )

            // Dropping a 1x1 app onto an existing 1x1 or 2x2 Large Folder adds it immediately
            if (occupant is DesktopItem.FolderItem) {
                val cellCenterX = gridBounds.left + (rawCol + 0.5f) * cellW
                val cellCenterY = gridBounds.top + (rawRow + 0.5f) * cellH
                val dist = hypot(fingerPos.x - cellCenterX, fingerPos.y - cellCenterY)
                if (occupant.isLarge || dist < minOf(cellW, cellH) * 0.44f) {
                    if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
                    setTarget(
                        DragHoverTarget.AddToExistingFolder(
                            folderId = occupant.id,
                            page = occupant.page,
                            col = occupant.col,
                            row = occupant.row,
                            colSpan = occupant.colSpan,
                            rowSpan = occupant.rowSpan
                        )
                    )
                    return
                }
            }

            // Hovering over the center of another 1x1 app icon -> 350ms folder merge preview
            if (occupant is DesktopItem.AppShortcut && occupant.packageName != draggedPkg) {
                val cellCenterX = gridBounds.left + (occupant.col + 0.5f) * cellW
                val cellCenterY = gridBounds.top + (occupant.row + 0.5f) * cellH
                val dist = hypot(fingerPos.x - cellCenterX, fingerPos.y - cellCenterY)
                val mergeRadius = minOf(cellW, cellH) * 0.34f
                if (dist <= mergeRadius) {
                    if (dragState.hoveringAppShortcutId != occupant.id) {
                        dragState.hoveringAppShortcutId = occupant.id
                    }
                    setTarget(
                        DragHoverTarget.MergeWithApp(
                            targetShortcut = occupant,
                            isReadyToMerge = dragState.mergeRingReady &&
                                dragState.hoveringAppShortcutId == occupant.id
                        )
                    )
                    return
                }
            }
        }

        if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
        setTarget(
            DragHoverTarget.GridCell(
                page = currentPage,
                col = clampedCol,
                row = clampedRow,
                colSpan = source.colSpan,
                rowSpan = source.rowSpan
            )
        )
    }
}

private fun computeHomeTargetSnapOffset(
    target: DragHoverTarget,
    tileWidthPx: Float,
    tileHeightPx: Float,
    rootBounds: Rect?,
    gridBounds: Rect?,
    dockBounds: Rect?,
    gridCols: Int,
    gridRows: Int
): Offset? {
    val rLeft = rootBounds?.left ?: 0f
    val rTop = rootBounds?.top ?: 0f
    return when (target) {
        is DragHoverTarget.GridCell -> {
            if (gridBounds == null || gridBounds.width <= 0f || gridBounds.height <= 0f) null
            else {
                val cw = gridBounds.width / gridCols
                val ch = gridBounds.height / gridRows
                Offset(
                    x = (gridBounds.left - rLeft) + target.col * cw,
                    y = (gridBounds.top - rTop) + target.row * ch
                )
            }
        }
        is DragHoverTarget.AddToExistingFolder -> {
            if (gridBounds == null || gridBounds.width <= 0f || gridBounds.height <= 0f) null
            else {
                val cw = gridBounds.width / gridCols
                val ch = gridBounds.height / gridRows
                val centerX = (gridBounds.left - rLeft) + (target.col + target.colSpan * 0.5f) * cw
                val centerY = (gridBounds.top - rTop) + (target.row + target.rowSpan * 0.5f) * ch
                Offset(centerX - tileWidthPx * 0.5f, centerY - tileHeightPx * 0.5f)
            }
        }
        is DragHoverTarget.MergeWithApp -> {
            if (gridBounds == null || gridBounds.width <= 0f || gridBounds.height <= 0f) null
            else {
                val cw = gridBounds.width / gridCols
                val ch = gridBounds.height / gridRows
                Offset(
                    x = (gridBounds.left - rLeft) + target.targetShortcut.col * cw,
                    y = (gridBounds.top - rTop) + target.targetShortcut.row * ch
                )
            }
        }
        is DragHoverTarget.DockSlot -> {
            if (dockBounds == null || dockBounds.width <= 0f) null
            else {
                val slotW = dockBounds.width / MAX_DOCK_APPS
                val centerX = (dockBounds.left - rLeft) + (target.slotIndex + 0.5f) * slotW
                val centerY = (dockBounds.top - rTop) + dockBounds.height * 0.5f
                Offset(centerX - tileWidthPx * 0.5f, centerY - tileHeightPx * 0.5f)
            }
        }
        is DragHoverTarget.TopAction -> null
    }
}

private fun performDropConfirmHaptic(view: View) {
    val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.KEYBOARD_TAP
    }
    view.performHapticFeedback(code)
}

private val EmptyPopupShortcutsFlow: StateFlow<PopupShortcutsUiState> =
    MutableStateFlow(PopupShortcutsUiState())

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: LauncherUiState,
    popupShortcutsFlow: StateFlow<PopupShortcutsUiState> = EmptyPopupShortcutsFlow,
    homeButtonTick: Int = 0,
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap? = { _, _ -> null },
    widgetController: WidgetController? = null,
    onPageChanged: (Int) -> Unit = {},
    onDoubleTapEmptySpace: () -> Unit = {},
    onLaunchApp: (String, AndroidRect?, View?) -> Unit,
    onLaunchShortcut: (packageName: String, shortcutId: String, sourceBounds: AndroidRect?, anchorView: View?) -> Unit = { _, _, _, _ -> },
    onLoadShortcutsForApp: (String) -> Unit = {},
    onClearPopupShortcuts: () -> Unit = {},
    onPinShortcutToHome: (AppShortcutItem, Int) -> Unit = { _, _ -> },
    onPinShortcutAtCell: (AppShortcutItem, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    onRemovePinnedShortcut: (String) -> Unit = {},
    onRemoveAppFromHome: (itemId: String?, packageName: String?, isFromDock: Boolean) -> Unit = { _, _, _ -> },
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
    onReorderAppInFolder: (String, String, Int) -> Unit = { _, _, _ -> },
    onUpdateFolderApps: (String, List<String>) -> Unit,
    onRemoveFolder: (String) -> Unit,
    onMoveItemToPage: (String, Int) -> Unit,
    onBatchMoveItemsToPage: (Set<String>, Int) -> Unit = { _, _ -> },
    onBatchCreateFolder: (Set<String>, String, Boolean, Int) -> Unit = { _, _, _, _ -> },
    onBatchRemoveItemsFromHome: (Set<String>) -> Unit = {},
    onDropGridItemOnCell: (itemId: String, targetPage: Int, targetCol: Int, targetRow: Int) -> Unit,
    onDropExternalAppOnGrid: (pkg: String, sourceFolderId: String?, isFromDock: Boolean, targetPage: Int, targetCol: Int, targetRow: Int) -> Unit,
    onMergeAppsIntoFolder: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, isFromDock: Boolean, targetShortcutId: String) -> Unit,
    onDropAppIntoFolder: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, isFromDock: Boolean, targetFolderId: String) -> Unit,
    onDropAppOnDock: (draggedPkg: String, sourceItemId: String?, sourceFolderId: String?, sourceDockIndex: Int?, targetDockSlot: Int, fallbackPage: Int) -> Unit,
    onResizeWidget: (itemId: String, col: Int, row: Int, colSpan: Int, rowSpan: Int) -> Unit = { _, _, _, _, _ -> },
    onRemoveWidget: (itemId: String) -> Unit = {},
    onToggleHideApp: (String) -> Unit = {},
    onRenameApp: (packageName: String, newLabel: String?) -> Unit = { _, _ -> },
    onExportBackupJson: () -> String = { "" },
    onImportBackupJson: (String) -> Unit = {},
    onSetDrawerOpen: (Boolean) -> Unit,
    onSetT9SearchOpen: (Boolean) -> Unit = {},
    onUpdateDrawerQuery: (String) -> Unit,
    onDrawerScrollingChanged: (Boolean) -> Unit = {},
    onSetSettingsOpen: (Boolean) -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onResetLayout: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit = {},
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onClearToast: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Extra blank page becomes available automatically during an active drag session
    var extraDragPages by remember { mutableIntStateOf(0) }
    val pageCount = (state.pageCount.coerceAtLeast(1) + extraDragPages).coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    val modalState = remember { HomeModalState() }
    val dragState = remember { DragOverlayState() }

    MultiSelectBackHandler(modalState = modalState)

    // Observe ON_STOP imperatively so returning to Home (ON_START) triggers ZERO HomeScreen recomposition!
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (dragState.activeSource != null || dragState.isPressHeld) {
                    dragState.reset()
                }
                if (modalState.activeResizeWidgetId != null) {
                    modalState.activeResizeWidgetId = null
                }
                if (extraDragPages != 0) {
                    extraDragPages = 0
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Non-state geometry refs updated via onGloballyPositioned without triggering recomposition
    val rootBoundsHolder = remember { object { var rect: Rect? = null } }
    val gridBoundsHolder = remember { object { var rect: Rect? = null } }
    val dockBoundsHolder = remember { object { var rect: Rect? = null } }
    val topActionBoundsMap = remember { mutableMapOf<DragTopAction, Rect>() }
    val latestState by rememberUpdatedState(state)
    val itemsByPage = remember(state.items) { state.items.groupBy { it.page } }
    val stableItemsByPage = remember(itemsByPage) {
        itemsByPage.mapValues { (_, pageList) -> StableDesktopPageItems(pageList) }
    }
    val stableAppMap = remember(state.appMap) { StableAppMap(state.appMap) }
    val latestItemsByPage by rememberUpdatedState(itemsByPage)

    // Only notify ViewModel once the pager has SETTLED on a page so mid-swipe flings trigger
    // ZERO ViewModel work or HomeScreen recompositions!
    LaunchedEffect(pagerState) {
        var hasSettledOnce = false
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                MyBugLog.d("PAGER") { "settledPage=$settled pageCount=${pagerState.pageCount} dragging=${dragState.isDragging}" }
                if (hasSettledOnce) {
                    val tick = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        HapticFeedbackConstants.SEGMENT_TICK
                    } else {
                        HapticFeedbackConstants.CLOCK_TICK
                    }
                    view.performHapticFeedback(tick)
                } else {
                    hasSettledOnce = true
                }
                onPageChanged(settled)
            }
    }

    // Home button smoothly returns to Page 1
    LaunchedEffect(homeButtonTick) {
        if (homeButtonTick > 0 && pagerState.currentPage != 0 && !dragState.isDragging) {
            runCatching {
                pagerState.animateScrollToPage(
                    page = 0,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 480f
                    )
                )
            }
        }
    }

    // 350ms hover timer for Drag-to-Create Folder ring preview
    LaunchedEffect(dragState) {
        snapshotFlow { dragState.hoveringAppShortcutId }
            .distinctUntilChanged()
            .collectLatest { targetId ->
                dragState.mergeRingReady = false
                if (targetId == null) return@collectLatest
                delay(350L)
                if (dragState.hoveringAppShortcutId == targetId) {
                    dragState.mergeRingReady = true
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val currentTarget = dragState.hoverTarget
                    if (currentTarget is DragHoverTarget.MergeWithApp &&
                        currentTarget.targetShortcut.id == targetId
                    ) {
                        dragState.hoverTarget = currentTarget.copy(isReadyToMerge = true)
                        MyBugLog.d("DRAG") { "Folder merge ring READY on targetShortcut=$targetId" }
                    }
                }
            }
    }

    val lastHoverEvalPosHolder = remember { object { var pos: Offset = Offset.Unspecified } }

    fun evaluateHoverTarget(fingerPos: Offset, force: Boolean = false) {
        if (!force && lastHoverEvalPosHolder.pos != Offset.Unspecified) {
            val dx = fingerPos.x - lastHoverEvalPosHolder.pos.x
            val dy = fingerPos.y - lastHoverEvalPosHolder.pos.y
            if (dx * dx + dy * dy < 9f) return
        }
        lastHoverEvalPosHolder.pos = fingerPos
        val pageIdx = pagerState.currentPage
        evaluateHomeHoverTarget(
            dragState = dragState,
            fingerPos = fingerPos,
            curState = latestState,
            currentPageItems = latestItemsByPage[pageIdx].orEmpty(),
            currentPage = pageIdx,
            gridBounds = gridBoundsHolder.rect,
            dockBounds = dockBoundsHolder.rect,
            topActionBoundsMap = topActionBoundsMap,
            view = view
        )
    }

    // Cross-Page Dragging edge dwell loop isolated in a zero-UI child composable so
    // dragState.activeSource transitions NEVER recompose HomeScreen!
    val edgeThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }
    DragEdgeScrollEffect(
        dragState = dragState,
        pagerState = pagerState,
        edgeThresholdPx = edgeThresholdPx,
        rootBoundsProvider = { rootBoundsHolder.rect },
        basePageCountProvider = { latestState.pageCount.coerceAtLeast(1) },
        extraDragPagesProvider = { extraDragPages },
        onRequestExtraDragPage = { if (extraDragPages < 1) extraDragPages = 1 },
        onEvaluateHover = { pos -> evaluateHoverTarget(pos, force = true) },
        view = view
    )

    fun startDragSession(
        pointerId: PointerId?,
        source: DragSourceItem,
        fingerPos: Offset,
        grabOffset: Offset,
        tileBounds: Rect,
        requiresFolderExitFirst: Boolean = false
    ) {
        if (latestState.settings.lockDesktop) return
        modalState.dismissTransientMenusForDrag()
        dragState.snapBack?.let { pending ->
            dragState.snapBack = null
            pending.onCommit()
        }

        topActionBoundsMap.clear()
        lastHoverEvalPosHolder.pos = Offset.Unspecified
        dragState.activePointerId = pointerId
        dragState.grabOffset = grabOffset
        dragState.tileWidthPx = tileBounds.width.coerceAtLeast(120f)
        dragState.tileHeightPx = tileBounds.height.coerceAtLeast(120f)
        dragState.hasExitedExpandedFolder = !requiresFolderExitFirst
        dragState.fingerPos = fingerPos
        dragState.isPressHeld = true
        dragState.activeSource = source
        MyBugLog.d("DRAG") {
            "startDragSession source=$source ptr=${pointerId?.value} pos=(${fingerPos.x.toInt()},${fingerPos.y.toInt()}) page=${pagerState.currentPage}"
        }
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        evaluateHoverTarget(fingerPos, force = true)
    }

    fun moveDragSession(fingerPos: Offset) {
        dragState.fingerPos = fingerPos
        if (dragState.activeSource is DragSourceItem.ExpandedFolderApp && !dragState.hasExitedExpandedFolder) {
            val cardBounds = dragState.expandedFolderCardBounds
            if (cardBounds != null && !cardBounds.contains(fingerPos)) {
                dragState.hasExitedExpandedFolder = true
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                MyBugLog.d("DRAG") { "ExpandedFolderApp exited folder card -> revealing Home grid" }
                evaluateHoverTarget(fingerPos, force = true)
                return
            }
        }
        evaluateHoverTarget(fingerPos)
    }

    fun finishDragSession(commitDrop: Boolean) {
        val source = dragState.activeSource
        val target = dragState.hoverTarget
        val rLeft = rootBoundsHolder.rect?.left ?: 0f
        val rTop = rootBoundsHolder.rect?.top ?: 0f
        val releaseFromOffset = Offset(
            x = dragState.fingerPos.x - rLeft - dragState.grabOffset.x,
            y = dragState.fingerPos.y - rTop - dragState.grabOffset.y
        )
        val tileW = dragState.tileWidthPx
        val tileH = dragState.tileHeightPx

        MyBugLog.d("DRAG") {
            "finishDragSession commit=$commitDrop source=$source target=$target page=${pagerState.currentPage}"
        }
        dragState.reset()
        topActionBoundsMap.clear()

        if (!commitDrop || source == null || target == null) {
            extraDragPages = 0
            return
        }

        if (target is DragHoverTarget.TopAction) {
            performDropConfirmHaptic(view)
            when (target.action) {
                DragTopAction.APP_INFO -> source.packageNameOrNull?.let { onOpenAppInfo(it) }
                DragTopAction.UNINSTALL -> source.packageNameOrNull?.let { onUninstallApp(it) }
                DragTopAction.REMOVE_FROM_HOME -> onRemoveAppFromHome(
                    source.itemIdOrNull,
                    source.packageNameOrNull,
                    source is DragSourceItem.DockApp
                )
                DragTopAction.REMOVE_SHORTCUT -> (source as? DragSourceItem.GridPinnedShortcut)?.let {
                    onRemovePinnedShortcut(it.shortcut.id)
                }
                DragTopAction.REMOVE_FOLDER -> (source as? DragSourceItem.GridFolder)?.let {
                    onRemoveFolder(it.folder.id)
                }
                DragTopAction.REMOVE_WIDGET -> (source as? DragSourceItem.GridWidget)?.let {
                    widgetController?.delete(it.widget.appWidgetId)
                    onRemoveWidget(it.widget.id)
                }
            }
            extraDragPages = 0
            return
        }

        val currentPage = pagerState.currentPage
        val commitAction: () -> Unit = {
            commitDragDropTarget(
                source = source,
                target = target,
                currentPage = currentPage,
                onMergeAppsIntoFolder = onMergeAppsIntoFolder,
                onDropGridItemOnCell = onDropGridItemOnCell,
                onDropExternalAppOnGrid = onDropExternalAppOnGrid,
                onPinShortcutAtCell = onPinShortcutAtCell,
                onDropAppIntoFolder = onDropAppIntoFolder,
                onDropAppOnDock = onDropAppOnDock
            )
            extraDragPages = 0
        }

        performDropConfirmHaptic(view)

        val gridCols = latestState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        val gridRows = latestState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
        val targetSnapOffset = computeHomeTargetSnapOffset(
            target = target,
            tileWidthPx = tileW,
            tileHeightPx = tileH,
            rootBounds = rootBoundsHolder.rect,
            gridBounds = gridBoundsHolder.rect,
            dockBounds = dockBoundsHolder.rect,
            gridCols = gridCols,
            gridRows = gridRows
        )
        if (targetSnapOffset != null && (targetSnapOffset - releaseFromOffset).getDistance() > 4f) {
            dragState.snapBack = SnapBackAnimationState(
                source = source,
                hoverTarget = target,
                fromOffset = releaseFromOffset,
                targetOffset = targetSnapOffset,
                tileWidthPx = tileW,
                tileHeightPx = tileH,
                onCommit = commitAction
            )
        } else {
            commitAction()
        }
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearToast()
    }

    val latestMoveDrag by rememberUpdatedState(::moveDragSession)
    val latestFinishDrag by rememberUpdatedState(::finishDragSession)

    val gridPadHPx = remember(density) { with(density) { 10.dp.toPx() } }
    val gridPadVPx = remember(density) { with(density) { 4.dp.toPx() } }
    val verticalSwipeThresholdPx = remember(density) { with(density) { 26.dp.toPx() } }
    val verticalFlickMinPx = remember(density) { with(density) { 18.dp.toPx() } }

    val activeNotificationCounts = if (state.settings.notificationBadgesEnabled) {
        state.notificationCounts
    } else {
        emptyMap()
    }
    val activeIconShape = state.settings.iconShape
    val activeBadgeMode = state.settings.notificationBadgeMode
    val activeGridCols = state.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
    val activeGridRows = state.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
    val activeIconSize = (HOME_ICON_SIZE * state.settings.iconScale).coerceIn(44.dp, 64.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    rootBoundsHolder.rect = coords.boundsInRoot()
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (dragState.activeSource == null) continue
                        val trackedId = dragState.activePointerId ?: continue
                        val change = event.changes.firstOrNull { it.id == trackedId }
                        if (change != null) {
                            val rTopLeft = rootBoundsHolder.rect?.topLeft ?: Offset.Zero
                            val posInRoot = rTopLeft + change.position
                            change.consume()
                            if (!change.pressed) {
                                val shouldCommit = dragState.hasExitedExpandedFolder
                                MyBugLog.d("DRAG") {
                                    "Root UP ptr=${trackedId.value} pos=(${posInRoot.x.toInt()},${posInRoot.y.toInt()}) commit=$shouldCommit"
                                }
                                latestMoveDrag(posInRoot)
                                latestFinishDrag(shouldCommit)
                            } else {
                                latestMoveDrag(posInRoot)
                            }
                        } else {
                            val anyPressed = event.changes.any { it.pressed }
                            if (!anyPressed) {
                                MyBugLog.w("DRAG") {
                                    "Root watchdog: tracked ptr=${trackedId.value} gone & no pressed pointers -> finishing drag"
                                }
                                latestFinishDrag(dragState.hasExitedExpandedFolder)
                            } else if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
                                MyBugLog.w("DRAG") {
                                    "Root watchdog: fresh DOWN while tracked ptr=${trackedId.value} missing -> cancel drag"
                                }
                                latestFinishDrag(false)
                            }
                        }
                    }
                }
            }
            .background(Color.Transparent)
    ) {
        var isDrawerSettledOpaque by remember { mutableStateOf(false) }
        var isSettingsSettledOpaque by remember { mutableStateOf(false) }
        val desktopOccluded = (state.isDrawerOpen && state.settings.appDrawerEnabled && isDrawerSettledOpaque) ||
            (state.isSettingsOpen && isSettingsSettledOpaque)

        if (state.isLoading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            val anyStateOverlayOpen by rememberUpdatedState(
                state.expandedFolderId != null ||
                    (state.isDrawerOpen && state.settings.appDrawerEnabled) ||
                    state.isT9SearchOpen ||
                    state.isSettingsOpen
            )

            val desktopPageConfig = remember(
                state.settings.showClockHeader,
                state.settings.showHomeLabels,
                state.settings.lockDesktop,
                state.iconCacheVersion,
                activeIconShape,
                activeBadgeMode,
                activeGridCols,
                activeGridRows,
                activeIconSize
            ) {
                DesktopPageConfig(
                    showClockHeader = state.settings.showClockHeader,
                    showHomeLabels = state.settings.showHomeLabels,
                    lockDesktop = state.settings.lockDesktop,
                    iconCacheVersion = state.iconCacheVersion,
                    iconShape = activeIconShape,
                    badgeMode = activeBadgeMode,
                    gridColumns = activeGridCols,
                    gridRows = activeGridRows,
                    iconSize = activeIconSize
                )
            }

            val desktopPageCallbacks = remember(
                iconProvider,
                shortcutIconProvider,
                widgetController,
                view,
                onLaunchApp,
                onLaunchShortcut,
                onLoadShortcutsForApp,
                onOpenFolder,
                onResizeWidget,
                onRemoveWidget,
                onDoubleTapEmptySpace,
                onSetSettingsOpen
            ) {
                DesktopPageCallbacks(
                    iconProvider = iconProvider,
                    shortcutIconProvider = shortcutIconProvider,
                    gridOriginProvider = { gridBoundsHolder.rect?.topLeft ?: Offset.Zero },
                    onPressHoldChange = { held -> dragState.isPressHeld = held },
                    onStartDragItem = { ptrId, source, fingerPos, grabOffset, bounds ->
                        startDragSession(ptrId, source, fingerPos, grabOffset, bounds)
                    },
                    onMoveDragItem = { fingerPos -> moveDragSession(fingerPos) },
                    onEndDragItem = { finishDragSession(commitDrop = true) },
                    onCancelDragItem = { finishDragSession(commitDrop = false) },
                    isRootTrackingDrag = { dragState.activePointerId != null && dragState.activeSource != null },
                    onSelectResizeWidget = { widgetId -> modalState.activeResizeWidgetId = widgetId },
                    onResizeWidget = onResizeWidget,
                    onRemoveWidget = { widgetId ->
                        val item = latestState.items.filterIsInstance<DesktopItem.WidgetItem>()
                            .firstOrNull { it.id == widgetId }
                        if (item != null) {
                            widgetController?.delete(item.appWidgetId)
                        }
                        modalState.activeResizeWidgetId = null
                        onRemoveWidget(widgetId)
                    },
                    onLaunchApp = { pkg, col, row, exactBounds ->
                        val sourceRect = exactBounds.toAndroidRect() ?: run {
                            val g = gridBoundsHolder.rect
                            if (g != null && g.width > 0f && g.height > 0f) {
                                val cols = latestState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
                                val rows = latestState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
                                val cwPx = g.width / cols
                                val chPx = g.height / rows
                                AndroidRect(
                                    (g.left + col * cwPx).toInt(),
                                    (g.top + row * chPx).toInt(),
                                    (g.left + (col + 1) * cwPx).toInt(),
                                    (g.top + (row + 1) * chPx).toInt()
                                )
                            } else null
                        }
                        onLaunchApp(pkg, sourceRect, view)
                    },
                    onLaunchPinnedShortcut = { pinned, col, row ->
                        val g = gridBoundsHolder.rect
                        val sourceRect = if (g != null && g.width > 0f && g.height > 0f) {
                            val cols = latestState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
                            val rows = latestState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
                            val cwPx = g.width / cols
                            val chPx = g.height / rows
                            AndroidRect(
                                (g.left + col * cwPx).toInt(),
                                (g.top + row * chPx).toInt(),
                                (g.left + (col + 1) * cwPx).toInt(),
                                (g.top + (row + 1) * chPx).toInt()
                            )
                        } else null
                        onLaunchShortcut(pinned.packageName, pinned.shortcutId, sourceRect, view)
                    },
                    onPreLongPressApp = onLoadShortcutsForApp,
                    onLongPressApp = { shortcut, bounds ->
                        modalState.appMenuTarget = AppMenuTarget(
                            packageName = shortcut.packageName,
                            itemId = shortcut.id,
                            isInDock = shortcut.packageName in latestState.dockPackages,
                            anchorBounds = bounds
                        )
                    },
                    onLongPressPinnedShortcut = { pinned, bounds ->
                        modalState.pinnedShortcutMenuTarget = PinnedShortcutMenuTarget(
                            shortcut = pinned,
                            anchorBounds = bounds
                        )
                    },
                    onOpenFolder = { folderId, originBounds ->
                        modalState.expandedFolderOriginBounds = originBounds
                        onOpenFolder(folderId)
                    },
                    onLongPressFolder = { folder, bounds ->
                        modalState.folderMenuTarget = FolderMenuTarget(
                            folder = folder,
                            anchorBounds = bounds
                        )
                    },
                    onToggleSelectItem = { itemId ->
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        val cur = modalState.selectedItemIds
                        modalState.selectedItemIds = if (itemId in cur) cur - itemId else cur + itemId
                    },
                    onEmptyTap = {
                        if (modalState.showDesktopMenu) {
                            modalState.showDesktopMenu = false
                        } else if (modalState.activeResizeWidgetId != null) {
                            modalState.activeResizeWidgetId = null
                        }
                    },
                    onEmptyDoubleTap = {
                        if (!modalState.multiSelectMode && latestState.settings.doubleTapToLock) {
                            onDoubleTapEmptySpace()
                        }
                    },
                    onEmptyLongPress = {
                        if (!modalState.multiSelectMode) {
                            modalState.activeResizeWidgetId = null
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            modalState.showDesktopMenu = true
                        }
                    },
                    onHeaderCreateFolder = {
                        modalState.createFolderPreselectedPkg = null
                        modalState.showCreateFolderDialog = true
                    },
                    onHeaderOpenSettings = { onSetSettingsOpen(true) }
                )
            }

            val homeColumnBoundsHolder = remember { object { var rect: Rect? = null } }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        if (!desktopOccluded) {
                            drawContent()
                        }
                    }
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            homeColumnBoundsHolder.rect = coords.boundsInRoot()
                        }
                    }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            val gestureBlocked = anyStateOverlayOpen ||
                                dragState.isDragging ||
                                dragState.isPressHeld ||
                                modalState.showWidgetPicker ||
                                modalState.showDesktopMenu ||
                                modalState.multiSelectMode ||
                                modalState.activeResizeWidgetId != null
                            if (gestureBlocked) {
                                return@awaitEachGesture
                            }
                            val startPos = down.position
                            val downTimeMs = down.uptimeMillis
                            var widgetChecked = false
                            var startedOnWidget = false
                            var verticalLocked = false
                            val slop = viewConfiguration.touchSlop

                            fun checkStartedOnWidget(): Boolean {
                                if (widgetChecked) return startedOnWidget
                                widgetChecked = true
                                val colOrigin = homeColumnBoundsHolder.rect?.topLeft
                                    ?: rootBoundsHolder.rect?.topLeft
                                    ?: Offset.Zero
                                val startRoot = colOrigin + startPos
                                val g = gridBoundsHolder.rect
                                if (g != null && g.width > 0f && g.height > 0f && g.contains(startRoot)) {
                                    val pageItems = latestItemsByPage[pagerState.currentPage]
                                    if (pageItems != null) {
                                        val cols = latestState.settings.gridColumns
                                            .coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
                                        val rows = latestState.settings.gridRows
                                            .coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
                                        val col = (((startRoot.x - g.left) / g.width) * cols)
                                            .toInt().coerceIn(0, cols - 1)
                                        val row = (((startRoot.y - g.top) / g.height) * rows)
                                            .toInt().coerceIn(0, rows - 1)
                                        startedOnWidget = pageItems.any { item ->
                                            item is DesktopItem.WidgetItem &&
                                                col >= item.col && col < item.col + item.colSpan &&
                                                row >= item.row && row < item.row + item.rowSpan
                                        }
                                    }
                                }
                                return startedOnWidget
                            }

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (dragState.isDragging || dragState.isPressHeld) break
                                if (event.changes.count { it.pressed } > 1) break
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                val dx = change.position.x - startPos.x
                                val dy = change.position.y - startPos.y
                                val absDx = abs(dx)
                                val absDy = abs(dy)

                                if (!verticalLocked) {
                                    // Let horizontal page swipes proceed uninterrupted once clearly horizontal
                                    // or once HorizontalPager has already started scrolling horizontally.
                                    if (abs(pagerState.currentPageOffsetFraction) > 0.05f) break
                                    if (absDx > slop * 2.4f && absDx > absDy * 1.45f) break

                                    if (absDy > slop * 1.1f && absDy > absDx * 1.15f) {
                                        if (checkStartedOnWidget()) break
                                        val willHandleVertical = dy < 0f || latestState.settings.swipeDownNotifications
                                        if (willHandleVertical && absDy > slop * 1.5f && absDy > absDx * 1.35f) {
                                            verticalLocked = true
                                        }
                                    }
                                }

                                if (verticalLocked) {
                                    change.consume()
                                }

                                val elapsedMs = (change.uptimeMillis - downTimeMs).coerceAtLeast(1L)
                                val crossedDistance = absDy >= verticalSwipeThresholdPx &&
                                    absDy > absDx * 1.05f
                                val fastFlick = !change.pressed &&
                                    absDy >= verticalFlickMinPx &&
                                    absDy > absDx * 1.15f &&
                                    elapsedMs <= 280L

                                if (crossedDistance || fastFlick) {
                                    if (checkStartedOnWidget()) break

                                    val shouldTrigger = dy < 0f || latestState.settings.swipeDownNotifications
                                    if (shouldTrigger) {
                                        change.consume()
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        if (dy < 0f) {
                                            if (latestState.settings.appDrawerEnabled) {
                                                onSetDrawerOpen(true)
                                            } else {
                                                onSetT9SearchOpen(true)
                                            }
                                        } else {
                                            expandSystemNotificationsPanel(context)
                                        }
                                        // Drain remaining pointer frames until lift so child tiles don't also tap
                                        if (change.pressed) {
                                            while (true) {
                                                val tail = awaitPointerEvent(PointerEventPass.Initial)
                                                val c = tail.changes.firstOrNull { it.id == down.id } ?: break
                                                c.consume()
                                                if (!c.pressed) break
                                            }
                                        }
                                    }
                                    break
                                }

                                if (!change.pressed) break
                            }
                        }
                    }
                    .then(
                        if (state.settings.showStatusBar) {
                            Modifier.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                        } else Modifier
                    )
                    .then(
                        if (state.settings.showNavigationBar) {
                            Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                        } else Modifier
                    )
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val b = coords.boundsInRoot()
                                gridBoundsHolder.rect = Rect(
                                    left = b.left + gridPadHPx,
                                    top = b.top + gridPadVPx,
                                    right = (b.right - gridPadHPx).coerceAtLeast(b.left + 1f),
                                    bottom = (b.bottom - gridPadVPx).coerceAtLeast(b.top + 1f)
                                )
                            }
                        }
                ) {
                    val cellWidth = ((maxWidth - 20.dp) / activeGridCols).coerceAtLeast(48.dp)
                    val cellHeight = ((maxHeight - 8.dp) / activeGridRows).coerceAtLeast(56.dp)

                    val stableNotificationCounts = remember(activeNotificationCounts) {
                        StableNotificationCounts(activeNotificationCounts)
                    }

                    DesktopPagerHost(
                        pagerState = pagerState,
                        pageCount = pageCount,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        stableItemsByPage = stableItemsByPage,
                        stableAppMap = stableAppMap,
                        desktopPageConfig = desktopPageConfig,
                        stableNotificationCounts = stableNotificationCounts,
                        widgetController = widgetController,
                        dragState = dragState,
                        modalState = modalState,
                        callbacks = desktopPageCallbacks
                    )
                }

                if (state.settings.appDrawerEnabled) {
                    val isLightWall = LocalWallpaperIsLight.current
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSetDrawerOpen(true) }
                            .padding(vertical = 6.dp)
                            .testTag("open_app_drawer_pill")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Open App Drawer",
                            tint = if (isLightWall) Color(0xBB14161A) else TextPrimary.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                PageIndicatorDots(
                    pageCount = pageCount,
                    pagePositionProvider = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
                    onSelectPage = { targetPage ->
                        coroutineScope.launch {
                            runCatching { pagerState.animateScrollToPage(targetPage) }
                        }
                    },
                    onLongPress = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        modalState.showDesktopMenu = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 14.dp)
                )

                HomeBottomDockOrBatchBar(
                    state = state,
                    modalState = modalState,
                    dragState = dragState,
                    activeIconShape = activeIconShape,
                    activeBadgeMode = activeBadgeMode,
                    activeNotificationCounts = activeNotificationCounts,
                    activeIconSize = activeIconSize,
                    iconProvider = iconProvider,
                    dockBoundsProvider = { dockBoundsHolder.rect },
                    onUpdateDockBounds = { bounds -> dockBoundsHolder.rect = bounds },
                    onStartDragDockApp = { ptrId, pkg, slotIdx, fingerPos, grabOffset, bounds ->
                        startDragSession(
                            pointerId = ptrId,
                            source = DragSourceItem.DockApp(pkg, slotIdx),
                            fingerPos = fingerPos,
                            grabOffset = grabOffset,
                            tileBounds = bounds
                        )
                    },
                    onLaunchApp = { pkg, sourceRect -> onLaunchApp(pkg, sourceRect, view) },
                    onPreLongPressApp = onLoadShortcutsForApp,
                    onBatchRemoveItemsFromHome = onBatchRemoveItemsFromHome,
                    view = view
                )
            }
        }

        val overlayCallbacks = remember(
            iconProvider,
            shortcutIconProvider,
            onCloseFolder,
            onLaunchApp,
            onRenameFolder,
            onReorderAppInFolder,
            onToggleFolderSize,
            onUpdateDrawerQuery,
            onDrawerScrollingChanged,
            onSetDrawerOpen,
            onSetT9SearchOpen,
            onSetSettingsOpen,
            onUpdateSettings,
            onToggleHideApp,
            onExportBackupJson,
            onImportBackupJson,
            onOpenOverlaySettings,
            onOpenAccessibilitySettings,
            onOpenNotificationListenerSettings,
            onOpenDefaultHomeSettings,
            onOpenDeveloperOptions,
            onPreviewTapDot,
            onRefreshPermissions,
            onResetLayout
        ) {
            HomeOverlayCallbacks(
                iconProvider = iconProvider,
                shortcutIconProvider = shortcutIconProvider,
                onStartDragFolderApp = { ptrId, source, fingerPos, grabOffset, bounds ->
                    startDragSession(
                        pointerId = ptrId,
                        source = source,
                        fingerPos = fingerPos,
                        grabOffset = grabOffset,
                        tileBounds = bounds,
                        requiresFolderExitFirst = true
                    )
                },
                onCloseFolder = onCloseFolder,
                onLaunchApp = onLaunchApp,
                onRenameFolder = onRenameFolder,
                onReorderAppInFolder = onReorderAppInFolder,
                onToggleFolderSize = onToggleFolderSize,
                onUpdateDrawerQuery = onUpdateDrawerQuery,
                onDrawerScrollingChanged = onDrawerScrollingChanged,
                onSetDrawerOpen = onSetDrawerOpen,
                onDrawerSettledOpaqueChange = { isDrawerSettledOpaque = it },
                onSetT9SearchOpen = onSetT9SearchOpen,
                onSetSettingsOpen = onSetSettingsOpen,
                onSettingsSettledOpaqueChange = { isSettingsSettledOpaque = it },
                onUpdateSettings = onUpdateSettings,
                onToggleHideApp = onToggleHideApp,
                onExportBackupJson = onExportBackupJson,
                onImportBackupJson = onImportBackupJson,
                onOpenOverlaySettings = onOpenOverlaySettings,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
                onOpenDefaultHomeSettings = onOpenDefaultHomeSettings,
                onOpenDeveloperOptions = onOpenDeveloperOptions,
                onPreviewTapDot = onPreviewTapDot,
                onRefreshPermissions = onRefreshPermissions,
                onResetLayout = onResetLayout
            )
        }

        val dialogCallbacks = remember(
            iconProvider,
            shortcutIconProvider,
            pagerState,
            onLoadShortcutsForApp,
            onClearPopupShortcuts,
            onLaunchShortcut,
            onPinShortcutToHome,
            onRemovePinnedShortcut,
            onLaunchAppFloating,
            onOpenAppInfo,
            onUninstallApp,
            onCreateFolder,
            onAddAppToFolder,
            onAddAppShortcutToHome,
            onToggleFolderSize,
            onRenameFolder,
            onUpdateFolderApps,
            onRemoveFolder,
            onMoveItemToPage,
            onBatchMoveItemsToPage,
            onBatchCreateFolder,
            onToggleHideApp,
            onRenameApp
        ) {
            HomeDialogCallbacks(
                iconProvider = iconProvider,
                shortcutIconProvider = shortcutIconProvider,
                onScrollToPage = { targetPage -> pagerState.animateScrollToPage(targetPage) },
                onLoadShortcutsForApp = onLoadShortcutsForApp,
                onClearPopupShortcuts = onClearPopupShortcuts,
                onStartDragShortcut = { ptrId, shortcut, rootPos, grabOffset, bounds ->
                    startDragSession(
                        pointerId = ptrId,
                        source = DragSourceItem.PopupShortcut(shortcut),
                        fingerPos = rootPos,
                        grabOffset = grabOffset,
                        tileBounds = bounds
                    )
                },
                onLaunchShortcut = onLaunchShortcut,
                onPinShortcutToHome = onPinShortcutToHome,
                onRemovePinnedShortcut = onRemovePinnedShortcut,
                onLaunchAppFloating = onLaunchAppFloating,
                onOpenAppInfo = onOpenAppInfo,
                onUninstallApp = onUninstallApp,
                onCreateFolder = onCreateFolder,
                onAddAppToFolder = onAddAppToFolder,
                onAddAppShortcutToHome = onAddAppShortcutToHome,
                onToggleFolderSize = onToggleFolderSize,
                onRenameFolder = onRenameFolder,
                onUpdateFolderApps = onUpdateFolderApps,
                onRemoveFolder = onRemoveFolder,
                onMoveItemToPage = onMoveItemToPage,
                onBatchMoveItemsToPage = onBatchMoveItemsToPage,
                onBatchCreateFolder = onBatchCreateFolder,
                onToggleHideApp = onToggleHideApp,
                onRenameApp = onRenameApp
            )
        }

        val rootBoundsProvider = remember { { rootBoundsHolder.rect } }
        val gridBoundsProvider = remember { { gridBoundsHolder.rect } }
        val currentPageProvider = remember(pagerState) { { pagerState.currentPage } }

        HomeOverlaysHost(
            state = state,
            modalState = modalState,
            dragState = dragState,
            rootBoundsProvider = rootBoundsProvider,
            gridBoundsProvider = gridBoundsProvider,
            topActionBoundsMap = topActionBoundsMap,
            currentPageProvider = currentPageProvider,
            pageCount = pageCount,
            activeIconShape = activeIconShape,
            activeBadgeMode = activeBadgeMode,
            activeNotificationCounts = activeNotificationCounts,
            activeGridCols = activeGridCols,
            activeGridRows = activeGridRows,
            activeIconSize = activeIconSize,
            widgetController = widgetController,
            context = context,
            view = view,
            callbacks = overlayCallbacks
        )

        HomeDialogsHost(
            state = state,
            popupShortcutsFlow = popupShortcutsFlow,
            modalState = modalState,
            rootBoundsProvider = rootBoundsProvider,
            currentPageProvider = currentPageProvider,
            activeIconShape = activeIconShape,
            view = view,
            coroutineScope = coroutineScope,
            callbacks = dialogCallbacks
        )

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

@Composable
private fun MultiSelectBackHandler(modalState: HomeModalState) {
    val active by remember { derivedStateOf { modalState.multiSelectMode } }
    BackHandler(enabled = active) {
        modalState.clearMultiSelect()
    }
}

@Composable
private fun DragEdgeScrollEffect(
    dragState: DragOverlayState,
    pagerState: PagerState,
    edgeThresholdPx: Float,
    rootBoundsProvider: () -> Rect?,
    basePageCountProvider: () -> Int,
    extraDragPagesProvider: () -> Int,
    onRequestExtraDragPage: () -> Unit,
    onEvaluateHover: (Offset) -> Unit,
    view: View
) {
    val isDraggingActive by remember { derivedStateOf { dragState.activeSource != null } }
    LaunchedEffect(isDraggingActive) {
        if (!isDraggingActive) return@LaunchedEffect
        var holdDir = 0
        var holdStartMs = 0L
        while (dragState.activeSource != null) {
            delay(50L)
            val rBounds = rootBoundsProvider()
            if (dragState.activeSource == null || !dragState.hasExitedExpandedFolder ||
                rBounds == null || rBounds.width <= 0f || pagerState.isScrollInProgress
            ) {
                holdDir = 0
                continue
            }
            val fx = dragState.fingerPos.x
            val dir = when {
                fx - rBounds.left <= edgeThresholdPx -> -1
                rBounds.right - fx <= edgeThresholdPx -> 1
                else -> 0
            }
            val now = SystemClock.uptimeMillis()
            if (dir == 0) {
                holdDir = 0
            } else if (dir != holdDir) {
                holdDir = dir
                holdStartMs = now
                MyBugLog.d("DRAG") { "Edge dwell started dir=$dir page=${pagerState.currentPage} fx=${fx.toInt()}" }
            } else if (now - holdStartMs >= 450L) {
                val cur = pagerState.currentPage
                if (dir < 0 && cur > 0) {
                    MyBugLog.d("DRAG") { "Edge scroll LEFT $cur -> ${cur - 1}" }
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    runCatching { pagerState.animateScrollToPage(cur - 1) }
                    onEvaluateHover(dragState.fingerPos)
                    holdStartMs = SystemClock.uptimeMillis() + 220L
                } else if (dir > 0) {
                    val maxBasePages = basePageCountProvider()
                    if (cur + 1 >= maxBasePages + extraDragPagesProvider() && extraDragPagesProvider() < 1) {
                        onRequestExtraDragPage()
                    }
                    val maxAllowedPage = maxBasePages + extraDragPagesProvider() - 1
                    val targetPage = (cur + 1).coerceAtMost(maxAllowedPage)
                    if (targetPage > cur) {
                        MyBugLog.d("DRAG") { "Edge scroll RIGHT $cur -> $targetPage (extraPages=${extraDragPagesProvider()})" }
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        runCatching { pagerState.animateScrollToPage(targetPage) }
                        onEvaluateHover(dragState.fingerPos)
                    }
                    holdStartMs = SystemClock.uptimeMillis() + 220L
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopPagerHost(
    pagerState: PagerState,
    pageCount: Int,
    cellWidth: Dp,
    cellHeight: Dp,
    stableItemsByPage: Map<Int, StableDesktopPageItems>,
    stableAppMap: StableAppMap,
    desktopPageConfig: DesktopPageConfig,
    stableNotificationCounts: StableNotificationCounts,
    widgetController: WidgetController?,
    dragState: DragOverlayState,
    modalState: HomeModalState,
    callbacks: DesktopPageCallbacks
) {
    // Snappy yet silky 60Hz/120Hz Realme UI / Pixel Launcher fling settle curve:
    // stiffness=520f + 0.22f threshold settles rapid back-to-back flicks ~18% faster with 0 bounce.
    val pagerFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapPositionalThreshold = 0.22f,
        snapAnimationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f
        )
    )
    val userScrollEnabled by remember {
        derivedStateOf {
            !dragState.isPressHeld &&
                dragState.activeSource == null &&
                modalState.activeResizeWidgetId == null
        }
    }
    // Keep at most 1 adjacent page warm so widgets/pages off-screen don't bloat GPU/SF layers.
    val targetBeyondPages = if (pageCount > 1) 1 else 0
    var warmBeyondPages by remember { mutableIntStateOf(0) }
    LaunchedEffect(targetBeyondPages) {
        if (warmBeyondPages >= targetBeyondPages) {
            warmBeyondPages = targetBeyondPages
            return@LaunchedEffect
        }
        if (warmBeyondPages == 0) {
            delay(160L)
            warmBeyondPages = 1.coerceAtMost(targetBeyondPages)
        }
        if (warmBeyondPages < targetBeyondPages) {
            delay(220L)
            warmBeyondPages = targetBeyondPages
        }
    }

    HorizontalPager(
        state = pagerState,
        key = { it },
        flingBehavior = pagerFlingBehavior,
        userScrollEnabled = userScrollEnabled,
        beyondViewportPageCount = warmBeyondPages,
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_horizontal_pager")
    ) { pageIndex ->
        val pageItems = stableItemsByPage[pageIndex] ?: StableDesktopPageItems.EMPTY
        Box(modifier = Modifier.fillMaxSize().graphicsLayer {}) {
            DesktopPageGrid(
                pageIndex = pageIndex,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                stableItems = pageItems,
                stableAppMap = stableAppMap,
                config = desktopPageConfig,
                stableNotificationCounts = stableNotificationCounts,
                widgetController = widgetController,
                dragState = dragState,
                modalState = modalState,
                callbacks = callbacks
            )
        }
    }
}

@Composable
private fun HomeBottomDockOrBatchBar(
    state: LauncherUiState,
    modalState: HomeModalState,
    dragState: DragOverlayState,
    activeIconShape: com.example.data.IconShape,
    activeBadgeMode: com.example.data.NotificationBadgeMode,
    activeNotificationCounts: Map<String, Int>,
    activeIconSize: Dp,
    iconProvider: (String) -> ImageBitmap?,
    dockBoundsProvider: () -> Rect?,
    onUpdateDockBounds: (Rect) -> Unit,
    onStartDragDockApp: (PointerId?, String, Int, Offset, Offset, Rect) -> Unit,
    onLaunchApp: (String, AndroidRect?) -> Unit,
    onPreLongPressApp: (String) -> Unit,
    onBatchRemoveItemsFromHome: (Set<String>) -> Unit,
    view: View
) {
    // Only invalidate the Dock when a Dock app itself is being dragged (not unrelated grid drags!)
    val dockDragSource by remember {
        derivedStateOf {
            (dragState.activeSource ?: dragState.snapBack?.source) as? DragSourceItem.DockApp
        }
    }
    val hoveredDockSlot by remember {
        derivedStateOf { (dragState.hoverTarget as? DragHoverTarget.DockSlot)?.slotIndex }
    }

    if (modalState.multiSelectMode) {
        val selected = modalState.selectedItemIds
        val hasSelectedApp = state.items.any { it.id in selected && it is DesktopItem.AppShortcut }
        val canRemoveAny = state.items.any { item ->
            item.id in selected && (
                item is DesktopItem.PinnedShortcut ||
                    (state.settings.appDrawerEnabled && item is DesktopItem.AppShortcut)
                )
        }
        MultiSelectActionBar(
            selectedCount = selected.size,
            canCreateFolder = hasSelectedApp,
            canRemoveFromHome = canRemoveAny,
            onMoveToPage = { modalState.showBatchMovePageDialog = true },
            onCreateFolder = { modalState.showBatchCreateFolderDialog = true },
            onRemoveFromHome = {
                onBatchRemoveItemsFromHome(selected)
                modalState.clearMultiSelect()
            },
            onDone = { modalState.clearMultiSelect() },
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp)
        )
    } else {
        PersistentDockBar(
            dockPackages = state.dockPackages,
            appMap = state.appMap,
            lockDesktop = state.settings.lockDesktop,
            iconCacheVersion = state.iconCacheVersion,
            iconShape = activeIconShape,
            notificationCounts = activeNotificationCounts,
            badgeMode = activeBadgeMode,
            iconProvider = iconProvider,
            activeDragSource = dockDragSource,
            hoveredDockSlot = hoveredDockSlot,
            onUpdateDockBounds = onUpdateDockBounds,
            onPressHoldChange = { held -> dragState.isPressHeld = held },
            onStartDragDockApp = onStartDragDockApp,
            isRootTrackingDrag = { dragState.activePointerId != null && dragState.activeSource != null },
            onLaunchApp = { pkg, slotIdx ->
                val d = dockBoundsProvider()
                val sourceRect = if (d != null && d.width > 0f) {
                    val slotW = d.width / MAX_DOCK_APPS
                    AndroidRect(
                        (d.left + slotIdx * slotW).toInt(),
                        d.top.toInt(),
                        (d.left + (slotIdx + 1) * slotW).toInt(),
                        d.bottom.toInt()
                    )
                } else null
                onLaunchApp(pkg, sourceRect)
            },
            onPreLongPressApp = onPreLongPressApp,
            onLongPressApp = { pkg, bounds ->
                modalState.appMenuTarget = AppMenuTarget(
                    packageName = pkg,
                    itemId = null,
                    isInDock = true,
                    anchorBounds = bounds
                )
            },
            onEmptyLongPress = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                modalState.showDesktopMenu = true
            },
            iconSize = activeIconSize,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .padding(bottom = 14.dp)
        )
    }
}

private fun commitDragDropTarget(
    source: DragSourceItem,
    target: DragHoverTarget,
    currentPage: Int,
    onMergeAppsIntoFolder: (String, String?, String?, Boolean, String) -> Unit,
    onDropGridItemOnCell: (String, Int, Int, Int) -> Unit,
    onDropExternalAppOnGrid: (String, String?, Boolean, Int, Int, Int) -> Unit,
    onPinShortcutAtCell: (AppShortcutItem, Int, Int, Int) -> Unit,
    onDropAppIntoFolder: (String, String?, String?, Boolean, String) -> Unit,
    onDropAppOnDock: (String, String?, String?, Int?, Int, Int) -> Unit
) {
    when (target) {
        is DragHoverTarget.TopAction -> Unit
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
                    is DragSourceItem.GridPinnedShortcut -> onDropGridItemOnCell(
                        source.shortcut.id,
                        target.targetShortcut.page,
                        target.targetShortcut.col,
                        target.targetShortcut.row
                    )
                    is DragSourceItem.PopupShortcut -> onPinShortcutAtCell(
                        source.shortcut,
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
                is DragSourceItem.GridPinnedShortcut -> onDropGridItemOnCell(
                    source.shortcut.id,
                    target.page,
                    target.col,
                    target.row
                )
                is DragSourceItem.PopupShortcut -> onPinShortcutAtCell(
                    source.shortcut,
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
}

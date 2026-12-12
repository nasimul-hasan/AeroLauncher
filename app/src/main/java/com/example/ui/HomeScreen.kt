package com.example.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.unit.dp
import com.example.data.AppEntry
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.GRID_COLUMNS
import com.example.data.GRID_ROWS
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
import com.example.data.GridPacker
import com.example.util.MyBugLog
import com.example.viewmodel.LauncherUiState
import com.example.widgets.WidgetController
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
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

private data class FolderMenuTarget(
    val folder: DesktopItem.FolderItem,
    val anchorBounds: Rect? = null
)

private data class PinnedShortcutMenuTarget(
    val shortcut: DesktopItem.PinnedShortcut,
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

private fun launchWallpaperPicker(context: Context) {
    runCatching {
        val intent = Intent(Intent.ACTION_SET_WALLPAPER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Choose Wallpaper"))
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: LauncherUiState,
    homeButtonTick: Int = 0,
    isHomeStarted: Boolean = true,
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

    fun performDropConfirmHaptic() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(code)
    }

    // Extra blank page becomes available automatically during an active drag session
    var extraDragPages by remember { mutableIntStateOf(0) }
    val pageCount = (state.pageCount.coerceAtLeast(1) + extraDragPages).coerceAtLeast(1)
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pageCount })

    var appMenuTarget by remember { mutableStateOf<AppMenuTarget?>(null) }
    var folderMenuTarget by remember { mutableStateOf<FolderMenuTarget?>(null) }
    var pinnedShortcutMenuTarget by remember { mutableStateOf<PinnedShortcutMenuTarget?>(null) }
    var showDesktopMenu by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var activeResizeWidgetId by remember { mutableStateOf<String?>(null) }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var createFolderPreselectedPkg by remember { mutableStateOf<String?>(null) }
    var addToFolderPkg by remember { mutableStateOf<String?>(null) }
    var renameFolderTarget by remember { mutableStateOf<DesktopItem.FolderItem?>(null) }
    var renameAppTarget by remember { mutableStateOf<AppEntry?>(null) }
    var manageFolderTarget by remember { mutableStateOf<DesktopItem.FolderItem?>(null) }
    var movePageItemId by remember { mutableStateOf<String?>(null) }
    var expandedFolderOriginBounds by remember { mutableStateOf<Rect?>(null) }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedItemIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchMovePageDialog by remember { mutableStateOf(false) }
    var showBatchCreateFolderDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = multiSelectMode) {
        multiSelectMode = false
        selectedItemIds = emptySet()
    }

    fun Rect?.toAndroidRect(): AndroidRect? = this?.let {
        AndroidRect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
    }

    // Load Android App Shortcuts off-thread whenever an App Context Menu opens
    LaunchedEffect(appMenuTarget?.packageName) {
        val pkg = appMenuTarget?.packageName
        if (pkg != null) {
            onLoadShortcutsForApp(pkg)
        } else {
            onClearPopupShortcuts()
        }
    }

    // -------------------------------------------------------------------------
    // Zero-Recomposition Root-Tracked Drag-and-Drop State (60/120fps)
    // -------------------------------------------------------------------------
    val dragState = remember { DragOverlayState() }

    // Pause/settle transient Home gestures & animations when MainActivity enters onStop()
    LaunchedEffect(isHomeStarted) {
        if (!isHomeStarted) {
            if (dragState.activeSource != null || dragState.isPressHeld) {
                dragState.reset()
            }
            activeResizeWidgetId = null
            extraDragPages = 0
        }
    }

    // Non-state geometry refs updated via onGloballyPositioned without triggering recomposition
    val rootBoundsHolder = remember { object { var rect: Rect? = null } }
    val gridBoundsHolder = remember { object { var rect: Rect? = null } }
    val dockBoundsHolder = remember { object { var rect: Rect? = null } }
    val topActionBoundsMap = remember { mutableMapOf<DragTopAction, Rect>() }

    val latestState by rememberUpdatedState(state)

    // Only notify ViewModel once the pager has SETTLED on a page so mid-swipe flings trigger
    // ZERO ViewModel work or HomeScreen recompositions! Also emits crisp page-snap haptic tick.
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

    // Home button smoothly returns to Page 1 (automatically obeys Android 0.5x / 1x / 0x duration scale)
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

    // 350ms hover timer for Drag-to-Create Folder ring preview (snapshotFlow avoids recomposing HomeScreen!)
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

    fun updateHoverTargetIfChanged(newTarget: DragHoverTarget?) {
        if (dragState.hoverTarget != newTarget) {
            dragState.hoverTarget = newTarget
            MyBugLog.d("DRAG") { "hoverTarget -> $newTarget" }
        }
    }

    fun evaluateHoverTarget(fingerPos: Offset) {
        val source = dragState.activeSource ?: return
        if (!dragState.hasExitedExpandedFolder) {
            updateHoverTargetIfChanged(null)
            dragState.hoveringAppShortcutId = null
            return
        }

        val curState = latestState
        val dBounds = dockBoundsHolder.rect
        val gBounds = gridBoundsHolder.rect
        val currentPage = pagerState.currentPage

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
                updateHoverTargetIfChanged(nextTarget)
                return
            }
        }

        // 1. Check 5-slot Dock Bar (only 1x1 apps can enter the Dock)
        if (source.packageNameOrNull != null && dBounds != null &&
            fingerPos.y >= dBounds.top - 12f && fingerPos.y <= dBounds.bottom + 24f &&
            dBounds.width > 0f
        ) {
            val relX = (fingerPos.x - dBounds.left).coerceIn(0f, dBounds.width - 1f)
            val slot = ((relX / dBounds.width) * MAX_DOCK_APPS).toInt().coerceIn(0, MAX_DOCK_APPS - 1)
            if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
            updateHoverTargetIfChanged(DragHoverTarget.DockSlot(slotIndex = slot))
            return
        }

        // 2. Check dynamic Home Grid (4x5 / 5x6 / 5x7)
        val gridCols = curState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        val gridRows = curState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
        if (gBounds != null && gBounds.width > 0f && gBounds.height > 0f) {
            val cellW = gBounds.width / gridCols
            val cellH = gBounds.height / gridRows
            val relX = (fingerPos.x - gBounds.left).coerceIn(0f, gBounds.width - 1f)
            val relY = (fingerPos.y - gBounds.top).coerceIn(0f, gBounds.height - 1f)

            val rawCol = (relX / cellW).toInt().coerceIn(0, gridCols - 1)
            val rawRow = (relY / cellH).toInt().coerceIn(0, gridRows - 1)

            val minRow = GridPacker.minRowForPage(currentPage, curState.settings.showClockHeader)
            // For multi-cell items (2x2 Large Folders & Widgets), anchor the target slot to the
            // floating tile's visual top-left rather than raw fingerPos (which shifts 1 cell down/right
            // whenever the user grabs the lower/right half of the folder!).
            val clampedCol: Int
            val clampedRow: Int
            if (source.colSpan > 1 || source.rowSpan > 1) {
                val itemCenterX = (fingerPos.x - dragState.grabOffset.x) + dragState.tileWidthPx * 0.5f
                val itemCenterY = (fingerPos.y - dragState.grabOffset.y) + dragState.tileHeightPx * 0.5f
                val topLeftRelX = itemCenterX - (source.colSpan * cellW) * 0.5f - gBounds.left
                val topLeftRelY = itemCenterY - (source.rowSpan * cellH) * 0.5f - gBounds.top
                clampedCol = (topLeftRelX / cellW).roundToInt().coerceIn(0, (gridCols - source.colSpan).coerceAtLeast(0))
                clampedRow = (topLeftRelY / cellH).roundToInt().coerceIn(minRow, (gridRows - source.rowSpan).coerceAtLeast(minRow))
            } else {
                clampedCol = rawCol.coerceIn(0, (gridCols - source.colSpan).coerceAtLeast(0))
                clampedRow = rawRow.coerceIn(minRow, (gridRows - source.rowSpan).coerceAtLeast(minRow))
            }

            val draggedPkg = source.packageNameOrNull
            if (draggedPkg != null) {
                val occupant = GridPacker.itemAtCell(
                    items = curState.items,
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
                        if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
                        updateHoverTargetIfChanged(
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
                    val cellCenterX = gBounds.left + (occupant.col + 0.5f) * cellW
                    val cellCenterY = gBounds.top + (occupant.row + 0.5f) * cellH
                    val dist = hypot(fingerPos.x - cellCenterX, fingerPos.y - cellCenterY)
                    val mergeRadius = minOf(cellW, cellH) * 0.34f
                    if (dist <= mergeRadius) {
                        if (dragState.hoveringAppShortcutId != occupant.id) {
                            dragState.hoveringAppShortcutId = occupant.id
                        }
                        updateHoverTargetIfChanged(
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
            updateHoverTargetIfChanged(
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

    // -------------------------------------------------------------------------
    // Cross-Page Dragging (non-blocking polling loop; survives beyondViewportPageCount = 1
    // because root Box owns pointer tracking!)
    // -------------------------------------------------------------------------
    val edgeThresholdPx = remember(density) { with(density) { 28.dp.toPx() } }
    val isDraggingActive = dragState.activeSource != null
    LaunchedEffect(isDraggingActive) {
        if (!isDraggingActive) return@LaunchedEffect
        var holdDir = 0
        var holdStartMs = 0L
        while (dragState.activeSource != null) {
            delay(50L)
            val rBounds = rootBoundsHolder.rect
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
                    evaluateHoverTarget(dragState.fingerPos)
                    holdStartMs = SystemClock.uptimeMillis() + 220L
                } else if (dir > 0) {
                    val maxBasePages = latestState.pageCount.coerceAtLeast(1)
                    if (cur + 1 >= maxBasePages + extraDragPages && extraDragPages < 1) {
                        extraDragPages = 1
                    }
                    val maxAllowedPage = maxBasePages + extraDragPages - 1
                    val targetPage = (cur + 1).coerceAtMost(maxAllowedPage)
                    if (targetPage > cur) {
                        MyBugLog.d("DRAG") { "Edge scroll RIGHT $cur -> $targetPage (extraPages=$extraDragPages)" }
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        runCatching { pagerState.animateScrollToPage(targetPage) }
                        evaluateHoverTarget(dragState.fingerPos)
                    }
                    holdStartMs = SystemClock.uptimeMillis() + 220L
                }
            }
        }
    }

    fun startDragSession(
        pointerId: PointerId?,
        source: DragSourceItem,
        fingerPos: Offset,
        grabOffset: Offset,
        tileBounds: Rect,
        requiresFolderExitFirst: Boolean = false
    ) {
        if (latestState.settings.lockDesktop) return
        // Immediately dismiss any open context menu, resize frame, or prior snap-back
        appMenuTarget = null
        folderMenuTarget = null
        pinnedShortcutMenuTarget = null
        showDesktopMenu = false
        activeResizeWidgetId = null
        dragState.snapBack?.let { pending ->
            dragState.snapBack = null
            pending.onCommit()
        }

        topActionBoundsMap.clear()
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
        evaluateHoverTarget(fingerPos)
    }

    fun moveDragSession(fingerPos: Offset) {
        dragState.fingerPos = fingerPos
        if (dragState.activeSource is DragSourceItem.ExpandedFolderApp && !dragState.hasExitedExpandedFolder) {
            val cardBounds = dragState.expandedFolderCardBounds
            if (cardBounds != null && !cardBounds.contains(fingerPos)) {
                dragState.hasExitedExpandedFolder = true
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                MyBugLog.d("DRAG") { "ExpandedFolderApp exited folder card -> revealing Home grid" }
            }
        }
        evaluateHoverTarget(fingerPos)
    }

    fun computeTargetSnapOffset(target: DragHoverTarget, tileWidthPx: Float, tileHeightPx: Float): Offset? {
        val rLeft = rootBoundsHolder.rect?.left ?: 0f
        val rTop = rootBoundsHolder.rect?.top ?: 0f
        val g = gridBoundsHolder.rect
        val d = dockBoundsHolder.rect
        val gridCols = latestState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
        val gridRows = latestState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
        return when (target) {
            is DragHoverTarget.GridCell -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / gridCols
                    val ch = g.height / gridRows
                    Offset(
                        x = (g.left - rLeft) + target.col * cw,
                        y = (g.top - rTop) + target.row * ch
                    )
                }
            }
            is DragHoverTarget.AddToExistingFolder -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / gridCols
                    val ch = g.height / gridRows
                    val centerX = (g.left - rLeft) + (target.col + target.colSpan * 0.5f) * cw
                    val centerY = (g.top - rTop) + (target.row + target.rowSpan * 0.5f) * ch
                    Offset(centerX - tileWidthPx * 0.5f, centerY - tileHeightPx * 0.5f)
                }
            }
            is DragHoverTarget.MergeWithApp -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / gridCols
                    val ch = g.height / gridRows
                    Offset(
                        x = (g.left - rLeft) + target.targetShortcut.col * cw,
                        y = (g.top - rTop) + target.targetShortcut.row * ch
                    )
                }
            }
            is DragHoverTarget.DockSlot -> {
                if (d == null || d.width <= 0f) null
                else {
                    val slotW = d.width / MAX_DOCK_APPS
                    val centerX = (d.left - rLeft) + (target.slotIndex + 0.5f) * slotW
                    val centerY = (d.top - rTop) + d.height * 0.5f
                    Offset(centerX - tileWidthPx * 0.5f, centerY - tileHeightPx * 0.5f)
                }
            }
            is DragHoverTarget.TopAction -> null
        }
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

        // Top Drag-to-Action Bar drop executes immediately without snapping back to grid
        if (target is DragHoverTarget.TopAction) {
            performDropConfirmHaptic()
            when (target.action) {
                DragTopAction.APP_INFO -> {
                    source.packageNameOrNull?.let { onOpenAppInfo(it) }
                }
                DragTopAction.UNINSTALL -> {
                    source.packageNameOrNull?.let { onUninstallApp(it) }
                }
                DragTopAction.REMOVE_FROM_HOME -> {
                    onRemoveAppFromHome(
                        source.itemIdOrNull,
                        source.packageNameOrNull,
                        source is DragSourceItem.DockApp
                    )
                }
                DragTopAction.REMOVE_SHORTCUT -> {
                    (source as? DragSourceItem.GridPinnedShortcut)?.let {
                        onRemovePinnedShortcut(it.shortcut.id)
                    }
                }
                DragTopAction.REMOVE_FOLDER -> {
                    (source as? DragSourceItem.GridFolder)?.let {
                        onRemoveFolder(it.folder.id)
                    }
                }
                DragTopAction.REMOVE_WIDGET -> {
                    (source as? DragSourceItem.GridWidget)?.let {
                        widgetController?.delete(it.widget.appWidgetId)
                        onRemoveWidget(it.widget.id)
                    }
                }
            }
            extraDragPages = 0
            return
        }

        val currentPage = pagerState.currentPage
        val commitAction: () -> Unit = {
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
            extraDragPages = 0
        }

        performDropConfirmHaptic()

        val targetSnapOffset = computeTargetSnapOffset(target, tileW, tileH)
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

    val itemsByPage = remember(state.items) { state.items.groupBy { it.page } }
    val latestItemsByPage by rememberUpdatedState(itemsByPage)
    val gridPadHPx = remember(density) { with(density) { 10.dp.toPx() } }
    val gridPadVPx = remember(density) { with(density) { 4.dp.toPx() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    rootBoundsHolder.rect = coords.boundsInRoot()
                }
            }
            // Root-level PointerEventPass.Initial tracker MUST stay permanently attached (Unit key)
            // so handoff from tile -> root NEVER resets pointer tracking mid-drag!
            // When idle (activeSource == null), it performs a single nanosecond null-check.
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

        val anyOverlayOpen = state.expandedFolderId != null ||
            (state.isDrawerOpen && state.settings.appDrawerEnabled) ||
            state.isT9SearchOpen ||
            state.isSettingsOpen ||
            showWidgetPicker

        val verticalSwipeThresholdPx = remember(density) { with(density) { 54.dp.toPx() } }

        if (state.isLoading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            val effectiveDragSource = dragState.activeSource ?: dragState.snapBack?.source
            val canTrackDesktopGestures by rememberUpdatedState(
                !isDraggingActive && !anyOverlayOpen && !showDesktopMenu && !multiSelectMode && activeResizeWidgetId == null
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
                    onSelectResizeWidget = { widgetId -> activeResizeWidgetId = widgetId },
                    onResizeWidget = onResizeWidget,
                    onRemoveWidget = { widgetId ->
                        val item = latestState.items.filterIsInstance<DesktopItem.WidgetItem>()
                            .firstOrNull { it.id == widgetId }
                        if (item != null) {
                            widgetController?.delete(item.appWidgetId)
                        }
                        activeResizeWidgetId = null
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
                        appMenuTarget = AppMenuTarget(
                            packageName = shortcut.packageName,
                            itemId = shortcut.id,
                            isInDock = shortcut.packageName in latestState.dockPackages,
                            anchorBounds = bounds
                        )
                    },
                    onLongPressPinnedShortcut = { pinned, bounds ->
                        pinnedShortcutMenuTarget = PinnedShortcutMenuTarget(
                            shortcut = pinned,
                            anchorBounds = bounds
                        )
                    },
                    onOpenFolder = { folderId, originBounds ->
                        expandedFolderOriginBounds = originBounds
                        onOpenFolder(folderId)
                    },
                    onLongPressFolder = { folder, bounds ->
                        folderMenuTarget = FolderMenuTarget(
                            folder = folder,
                            anchorBounds = bounds
                        )
                    },
                    onToggleSelectItem = { itemId ->
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        selectedItemIds = if (itemId in selectedItemIds) {
                            selectedItemIds - itemId
                        } else {
                            selectedItemIds + itemId
                        }
                    },
                    onEmptyTap = {
                        if (showDesktopMenu) {
                            showDesktopMenu = false
                        } else if (activeResizeWidgetId != null) {
                            activeResizeWidgetId = null
                        }
                    },
                    onEmptyDoubleTap = {
                        if (!multiSelectMode && latestState.settings.doubleTapToLock) {
                            onDoubleTapEmptySpace()
                        }
                    },
                    onEmptyLongPress = {
                        if (!multiSelectMode) {
                            activeResizeWidgetId = null
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showDesktopMenu = true
                        }
                    },
                    onHeaderCreateFolder = {
                        createFolderPreselectedPkg = null
                        showCreateFolderDialog = true
                    },
                    onHeaderOpenSettings = { onSetSettingsOpen(true) }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Stable IgnoringVisibility insets prevent vertical layout jumps when
                    // returning from fullscreen apps or during ColorOS system-bar transitions.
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
                // Measure grid bounds ONCE on the static outer BoxWithConstraints (outside HorizontalPager!)
                // Lightweight vertical swipe detector: does ZERO grid/widget math on touch-down and
                // yields immediately on horizontal movement so HorizontalPager stays locked at 60/120Hz!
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
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (!canTrackDesktopGestures || dragState.isDragging || dragState.isPressHeld) {
                                    return@awaitEachGesture
                                }
                                val startPos = down.position
                                var widgetChecked = false
                                var startedOnWidget = false
                                val slop = viewConfiguration.touchSlop

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    if (dragState.isDragging || dragState.isPressHeld) break
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break

                                    val dx = change.position.x - startPos.x
                                    val dy = change.position.y - startPos.y
                                    val absDx = abs(dx)
                                    val absDy = abs(dy)

                                    // Yield immediately to HorizontalPager on horizontal motion (0 allocations!)
                                    if (absDx > slop * 0.75f && absDx >= absDy) break

                                    if (absDy >= verticalSwipeThresholdPx && absDy > absDx * 1.4f) {
                                        // Check widget occupancy lazily ONLY when a vertical swipe actually triggers
                                        if (!widgetChecked) {
                                            widgetChecked = true
                                            val pageItems = latestItemsByPage[pagerState.currentPage]
                                            if (pageItems != null) {
                                                val w = (size.width - gridPadHPx * 2f).coerceAtLeast(1f)
                                                val h = (size.height - gridPadVPx * 2f).coerceAtLeast(1f)
                                                val cols = latestState.settings.gridColumns.coerceIn(MIN_GRID_COLUMNS, MAX_GRID_COLUMNS)
                                                val rows = latestState.settings.gridRows.coerceIn(MIN_GRID_ROWS, MAX_GRID_ROWS)
                                                val col = (((startPos.x - gridPadHPx) / w) * cols).toInt()
                                                    .coerceIn(0, cols - 1)
                                                val row = (((startPos.y - gridPadVPx) / h) * rows).toInt()
                                                    .coerceIn(0, rows - 1)
                                                startedOnWidget = pageItems.any { item ->
                                                    item is DesktopItem.WidgetItem &&
                                                        col >= item.col && col < item.col + item.colSpan &&
                                                        row >= item.row && row < item.row + item.rowSpan
                                                }
                                            }
                                        }
                                        if (startedOnWidget) break

                                        change.consume()
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        if (dy < 0f) {
                                            if (latestState.settings.appDrawerEnabled) {
                                                onSetDrawerOpen(true)
                                            } else {
                                                onSetT9SearchOpen(true)
                                            }
                                        } else if (latestState.settings.swipeDownNotifications) {
                                            expandSystemNotificationsPanel(context)
                                        }
                                        break
                                    }
                                }
                            }
                        }
                ) {
                    val cellWidth = ((maxWidth - 20.dp) / activeGridCols).coerceAtLeast(48.dp)
                    val cellHeight = ((maxHeight - 8.dp) / activeGridRows).coerceAtLeast(56.dp)

                    val pagerFlingBehavior = PagerDefaults.flingBehavior(
                        state = pagerState,
                        snapPositionalThreshold = 0.28f,
                        snapAnimationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = 620f
                        )
                    )

                    HorizontalPager(
                        state = pagerState,
                        key = { it },
                        flingBehavior = pagerFlingBehavior,
                        userScrollEnabled = !dragState.isPressHeld &&
                            dragState.activeSource == null &&
                            activeResizeWidgetId == null,
                        // Keep adjacent left/right pages warm for 60/120fps swipes while capping off-screen RAM
                        beyondViewportPageCount = 1,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("home_horizontal_pager")
                    ) { pageIndex ->
                        val pageItems = itemsByPage[pageIndex].orEmpty()
                        val pageHoverTarget by remember(pageIndex) {
                            derivedStateOf {
                                when (val ht = dragState.hoverTarget) {
                                    is DragHoverTarget.GridCell -> if (ht.page == pageIndex) ht else null
                                    is DragHoverTarget.AddToExistingFolder -> if (ht.page == pageIndex) ht else null
                                    is DragHoverTarget.MergeWithApp -> if (ht.targetShortcut.page == pageIndex) ht else null
                                    else -> null
                                }
                            }
                        }
                        val pageReflowTarget by remember(pageIndex) {
                            derivedStateOf {
                                when (val ht = dragState.hoverTarget ?: dragState.snapBack?.hoverTarget) {
                                    is DragHoverTarget.GridCell -> if (ht.page == pageIndex) ht else null
                                    else -> null
                                }
                            }
                        }
                        val pageDragSource by remember(pageIndex) {
                            derivedStateOf {
                                val src = dragState.activeSource ?: dragState.snapBack?.source ?: return@derivedStateOf null
                                if (src.sourcePageOrNull == pageIndex || pageHoverTarget != null || pageReflowTarget != null) {
                                    src
                                } else {
                                    null
                                }
                            }
                        }
                        // Isolate each page in its own HWUI DisplayList RenderNode so HorizontalPager
                        // translates cached GPU layers (~1ms/frame) instead of re-recording tiles!
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer {}) {
                            DesktopPageGrid(
                                pageIndex = pageIndex,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                items = pageItems,
                                appMap = state.appMap,
                                config = desktopPageConfig,
                                notificationCounts = activeNotificationCounts,
                                widgetController = widgetController,
                                activeResizeWidgetId = activeResizeWidgetId,
                                activeDragSource = pageDragSource,
                                dragHoverTarget = pageHoverTarget,
                                reflowHoverTarget = pageReflowTarget,
                                callbacks = desktopPageCallbacks,
                                isMultiSelectMode = multiSelectMode,
                                selectedItemIds = if (multiSelectMode) selectedItemIds else emptySet()
                            )
                        }
                    }
                }

                // Optional subtle App Drawer chevron when Drawer Mode is enabled
                if (state.settings.appDrawerEnabled) {
                    val isLightWall = LocalWallpaperIsLight.current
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
                            tint = if (isLightWall) Color(0xBB14161A) else TextPrimary.copy(alpha = 0.72f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Fluid Morphing Pill Page Indicator (zero-recomposition Canvas draw phase)
                // Active dot stretches smoothly into an 18dp pill; tapping any dot jumps smoothly!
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
                        showDesktopMenu = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 14.dp)
                )

                val hoveredDockSlot by remember {
                    derivedStateOf { (dragState.hoverTarget as? DragHoverTarget.DockSlot)?.slotIndex }
                }

                if (multiSelectMode) {
                    val hasSelectedApp = state.items.any { it.id in selectedItemIds && it is DesktopItem.AppShortcut }
                    val canRemoveAny = state.items.any { item ->
                        item.id in selectedItemIds && (
                            item is DesktopItem.PinnedShortcut ||
                                (state.settings.appDrawerEnabled && item is DesktopItem.AppShortcut)
                            )
                    }
                    MultiSelectActionBar(
                        selectedCount = selectedItemIds.size,
                        canCreateFolder = hasSelectedApp,
                        canRemoveFromHome = canRemoveAny,
                        onMoveToPage = { showBatchMovePageDialog = true },
                        onCreateFolder = { showBatchCreateFolderDialog = true },
                        onRemoveFromHome = {
                            onBatchRemoveItemsFromHome(selectedItemIds)
                            multiSelectMode = false
                            selectedItemIds = emptySet()
                        },
                        onDone = {
                            multiSelectMode = false
                            selectedItemIds = emptySet()
                        },
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp)
                    )
                } else {
                    // Seamless Transparent 5-slot Bottom Dock Bar aligned with the columns above
                    PersistentDockBar(
                        dockPackages = state.dockPackages,
                        appMap = state.appMap,
                        lockDesktop = state.settings.lockDesktop,
                        iconCacheVersion = state.iconCacheVersion,
                        iconShape = activeIconShape,
                        notificationCounts = activeNotificationCounts,
                        badgeMode = activeBadgeMode,
                        iconProvider = iconProvider,
                        activeDragSource = effectiveDragSource,
                        hoveredDockSlot = hoveredDockSlot,
                        onUpdateDockBounds = { bounds -> dockBoundsHolder.rect = bounds },
                        onPressHoldChange = { held -> dragState.isPressHeld = held },
                        onStartDragDockApp = { ptrId, pkg, slotIdx, fingerPos, grabOffset, bounds ->
                            startDragSession(
                                pointerId = ptrId,
                                source = DragSourceItem.DockApp(pkg, slotIdx),
                                fingerPos = fingerPos,
                                grabOffset = grabOffset,
                                tileBounds = bounds
                            )
                        },
                        isRootTrackingDrag = { dragState.activePointerId != null && dragState.activeSource != null },
                        onLaunchApp = { pkg, slotIdx ->
                            val d = dockBoundsHolder.rect
                            val sourceRect = if (d != null && d.width > 0f) {
                                val slotW = d.width / MAX_DOCK_APPS
                                AndroidRect(
                                    (d.left + slotIdx * slotW).toInt(),
                                    d.top.toInt(),
                                    (d.left + (slotIdx + 1) * slotW).toInt(),
                                    d.bottom.toInt()
                                )
                            } else null
                            onLaunchApp(pkg, sourceRect, view)
                        },
                        onPreLongPressApp = onLoadShortcutsForApp,
                        onLongPressApp = { pkg, bounds ->
                            appMenuTarget = AppMenuTarget(
                                packageName = pkg,
                                itemId = null,
                                isInDock = true,
                                anchorBounds = bounds
                            )
                        },
                        onEmptyLongPress = {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showDesktopMenu = true
                        },
                        iconSize = activeIconSize,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .padding(bottom = 14.dp)
                    )
                }
            }
        }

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
                    originBounds = expandedFolderOriginBounds,
                    rootBounds = rootBoundsHolder.rect,
                    draggedOutPackage = (dragState.activeSource as? DragSourceItem.ExpandedFolderApp)?.packageName,
                    onCardBoundsChanged = { bounds -> dragState.expandedFolderCardBounds = bounds },
                    onStartDragFolderApp = if (state.settings.lockDesktop) null else { ptrId, pkg, fingerPos, grabOffset, bounds ->
                        startDragSession(
                            pointerId = ptrId,
                            source = DragSourceItem.ExpandedFolderApp(expandedFolder.id, pkg),
                            fingerPos = fingerPos,
                            grabOffset = grabOffset,
                            tileBounds = bounds,
                            requiresFolderExitFirst = true
                        )
                    },
                    onDismiss = onCloseFolder,
                    onLaunchApp = { pkg, bounds -> onLaunchApp(pkg, bounds.toAndroidRect(), view) },
                    onLongPressApp = { pkg, bounds ->
                        appMenuTarget = AppMenuTarget(
                            packageName = pkg,
                            itemId = null,
                            isInDock = pkg in state.dockPackages,
                            anchorBounds = bounds
                        )
                    },
                    onRenameClick = { renameFolderTarget = expandedFolder },
                    onRenameInline = { newName -> onRenameFolder(expandedFolder.id, newName) },
                    onReorderApp = { pkg, delta -> onReorderAppInFolder(expandedFolder.id, pkg, delta) },
                    onManageAppsClick = { manageFolderTarget = expandedFolder },
                    onToggleLargeClick = { onToggleFolderSize(expandedFolder.id) }
                )
            }
        }

        // Pixel / Realme UI / Nova style Top Drag-to-Action Pill Bar (mounted ONLY during drag)
        val activeTopBarSource = dragState.activeSource
        if (activeTopBarSource != null && dragState.hasExitedExpandedFolder) {
            val hoveredTopAction by remember {
                derivedStateOf { (dragState.hoverTarget as? DragHoverTarget.TopAction)?.action }
            }
            DragTopActionBar(
                source = activeTopBarSource,
                appDrawerEnabled = state.settings.appDrawerEnabled,
                hoveredAction = hoveredTopAction,
                onActionBoundsChanged = { action, bounds ->
                    topActionBoundsMap[action] = bounds
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        // Top-Level 60/120fps Zero-Recomposition Drag Overlay Layer (graphicsLayer translation only!)
        DragFloatingOverlay(
            dragState = dragState,
            rootBounds = rootBoundsHolder.rect,
            gridBounds = gridBoundsHolder.rect,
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
                    appMenuTarget = AppMenuTarget(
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
                    appMenuTarget = AppMenuTarget(
                        packageName = app.packageName,
                        itemId = null,
                        isInDock = app.packageName in state.dockPackages,
                        anchorBounds = bounds
                    )
                }
            )
        }

        // Widget Picker Sheet (reuses AppRepository icon cache!)
        if (showWidgetPicker && widgetController != null) {
            WidgetPickerSheet(
                controller = widgetController,
                iconProvider = iconProvider,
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
                installedIconPacks = state.installedIconPacks,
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
                onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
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

        // Compact Anchored App Context Menu (opens right above/below the pressed app icon)
        appMenuTarget?.let { target ->
            val app = state.appMap[target.packageName]
            if (app != null) {
                AppContextMenuDialog(
                    app = app,
                    anchorBounds = target.anchorBounds,
                    rootBounds = rootBoundsHolder.rect,
                    appIconProvider = iconProvider,
                    iconShape = activeIconShape,
                    iconCacheVersion = state.iconCacheVersion,
                    shortcuts = state.activePopupShortcuts,
                    shortcutIconProvider = shortcutIconProvider,
                    isHidden = app.packageName in state.settings.hiddenApps,
                    canMovePage = target.itemId != null,
                    showAddToHome = state.settings.appDrawerEnabled && target.itemId == null && !target.isInDock,
                    onDismiss = { appMenuTarget = null },
                    onLaunchShortcut = { shortcut ->
                        val anchor = target.anchorBounds.toAndroidRect()
                        appMenuTarget = null
                        onLaunchShortcut(shortcut.packageName, shortcut.shortcutId, anchor, view)
                    },
                    onPinShortcutToHome = { shortcut ->
                        appMenuTarget = null
                        onPinShortcutToHome(shortcut, pagerState.currentPage)
                    },
                    onStartDragShortcut = if (state.settings.lockDesktop || state.isDrawerOpen || state.isT9SearchOpen) {
                        null
                    } else { ptrId, shortcut, rootPos, grabOffset, bounds ->
                        startDragSession(
                            pointerId = ptrId,
                            source = DragSourceItem.PopupShortcut(shortcut),
                            fingerPos = rootPos,
                            grabOffset = grabOffset,
                            tileBounds = bounds
                        )
                    },
                    onLaunchFloating = {
                        appMenuTarget = null
                        onLaunchAppFloating(app.packageName)
                    },
                    onAppInfo = {
                        appMenuTarget = null
                        onOpenAppInfo(app.packageName)
                    },
                    onEditApp = {
                        appMenuTarget = null
                        renameAppTarget = app
                    },
                    onAddToFolder = {
                        appMenuTarget = null
                        addToFolderPkg = app.packageName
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

        // Compact Anchored Pinned Shortcut Context Menu (Web Apps / PWAs / Pinned App Actions)
        pinnedShortcutMenuTarget?.let { target ->
            val pinned = target.shortcut
            PinnedShortcutContextMenuDialog(
                shortcut = pinned,
                anchorBounds = target.anchorBounds,
                rootBounds = rootBoundsHolder.rect,
                onDismiss = { pinnedShortcutMenuTarget = null },
                onOpen = {
                    val anchor = target.anchorBounds.toAndroidRect()
                    pinnedShortcutMenuTarget = null
                    onLaunchShortcut(pinned.packageName, pinned.shortcutId, anchor, view)
                },
                onMovePage = {
                    pinnedShortcutMenuTarget = null
                    movePageItemId = pinned.id
                },
                onRemove = {
                    pinnedShortcutMenuTarget = null
                    onRemovePinnedShortcut(pinned.id)
                }
            )
        }

        // Compact Anchored Folder Context Menu
        folderMenuTarget?.let { target ->
            val folder = target.folder
            FolderContextMenuDialog(
                folder = folder,
                anchorBounds = target.anchorBounds,
                rootBounds = rootBoundsHolder.rect,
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

        // Realme UI / One UI Home Overview Edit Mode (triggered by empty long-press)
        if (showDesktopMenu) {
            HomeOverviewEditOverlay(
                currentPage = pagerState.currentPage,
                pageCount = pageCount,
                onDone = { showDesktopMenu = false },
                onEnterMultiSelect = if (state.settings.lockDesktop) null else {
                    {
                        showDesktopMenu = false
                        selectedItemIds = emptySet()
                        multiSelectMode = true
                    }
                },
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
                modifier = Modifier.fillMaxSize()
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
                iconCacheVersion = state.iconCacheVersion,
                iconShape = activeIconShape,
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

        // Rename App Dialog
        renameAppTarget?.let { app ->
            RenameAppDialog(
                currentName = app.label,
                hasCustomLabel = app.packageName in state.settings.customAppLabels,
                onDismiss = { renameAppTarget = null },
                onConfirm = { newName ->
                    renameAppTarget = null
                    onRenameApp(app.packageName, newName)
                },
                onResetDefault = {
                    renameAppTarget = null
                    onRenameApp(app.packageName, null)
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
                iconCacheVersion = state.iconCacheVersion,
                iconShape = activeIconShape,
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

        // Multi-Select Batch Move to Page Picker
        if (showBatchMovePageDialog) {
            MoveToPageDialog(
                pageCount = state.pageCount.coerceAtLeast(1),
                onDismiss = { showBatchMovePageDialog = false },
                onSelectPage = { targetPage ->
                    showBatchMovePageDialog = false
                    onBatchMoveItemsToPage(selectedItemIds, targetPage)
                    multiSelectMode = false
                    selectedItemIds = emptySet()
                    coroutineScope.launch {
                        delay(60L)
                        pagerState.animateScrollToPage(targetPage)
                    }
                }
            )
        }

        // Multi-Select Batch Create Folder Name Prompt
        if (showBatchCreateFolderDialog) {
            RenameFolderDialog(
                currentName = "Folder",
                onDismiss = { showBatchCreateFolderDialog = false },
                onConfirm = { folderName ->
                    showBatchCreateFolderDialog = false
                    onBatchCreateFolder(selectedItemIds, folderName, false, pagerState.currentPage)
                    multiSelectMode = false
                    selectedItemIds = emptySet()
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

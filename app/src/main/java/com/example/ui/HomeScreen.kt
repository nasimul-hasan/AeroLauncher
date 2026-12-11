package com.example.ui

import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect as AndroidRect
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.AppEntry
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.GRID_COLUMNS
import com.example.data.GRID_ROWS
import com.example.data.GridPacker
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.MAX_DOCK_APPS
import com.example.data.NotificationBadgeMode
import com.example.data.PAGE_ONE_HEADER_ROWS
import com.example.ui.components.AppIconTile
import com.example.ui.components.ClockDateHeader
import com.example.ui.components.CompactFolderTile
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.components.HOME_TILE_VISUAL_HEIGHT
import com.example.ui.components.LargeFolderCard
import com.example.ui.components.LocalWallpaperIsLight
import com.example.ui.components.PinnedShortcutTile
import com.example.ui.components.TileDragCallbacks
import com.example.ui.theme.ActivePageDot
import com.example.ui.theme.FolderGlassSurface
import com.example.ui.theme.InactivePageDot
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.TextPrimary
import com.example.util.MyBugLog
import com.example.viewmodel.LauncherUiState
import com.example.widgets.WidgetController
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private val DRAG_GHOST_COLOR = Color(0x33FFFFFF)
private val GHOST_LARGE_SHAPE = RoundedCornerShape(24.dp)
private val GHOST_SMALL_SHAPE = RoundedCornerShape(18.dp)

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

private var wallpaperZoomMethodResolved = false
private var cachedWallpaperZoomMethod: java.lang.reflect.Method? = null

private fun applyWallpaperZoomOut(
    wallpaperManager: WallpaperManager,
    windowToken: IBinder,
    zoom: Float
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    if (!wallpaperZoomMethodResolved) {
        wallpaperZoomMethodResolved = true
        cachedWallpaperZoomMethod = runCatching {
            WallpaperManager::class.java.getMethod(
                "setWallpaperZoomOut",
                IBinder::class.java,
                Float::class.javaPrimitiveType
            )
        }.getOrNull()
    }
    val method = cachedWallpaperZoomMethod ?: return
    runCatching { method.invoke(wallpaperManager, windowToken, zoom.coerceIn(0f, 1f)) }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: LauncherUiState,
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
    val wallpaperManager = remember(context) { runCatching { WallpaperManager.getInstance(context) }.getOrNull() }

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

    // Lawnchair-style smooth Wallpaper Parallax tied to HorizontalPager via snapshotFlow.
    // Conflated + dispatched to Dispatchers.IO so WallpaperManager Binder IPC NEVER blocks Main thread swipe frames!
    LaunchedEffect(pagerState, pageCount, wallpaperManager, view) {
        val wm = wallpaperManager ?: return@LaunchedEffect
        val maxIdx = (pageCount - 1).coerceAtLeast(1)
        val xStep = if (pageCount > 1) 1f / maxIdx else 0f
        withContext(Dispatchers.IO) {
            runCatching { wm.setWallpaperOffsetSteps(xStep, 1f) }
        }
        var lastAppliedX = -1f
        snapshotFlow { pagerState.currentPage + pagerState.currentPageOffsetFraction }
            .conflate()
            .collect { rawPagePos ->
                val token = view.windowToken ?: return@collect
                val xOffset = if (pageCount <= 1) {
                    0.5f
                } else {
                    (rawPagePos / maxIdx).coerceIn(0f, 1f)
                }
                if (abs(xOffset - lastAppliedX) > 0.002f) {
                    lastAppliedX = xOffset
                    withContext(Dispatchers.IO) {
                        runCatching { wm.setWallpaperOffsets(token, xOffset, 0.5f) }
                    }
                }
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
            val slot = ((relX / dBounds.width) * GRID_COLUMNS).toInt().coerceIn(0, GRID_COLUMNS - 1)
            if (dragState.hoveringAppShortcutId != null) dragState.hoveringAppShortcutId = null
            updateHoverTargetIfChanged(DragHoverTarget.DockSlot(slotIndex = slot))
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

            val minRow = GridPacker.minRowForPage(currentPage, curState.settings.showClockHeader)
            val clampedCol = rawCol.coerceIn(0, GRID_COLUMNS - source.colSpan)
            val clampedRow = rawRow.coerceIn(minRow, GRID_ROWS - source.rowSpan)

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
        return when (target) {
            is DragHoverTarget.GridCell -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / GRID_COLUMNS
                    val ch = g.height / GRID_ROWS
                    Offset(
                        x = (g.left - rLeft) + target.col * cw,
                        y = (g.top - rTop) + target.row * ch
                    )
                }
            }
            is DragHoverTarget.AddToExistingFolder -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / GRID_COLUMNS
                    val ch = g.height / GRID_ROWS
                    val centerX = (g.left - rLeft) + (target.col + target.colSpan * 0.5f) * cw
                    val centerY = (g.top - rTop) + (target.row + target.rowSpan * 0.5f) * ch
                    Offset(centerX - tileWidthPx * 0.5f, centerY - tileHeightPx * 0.5f)
                }
            }
            is DragHoverTarget.MergeWithApp -> {
                if (g == null || g.width <= 0f || g.height <= 0f) null
                else {
                    val cw = g.width / GRID_COLUMNS
                    val ch = g.height / GRID_ROWS
                    Offset(
                        x = (g.left - rLeft) + target.targetShortcut.col * cw,
                        y = (g.top - rTop) + target.targetShortcut.row * ch
                    )
                }
            }
            is DragHoverTarget.DockSlot -> {
                if (d == null || d.width <= 0f) null
                else {
                    val slotW = d.width / GRID_COLUMNS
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

        val anyOverlayOpen = state.expandedFolderId != null ||
            (state.isDrawerOpen && state.settings.appDrawerEnabled) ||
            state.isT9SearchOpen ||
            state.isSettingsOpen ||
            showWidgetPicker
        var liveSwipeUpProgress by remember { mutableFloatStateOf(0f) }
        var isLiveSwipingUp by remember { mutableStateOf(false) }

        val desktopDepthAnim = remember { Animatable(0f) }
        LaunchedEffect(anyOverlayOpen) {
            desktopDepthAnim.animateTo(
                targetValue = if (anyOverlayOpen) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f)
            )
        }
        val overviewScaleAnim = remember { Animatable(0f) }
        LaunchedEffect(showDesktopMenu) {
            overviewScaleAnim.animateTo(
                targetValue = if (showDesktopMenu) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f)
            )
        }

        // Android 11+ Hardware Wallpaper Zoom-Out synced to overlays, Overview Mode, & 1:1 swipe
        // Conflated + IO-dispatched so Binder IPC never stalls UI animation frames.
        LaunchedEffect(wallpaperManager, view) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wallpaperManager != null) {
                snapshotFlow {
                    val depth = maxOf(desktopDepthAnim.value, liveSwipeUpProgress, overviewScaleAnim.value)
                    (depth * 0.65f).coerceIn(0f, 1f)
                }.distinctUntilChanged().conflate().collect { zoom ->
                    val token = view.windowToken
                    if (token != null) {
                        withContext(Dispatchers.IO) {
                            applyWallpaperZoomOut(wallpaperManager, token, zoom)
                        }
                    }
                }
            }
        }

        val verticalSwipeThresholdPx = remember(density) { with(density) { 54.dp.toPx() } }
        val swipeUpFullDistancePx = remember(density) { with(density) { 210.dp.toPx() } }
        val pinchThresholdPx = remember(density) { with(density) { 46.dp.toPx() } }

        if (state.isLoading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            val effectiveDragSource = dragState.activeSource ?: dragState.snapBack?.source
            val canTrackDesktopGestures by rememberUpdatedState(
                !isDraggingActive && !anyOverlayOpen && !showDesktopMenu && activeResizeWidgetId == null
            )
            val needsDesktopDepthLayer by remember {
                derivedStateOf {
                    overviewScaleAnim.value > 0.001f ||
                        desktopDepthAnim.value > 0.001f ||
                        isLiveSwipingUp ||
                        liveSwipeUpProgress > 0.001f
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (needsDesktopDepthLayer) {
                            Modifier.graphicsLayer {
                                val ov = overviewScaleAnim.value
                                val d = maxOf(desktopDepthAnim.value, liveSwipeUpProgress)
                                if (ov > 0.001f) {
                                    val s = 1f - 0.20f * ov
                                    scaleX = s
                                    scaleY = s
                                    translationY = -10.dp.toPx() * ov
                                } else if (d > 0.001f) {
                                    val s = 1f - 0.055f * d
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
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
                // so swiping pages NEVER fires onGloballyPositioned or recomposes HomeScreen!
                // Supports Pixel/One UI/Realme-style:
                //  1. 1:1 finger-tracked swipe-up anywhere on desktop -> Drawer or T9 Search
                //  2. Swipe-down anywhere on desktop -> System Notification Shade
                //  3. 2-finger pinch-in -> Home Overview Edit Mode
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
                                val w = (size.width - gridPadHPx * 2f).coerceAtLeast(1f)
                                val h = (size.height - gridPadVPx * 2f).coerceAtLeast(1f)
                                val col = (((startPos.x - gridPadHPx) / w) * GRID_COLUMNS).toInt()
                                    .coerceIn(0, GRID_COLUMNS - 1)
                                val row = (((startPos.y - gridPadVPx) / h) * GRID_ROWS).toInt()
                                    .coerceIn(0, GRID_ROWS - 1)
                                val currentPageItems = latestItemsByPage[pagerState.currentPage].orEmpty()
                                val touchedWidget = currentPageItems.any { item ->
                                    item is DesktopItem.WidgetItem &&
                                        col >= item.col && col < item.col + item.colSpan &&
                                        row >= item.row && row < item.row + item.rowSpan
                                }
                                if (touchedWidget) return@awaitEachGesture

                                var initialPinchDist: Float? = null
                                var trackingSwipeUp = false
                                var lastDy = 0f
                                var triggered = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Main)
                                        if (dragState.isDragging || dragState.isPressHeld) break
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            // 2-finger pinch-in -> enter Home Overview Edit Mode
                                            if (trackingSwipeUp) {
                                                trackingSwipeUp = false
                                                isLiveSwipingUp = false
                                                liveSwipeUpProgress = 0f
                                            }
                                            val p0 = pressed[0].position
                                            val p1 = pressed[1].position
                                            val dist = hypot(p1.x - p0.x, p1.y - p0.y)
                                            val startDist = initialPinchDist
                                            if (startDist == null) {
                                                initialPinchDist = dist
                                            } else if (startDist - dist >= pinchThresholdPx) {
                                                pressed.forEach { it.consume() }
                                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                showDesktopMenu = true
                                                triggered = true
                                                break
                                            }
                                            continue
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (trackingSwipeUp) {
                                                val commit = liveSwipeUpProgress >= 0.24f || lastDy <= -verticalSwipeThresholdPx
                                                isLiveSwipingUp = false
                                                liveSwipeUpProgress = 0f
                                                if (commit) {
                                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    if (latestState.settings.appDrawerEnabled) {
                                                        onSetDrawerOpen(true)
                                                    } else {
                                                        onSetT9SearchOpen(true)
                                                    }
                                                }
                                            }
                                            break
                                        }
                                        val dx = change.position.x - startPos.x
                                        val dy = change.position.y - startPos.y
                                        lastDy = dy
                                        val absDx = abs(dx)
                                        val absDy = abs(dy)
                                        // Yield immediately to HorizontalPager as soon as horizontal motion wins
                                        if (!trackingSwipeUp && absDx > viewConfiguration.touchSlop * 0.8f && absDx > absDy) break
                                        if (dy < -viewConfiguration.touchSlop && (trackingSwipeUp || absDy > absDx * 1.35f)) {
                                            trackingSwipeUp = true
                                            isLiveSwipingUp = true
                                            liveSwipeUpProgress = ((-dy) / swipeUpFullDistancePx).coerceIn(0f, 1f)
                                            change.consume()
                                        } else if (!trackingSwipeUp && !triggered && dy >= verticalSwipeThresholdPx && absDy > absDx * 1.45f) {
                                            triggered = true
                                            change.consume()
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            if (latestState.settings.swipeDownNotifications) {
                                                expandSystemNotificationsPanel(context)
                                            }
                                            break
                                        }
                                    }
                                } finally {
                                    if (isLiveSwipingUp) {
                                        isLiveSwipingUp = false
                                        liveSwipeUpProgress = 0f
                                    }
                                }
                            }
                        }
                ) {
                    val cellWidth = ((maxWidth - 20.dp) / GRID_COLUMNS).coerceAtLeast(48.dp)
                    val cellHeight = ((maxHeight - 8.dp) / GRID_ROWS).coerceAtLeast(64.dp)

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
                        // Keep 1 neighbor page on each side warm so page-to-page swipes stay instant
                        // while slashing Home-return Frame-1 DisplayList rebuild cost by 50-66%!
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
                        DesktopPageGrid(
                            pageIndex = pageIndex,
                            cellWidth = cellWidth,
                            cellHeight = cellHeight,
                            items = pageItems,
                            appMap = state.appMap,
                            showClockHeader = state.settings.showClockHeader,
                            showHomeLabels = state.settings.showHomeLabels,
                            lockDesktop = state.settings.lockDesktop,
                            iconCacheVersion = state.iconCacheVersion,
                            iconShape = activeIconShape,
                            notificationCounts = activeNotificationCounts,
                            badgeMode = activeBadgeMode,
                            iconProvider = iconProvider,
                            shortcutIconProvider = shortcutIconProvider,
                            widgetController = widgetController,
                            activeResizeWidgetId = activeResizeWidgetId,
                            activeDragSource = pageDragSource,
                            dragHoverTarget = pageHoverTarget,
                            reflowHoverTarget = pageReflowTarget,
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
                                    val item = state.items.filterIsInstance<DesktopItem.WidgetItem>()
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
                                            val cwPx = g.width / GRID_COLUMNS
                                            val chPx = g.height / GRID_ROWS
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
                                        val cwPx = g.width / GRID_COLUMNS
                                        val chPx = g.height / GRID_ROWS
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
                                        isInDock = shortcut.packageName in state.dockPackages,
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
                                onEmptyTap = {
                                    if (showDesktopMenu) {
                                        showDesktopMenu = false
                                    } else if (activeResizeWidgetId != null) {
                                        activeResizeWidgetId = null
                                    }
                                },
                                onEmptyDoubleTap = {
                                    if (state.settings.doubleTapToLock) {
                                        onDoubleTapEmptySpace()
                                    }
                                },
                                onEmptyLongPress = {
                                    activeResizeWidgetId = null
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    showDesktopMenu = true
                                },
                                onSwipeUpEmpty = {
                                    if (state.settings.appDrawerEnabled) {
                                        onSetDrawerOpen(true)
                                    } else {
                                        onSetT9SearchOpen(true)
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

                // Seamless Transparent 5-slot Bottom Dock Bar aligned with the 5 columns above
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
                            val slotW = d.width / GRID_COLUMNS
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .padding(bottom = 14.dp)
                )
            }
        }

        // Expanded Folder Overlay (origin-anchored zoom morph; stays mounted invisibly
        // if user drags an app outside its boundary while root Box tracks pointer until drop!)
        val expandedFolder = state.items
            .filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == state.expandedFolderId }
        if (expandedFolder != null) {
            val isDraggingOutsideFolder = dragState.activeSource is DragSourceItem.ExpandedFolderApp &&
                dragState.hasExitedExpandedFolder
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isDraggingOutsideFolder) 0f else 1f)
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
            showHomeLabels = state.settings.showHomeLabels
        )

        // Optional App Drawer Sheet (supports live 1:1 finger-tracked upward swipe!)
        if ((state.isDrawerOpen || (isLiveSwipingUp && liveSwipeUpProgress > 0.02f)) && state.settings.appDrawerEnabled) {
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
                interactiveOpenProgress = if (isLiveSwipingUp && !state.isDrawerOpen) liveSwipeUpProgress else null,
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

        // Instant T9 App Search Overlay (supports live 1:1 finger-tracked upward swipe when Drawer is off!)
        if (state.isT9SearchOpen || (isLiveSwipingUp && liveSwipeUpProgress > 0.02f && !state.settings.appDrawerEnabled)) {
            T9SearchOverlay(
                t9Index = state.t9Index,
                iconProvider = iconProvider,
                iconCacheVersion = state.iconCacheVersion,
                iconShape = activeIconShape,
                interactiveOpenProgress = if (isLiveSwipingUp && !state.isT9SearchOpen) liveSwipeUpProgress else null,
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

        // Realme UI / One UI Home Overview Edit Mode (triggered by 2-finger pinch-in or empty long-press)
        if (showDesktopMenu) {
            HomeOverviewEditOverlay(
                currentPage = pagerState.currentPage,
                pageCount = pageCount,
                onDone = { showDesktopMenu = false },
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
private fun DragFloatingOverlay(
    dragState: DragOverlayState,
    rootBounds: Rect?,
    gridBounds: Rect?,
    appMap: Map<String, AppEntry>,
    iconCacheVersion: Int,
    iconShape: IconShape,
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    showHomeLabels: Boolean
) {
    val activeSource = dragState.activeSource
    val snapBack = dragState.snapBack
    val dragSource = activeSource ?: snapBack?.source ?: return
    val isSnappingBack = activeSource == null && snapBack != null

    // Smooth pick-up spring (1.0f -> 1.12f) when grabbing any tile (Realme UI / Pixel feel)
    val liftScaleAnim = remember(activeSource) { Animatable(1.0f) }
    LaunchedEffect(activeSource) {
        if (activeSource != null) {
            liftScaleAnim.animateTo(
                targetValue = 1.12f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f)
            )
        }
    }

    val snapOffsetAnim = remember(snapBack) {
        snapBack?.let { Animatable(it.fromOffset, Offset.VectorConverter) }
    }
    val snapScaleAnim = remember(snapBack) {
        snapBack?.let { Animatable(1.12f) }
    }
    val snapAlphaAnim = remember(snapBack) {
        snapBack?.let { Animatable(0.90f) }
    }

    LaunchedEffect(snapBack) {
        val sb = snapBack ?: return@LaunchedEffect
        val springSpec = spring<Offset>(dampingRatio = 0.78f, stiffness = 420f)
        val floatSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
        launch { snapScaleAnim?.animateTo(1.0f, floatSpec) }
        launch { snapAlphaAnim?.animateTo(1.0f, floatSpec) }
        snapOffsetAnim?.animateTo(sb.targetOffset, springSpec)
        if (dragState.snapBack === sb) {
            dragState.snapBack = null
            sb.onCommit()
        }
    }

    val density = LocalDensity.current
    val rLeft = rootBounds?.left ?: 0f
    val rTop = rootBounds?.top ?: 0f
    val activeW = if (isSnappingBack) snapBack!!.tileWidthPx else dragState.tileWidthPx
    val activeH = if (isSnappingBack) snapBack!!.tileHeightPx else dragState.tileHeightPx
    val widthDp = with(density) { activeW.toDp() }
    val heightDp = with(density) { activeH.toDp() }
    val cellWidthDp = if (gridBounds != null && gridBounds.width > 0f) {
        with(density) { (gridBounds.width / GRID_COLUMNS).toDp() }
    } else {
        72.dp
    }
    val cellHeightDp = if (gridBounds != null && gridBounds.height > 0f) {
        with(density) { (gridBounds.height / GRID_ROWS).toDp() }
    } else {
        104.dp
    }
    val topInsetDp = ((cellHeightDp - HOME_TILE_VISUAL_HEIGHT) / 2f).coerceAtLeast(2.dp)

    Box(
        modifier = Modifier
            .zIndex(100f)
            .size(width = widthDp, height = heightDp)
            .graphicsLayer {
                if (isSnappingBack && snapOffsetAnim != null) {
                    val cur = snapOffsetAnim.value
                    translationX = cur.x
                    translationY = cur.y
                    val s = snapScaleAnim?.value ?: 1f
                    scaleX = s
                    scaleY = s
                    alpha = snapAlphaAnim?.value ?: 1f
                } else {
                    val pos = dragState.fingerPos
                    val overTopAction = dragState.hoverTarget is DragHoverTarget.TopAction
                    val s = if (overTopAction) 0.88f else liftScaleAnim.value
                    translationX = pos.x - rLeft - dragState.grabOffset.x
                    translationY = pos.y - rTop - dragState.grabOffset.y
                    scaleX = s
                    scaleY = s
                    alpha = if (overTopAction) 0.72f else 0.92f
                }
            }
    ) {
        when (dragSource) {
            is DragSourceItem.GridApp -> {
                val app = appMap[dragSource.shortcut.packageName]
                if (app != null) {
                    AppIconTile(
                        app = app,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = showHomeLabels,
                        iconSize = HOME_ICON_SIZE,
                        topInset = topInsetDp,
                        onClick = {},
                        onLongClick = { _ -> },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            is DragSourceItem.GridPinnedShortcut -> {
                PinnedShortcutTile(
                    shortcut = dragSource.shortcut,
                    shortcutIconProvider = shortcutIconProvider,
                    appIconProvider = iconProvider,
                    iconCacheVersion = iconCacheVersion,
                    iconShape = iconShape,
                    showLabel = showHomeLabels,
                    iconSize = HOME_ICON_SIZE,
                    topInset = topInsetDp,
                    onClick = {},
                    onLongClick = { _ -> },
                    modifier = Modifier.fillMaxSize()
                )
            }
            is DragSourceItem.DockApp -> {
                val app = appMap[dragSource.packageName]
                if (app != null) {
                    AppIconTile(
                        app = app,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = false,
                        iconSize = HOME_ICON_SIZE,
                        onClick = {},
                        onLongClick = { _ -> },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            is DragSourceItem.ExpandedFolderApp -> {
                val app = appMap[dragSource.packageName]
                if (app != null) {
                    AppIconTile(
                        app = app,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = true,
                        iconSize = HOME_ICON_SIZE,
                        onClick = {},
                        onLongClick = { _ -> },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            is DragSourceItem.GridFolder -> {
                val folder = dragSource.folder
                if (folder.isLarge) {
                    LargeFolderCard(
                        folder = folder,
                        appMap = appMap,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        cellWidth = cellWidthDp,
                        cellHeight = cellHeightDp,
                        topInset = topInsetDp,
                        onLaunchApp = {},
                        onOpenFolder = {},
                        onLongClickFolder = { _ -> },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CompactFolderTile(
                        folder = folder,
                        appMap = appMap,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        topInset = topInsetDp,
                        onOpenFolder = {},
                        onLongClick = { _ -> },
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
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DesktopPageGrid(
    pageIndex: Int,
    cellWidth: Dp,
    cellHeight: Dp,
    items: List<DesktopItem>,
    appMap: Map<String, AppEntry>,
    showClockHeader: Boolean,
    showHomeLabels: Boolean,
    lockDesktop: Boolean,
    iconCacheVersion: Int,
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    badgeMode: NotificationBadgeMode,
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    widgetController: WidgetController?,
    activeResizeWidgetId: String?,
    activeDragSource: DragSourceItem?,
    dragHoverTarget: DragHoverTarget?,
    reflowHoverTarget: DragHoverTarget.GridCell?,
    onPressHoldChange: (Boolean) -> Unit,
    onStartDragItem: (PointerId?, DragSourceItem, Offset, Offset, Rect) -> Unit,
    onMoveDragItem: (Offset) -> Unit,
    onEndDragItem: () -> Unit,
    onCancelDragItem: () -> Unit,
    isRootTrackingDrag: () -> Boolean,
    onSelectResizeWidget: (String?) -> Unit,
    onResizeWidget: (itemId: String, col: Int, row: Int, colSpan: Int, rowSpan: Int) -> Unit,
    onRemoveWidget: (itemId: String) -> Unit,
    onLaunchApp: (pkg: String, col: Int, row: Int, exactBounds: Rect?) -> Unit,
    onLaunchPinnedShortcut: (DesktopItem.PinnedShortcut, col: Int, row: Int) -> Unit,
    onPreLongPressApp: (String) -> Unit = {},
    onLongPressApp: (DesktopItem.AppShortcut, Rect?) -> Unit,
    onLongPressPinnedShortcut: (DesktopItem.PinnedShortcut, Rect?) -> Unit,
    onOpenFolder: (String, Rect?) -> Unit,
    onLongPressFolder: (DesktopItem.FolderItem, Rect?) -> Unit,
    onEmptyTap: () -> Unit,
    onEmptyDoubleTap: () -> Unit,
    onEmptyLongPress: () -> Unit,
    onSwipeUpEmpty: () -> Unit,
    onSwipeDownEmpty: () -> Unit,
    onHeaderCreateFolder: () -> Unit,
    onHeaderOpenSettings: () -> Unit
) {
    val topInset = ((cellHeight - HOME_TILE_VISUAL_HEIGHT) / 2f).coerceAtLeast(2.dp)
    val latestItems by rememberUpdatedState(items)
    val latestEmptyTap by rememberUpdatedState(onEmptyTap)
    val latestEmptyDoubleTap by rememberUpdatedState(onEmptyDoubleTap)
    val latestEmptyLongPress by rememberUpdatedState(onEmptyLongPress)
    val latestSwipeUp by rememberUpdatedState(onSwipeUpEmpty)
    val latestSwipeDown by rememberUpdatedState(onSwipeDownEmpty)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        // Background-only empty-space gesture catcher (like forkyhome-launcher):
        // explicitly verifies no app icon, folder, or widget occupies the touched cell
        // so it NEVER steals icon long-press or drag! Supports swipe up/down, long-press, & double-tap lock.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(pageIndex) {
                    var lastTapMs = 0L
                    var lastTapPos = Offset.Zero
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        val startPos = down.position
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val col = ((startPos.x / w) * GRID_COLUMNS).toInt().coerceIn(0, GRID_COLUMNS - 1)
                        val row = ((startPos.y / h) * GRID_ROWS).toInt().coerceIn(0, GRID_ROWS - 1)
                        val occupied = latestItems.any { item ->
                            col >= item.col && col < item.col + item.colSpan &&
                                row >= item.row && row < item.row + item.rowSpan
                        }
                        if (occupied) return@awaitEachGesture
                        val lp = awaitLongPressOrCancellation(down.id)
                        if (lp != null) {
                            lp.consume()
                            lastTapMs = 0L
                            latestEmptyLongPress()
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
                            if ((lastPos - startPos).getDistance() <= viewConfiguration.touchSlop) {
                                val now = SystemClock.uptimeMillis()
                                if (now - lastTapMs <= 320L && (startPos - lastTapPos).getDistance() <= 96f) {
                                    lastTapMs = 0L
                                    latestEmptyDoubleTap()
                                } else {
                                    lastTapMs = now
                                    lastTapPos = startPos
                                    latestEmptyTap()
                                }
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
        if (dragHoverTarget != null) {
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
                is DragHoverTarget.DockSlot, is DragHoverTarget.TopAction -> Unit
            }
        }

        // Live 1x1 Neighbor Reflow: smoothly slides displaced 1x1 icons out of the way
        // while dragging a 1x1 icon outside the center folder-merge zone (2x2 folders stay collision-safe).
        val density = LocalDensity.current
        val cellWPx = remember(density, cellWidth) { with(density) { cellWidth.toPx() } }
        val cellHPx = remember(density, cellHeight) { with(density) { cellHeight.toPx() } }
        val reflowDeltas = remember(items, pageIndex, activeDragSource, reflowHoverTarget, showClockHeader) {
            if (reflowHoverTarget != null &&
                reflowHoverTarget.page == pageIndex &&
                reflowHoverTarget.colSpan == 1 &&
                reflowHoverTarget.rowSpan == 1
            ) {
                GridPacker.previewReflowOffsets(
                    items = items,
                    page = pageIndex,
                    draggedItemId = activeDragSource?.itemIdOrNull,
                    hoverCol = reflowHoverTarget.col,
                    hoverRow = reflowHoverTarget.row,
                    showClockHeader = showClockHeader
                )
            } else {
                emptyMap()
            }
        }

        items.forEach { item ->
            key(item.id) {
                val isBeingDragged = activeDragSource?.itemIdOrNull == item.id
                val xOffset = cellWidth * item.col
                val yOffset = cellHeight * item.row
                val itemW = cellWidth * item.colSpan
                val itemH = cellHeight * item.rowSpan

                val delta = reflowDeltas[item.id]
                val targetReflowPx = if (delta != null) {
                    IntOffset((delta.first * cellWPx).roundToInt(), (delta.second * cellHPx).roundToInt())
                } else {
                    IntOffset.Zero
                }

                // Ultra-fast per-item lazy reflow: ZERO Animatables/coroutines on drag start!
                // Only the 1-3 neighbor items that actually get displaced allocate an Animatable.
                var reflowEngaged by remember(item.id) { mutableStateOf(false) }
                if (activeDragSource == null) {
                    if (reflowEngaged) reflowEngaged = false
                } else if (targetReflowPx != IntOffset.Zero && !reflowEngaged) {
                    reflowEngaged = true
                }

                val reflowOffsetModifier = if (reflowEngaged) {
                    val reflowAnim = remember(item.id) { Animatable(IntOffset.Zero, IntOffset.VectorConverter) }
                    val lastCommittedPos = remember(item.id) {
                        object {
                            var page = item.page
                            var col = item.col
                            var row = item.row
                        }
                    }
                    LaunchedEffect(item.page, item.col, item.row, targetReflowPx) {
                        val gridCoordsChanged = lastCommittedPos.page != item.page ||
                            lastCommittedPos.col != item.col ||
                            lastCommittedPos.row != item.row
                        if (gridCoordsChanged) {
                            lastCommittedPos.page = item.page
                            lastCommittedPos.col = item.col
                            lastCommittedPos.row = item.row
                            reflowAnim.snapTo(targetReflowPx)
                        } else if (reflowAnim.targetValue != targetReflowPx) {
                            reflowAnim.animateTo(
                                targetValue = targetReflowPx,
                                animationSpec = spring(dampingRatio = 0.82f, stiffness = 450f)
                            )
                        }
                    }
                    Modifier.offset { reflowAnim.value }
                } else {
                    Modifier
                }

                Box(
                    modifier = Modifier
                        .offset(x = xOffset, y = yOffset)
                        .then(reflowOffsetModifier)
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

                                val dragCallbacks = remember(item, lockDesktop) {
                                    if (lockDesktop) null else TileDragCallbacks(
                                        onPressHoldChange = onPressHoldChange,
                                        onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                                            onStartDragItem(ptrId, DragSourceItem.GridApp(item), fingerPos, grabOffset, bounds)
                                        },
                                        onDragMove = onMoveDragItem,
                                        onDragEnd = onEndDragItem,
                                        onDragCancel = onCancelDragItem,
                                        isRootTrackingDrag = isRootTrackingDrag
                                    )
                                }

                                AppIconTile(
                                    app = app,
                                    iconProvider = iconProvider,
                                    iconCacheVersion = iconCacheVersion,
                                    iconShape = iconShape,
                                    badgeCount = notificationCounts[app.packageName] ?: 0,
                                    badgeMode = badgeMode,
                                    showLabel = showHomeLabels,
                                    iconSize = HOME_ICON_SIZE,
                                    topInset = topInset,
                                    showFolderMergeRing = showMergeRing,
                                    isMergeRingReady = isRingReady,
                                    dragCallbacks = dragCallbacks,
                                    onClick = { onLaunchApp(app.packageName, item.col, item.row, null) },
                                    onClickWithBounds = { bounds -> onLaunchApp(app.packageName, item.col, item.row, bounds) },
                                    onPreLongPressHint = { onPreLongPressApp(app.packageName) },
                                    onLongClick = { bounds -> onLongPressApp(item, bounds) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        is DesktopItem.PinnedShortcut -> {
                            val dragCallbacks = remember(item, lockDesktop) {
                                if (lockDesktop) null else TileDragCallbacks(
                                    onPressHoldChange = onPressHoldChange,
                                    onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                                        onStartDragItem(ptrId, DragSourceItem.GridPinnedShortcut(item), fingerPos, grabOffset, bounds)
                                    },
                                    onDragMove = onMoveDragItem,
                                    onDragEnd = onEndDragItem,
                                    onDragCancel = onCancelDragItem,
                                    isRootTrackingDrag = isRootTrackingDrag
                                )
                            }

                            PinnedShortcutTile(
                                shortcut = item,
                                shortcutIconProvider = shortcutIconProvider,
                                appIconProvider = iconProvider,
                                iconCacheVersion = iconCacheVersion,
                                iconShape = iconShape,
                                showLabel = showHomeLabels,
                                iconSize = HOME_ICON_SIZE,
                                topInset = topInset,
                                dragCallbacks = dragCallbacks,
                                onClick = { onLaunchPinnedShortcut(item, item.col, item.row) },
                                onLongClick = { bounds -> onLongPressPinnedShortcut(item, bounds) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        is DesktopItem.FolderItem -> {
                            val isFolderHighlighted =
                                (dragHoverTarget as? DragHoverTarget.AddToExistingFolder)?.folderId == item.id
                            val folderBadgeTotal = if (notificationCounts.isEmpty()) {
                                0
                            } else {
                                item.appPackages.sumOf { notificationCounts[it] ?: 0 }
                            }
                            val dragCallbacks = remember(item, lockDesktop) {
                                if (lockDesktop) null else TileDragCallbacks(
                                    onPressHoldChange = onPressHoldChange,
                                    onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                                        onStartDragItem(ptrId, DragSourceItem.GridFolder(item), fingerPos, grabOffset, bounds)
                                    },
                                    onDragMove = onMoveDragItem,
                                    onDragEnd = onEndDragItem,
                                    onDragCancel = onCancelDragItem,
                                    isRootTrackingDrag = isRootTrackingDrag
                                )
                            }

                            if (item.isLarge) {
                                LargeFolderCard(
                                    folder = item,
                                    appMap = appMap,
                                    iconProvider = iconProvider,
                                    iconCacheVersion = iconCacheVersion,
                                    iconShape = iconShape,
                                    badgeCount = folderBadgeTotal,
                                    badgeMode = badgeMode,
                                    cellWidth = cellWidth,
                                    cellHeight = cellHeight,
                                    topInset = topInset,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onLaunchApp = { pkg -> onLaunchApp(pkg, item.col, item.row, null) },
                                    onLaunchAppWithBounds = { pkg, bounds -> onLaunchApp(pkg, item.col, item.row, bounds) },
                                    onOpenFolder = { onOpenFolder(item.id, null) },
                                    onOpenFolderWithBounds = { bounds -> onOpenFolder(item.id, bounds) },
                                    onLongClickFolder = { bounds -> onLongPressFolder(item, bounds) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                CompactFolderTile(
                                    folder = item,
                                    appMap = appMap,
                                    iconProvider = iconProvider,
                                    iconCacheVersion = iconCacheVersion,
                                    iconShape = iconShape,
                                    badgeCount = folderBadgeTotal,
                                    badgeMode = badgeMode,
                                    topInset = topInset,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onOpenFolder = { onOpenFolder(item.id, null) },
                                    onOpenFolderWithBounds = { bounds -> onOpenFolder(item.id, bounds) },
                                    onLongClick = { bounds -> onLongPressFolder(item, bounds) },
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
                                    onPressHoldChange = onPressHoldChange,
                                    onActivateResizeFrame = {
                                        if (!lockDesktop) {
                                            onSelectResizeWidget(item.id)
                                        }
                                    },
                                    onStartDrag = { startRootPos, touchOffsetInWidget, bounds ->
                                        if (!lockDesktop) {
                                            onStartDragItem(
                                                null,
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
                            null,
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
    val shape = if (colSpan > 1 || rowSpan > 1) GHOST_LARGE_SHAPE else GHOST_SMALL_SHAPE
    Box(
        modifier = Modifier
            .offset(x = cellWidth * col, y = cellHeight * row)
            .size(width = cellWidth * colSpan, height = cellHeight * rowSpan)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .clip(shape)
            .background(DRAG_GHOST_COLOR)
    )
}

@Composable
private fun PageIndicatorDots(
    pageCount: Int,
    pagePositionProvider: () -> Float,
    onSelectPage: (Int) -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeCount = pageCount.coerceAtLeast(1)
    val isLightWallpaper = LocalWallpaperIsLight.current
    val activeDotColor = if (isLightWallpaper) Color(0xDD14161A) else ActivePageDot
    val inactiveDotColor = if (isLightWallpaper) Color(0x4D14161A) else InactivePageDot
    val latestOnSelect by rememberUpdatedState(onSelectPage)
    val latestOnLongPress by rememberUpdatedState(onLongPress)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(20.dp)
            .pointerInput(safeCount) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        if (safeCount <= 1) return@detectTapGestures
                        val dotSizePx = 6.dp.toPx()
                        val activePillWidthPx = 18.dp.toPx()
                        val gapPx = 7.dp.toPx()
                        val totalW = activePillWidthPx + (safeCount - 1) * (dotSizePx + gapPx)
                        val startX = (size.width - totalW) / 2f
                        val relX = (tapOffset.x - startX).coerceIn(0f, totalW)
                        val slot = ((relX / totalW.coerceAtLeast(1f)) * safeCount).toInt()
                            .coerceIn(0, safeCount - 1)
                        latestOnSelect(slot)
                    },
                    onLongPress = { latestOnLongPress() }
                )
            }
            .testTag("page_indicator_dots")
    ) {
        // Pure draw-phase Canvas reads pager position with ZERO Compose recompositions during swipe!
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        ) {
            val dotHeight = 6.dp.toPx()
            val activeWidth = 18.dp.toPx()
            val gap = 7.dp.toPx()
            val radius = dotHeight / 2f
            val pagePos = pagePositionProvider().coerceIn(0f, (safeCount - 1).toFloat())

            var totalWidth = 0f
            val widths = FloatArray(safeCount)
            val weights = FloatArray(safeCount)
            for (i in 0 until safeCount) {
                val dist = (pagePos - i).absoluteValue
                val w = (1f - dist).coerceIn(0f, 1f)
                weights[i] = w
                val pillW = dotHeight + (activeWidth - dotHeight) * w
                widths[i] = pillW
                totalWidth += pillW
                if (i < safeCount - 1) totalWidth += gap
            }

            var curX = (size.width - totalWidth) / 2f
            val topY = (size.height - dotHeight) / 2f
            for (i in 0 until safeCount) {
                val pillW = widths[i]
                val color = lerp(inactiveDotColor, activeDotColor, weights[i])
                drawRoundRect(
                    color = color,
                    topLeft = Offset(curX, topY),
                    size = Size(pillW, dotHeight),
                    cornerRadius = CornerRadius(radius, radius)
                )
                curX += pillW + gap
            }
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
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    badgeMode: NotificationBadgeMode,
    iconProvider: (String) -> ImageBitmap?,
    activeDragSource: DragSourceItem?,
    hoveredDockSlot: Int?,
    onUpdateDockBounds: (Rect) -> Unit,
    onPressHoldChange: (Boolean) -> Unit,
    onStartDragDockApp: (pointerId: PointerId?, pkg: String, slotIndex: Int, fingerPos: Offset, grabOffset: Offset, bounds: Rect) -> Unit,
    isRootTrackingDrag: () -> Boolean,
    onLaunchApp: (pkg: String, slotIndex: Int) -> Unit,
    onPreLongPressApp: (String) -> Unit = {},
    onLongPressApp: (String, Rect?) -> Unit,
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
                    text = "Drag any app here to pin to Dock",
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
                                .clip(GHOST_SMALL_SHAPE)
                                .background(DRAG_GHOST_COLOR)
                        )
                    }
                    if (app != null) {
                        val dragCallbacks = remember(app.packageName, slotIndex, lockDesktop) {
                            if (lockDesktop) null else TileDragCallbacks(
                                onPressHoldChange = onPressHoldChange,
                                onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                                    onStartDragDockApp(ptrId, app.packageName, slotIndex, fingerPos, grabOffset, bounds)
                                },
                                isRootTrackingDrag = isRootTrackingDrag
                            )
                        }
                        AppIconTile(
                            app = app,
                            iconProvider = iconProvider,
                            iconCacheVersion = iconCacheVersion,
                            iconShape = iconShape,
                            badgeCount = notificationCounts[app.packageName] ?: 0,
                            badgeMode = badgeMode,
                            showLabel = false,
                            iconSize = HOME_ICON_SIZE,
                            dragCallbacks = dragCallbacks,
                            onClick = { onLaunchApp(app.packageName, slotIndex) },
                            onPreLongPressHint = { onPreLongPressApp(app.packageName) },
                            onLongClick = { bounds -> onLongPressApp(app.packageName, bounds) },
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

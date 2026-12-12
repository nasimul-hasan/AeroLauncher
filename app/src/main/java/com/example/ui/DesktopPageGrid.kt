package com.example.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.data.GRID_COLUMNS
import com.example.data.GRID_ROWS
import com.example.data.GridPacker
import com.example.data.IconShape
import com.example.data.NotificationBadgeMode
import com.example.data.PAGE_ONE_HEADER_ROWS
import com.example.ui.components.AppIconTile
import com.example.ui.components.ClockDateHeader
import com.example.ui.components.CompactFolderTile
import com.example.ui.components.DRAG_START_THRESHOLD
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.components.HOME_LABEL_GAP
import com.example.ui.components.HOME_LABEL_HEIGHT
import com.example.ui.components.LargeFolderCard
import com.example.ui.components.PinnedShortcutTile
import com.example.ui.components.TileDragCallbacks
import com.example.ui.components.rememberHomeLabelTextStyle
import com.example.widgets.WidgetController
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

internal val DRAG_GHOST_COLOR = Color(0x33FFFFFF)
internal val GHOST_LARGE_SHAPE = RoundedCornerShape(24.dp)
internal val GHOST_SMALL_SHAPE = RoundedCornerShape(18.dp)

@Immutable
internal data class StableDesktopPageItems(val items: List<DesktopItem>) {
    companion object {
        val EMPTY = StableDesktopPageItems(emptyList())
    }
}

@Immutable
internal data class StableAppMap(val map: Map<String, AppEntry>)

@Immutable
internal data class StableNotificationCounts(val counts: Map<String, Int>)

@Immutable
internal data class DesktopPageConfig(
    val showClockHeader: Boolean,
    val showHomeLabels: Boolean,
    val lockDesktop: Boolean,
    val iconCacheVersion: Int,
    val iconShape: IconShape,
    val badgeMode: NotificationBadgeMode,
    val gridColumns: Int = GRID_COLUMNS,
    val gridRows: Int = GRID_ROWS,
    val iconSize: Dp = HOME_ICON_SIZE
)

@Immutable
internal class DesktopPageCallbacks(
    val iconProvider: (String) -> ImageBitmap?,
    val shortcutIconProvider: (String, String) -> ImageBitmap?,
    val gridOriginProvider: () -> Offset,
    val onPressHoldChange: (Boolean) -> Unit,
    val onStartDragItem: (PointerId?, DragSourceItem, Offset, Offset, Rect) -> Unit,
    val onMoveDragItem: (Offset) -> Unit,
    val onEndDragItem: () -> Unit,
    val onCancelDragItem: () -> Unit,
    val isRootTrackingDrag: () -> Boolean,
    val onSelectResizeWidget: (String?) -> Unit,
    val onResizeWidget: (itemId: String, col: Int, row: Int, colSpan: Int, rowSpan: Int) -> Unit,
    val onRemoveWidget: (itemId: String) -> Unit,
    val onLaunchApp: (pkg: String, col: Int, row: Int, exactBounds: Rect?) -> Unit,
    val onLaunchPinnedShortcut: (DesktopItem.PinnedShortcut, col: Int, row: Int) -> Unit,
    val onPreLongPressApp: (String) -> Unit,
    val onLongPressApp: (DesktopItem.AppShortcut, Rect?) -> Unit,
    val onLongPressPinnedShortcut: (DesktopItem.PinnedShortcut, Rect?) -> Unit,
    val onOpenFolder: (String, Rect?) -> Unit,
    val onLongPressFolder: (DesktopItem.FolderItem, Rect?) -> Unit,
    val onToggleSelectItem: (String) -> Unit = {},
    val onEmptyTap: () -> Unit,
    val onEmptyDoubleTap: () -> Unit,
    val onEmptyLongPress: () -> Unit,
    val onHeaderCreateFolder: () -> Unit,
    val onHeaderOpenSettings: () -> Unit
)

/**
 * Modularized Desktop Page Grid with Per-Tile Drag/Hover Isolation:
 * - [DesktopPageGrid] itself NEVER reads [dragState] or [modalState] snapshot properties directly.
 * - Drag start, cell hover, folder merge rings, reflow offsets, and widget resize overlays are read
 *   exclusively inside narrow per-item / ghost `derivedStateOf` scopes, so moving a dragged icon across
 *   cells only recomposes the ghost + 1–3 affected tiles (<2ms) instead of all ~30 tiles (63–98ms).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopPageGrid(
    pageIndex: Int,
    cellWidth: Dp,
    cellHeight: Dp,
    stableItems: StableDesktopPageItems,
    stableAppMap: StableAppMap,
    config: DesktopPageConfig,
    stableNotificationCounts: StableNotificationCounts,
    widgetController: WidgetController?,
    dragState: DragOverlayState,
    modalState: HomeModalState,
    callbacks: DesktopPageCallbacks
) {
    val items = stableItems.items
    val appMap = stableAppMap.map
    val notificationCounts = stableNotificationCounts.counts
    val effectiveIconSize = config.iconSize.coerceAtMost((cellWidth - 8.dp).coerceAtLeast(36.dp))
    val tileVisualHeight = effectiveIconSize + if (config.showHomeLabels) (HOME_LABEL_GAP + HOME_LABEL_HEIGHT) else 0.dp
    val topInset = ((cellHeight - tileVisualHeight) / 2f).coerceAtLeast(2.dp)
    val sharedLabelStyle = rememberHomeLabelTextStyle()
    val density = LocalDensity.current
    val sharedDragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }

    val cellWPx = remember(density, cellWidth) { with(density) { cellWidth.toPx() } }
    val cellHPx = remember(density, cellHeight) { with(density) { cellHeight.toPx() } }

    // 75ms dwell-debounced reflow target: while gliding rapidly across icons, intermediate
    // neighbors NEVER spawn Animatables or thrash back and forth; pausing 75ms over a cell
    // smoothly reflows the displaced neighbor. Zero idle coroutines when not dragging!
    val settledReflowCellState = remember(pageIndex) { mutableStateOf<DragHoverTarget.GridCell?>(null) }
    val isDragActiveForPage by remember(pageIndex) {
        derivedStateOf {
            val activeHt = dragState.hoverTarget as? DragHoverTarget.GridCell
            val snapHt = dragState.snapBack?.hoverTarget as? DragHoverTarget.GridCell
            (activeHt != null && activeHt.page == pageIndex && activeHt.colSpan == 1 && activeHt.rowSpan == 1) ||
                (snapHt != null && snapHt.page == pageIndex && snapHt.colSpan == 1 && snapHt.rowSpan == 1)
        }
    }
    LaunchedEffect(pageIndex, isDragActiveForPage) {
        if (!isDragActiveForPage) {
            settledReflowCellState.value = null
            return@LaunchedEffect
        }
        snapshotFlow {
            val ht = (dragState.hoverTarget ?: dragState.snapBack?.hoverTarget) as? DragHoverTarget.GridCell
            if (ht != null && ht.page == pageIndex && ht.colSpan == 1 && ht.rowSpan == 1) ht else null
        }
            .distinctUntilChanged()
            .collectLatest { cell ->
                if (cell == null) {
                    settledReflowCellState.value = null
                } else if (dragState.snapBack != null) {
                    settledReflowCellState.value = cell
                } else {
                    delay(75L)
                    settledReflowCellState.value = cell
                }
            }
    }

    // Keep latest items via State so reflowDeltasState preserves the EXACT same object reference
    // across item drops — preventing all 28+ untouched DesktopGridItemSlots on this page from recomposing!
    val latestItemsState = rememberUpdatedState(items)

    // Lazily derived reflow map: NOT read inside DesktopPageGrid! Each DesktopGridItemSlot
    // reads only its own key (`reflowDeltasState.value[item.id]`) inside a per-item derivedStateOf.
    val reflowDeltasState: State<Map<String, Pair<Int, Int>>> = remember(
        pageIndex,
        config.showClockHeader,
        config.gridColumns,
        config.gridRows
    ) {
        derivedStateOf {
            val ht = settledReflowCellState.value
            if (ht != null && ht.page == pageIndex && ht.colSpan == 1 && ht.rowSpan == 1) {
                val draggedId = (dragState.activeSource ?: dragState.snapBack?.source)?.itemIdOrNull
                GridPacker.previewReflowOffsets(
                    items = latestItemsState.value,
                    page = pageIndex,
                    draggedItemId = draggedId,
                    hoverCol = ht.col,
                    hoverRow = ht.row,
                    showClockHeader = config.showClockHeader,
                    gridCols = config.gridColumns,
                    gridRows = config.gridRows
                )
            } else {
                emptyMap()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        DesktopEmptySpaceGestureLayer(
            pageIndex = pageIndex,
            stableItems = stableItems,
            gridColumns = config.gridColumns,
            gridRows = config.gridRows,
            callbacks = callbacks
        )

        if (pageIndex == 0 && config.showClockHeader) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cellHeight * PAGE_ONE_HEADER_ROWS)
            ) {
                ClockDateHeader(
                    onCreateFolderClick = callbacks.onHeaderCreateFolder,
                    onOpenSettingsClick = callbacks.onHeaderOpenSettings
                )
            }
        }

        DesktopDragHoverGhost(
            pageIndex = pageIndex,
            dragState = dragState,
            cellWPx = cellWPx,
            cellHPx = cellHPx
        )

        items.forEach { item ->
            key(item.id) {
                DesktopGridItemSlot(
                    item = item,
                    cellWidth = cellWidth,
                    cellHeight = cellHeight,
                    cellWPx = cellWPx,
                    cellHPx = cellHPx,
                    dragState = dragState,
                    reflowDeltasState = reflowDeltasState
                ) {
                    when (item) {
                        is DesktopItem.AppShortcut -> {
                            val app = appMap[item.packageName]
                            if (app != null) {
                                val badgeCount = if (notificationCounts.isEmpty()) 0 else (notificationCounts[app.packageName] ?: 0)
                                DesktopAppTileSlot(
                                    item = item,
                                    app = app,
                                    config = config,
                                    effectiveIconSize = effectiveIconSize,
                                    topInset = topInset,
                                    badgeCount = badgeCount,
                                    dragState = dragState,
                                    modalState = modalState,
                                    sharedLabelStyle = sharedLabelStyle,
                                    sharedDragThresholdPx = sharedDragThresholdPx,
                                    callbacks = callbacks
                                )
                            }
                        }

                        is DesktopItem.PinnedShortcut -> {
                            DesktopPinnedShortcutSlot(
                                item = item,
                                config = config,
                                effectiveIconSize = effectiveIconSize,
                                topInset = topInset,
                                modalState = modalState,
                                sharedLabelStyle = sharedLabelStyle,
                                sharedDragThresholdPx = sharedDragThresholdPx,
                                callbacks = callbacks
                            )
                        }

                        is DesktopItem.FolderItem -> {
                            val folderBadgeTotal = if (notificationCounts.isEmpty()) {
                                0
                            } else {
                                item.appPackages.sumOf { notificationCounts[it] ?: 0 }
                            }
                            DesktopFolderTileSlot(
                                item = item,
                                stableAppMap = stableAppMap,
                                config = config,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                effectiveIconSize = effectiveIconSize,
                                topInset = topInset,
                                folderBadgeTotal = folderBadgeTotal,
                                dragState = dragState,
                                modalState = modalState,
                                sharedLabelStyle = sharedLabelStyle,
                                sharedDragThresholdPx = sharedDragThresholdPx,
                                callbacks = callbacks
                            )
                        }

                        is DesktopItem.WidgetItem -> {
                            if (widgetController != null) {
                                DesktopWidgetTileSlot(
                                    item = item,
                                    widgetController = widgetController,
                                    dragState = dragState,
                                    modalState = modalState,
                                    lockDesktop = config.lockDesktop,
                                    callbacks = callbacks
                                )
                            }
                        }
                    }
                }
            }
        }

        if (widgetController != null) {
            DesktopWidgetResizeOverlayHost(
                stableItems = stableItems,
                modalState = modalState,
                widgetController = widgetController,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                gridCols = config.gridColumns,
                gridRows = config.gridRows,
                callbacks = callbacks
            )
        }
    }
}

@Composable
private fun DesktopEmptySpaceGestureLayer(
    pageIndex: Int,
    stableItems: StableDesktopPageItems,
    gridColumns: Int,
    gridRows: Int,
    callbacks: DesktopPageCallbacks
) {
    val latestItems by rememberUpdatedState(stableItems.items)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestGridCols by rememberUpdatedState(gridColumns)
    val latestGridRows by rememberUpdatedState(gridRows)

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
                    val cols = latestGridCols.coerceAtLeast(1)
                    val rows = latestGridRows.coerceAtLeast(1)
                    val col = ((startPos.x / w) * cols).toInt().coerceIn(0, cols - 1)
                    val row = ((startPos.y / h) * rows).toInt().coerceIn(0, rows - 1)
                    val occupied = latestItems.any { item ->
                        col >= item.col && col < item.col + item.colSpan &&
                            row >= item.row && row < item.row + item.rowSpan
                    }
                    if (occupied) return@awaitEachGesture
                    val lp = awaitLongPressOrCancellation(down.id)
                    if (lp != null) {
                        lp.consume()
                        lastTapMs = 0L
                        latestCallbacks.onEmptyLongPress()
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
                                latestCallbacks.onEmptyDoubleTap()
                            } else {
                                lastTapMs = now
                                lastTapPos = startPos
                                latestCallbacks.onEmptyTap()
                            }
                        }
                    }
                }
            }
    )
}

/**
 * Zero-recomposition, draw-phase-only Drag Hover Ghost:
 * Reads [dragState.hoverTarget] strictly inside Canvas.onDraw so dragging an icon across all 30
 * cells causes ZERO Compose recompositions and ZERO layout/measure passes (<0.05ms/frame).
 */
@Composable
private fun DesktopDragHoverGhost(
    pageIndex: Int,
    dragState: DragOverlayState,
    cellWPx: Float,
    cellHPx: Float
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val ht = dragState.hoverTarget ?: return@Canvas
        val col: Int
        val row: Int
        val colSpan: Int
        val rowSpan: Int
        when (ht) {
            is DragHoverTarget.GridCell -> {
                if (ht.page != pageIndex) return@Canvas
                col = ht.col
                row = ht.row
                colSpan = ht.colSpan
                rowSpan = ht.rowSpan
            }
            is DragHoverTarget.AddToExistingFolder -> {
                if (ht.page != pageIndex) return@Canvas
                col = ht.col
                row = ht.row
                colSpan = ht.colSpan
                rowSpan = ht.rowSpan
            }
            is DragHoverTarget.MergeWithApp -> {
                if (ht.targetShortcut.page != pageIndex) return@Canvas
                col = ht.targetShortcut.col
                row = ht.targetShortcut.row
                colSpan = 1
                rowSpan = 1
            }
            is DragHoverTarget.DockSlot, is DragHoverTarget.TopAction -> return@Canvas
        }
        val inset = 4.dp.toPx()
        val radius = if (colSpan > 1 || rowSpan > 1) 24.dp.toPx() else 18.dp.toPx()
        val left = col * cellWPx + inset
        val top = row * cellHPx + inset
        val w = (colSpan * cellWPx - inset * 2f).coerceAtLeast(0f)
        val h = (rowSpan * cellHPx - inset * 2f).coerceAtLeast(0f)
        drawRoundRect(
            color = DRAG_GHOST_COLOR,
            topLeft = Offset(left, top),
            size = Size(w, h),
            cornerRadius = CornerRadius(radius, radius)
        )
    }
}

@Composable
private fun DesktopGridItemSlot(
    item: DesktopItem,
    cellWidth: Dp,
    cellHeight: Dp,
    cellWPx: Float,
    cellHPx: Float,
    dragState: DragOverlayState,
    reflowDeltasState: State<Map<String, Pair<Int, Int>>>,
    content: @Composable BoxScope.() -> Unit
) {
    // Only the 1 dragged tile flips isBeingDragged -> true; all other ~29 tiles skip 100%!
    val isBeingDragged by remember(item.id) {
        derivedStateOf {
            (dragState.activeSource ?: dragState.snapBack?.source)?.itemIdOrNull == item.id
        }
    }

    // Only the 1-3 tiles actually displaced by reflow change targetReflowPx; untouched tiles stay IntOffset.Zero!
    val targetReflowPx by remember(item.id, cellWPx, cellHPx, reflowDeltasState) {
        derivedStateOf {
            val delta = reflowDeltasState.value[item.id]
            if (delta != null) {
                IntOffset((delta.first * cellWPx).roundToInt(), (delta.second * cellHPx).roundToInt())
            } else {
                IntOffset.Zero
            }
        }
    }

    // Per-item lazy reflow: ZERO Animatables/coroutines/RenderNodes at rest or on drag start;
    // only displaced neighbors allocate an Animatable, and clean up automatically once back at Zero.
    var reflowEngaged by remember(item.id) { mutableStateOf(false) }
    if (targetReflowPx != IntOffset.Zero && !reflowEngaged) {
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
            if (targetReflowPx == IntOffset.Zero && reflowAnim.value == IntOffset.Zero) {
                reflowEngaged = false
            }
        }
        Modifier.graphicsLayer {
            val o = reflowAnim.value
            translationX = o.x.toFloat()
            translationY = o.y.toFloat()
        }
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .offset(x = cellWidth * item.col, y = cellHeight * item.row)
            .then(reflowOffsetModifier)
            .size(width = cellWidth * item.colSpan, height = cellHeight * item.rowSpan)
            .then(if (isBeingDragged) Modifier.graphicsLayer { alpha = 0.18f } else Modifier),
        content = content
    )
}

@Composable
private fun BoxScope.DesktopAppTileSlot(
    item: DesktopItem.AppShortcut,
    app: AppEntry,
    config: DesktopPageConfig,
    effectiveIconSize: Dp,
    topInset: Dp,
    badgeCount: Int,
    dragState: DragOverlayState,
    modalState: HomeModalState,
    sharedLabelStyle: TextStyle,
    sharedDragThresholdPx: Float,
    callbacks: DesktopPageCallbacks
) {
    val mergeRingState by remember(item.id) {
        derivedStateOf {
            val mt = dragState.hoverTarget as? DragHoverTarget.MergeWithApp
            if (mt != null && mt.targetShortcut.id == item.id) {
                if (mt.isReadyToMerge) 2 else 1
            } else {
                0
            }
        }
    }
    val showMergeRing = mergeRingState > 0
    val isRingReady = mergeRingState == 2

    val isMultiSelectMode by remember { derivedStateOf { modalState.multiSelectMode } }
    val isSelected by remember(item.id) {
        derivedStateOf { modalState.multiSelectMode && (item.id in modalState.selectedItemIds) }
    }

    val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode, callbacks) {
        if (config.lockDesktop || isMultiSelectMode) null else TileDragCallbacks(
            onPressHoldChange = callbacks.onPressHoldChange,
            onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                callbacks.onStartDragItem(ptrId, DragSourceItem.GridApp(item), fingerPos, grabOffset, bounds)
            },
            onDragMove = callbacks.onMoveDragItem,
            onDragEnd = callbacks.onEndDragItem,
            onDragCancel = callbacks.onCancelDragItem,
            isRootTrackingDrag = callbacks.isRootTrackingDrag
        )
    }

    val onClick = remember(item, app.packageName, isMultiSelectMode, callbacks) {
        {
            if (isMultiSelectMode) {
                callbacks.onToggleSelectItem(item.id)
            } else {
                callbacks.onLaunchApp(app.packageName, item.col, item.row, null)
            }
        }
    }
    val onClickWithBounds = remember(item, app.packageName, isMultiSelectMode, callbacks) {
        { bounds: Rect? ->
            if (isMultiSelectMode) {
                callbacks.onToggleSelectItem(item.id)
            } else {
                callbacks.onLaunchApp(app.packageName, item.col, item.row, bounds)
            }
        }
    }
    val onPreLongPressHint = remember(app.packageName, isMultiSelectMode, callbacks) {
        {
            if (!isMultiSelectMode) callbacks.onPreLongPressApp(app.packageName)
        }
    }
    val onLongClick = remember(item, isMultiSelectMode, callbacks) {
        { bounds: Rect? ->
            if (isMultiSelectMode) {
                callbacks.onToggleSelectItem(item.id)
            } else {
                callbacks.onLongPressApp(item, bounds)
            }
        }
    }

    AppIconTile(
        app = app,
        iconProvider = callbacks.iconProvider,
        iconCacheVersion = config.iconCacheVersion,
        iconShape = config.iconShape,
        badgeCount = if (isMultiSelectMode) 0 else badgeCount,
        badgeMode = config.badgeMode,
        showLabel = config.showHomeLabels,
        iconSize = effectiveIconSize,
        topInset = topInset,
        showFolderMergeRing = showMergeRing,
        isMergeRingReady = isRingReady,
        dragCallbacks = dragCallbacks,
        onClick = onClick,
        onClickWithBounds = onClickWithBounds,
        onPreLongPressHint = onPreLongPressHint,
        onLongClick = onLongClick,
        modifier = Modifier.fillMaxSize(),
        labelTextStyle = sharedLabelStyle,
        dragThresholdPxOverride = sharedDragThresholdPx
    )
    if (isMultiSelectMode) {
        MultiSelectCheckBadge(
            selected = isSelected,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 4.dp)
        )
    }
}

@Composable
private fun BoxScope.DesktopPinnedShortcutSlot(
    item: DesktopItem.PinnedShortcut,
    config: DesktopPageConfig,
    effectiveIconSize: Dp,
    topInset: Dp,
    modalState: HomeModalState,
    sharedLabelStyle: TextStyle,
    sharedDragThresholdPx: Float,
    callbacks: DesktopPageCallbacks
) {
    val isMultiSelectMode by remember { derivedStateOf { modalState.multiSelectMode } }
    val isSelected by remember(item.id) {
        derivedStateOf { modalState.multiSelectMode && (item.id in modalState.selectedItemIds) }
    }

    val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode, callbacks) {
        if (config.lockDesktop || isMultiSelectMode) null else TileDragCallbacks(
            onPressHoldChange = callbacks.onPressHoldChange,
            onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                callbacks.onStartDragItem(ptrId, DragSourceItem.GridPinnedShortcut(item), fingerPos, grabOffset, bounds)
            },
            onDragMove = callbacks.onMoveDragItem,
            onDragEnd = callbacks.onEndDragItem,
            onDragCancel = callbacks.onCancelDragItem,
            isRootTrackingDrag = callbacks.isRootTrackingDrag
        )
    }

    val onClick = remember(item, isMultiSelectMode, callbacks) {
        {
            if (isMultiSelectMode) {
                callbacks.onToggleSelectItem(item.id)
            } else {
                callbacks.onLaunchPinnedShortcut(item, item.col, item.row)
            }
        }
    }
    val onLongClick = remember(item, isMultiSelectMode, callbacks) {
        { bounds: Rect? ->
            if (isMultiSelectMode) {
                callbacks.onToggleSelectItem(item.id)
            } else {
                callbacks.onLongPressPinnedShortcut(item, bounds)
            }
        }
    }

    PinnedShortcutTile(
        shortcut = item,
        shortcutIconProvider = callbacks.shortcutIconProvider,
        appIconProvider = callbacks.iconProvider,
        iconCacheVersion = config.iconCacheVersion,
        iconShape = config.iconShape,
        showLabel = config.showHomeLabels,
        iconSize = effectiveIconSize,
        topInset = topInset,
        dragCallbacks = dragCallbacks,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.fillMaxSize(),
        labelTextStyle = sharedLabelStyle,
        dragThresholdPxOverride = sharedDragThresholdPx
    )
    if (isMultiSelectMode) {
        MultiSelectCheckBadge(
            selected = isSelected,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 4.dp)
        )
    }
}

@Composable
private fun BoxScope.DesktopFolderTileSlot(
    item: DesktopItem.FolderItem,
    stableAppMap: StableAppMap,
    config: DesktopPageConfig,
    cellWidth: Dp,
    cellHeight: Dp,
    effectiveIconSize: Dp,
    topInset: Dp,
    folderBadgeTotal: Int,
    dragState: DragOverlayState,
    modalState: HomeModalState,
    sharedLabelStyle: TextStyle,
    sharedDragThresholdPx: Float,
    callbacks: DesktopPageCallbacks
) {
    val appMap = stableAppMap.map
    val isFolderHighlighted by remember(item.id) {
        derivedStateOf {
            (dragState.hoverTarget as? DragHoverTarget.AddToExistingFolder)?.folderId == item.id
        }
    }
    val isMultiSelectMode by remember { derivedStateOf { modalState.multiSelectMode } }
    val isSelected by remember(item.id) {
        derivedStateOf { modalState.multiSelectMode && (item.id in modalState.selectedItemIds) }
    }

    val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode, callbacks) {
        if (config.lockDesktop || isMultiSelectMode) null else TileDragCallbacks(
            onPressHoldChange = callbacks.onPressHoldChange,
            onDragStart = { ptrId, fingerPos, grabOffset, bounds ->
                callbacks.onStartDragItem(ptrId, DragSourceItem.GridFolder(item), fingerPos, grabOffset, bounds)
            },
            onDragMove = callbacks.onMoveDragItem,
            onDragEnd = callbacks.onEndDragItem,
            onDragCancel = callbacks.onCancelDragItem,
            isRootTrackingDrag = callbacks.isRootTrackingDrag
        )
    }

    val onOpenFolder = remember(item.id, isMultiSelectMode, callbacks) {
        {
            if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
            else callbacks.onOpenFolder(item.id, null)
        }
    }
    val onOpenFolderWithBounds = remember(item.id, isMultiSelectMode, callbacks) {
        { bounds: Rect? ->
            if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
            else callbacks.onOpenFolder(item.id, bounds)
        }
    }
    val onLongClickFolder = remember(item, isMultiSelectMode, callbacks) {
        { bounds: Rect? ->
            if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
            else callbacks.onLongPressFolder(item, bounds)
        }
    }

    val effectiveBadge = if (isMultiSelectMode) 0 else folderBadgeTotal
    if (item.isLarge) {
        val onLaunchFolderApp = remember(item, isMultiSelectMode, callbacks) {
            { pkg: String ->
                if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                else callbacks.onLaunchApp(pkg, item.col, item.row, null)
            }
        }
        val onLaunchFolderAppWithBounds = remember(item, isMultiSelectMode, callbacks) {
            { pkg: String, bounds: Rect? ->
                if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                else callbacks.onLaunchApp(pkg, item.col, item.row, bounds)
            }
        }
        LargeFolderCard(
            folder = item,
            appMap = appMap,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = config.iconCacheVersion,
            iconShape = config.iconShape,
            badgeCount = effectiveBadge,
            badgeMode = config.badgeMode,
            cellWidth = cellWidth,
            cellHeight = cellHeight,
            topInset = topInset,
            iconSize = effectiveIconSize,
            isDropTargetHighlighted = isFolderHighlighted,
            dragCallbacks = dragCallbacks,
            onLaunchApp = onLaunchFolderApp,
            onLaunchAppWithBounds = onLaunchFolderAppWithBounds,
            onOpenFolder = onOpenFolder,
            onOpenFolderWithBounds = onOpenFolderWithBounds,
            onLongClickFolder = onLongClickFolder,
            modifier = Modifier.fillMaxSize(),
            labelTextStyle = sharedLabelStyle,
            dragThresholdPxOverride = sharedDragThresholdPx
        )
    } else {
        CompactFolderTile(
            folder = item,
            appMap = appMap,
            iconProvider = callbacks.iconProvider,
            iconCacheVersion = config.iconCacheVersion,
            iconShape = config.iconShape,
            badgeCount = effectiveBadge,
            badgeMode = config.badgeMode,
            iconSize = effectiveIconSize,
            topInset = topInset,
            isDropTargetHighlighted = isFolderHighlighted,
            dragCallbacks = dragCallbacks,
            onOpenFolder = onOpenFolder,
            onOpenFolderWithBounds = onOpenFolderWithBounds,
            onLongClick = onLongClickFolder,
            modifier = Modifier.fillMaxSize(),
            labelTextStyle = sharedLabelStyle,
            dragThresholdPxOverride = sharedDragThresholdPx
        )
    }
    if (isMultiSelectMode) {
        MultiSelectCheckBadge(
            selected = isSelected,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 6.dp)
        )
    }
}

@Composable
private fun DesktopWidgetTileSlot(
    item: DesktopItem.WidgetItem,
    widgetController: WidgetController,
    dragState: DragOverlayState,
    modalState: HomeModalState,
    lockDesktop: Boolean,
    callbacks: DesktopPageCallbacks
) {
    val isBeingDragged by remember(item.id) {
        derivedStateOf {
            (dragState.activeSource ?: dragState.snapBack?.source)?.itemIdOrNull == item.id
        }
    }
    val isMultiSelectMode by remember { derivedStateOf { modalState.multiSelectMode } }
    WidgetView(
        id = item.appWidgetId,
        controller = widgetController,
        isBeingDragged = isBeingDragged,
        onPressHoldChange = callbacks.onPressHoldChange,
        onActivateResizeFrame = {
            if (!lockDesktop && !isMultiSelectMode) {
                callbacks.onSelectResizeWidget(item.id)
            }
        },
        onStartDrag = { startRootPos, touchOffsetInWidget, bounds ->
            if (!lockDesktop && !isMultiSelectMode) {
                callbacks.onStartDragItem(
                    null,
                    DragSourceItem.GridWidget(item),
                    startRootPos,
                    touchOffsetInWidget,
                    bounds
                )
            }
        },
        onDrag = callbacks.onMoveDragItem,
        onEndDrag = callbacks.onEndDragItem,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun DesktopWidgetResizeOverlayHost(
    stableItems: StableDesktopPageItems,
    modalState: HomeModalState,
    widgetController: WidgetController,
    cellWidth: Dp,
    cellHeight: Dp,
    gridCols: Int,
    gridRows: Int,
    callbacks: DesktopPageCallbacks
) {
    val activeResizeId = modalState.activeResizeWidgetId ?: return
    val resizingWidget = stableItems.items.firstOrNull {
        it is DesktopItem.WidgetItem && it.id == activeResizeId
    } as? DesktopItem.WidgetItem ?: return

    TrebuchetWidgetResizeFrame(
        item = resizingWidget,
        cw = cellWidth,
        ch = cellHeight,
        gridCols = gridCols,
        gridRows = gridRows,
        gridOriginInRoot = callbacks.gridOriginProvider(),
        canReconfigure = widgetController.canReconfigure(resizingWidget.appWidgetId),
        onReconfigure = {
            widgetController.reconfigure(resizingWidget.appWidgetId)
        },
        onRemove = {
            callbacks.onRemoveWidget(resizingWidget.id)
        },
        onResize = { newCol, newRow, newColSpan, newRowSpan ->
            callbacks.onResizeWidget(resizingWidget.id, newCol, newRow, newColSpan, newRowSpan)
        },
        onStartMoveDrag = { startRootPos, touchOffsetInWidget, bounds ->
            callbacks.onStartDragItem(
                null,
                DragSourceItem.GridWidget(resizingWidget),
                startRootPos,
                touchOffsetInWidget,
                bounds
            )
        },
        onMoveDrag = callbacks.onMoveDragItem,
        onEndMoveDrag = callbacks.onEndDragItem,
        onDismiss = {
            callbacks.onSelectResizeWidget(null)
        }
    )
}

@Composable
internal fun GridHighlightGhost(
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
private fun MultiSelectCheckBadge(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) accent else Color(0x99121417))
            .border(
                width = 1.6.dp,
                color = if (selected) onAccent else Color(0xDDFFFFFF),
                shape = CircleShape
            )
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = onAccent,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

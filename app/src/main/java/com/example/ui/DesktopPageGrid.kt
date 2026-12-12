package com.example.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import com.example.ui.components.HOME_TILE_VISUAL_HEIGHT
import com.example.ui.components.LargeFolderCard
import com.example.ui.components.PinnedShortcutTile
import com.example.ui.components.TileDragCallbacks
import com.example.ui.components.rememberHomeLabelTextStyle
import com.example.widgets.WidgetController
import kotlin.math.roundToInt

internal val DRAG_GHOST_COLOR = Color(0x33FFFFFF)
internal val GHOST_LARGE_SHAPE = RoundedCornerShape(24.dp)
internal val GHOST_SMALL_SHAPE = RoundedCornerShape(18.dp)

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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DesktopPageGrid(
    pageIndex: Int,
    cellWidth: Dp,
    cellHeight: Dp,
    items: List<DesktopItem>,
    appMap: Map<String, AppEntry>,
    config: DesktopPageConfig,
    notificationCounts: Map<String, Int>,
    widgetController: WidgetController?,
    activeResizeWidgetId: String?,
    activeDragSource: DragSourceItem?,
    dragHoverTarget: DragHoverTarget?,
    reflowHoverTarget: DragHoverTarget.GridCell?,
    callbacks: DesktopPageCallbacks,
    isMultiSelectMode: Boolean = false,
    selectedItemIds: Set<String> = emptySet()
) {
    val effectiveIconSize = config.iconSize.coerceAtMost((cellWidth - 8.dp).coerceAtLeast(36.dp))
    val tileVisualHeight = effectiveIconSize + if (config.showHomeLabels) (HOME_LABEL_GAP + HOME_LABEL_HEIGHT) else 0.dp
    val topInset = ((cellHeight - tileVisualHeight) / 2f).coerceAtLeast(2.dp)
    val sharedLabelStyle = rememberHomeLabelTextStyle()
    val density = LocalDensity.current
    val sharedDragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    val latestItems by rememberUpdatedState(items)
    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestGridCols by rememberUpdatedState(config.gridColumns)
    val latestGridRows by rememberUpdatedState(config.gridRows)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        // Background-only empty-space gesture catcher: verifies no item occupies the touched cell
        // so it NEVER steals icon taps, long-presses, or drags.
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

        // Live 1x1 Neighbor Reflow: smoothly slides displaced 1x1 icons out of the way during drag
        val cellWPx = remember(density, cellWidth) { with(density) { cellWidth.toPx() } }
        val cellHPx = remember(density, cellHeight) { with(density) { cellHeight.toPx() } }
        val reflowDeltas = remember(
            items,
            pageIndex,
            activeDragSource,
            reflowHoverTarget,
            config.showClockHeader,
            config.gridColumns,
            config.gridRows
        ) {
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
                    showClockHeader = config.showClockHeader,
                    gridCols = config.gridColumns,
                    gridRows = config.gridRows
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

                // Per-item lazy reflow: ZERO Animatables/coroutines at rest or on drag start;
                // only the 1-3 displaced neighbors allocate an Animatable.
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
                        .offset(x = xOffset, y = yOffset)
                        .then(reflowOffsetModifier)
                        .size(width = itemW, height = itemH)
                        .then(if (isBeingDragged) Modifier.graphicsLayer { alpha = 0.18f } else Modifier)
                ) {
                    when (item) {
                        is DesktopItem.AppShortcut -> {
                            val app = appMap[item.packageName]
                            if (app != null) {
                                val mergeTarget = dragHoverTarget as? DragHoverTarget.MergeWithApp
                                val showMergeRing = mergeTarget?.targetShortcut?.id == item.id
                                val isRingReady = showMergeRing && (mergeTarget?.isReadyToMerge == true)

                                val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode) {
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

                                AppIconTile(
                                    app = app,
                                    iconProvider = callbacks.iconProvider,
                                    iconCacheVersion = config.iconCacheVersion,
                                    iconShape = config.iconShape,
                                    badgeCount = if (isMultiSelectMode) 0 else (notificationCounts[app.packageName] ?: 0),
                                    badgeMode = config.badgeMode,
                                    showLabel = config.showHomeLabels,
                                    iconSize = effectiveIconSize,
                                    topInset = topInset,
                                    showFolderMergeRing = showMergeRing,
                                    isMergeRingReady = isRingReady,
                                    dragCallbacks = dragCallbacks,
                                    onClick = {
                                        if (isMultiSelectMode) {
                                            callbacks.onToggleSelectItem(item.id)
                                        } else {
                                            callbacks.onLaunchApp(app.packageName, item.col, item.row, null)
                                        }
                                    },
                                    onClickWithBounds = { bounds ->
                                        if (isMultiSelectMode) {
                                            callbacks.onToggleSelectItem(item.id)
                                        } else {
                                            callbacks.onLaunchApp(app.packageName, item.col, item.row, bounds)
                                        }
                                    },
                                    onPreLongPressHint = {
                                        if (!isMultiSelectMode) callbacks.onPreLongPressApp(app.packageName)
                                    },
                                    onLongClick = { bounds ->
                                        if (isMultiSelectMode) {
                                            callbacks.onToggleSelectItem(item.id)
                                        } else {
                                            callbacks.onLongPressApp(item, bounds)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    labelTextStyle = sharedLabelStyle,
                                    dragThresholdPxOverride = sharedDragThresholdPx
                                )
                                if (isMultiSelectMode) {
                                    MultiSelectCheckBadge(
                                        selected = item.id in selectedItemIds,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 4.dp)
                                    )
                                }
                            }
                        }
                        is DesktopItem.PinnedShortcut -> {
                            val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode) {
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
                                onClick = {
                                    if (isMultiSelectMode) {
                                        callbacks.onToggleSelectItem(item.id)
                                    } else {
                                        callbacks.onLaunchPinnedShortcut(item, item.col, item.row)
                                    }
                                },
                                onLongClick = { bounds ->
                                    if (isMultiSelectMode) {
                                        callbacks.onToggleSelectItem(item.id)
                                    } else {
                                        callbacks.onLongPressPinnedShortcut(item, bounds)
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                                labelTextStyle = sharedLabelStyle,
                                dragThresholdPxOverride = sharedDragThresholdPx
                            )
                            if (isMultiSelectMode) {
                                MultiSelectCheckBadge(
                                    selected = item.id in selectedItemIds,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 4.dp)
                                )
                            }
                        }
                        is DesktopItem.FolderItem -> {
                            val isFolderHighlighted =
                                (dragHoverTarget as? DragHoverTarget.AddToExistingFolder)?.folderId == item.id
                            val folderBadgeTotal = if (notificationCounts.isEmpty() || isMultiSelectMode) {
                                0
                            } else {
                                item.appPackages.sumOf { notificationCounts[it] ?: 0 }
                            }
                            val dragCallbacks = remember(item, config.lockDesktop, isMultiSelectMode) {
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

                            if (item.isLarge) {
                                LargeFolderCard(
                                    folder = item,
                                    appMap = appMap,
                                    iconProvider = callbacks.iconProvider,
                                    iconCacheVersion = config.iconCacheVersion,
                                    iconShape = config.iconShape,
                                    badgeCount = folderBadgeTotal,
                                    badgeMode = config.badgeMode,
                                    cellWidth = cellWidth,
                                    cellHeight = cellHeight,
                                    topInset = topInset,
                                    iconSize = effectiveIconSize,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onLaunchApp = { pkg ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onLaunchApp(pkg, item.col, item.row, null)
                                    },
                                    onLaunchAppWithBounds = { pkg, bounds ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onLaunchApp(pkg, item.col, item.row, bounds)
                                    },
                                    onOpenFolder = {
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onOpenFolder(item.id, null)
                                    },
                                    onOpenFolderWithBounds = { bounds ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onOpenFolder(item.id, bounds)
                                    },
                                    onLongClickFolder = { bounds ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onLongPressFolder(item, bounds)
                                    },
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
                                    badgeCount = folderBadgeTotal,
                                    badgeMode = config.badgeMode,
                                    iconSize = effectiveIconSize,
                                    topInset = topInset,
                                    isDropTargetHighlighted = isFolderHighlighted,
                                    dragCallbacks = dragCallbacks,
                                    onOpenFolder = {
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onOpenFolder(item.id, null)
                                    },
                                    onOpenFolderWithBounds = { bounds ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onOpenFolder(item.id, bounds)
                                    },
                                    onLongClick = { bounds ->
                                        if (isMultiSelectMode) callbacks.onToggleSelectItem(item.id)
                                        else callbacks.onLongPressFolder(item, bounds)
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    labelTextStyle = sharedLabelStyle,
                                    dragThresholdPxOverride = sharedDragThresholdPx
                                )
                            }
                            if (isMultiSelectMode) {
                                MultiSelectCheckBadge(
                                    selected = item.id in selectedItemIds,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = (topInset - 2.dp).coerceAtLeast(0.dp), end = 6.dp)
                                )
                            }
                        }
                        is DesktopItem.WidgetItem -> {
                            if (widgetController != null) {
                                WidgetView(
                                    id = item.appWidgetId,
                                    controller = widgetController,
                                    isBeingDragged = isBeingDragged,
                                    onPressHoldChange = callbacks.onPressHoldChange,
                                    onActivateResizeFrame = {
                                        if (!config.lockDesktop && !isMultiSelectMode) {
                                            callbacks.onSelectResizeWidget(item.id)
                                        }
                                    },
                                    onStartDrag = { startRootPos, touchOffsetInWidget, bounds ->
                                        if (!config.lockDesktop && !isMultiSelectMode) {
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
                        }
                    }
                }
            }
        }

        // Trebuchet Widget Resize Frame overlay when a widget is long-pressed
        // Uses static gridOriginProvider (ZERO onGloballyPositioned inside HorizontalPager!).
        val resizingWidget = if (activeResizeWidgetId != null) {
            items.filterIsInstance<DesktopItem.WidgetItem>()
                .firstOrNull { it.id == activeResizeWidgetId }
        } else {
            null
        }
        if (resizingWidget != null && widgetController != null) {
            TrebuchetWidgetResizeFrame(
                item = resizingWidget,
                cw = cellWidth,
                ch = cellHeight,
                gridCols = config.gridColumns,
                gridRows = config.gridRows,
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
    }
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

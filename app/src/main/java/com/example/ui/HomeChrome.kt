package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.data.GRID_COLUMNS
import com.example.data.GRID_ROWS
import com.example.data.IconShape
import com.example.data.MAX_DOCK_APPS
import com.example.data.NotificationBadgeMode
import com.example.ui.components.AppIconImage
import com.example.ui.components.AppIconTile
import com.example.ui.components.CompactFolderPreviewGrid
import com.example.ui.components.DRAG_START_THRESHOLD
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.components.HOME_LABEL_GAP
import com.example.ui.components.HOME_LABEL_HEIGHT
import com.example.ui.components.HOME_TILE_VISUAL_HEIGHT
import com.example.ui.components.LocalWallpaperIsLight
import com.example.ui.components.TileDragCallbacks
import com.example.ui.components.rememberHomeLabelTextStyle
import com.example.ui.theme.ActivePageDot
import com.example.ui.theme.FolderGlassBorder
import com.example.ui.theme.FolderGlassSurface
import com.example.ui.theme.InactivePageDot
import com.example.ui.theme.TextPrimary
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

@Composable
internal fun DragFloatingOverlay(
    dragState: DragOverlayState,
    rootBounds: Rect?,
    gridBounds: Rect?,
    appMap: Map<String, AppEntry>,
    iconCacheVersion: Int,
    iconShape: IconShape,
    iconProvider: (String) -> ImageBitmap?,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    showHomeLabels: Boolean,
    gridCols: Int = GRID_COLUMNS,
    gridRows: Int = GRID_ROWS,
    iconSize: Dp = HOME_ICON_SIZE
) {
    val activeSource = dragState.activeSource
    val snapBack = dragState.snapBack
    val dragSource = activeSource ?: snapBack?.source ?: return
    val isSnappingBack = activeSource == null && snapBack != null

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
        with(density) { (gridBounds.width / gridCols.coerceAtLeast(1)).toDp() }
    } else {
        72.dp
    }
    val cellHeightDp = if (gridBounds != null && gridBounds.height > 0f) {
        with(density) { (gridBounds.height / gridRows.coerceAtLeast(1)).toDp() }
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
        val labelStyle = rememberHomeLabelTextStyle()
        when (dragSource) {
            is DragSourceItem.GridApp -> {
                val app = appMap[dragSource.shortcut.packageName]
                if (app != null) {
                    DragPreviewIconColumn(
                        packageName = app.packageName,
                        label = app.label,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = showHomeLabels,
                        iconSize = iconSize,
                        topInset = topInsetDp,
                        labelStyle = labelStyle
                    )
                }
            }
            is DragSourceItem.GridPinnedShortcut -> {
                val sc = dragSource.shortcut
                val shortcutBitmap = remember(sc.packageName, sc.shortcutId, iconCacheVersion) {
                    shortcutIconProvider(sc.packageName, sc.shortcutId)
                }
                DragPreviewIconColumn(
                    packageName = sc.packageName,
                    label = sc.label,
                    iconProvider = iconProvider,
                    iconCacheVersion = iconCacheVersion,
                    iconShape = iconShape,
                    showLabel = showHomeLabels,
                    iconSize = iconSize,
                    topInset = topInsetDp,
                    labelStyle = labelStyle,
                    bitmapOverride = shortcutBitmap
                )
            }
            is DragSourceItem.PopupShortcut -> {
                val sc = dragSource.shortcut
                val shortcutBitmap = remember(sc.packageName, sc.shortcutId, iconCacheVersion) {
                    shortcutIconProvider(sc.packageName, sc.shortcutId)
                }
                DragPreviewIconColumn(
                    packageName = sc.packageName,
                    label = sc.label,
                    iconProvider = iconProvider,
                    iconCacheVersion = iconCacheVersion,
                    iconShape = iconShape,
                    showLabel = showHomeLabels,
                    iconSize = iconSize,
                    topInset = 2.dp,
                    labelStyle = labelStyle,
                    bitmapOverride = shortcutBitmap
                )
            }
            is DragSourceItem.DockApp -> {
                val app = appMap[dragSource.packageName]
                if (app != null) {
                    DragPreviewIconColumn(
                        packageName = app.packageName,
                        label = app.label,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = false,
                        iconSize = iconSize,
                        topInset = 0.dp,
                        labelStyle = labelStyle
                    )
                }
            }
            is DragSourceItem.ExpandedFolderApp -> {
                val app = appMap[dragSource.packageName]
                if (app != null) {
                    DragPreviewIconColumn(
                        packageName = app.packageName,
                        label = app.label,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        showLabel = true,
                        iconSize = iconSize,
                        topInset = 0.dp,
                        labelStyle = labelStyle
                    )
                }
            }
            is DragSourceItem.GridFolder -> {
                val folder = dragSource.folder
                if (folder.isLarge) {
                    DragPreviewLargeFolder(
                        folder = folder,
                        appMap = appMap,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        cellWidth = cellWidthDp,
                        cellHeight = cellHeightDp,
                        topInset = topInsetDp,
                        iconSize = iconSize,
                        labelStyle = labelStyle
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 2.dp)
                    ) {
                        if (topInsetDp > 0.dp) Spacer(modifier = Modifier.height(topInsetDp))
                        CompactFolderPreviewGrid(
                            folder = folder,
                            appMap = appMap,
                            iconProvider = iconProvider,
                            iconCacheVersion = iconCacheVersion,
                            iconShape = iconShape,
                            iconSize = iconSize,
                            isDropTargetHighlighted = false
                        )
                        Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
                        Text(
                            text = folder.name,
                            style = labelStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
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

@Composable
private fun DragPreviewIconColumn(
    packageName: String,
    label: String,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    showLabel: Boolean,
    iconSize: Dp,
    topInset: Dp,
    labelStyle: androidx.compose.ui.text.TextStyle,
    bitmapOverride: ImageBitmap? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showLabel) Arrangement.Top else Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 2.dp)
    ) {
        if (showLabel && topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        AppIconImage(
            packageName = packageName,
            label = label,
            iconProvider = iconProvider,
            size = iconSize,
            iconShape = iconShape,
            iconCacheVersion = iconCacheVersion,
            bitmapOverride = bitmapOverride
        )
        if (showLabel) {
            Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HOME_LABEL_HEIGHT)
            ) {
                Text(
                    text = label,
                    style = labelStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DragPreviewLargeFolder(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    cellWidth: Dp,
    cellHeight: Dp,
    topInset: Dp,
    iconSize: Dp,
    labelStyle: androidx.compose.ui.text.TextStyle
) {
    val horizontalInset = ((cellWidth - iconSize) / 2f).coerceIn(4.dp, 12.dp)
    val cardHeight = (cellHeight + iconSize).coerceAtLeast(116.dp)
    val miniSize = ((cardHeight - 36.dp) / 3f).coerceIn(28.dp, 40.dp)
    val shape = RoundedCornerShape(24.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = horizontalInset)
    ) {
        if (topInset > 0.dp) Spacer(modifier = Modifier.height(topInset))
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight)
                .clip(shape)
                .background(FolderGlassSurface)
                .border(1.dp, FolderGlassBorder, shape)
                .padding(10.dp)
        ) {
            for (r in 0 until 3) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    for (c in 0 until 3) {
                        val pkg = folder.appPackages.getOrNull(r * 3 + c)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        ) {
                            if (pkg != null) {
                                AppIconImage(
                                    packageName = pkg,
                                    label = appMap[pkg]?.label ?: pkg,
                                    iconProvider = iconProvider,
                                    size = miniSize,
                                    iconShape = iconShape,
                                    iconCacheVersion = iconCacheVersion
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
        Text(
            text = folder.name,
            style = labelStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Zero-allocation, draw-phase-only Page Indicator Dots:
 * Reads pager position strictly inside Canvas.onDraw with ZERO heap allocations (no FloatArrays)
 * and ZERO Compose recompositions at 60/120Hz during swipes!
 */
@Composable
internal fun PageIndicatorDots(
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
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        ) {
            val dotHeight = 6.dp.toPx()
            val activeWidth = 18.dp.toPx()
            val extraWidth = activeWidth - dotHeight
            val gap = 7.dp.toPx()
            val radius = dotHeight * 0.5f
            val cornerRadius = CornerRadius(radius, radius)
            val pagePos = pagePositionProvider().coerceIn(0f, (safeCount - 1).toFloat())

            var totalWidth = 0f
            for (i in 0 until safeCount) {
                val w = (1f - (pagePos - i).absoluteValue).coerceIn(0f, 1f)
                totalWidth += dotHeight + extraWidth * w
                if (i < safeCount - 1) totalWidth += gap
            }

            var curX = (size.width - totalWidth) * 0.5f
            val topY = (size.height - dotHeight) * 0.5f
            for (i in 0 until safeCount) {
                val w = (1f - (pagePos - i).absoluteValue).coerceIn(0f, 1f)
                val pillW = dotHeight + extraWidth * w
                drawRoundRect(
                    color = lerp(inactiveDotColor, activeDotColor, w),
                    topLeft = Offset(curX, topY),
                    size = Size(pillW, dotHeight),
                    cornerRadius = cornerRadius
                )
                curX += pillW + gap
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PersistentDockBar(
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
    modifier: Modifier = Modifier,
    iconSize: Dp = HOME_ICON_SIZE
) {
    val density = LocalDensity.current
    val sharedDragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }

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
                    .height(iconSize)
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
            for (slotIndex in 0 until MAX_DOCK_APPS) {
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
                                .size(iconSize + 10.dp)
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
                            iconSize = iconSize,
                            dragCallbacks = dragCallbacks,
                            onClick = { onLaunchApp(app.packageName, slotIndex) },
                            onPreLongPressHint = { onPreLongPressApp(app.packageName) },
                            onLongClick = { bounds -> onLongPressApp(app.packageName, bounds) },
                            modifier = if (isBeingDraggedFromDock) Modifier.graphicsLayer { alpha = 0.18f } else Modifier,
                            dragThresholdPxOverride = sharedDragThresholdPx
                        )
                    } else {
                        Spacer(
                            modifier = Modifier
                                .size(iconSize)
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

/**
 * Compact One UI / Realme UI style Multi-Select Batch Action Bar.
 * Replaces the Dock bar ONLY while Multi-Select Mode is active (zero idle overhead when inactive).
 */
@Composable
internal fun MultiSelectActionBar(
    selectedCount: Int,
    canCreateFolder: Boolean,
    canRemoveFromHome: Boolean,
    onMoveToPage: () -> Unit,
    onCreateFolder: () -> Unit,
    onRemoveFromHome: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val barSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f)
    val barBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val barShape = RoundedCornerShape(24.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(barSurface)
            .border(1.dp, barBorder, barShape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("multi_select_action_bar")
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (selectedCount == 0) "Tap items" else "$selectedCount selected",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Swipe pages to add more",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = TextPrimary.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (selectedCount > 0) {
            MultiSelectPillAction(
                icon = AeroIcons.DriveFileMove,
                label = "Move",
                tint = accent,
                testTag = "multi_select_move_page",
                onClick = onMoveToPage
            )
            if (canCreateFolder) {
                MultiSelectPillAction(
                    icon = AeroIcons.CreateNewFolder,
                    label = "Folder",
                    tint = TextPrimary,
                    testTag = "multi_select_create_folder",
                    onClick = onCreateFolder
                )
            }
            if (canRemoveFromHome) {
                MultiSelectPillAction(
                    icon = Icons.Default.Delete,
                    label = "Remove",
                    tint = Color(0xFFFF6B6B),
                    testTag = "multi_select_remove",
                    onClick = onRemoveFromHome
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(accent)
                .clickable(onClick = onDone)
                .padding(horizontal = 13.dp, vertical = 8.dp)
                .testTag("multi_select_done")
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Exit selection",
                tint = onAccent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Done",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = onAccent
            )
        }
    }
}

@Composable
private fun MultiSelectPillAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
            color = tint,
            maxLines = 1
        )
    }
}

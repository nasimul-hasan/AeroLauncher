package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.ui.AeroIcons
import com.example.ui.TileCoordsHolder
import com.example.ui.detectLauncherTileGestures
import com.example.ui.theme.FolderGlassBorder
import com.example.ui.theme.FolderGlassSurface
import com.example.ui.theme.LabelShadowColor
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

val HOME_ICON_SIZE = 54.dp
val HOME_ICON_CORNER = 14.dp
val HOME_LABEL_GAP = 4.dp
val HOME_LABEL_HEIGHT = 15.dp
val HOME_TILE_VISUAL_HEIGHT = HOME_ICON_SIZE + HOME_LABEL_GAP + HOME_LABEL_HEIGHT
private val DRAG_START_THRESHOLD = 12.dp

// Hoisted static shapes & shadow to avoid per-item heap allocations during HorizontalPager swipes
private val HOME_ICON_SHAPE = RoundedCornerShape(HOME_ICON_CORNER)
private val MERGE_RING_SHAPE = RoundedCornerShape(HOME_ICON_CORNER + 4.dp)
private val COMPACT_MINI_SHAPE = RoundedCornerShape(3.5.dp)
private val OVERFLOW_SUB_SHAPE = RoundedCornerShape(4.dp)
private val LARGE_FOLDER_SHAPE = RoundedCornerShape(24.dp)
private val LARGE_FOLDER_SLOT_SHAPE = RoundedCornerShape(10.dp)
private val WALLPAPER_SHADOW = Shadow(
    color = LabelShadowColor,
    offset = Offset(0f, 1.5f),
    blurRadius = 1.5f
)

@Immutable
data class TileDragCallbacks(
    val onPressHoldChange: (Boolean) -> Unit = {},
    val onDragStart: (pointerId: PointerId, fingerRootPos: Offset, grabOffsetInTile: Offset, tileBounds: Rect) -> Unit,
    val onDragMove: (fingerRootPos: Offset) -> Unit = {},
    val onDragEnd: () -> Unit = {},
    val onDragCancel: () -> Unit = {},
    val isRootTrackingDrag: () -> Boolean = { true }
)

@Composable
fun wallpaperTextStyle(base: TextStyle): TextStyle {
    return remember(base) {
        base.copy(
            color = TextPrimary,
            shadow = WALLPAPER_SHADOW
        )
    }
}

@Composable
private fun rememberHomeLabelTextStyle(): TextStyle {
    val base = MaterialTheme.typography.labelSmall
    return remember(base) {
        base.copy(
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = TextPrimary,
            shadow = WALLPAPER_SHADOW
        )
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    label: String,
    iconProvider: (String) -> ImageBitmap?,
    size: Dp,
    cornerRadius: Dp = HOME_ICON_CORNER,
    iconCacheVersion: Int = 0,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(packageName, iconCacheVersion) { iconProvider(packageName) }
    val shape = when (cornerRadius) {
        HOME_ICON_CORNER -> HOME_ICON_SHAPE
        3.5.dp -> COMPACT_MINI_SHAPE
        4.dp -> OVERFLOW_SUB_SHAPE
        10.dp -> LARGE_FOLDER_SLOT_SHAPE
        else -> remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = label,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Low,
            modifier = modifier
                .size(size)
                .clip(shape)
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(ObsidianCard)
        ) {
            Icon(
                imageVector = AeroIcons.Android,
                contentDescription = label,
                tint = TextPrimary.copy(alpha = 0.85f),
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIconTile(
    app: AppEntry,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    showLabel: Boolean = true,
    iconSize: Dp = HOME_ICON_SIZE,
    topInset: Dp = 0.dp,
    showFolderMergeRing: Boolean = false,
    isMergeRingReady: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    val coordsHolder = remember { TileCoordsHolder() }

    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentDragCallbacks by rememberUpdatedState(dragCallbacks)

    var pointerPressed by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val clickablePressed by interactionSource.collectIsPressedAsState()
    val isPressed = pointerPressed || clickablePressed
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 550f),
        label = "app_press_scale"
    )

    val gestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(app.packageName) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { coordsHolder.coords },
                    onTap = { currentOnClick() },
                    onPressedChange = { pointerPressed = it },
                    onPressHoldChange = { held ->
                        currentDragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnLongClick()
                    },
                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                        currentDragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabOffset, bounds)
                    },
                    onDragMove = { fingerPos ->
                        currentDragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        currentDragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        currentDragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        currentDragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongClick()
            }
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showLabel) Arrangement.Top else Arrangement.Center,
        modifier = modifier
            .graphicsLayer {
                val s = pressScaleState.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .clip(HOME_ICON_SHAPE)
            .then(gestureModifier)
            .padding(horizontal = 2.dp)
            .testTag("app_tile_${app.packageName}")
    ) {
        if (showLabel && topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        Box(contentAlignment = Alignment.Center) {
            if (showFolderMergeRing) {
                Box(
                    modifier = Modifier
                        .size(iconSize + 10.dp)
                        .clip(MERGE_RING_SHAPE)
                        .background(
                            if (isMergeRingReady) FolderGlassSurface
                            else Color(0x45FFFFFF)
                        )
                        .border(
                            width = if (isMergeRingReady) 1.8.dp else 1.2.dp,
                            color = if (isMergeRingReady) SkyAccent else Color(0xAAFFFFFF),
                            shape = MERGE_RING_SHAPE
                        )
                )
            }
            AppIconImage(
                packageName = app.packageName,
                label = app.label,
                iconProvider = iconProvider,
                size = iconSize,
                cornerRadius = HOME_ICON_CORNER,
                iconCacheVersion = iconCacheVersion
            )
        }
        if (showLabel) {
            Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HOME_LABEL_HEIGHT)
            ) {
                Text(
                    text = app.label,
                    style = rememberHomeLabelTextStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactFolderTile(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    topInset: Dp = 0.dp,
    isDropTargetHighlighted: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onOpenFolder: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    val coordsHolder = remember { TileCoordsHolder() }

    val currentOnOpen by rememberUpdatedState(onOpenFolder)
    val currentOnLongClick by rememberUpdatedState(onLongClick)
    val currentDragCallbacks by rememberUpdatedState(dragCallbacks)

    var pointerPressed by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val clickablePressed by interactionSource.collectIsPressedAsState()
    val isPressed = pointerPressed || clickablePressed
    val pressScaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 550f),
        label = "compact_folder_press_scale"
    )

    val gestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(folder.id) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { coordsHolder.coords },
                    onTap = { currentOnOpen() },
                    onPressedChange = { pointerPressed = it },
                    onPressHoldChange = { held ->
                        currentDragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnLongClick()
                    },
                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                        currentDragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabOffset, bounds)
                    },
                    onDragMove = { fingerPos ->
                        currentDragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        currentDragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        currentDragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        currentDragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onOpenFolder,
            onLongClick = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onLongClick()
            }
        )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .graphicsLayer {
                val s = pressScaleState.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .clip(HOME_ICON_SHAPE)
            .then(gestureModifier)
            .padding(horizontal = 2.dp)
            .testTag("compact_folder_${folder.id}")
    ) {
        if (topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        Box(
            modifier = Modifier
                .size(HOME_ICON_SIZE)
                .clip(HOME_ICON_SHAPE)
                .background(FolderGlassSurface)
                .then(
                    if (isDropTargetHighlighted) {
                        Modifier.border(1.8.dp, SkyAccent, HOME_ICON_SHAPE)
                    } else {
                        Modifier
                    }
                )
                .padding(5.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.5.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                for (r in 0 until 3) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        for (c in 0 until 3) {
                            val idx = r * 3 + c
                            val pkg = folder.appPackages.getOrNull(idx)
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
                                        size = 13.dp,
                                        cornerRadius = 3.5.dp,
                                        iconCacheVersion = iconCacheVersion
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(HOME_LABEL_HEIGHT)
        ) {
            Text(
                text = folder.name,
                style = rememberHomeLabelTextStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Realme UI / ColorOS 2x2 Large Folder Card (Exact Pixel Alignment & Single Gesture Detector):
 * - Top edge aligns flush with Row N icons; bottom edge aligns flush with Row N+1 icons;
 *   left/right edges align flush with Column C and Column C+1 icons.
 * - Uses a SINGLE pointerInput gesture detector on the card (zero nested child pointerInput conflicts!)
 *   that resolves 3x3 slot hit-testing on tap while handling long-press + drag smoothly.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LargeFolderCard(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    cellWidth: Dp,
    cellHeight: Dp,
    topInset: Dp,
    isDropTargetHighlighted: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onLaunchApp: (String) -> Unit,
    onOpenFolder: () -> Unit,
    onLongClickFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    val cardPaddingPx = remember(density) { with(density) { 10.dp.toPx() } }
    val cardHolder = remember { TileCoordsHolder() }
    val boxHolder = remember { TileCoordsHolder() }

    val currentFolder by rememberUpdatedState(folder)
    val currentOnOpenFolder by rememberUpdatedState(onOpenFolder)
    val currentOnLongClickFolder by rememberUpdatedState(onLongClickFolder)
    val currentOnLaunchApp by rememberUpdatedState(onLaunchApp)
    val currentDragCallbacks by rememberUpdatedState(dragCallbacks)

    var isCardPressed by remember { mutableStateOf(false) }
    val pressScaleState = animateFloatAsState(
        targetValue = if (isCardPressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 550f),
        label = "large_folder_press_scale"
    )

    val hasOverflow = folder.appPackages.size > 9

    val horizontalInset = ((cellWidth - HOME_ICON_SIZE) / 2f).coerceIn(4.dp, 12.dp)
    val maxAllowedCardHeight = (cellHeight * 2 - topInset - HOME_LABEL_GAP - HOME_LABEL_HEIGHT)
        .coerceAtLeast(110.dp)
    val alignedCardHeight = (cellHeight + HOME_ICON_SIZE).coerceAtMost(maxAllowedCardHeight)

    // Mathematical 3x3 slot sizing: eliminates ALL 13 nested BoxWithConstraints SubcomposeLayouts!
    val cardWidth = (cellWidth * 2 - horizontalInset * 2).coerceAtLeast(100.dp)
    val slotIconSize = min(
        (cardWidth - 32.dp) / 3f,
        (alignedCardHeight - 32.dp) / 3f
    ).coerceAtLeast(20.dp)
    val slotCorner = (slotIconSize * 0.24f).coerceIn(8.dp, 12.dp)
    val slotShape = remember(slotCorner) { RoundedCornerShape(slotCorner) }
    val overflowSubSize = ((slotIconSize - 8.dp) / 2f).coerceAtLeast(8.dp)

    fun handleCardTap(localPos: Offset) {
        val boxCoords = boxHolder.coords
        val boxW = boxCoords?.size?.width?.toFloat() ?: 0f
        val boxH = boxCoords?.size?.height?.toFloat() ?: 0f
        val activeFolder = currentFolder
        val overflow = activeFolder.appPackages.size > 9

        if (boxW > cardPaddingPx * 2f && boxH > cardPaddingPx * 2f) {
            val innerX = localPos.x - cardPaddingPx
            val innerY = localPos.y - cardPaddingPx
            val innerW = boxW - cardPaddingPx * 2f
            val innerH = boxH - cardPaddingPx * 2f
            if (innerX in 0f..innerW && innerY in 0f..innerH) {
                val c = ((innerX / innerW) * 3f).toInt().coerceIn(0, 2)
                val r = ((innerY / innerH) * 3f).toInt().coerceIn(0, 2)
                val idx = r * 3 + c
                when {
                    idx == 8 && overflow -> currentOnOpenFolder()
                    idx in 0 until activeFolder.appPackages.size -> {
                        currentOnLaunchApp(activeFolder.appPackages[idx])
                    }
                    else -> currentOnOpenFolder()
                }
                return
            }
        }
        currentOnOpenFolder()
    }

    val cardGestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { boxHolder.coords = it }
            .pointerInput(folder.id) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { boxHolder.coords ?: cardHolder.coords },
                    onTap = { localPos -> handleCardTap(localPos) },
                    onPressedChange = { isCardPressed = it },
                    onPressHoldChange = { held ->
                        currentDragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnLongClickFolder()
                    },
                    onDragStart = { pointerId, fingerPos, _, fallbackBounds ->
                        val c = cardHolder.coords
                        val cardBounds = if (c != null && c.isAttached) {
                            c.boundsInRoot()
                        } else {
                            fallbackBounds
                        }
                        val grabInCard = Offset(
                            x = (fingerPos.x - cardBounds.left).coerceIn(0f, cardBounds.width.coerceAtLeast(1f)),
                            y = (fingerPos.y - cardBounds.top).coerceIn(0f, cardBounds.height.coerceAtLeast(1f))
                        )
                        currentDragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabInCard, cardBounds)
                    },
                    onDragMove = { fingerPos ->
                        currentDragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        currentDragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        currentDragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        currentDragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier
            .onPlaced { boxHolder.coords = it }
            .pointerInput(folder.id, "locked") {
                detectLauncherTileGestures(
                    dragThresholdPx = Float.MAX_VALUE,
                    getLayoutCoords = { boxHolder.coords },
                    onTap = { localPos -> handleCardTap(localPos) },
                    onPressedChange = { isCardPressed = it },
                    onLongPressMenu = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnLongClickFolder()
                    },
                    onDragStart = { _, _, _, _ -> },
                    onDragMove = {},
                    onDragEnd = {},
                    onDragCancel = {}
                )
            }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .onPlaced { cardHolder.coords = it }
            .graphicsLayer {
                val s = pressScaleState.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .padding(horizontal = horizontalInset)
            .testTag("large_folder_${folder.id}")
    ) {
        if (topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(alignedCardHeight)
                .clip(LARGE_FOLDER_SHAPE)
                .background(FolderGlassSurface)
                .then(
                    if (isDropTargetHighlighted) {
                        Modifier.border(1.8.dp, SkyAccent, LARGE_FOLDER_SHAPE)
                    } else {
                        Modifier
                    }
                )
                .then(cardGestureModifier)
                .padding(10.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                for (r in 0 until 3) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        for (c in 0 until 3) {
                            val idx = r * 3 + c
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                            ) {
                                when {
                                    idx == 8 && hasOverflow -> {
                                        val overflowApps = folder.appPackages.drop(8).take(4)
                                        Box(
                                            modifier = Modifier
                                                .size(slotIconSize)
                                                .clip(slotShape)
                                                .background(Color(0x2EFFFFFF))
                                                .padding(3.dp)
                                                .testTag("large_folder_more_${folder.id}")
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                for (mr in 0 until 2) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .fillMaxWidth()
                                                    ) {
                                                        for (mc in 0 until 2) {
                                                            val subPkg = overflowApps.getOrNull(mr * 2 + mc)
                                                            Box(
                                                                contentAlignment = Alignment.Center,
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .fillMaxSize()
                                                            ) {
                                                                if (subPkg != null) {
                                                                    AppIconImage(
                                                                        packageName = subPkg,
                                                                        label = appMap[subPkg]?.label ?: subPkg,
                                                                        iconProvider = iconProvider,
                                                                        size = overflowSubSize,
                                                                        cornerRadius = 4.dp,
                                                                        iconCacheVersion = iconCacheVersion
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    idx < folder.appPackages.size -> {
                                        val pkg = folder.appPackages[idx]
                                        val appLabel = appMap[pkg]?.label ?: pkg
                                        AppIconImage(
                                            packageName = pkg,
                                            label = appLabel,
                                            iconProvider = iconProvider,
                                            size = slotIconSize,
                                            cornerRadius = slotCorner,
                                            iconCacheVersion = iconCacheVersion,
                                            modifier = Modifier.testTag("large_folder_app_${folder.id}_$idx")
                                        )
                                    }

                                    else -> {
                                        Spacer(modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(HOME_LABEL_GAP))
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(HOME_LABEL_HEIGHT)
                .combinedClickable(
                    interactionSource = null,
                    indication = null,
                    onClick = { currentOnOpenFolder() },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        currentOnLongClickFolder()
                    }
                )
        ) {
            Text(
                text = folder.name,
                style = rememberHomeLabelTextStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ClockDateHeader(
    onCreateFolderClick: () -> Unit,
    onOpenSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            nowMillis = now
            // Sleep until the exact next minute boundary for 0% background CPU usage
            val sleepMs = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(sleepMs)
        }
    }

    val timeFormat = remember { SimpleDateFormat("h:mm", Locale.getDefault()) }
    val amPmFormat = remember { SimpleDateFormat("a", Locale.getDefault()) }
    val dateFormat = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()) }
    val date = remember(nowMillis / 60_000L) { Date(nowMillis) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("clock_date_header")
    ) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = timeFormat.format(date),
                    style = wallpaperTextStyle(
                        MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 42.sp
                        )
                    )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = amPmFormat.format(date).uppercase(Locale.getDefault()),
                    style = wallpaperTextStyle(
                        MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    ),
                    modifier = Modifier.padding(bottom = 7.dp)
                )
            }
            Text(
                text = dateFormat.format(date),
                style = wallpaperTextStyle(
                    MaterialTheme.typography.titleSmall.copy(
                        color = TextPrimary.copy(alpha = 0.92f)
                    )
                )
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCreateFolderClick,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x5522262E))
                    .border(0.8.dp, FolderGlassBorder, CircleShape)
                    .testTag("header_new_folder_button")
            ) {
                Icon(
                    imageVector = AeroIcons.CreateNewFolder,
                    contentDescription = "New Folder",
                    tint = TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
            IconButton(
                onClick = onOpenSettingsClick,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x5522262E))
                    .border(0.8.dp, FolderGlassBorder, CircleShape)
                    .testTag("header_settings_button")
            ) {
                Icon(
                    imageVector = AeroIcons.Tune,
                    contentDescription = "Launcher Settings",
                    tint = TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

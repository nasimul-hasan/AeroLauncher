package com.example.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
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
import com.example.data.IconShape
import com.example.data.NotificationBadgeMode
import com.example.ui.AeroIcons
import com.example.ui.TileCoordsHolder
import com.example.ui.detectLauncherTileGestures
import com.example.ui.theme.FolderGlassBorder
import com.example.ui.theme.FolderGlassSurface
import com.example.ui.theme.IconShapeGeometry.toComposeShape
import com.example.ui.theme.ObsidianCard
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
internal val DRAG_START_THRESHOLD = 5.dp

// Hoisted static shapes & shadow to avoid per-item heap allocations during HorizontalPager swipes
private val HOME_ICON_SHAPE = RoundedCornerShape(HOME_ICON_CORNER)
private val MERGE_RING_SHAPE = RoundedCornerShape(HOME_ICON_CORNER + 4.dp)
private val LARGE_FOLDER_SHAPE = RoundedCornerShape(24.dp)
private val BADGE_PILL_SHAPE = RoundedCornerShape(999.dp)
private val BADGE_DOT_COLOR = Color(0xFFFF453A)
/**
 * Wallpaper-aware contrast signal populated by `WallpaperManager.OnColorsChangedListener` (<1 KB RAM).
 * When true (bright/white wallpaper), desktop text, shadows, and indicators automatically switch to
 * crisp dark ink with a soft white halo — matching Pixel Launcher, One UI, and Lawnchair.
 */
val LocalWallpaperIsLight = compositionLocalOf { false }

private val STATIC_INT_ZERO: State<Int> = object : State<Int> {
    override val value: Int = 0
}

/**
 * Isolated icon-load tick read ONLY inside [AppIconImage] when a tile's bitmap is still null
 * (awaiting off-thread decode). Already-cached icons on Home, Dock, and Drawer never read this
 * state, preventing global recomposition storms during App Drawer scrolling or background warmup.
 */
val LocalIconLoadTick = staticCompositionLocalOf<State<Int>> { STATIC_INT_ZERO }

private class IconBitmapHolder(var bitmap: ImageBitmap?)

private val LIGHT_WALLPAPER_INK = Color(0xFF14161A)

private val STATIC_SCALE_ONE: State<Float> = object : State<Float> {
    override val value: Float = 1f
}

/**
 * Zero-idle-RAM + Zero-idle-RenderNode tactile press-down bounce (`1.0f -> 0.93f -> 1.0f`):
 * At rest, returns [STATIC_SCALE_ONE] so the tile skips `Modifier.graphicsLayer` completely
 * (zero Animatable, zero LaunchedEffect, zero native GPU RenderNode!).
 */
@Composable
private fun rememberZeroIdlePressScale(pressed: Boolean): State<Float> {
    var active by remember { mutableStateOf(false) }
    if (pressed && !active) {
        active = true
    }
    if (!active) return STATIC_SCALE_ONE
    val anim = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        anim.animateTo(
            targetValue = if (pressed) 0.93f else 1f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 550f)
        )
        if (!pressed) {
            active = false
        }
    }
    return anim.asState()
}

private fun Modifier.pressScaleLayerIfActive(scaleState: State<Float>): Modifier =
    if (scaleState === STATIC_SCALE_ONE) {
        this
    } else {
        this.graphicsLayer {
            val s = scaleState.value
            if (s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
    }

/**
 * Isolates [rememberZeroIdlePressScale] inside a tiny leaf scope so toggling `pointerPressed`
 * never recomposes the outer tile Column, gesture modifiers, or label Text.
 */
@Composable
private fun PressScaleBox(
    pressedProvider: () -> Boolean,
    contentAlignment: Alignment = Alignment.TopStart,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val pressScaleState = rememberZeroIdlePressScale(pressedProvider())
    Box(
        contentAlignment = contentAlignment,
        modifier = modifier.pressScaleLayerIfActive(pressScaleState),
        content = content
    )
}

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
    val lightWallpaper = LocalWallpaperIsLight.current
    return remember(base, lightWallpaper) {
        base.copy(
            color = if (lightWallpaper) LIGHT_WALLPAPER_INK else TextPrimary,
            shadow = null
        )
    }
}

@Composable
internal fun rememberHomeLabelTextStyle(): TextStyle {
    val base = MaterialTheme.typography.labelSmall
    val lightWallpaper = LocalWallpaperIsLight.current
    return remember(base, lightWallpaper) {
        base.copy(
            fontSize = 11.sp,
            lineHeight = 13.sp,
            color = if (lightWallpaper) LIGHT_WALLPAPER_INK else TextPrimary,
            shadow = null
        )
    }
}

@Composable
fun NotificationBadgePill(
    count: Int,
    mode: NotificationBadgeMode,
    modifier: Modifier = Modifier
) {
    if (count <= 0) return
    val accentColor = MaterialTheme.colorScheme.primary
    if (mode == NotificationBadgeMode.DOT_ONLY) {
        Box(
            modifier = modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accentColor)
                .border(1.3.dp, Color(0xCC121417), CircleShape)
                .testTag("notification_badge_dot")
        )
    } else {
        val text = if (count > 99) "99+" else count.toString()
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .height(17.dp)
                .widthIn(min = 17.dp)
                .clip(BADGE_PILL_SHAPE)
                .background(BADGE_DOT_COLOR)
                .border(1.2.dp, Color(0xCC121417), BADGE_PILL_SHAPE)
                .padding(horizontal = 4.dp)
                .testTag("notification_badge_count")
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 9.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AppIconImage(
    packageName: String,
    label: String,
    iconProvider: (String) -> ImageBitmap?,
    size: Dp,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    cornerRadius: Dp = HOME_ICON_CORNER,
    iconCacheVersion: Int = 0,
    bitmapOverride: ImageBitmap? = null,
    modifier: Modifier = Modifier
) {
    val bitmap = if (bitmapOverride != null) {
        bitmapOverride
    } else {
        val holder = remember(packageName, iconCacheVersion) {
            IconBitmapHolder(iconProvider(packageName))
        }
        val current = holder.bitmap
        if (current != null) {
            current
        } else {
            val tick = LocalIconLoadTick.current.value
            val refreshed = remember(packageName, iconCacheVersion, tick) {
                iconProvider(packageName)
            }
            if (refreshed != null) {
                holder.bitmap = refreshed
            }
            refreshed
        }
    }
    if (bitmap != null) {
        // Bitmaps returned by AppRepository are already pre-masked off-thread to active IconShape,
        // so omitting Modifier.clip(shape) avoids 30 redundant Skia clip-path passes per page!
        val isOriginal = iconShape == IconShape.SYSTEM_DEFAULT
        Image(
            bitmap = bitmap,
            contentDescription = label,
            contentScale = if (isOriginal) ContentScale.Fit else ContentScale.Crop,
            filterQuality = FilterQuality.Low,
            modifier = modifier.size(size)
        )
    } else {
        val shape: Shape = iconShape.toComposeShape()
        Box(
            modifier = modifier
                .size(size)
                .background(ObsidianCard, shape)
        )
    }
}

private class AppTileCallbackRef {
    var onClick: () -> Unit = {}
    var onClickWithBounds: ((Rect?) -> Unit)? = null
    var onPreLongPressHint: (() -> Unit)? = null
    var onLongClick: (Rect?) -> Unit = {}
    var dragCallbacks: TileDragCallbacks? = null
}

private class PinnedTileCallbackRef {
    var onClick: () -> Unit = {}
    var onLongClick: (Rect?) -> Unit = {}
    var dragCallbacks: TileDragCallbacks? = null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIconTile(
    app: AppEntry,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    badgeCount: Int = 0,
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    showLabel: Boolean = true,
    iconSize: Dp = HOME_ICON_SIZE,
    topInset: Dp = 0.dp,
    showFolderMergeRing: Boolean = false,
    isMergeRingReady: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onClick: () -> Unit,
    onClickWithBounds: ((Rect?) -> Unit)? = null,
    onPreLongPressHint: (() -> Unit)? = null,
    onLongClick: (anchorBounds: Rect?) -> Unit,
    modifier: Modifier = Modifier,
    labelTextStyle: TextStyle? = null,
    dragThresholdPxOverride: Float? = null
) {
    val view = LocalView.current
    val dragThresholdPx = dragThresholdPxOverride ?: run {
        val density = LocalDensity.current
        remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    }
    val coordsHolder = remember { TileCoordsHolder() }

    // Single plain mutable ref replaces 5 separate rememberUpdatedState slots (~336 fewer state slots across 84 tiles)
    val callbacks = remember { AppTileCallbackRef() }
    callbacks.onClick = onClick
    callbacks.onClickWithBounds = onClickWithBounds
    callbacks.onPreLongPressHint = onPreLongPressHint
    callbacks.onLongClick = onLongClick
    callbacks.dragCallbacks = dragCallbacks

    // Zero-idle-coroutine press-bounce: read only inside leaf PressScaleBox so outer tile skips recomposition
    val pointerPressedState = remember { mutableStateOf(false) }

    val fireClick = {
        val cb = callbacks.onClickWithBounds
        if (cb != null) {
            val c = coordsHolder.coords
            cb(if (c != null && c.isAttached) c.boundsInRoot() else null)
        } else {
            callbacks.onClick()
        }
    }

    val gestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(app.packageName) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { coordsHolder.coords },
                    onTap = { fireClick() },
                    onPressedChange = { pointerPressedState.value = it },
                    onPreLongPressHint = { callbacks.onPreLongPressHint?.invoke() },
                    onPressHoldChange = { held ->
                        callbacks.dragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = { bounds ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callbacks.onLongClick(bounds)
                    },
                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                        callbacks.dragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabOffset, bounds)
                    },
                    onDragMove = { fingerPos ->
                        callbacks.dragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        callbacks.dragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        callbacks.dragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        callbacks.dragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = fireClick,
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val c = coordsHolder.coords
                    val bounds = if (c != null && c.isAttached) c.boundsInRoot() else null
                    callbacks.onLongClick(bounds)
                }
            )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showLabel) Arrangement.Top else Arrangement.Center,
        modifier = modifier
            .then(gestureModifier)
            .padding(horizontal = 2.dp)
            .testTag("app_tile_${app.packageName}")
    ) {
        if (showLabel && topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        PressScaleBox(
            pressedProvider = { pointerPressedState.value },
            contentAlignment = Alignment.Center
        ) {
            if (showFolderMergeRing) {
                val accent = MaterialTheme.colorScheme.primary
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
                            color = if (isMergeRingReady) accent else Color(0xAAFFFFFF),
                            shape = MERGE_RING_SHAPE
                        )
                )
            }
            AppIconImage(
                packageName = app.packageName,
                label = app.label,
                iconProvider = iconProvider,
                size = iconSize,
                iconShape = iconShape,
                iconCacheVersion = iconCacheVersion
            )
            if (badgeCount > 0) {
                NotificationBadgePill(
                    count = badgeCount,
                    mode = badgeMode,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                )
            }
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
                    style = labelTextStyle ?: rememberHomeLabelTextStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Ultra-lightweight App Drawer tile stripped of desktop drag/press-scale/density/theme-lookup
 * overhead so opening App Drawer and fast-flinging 100+ apps stays locked at 60fps.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrawerAppTile(
    app: AppEntry,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    badgeCount: Int = 0,
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    iconSize: Dp = 46.dp,
    labelTextStyle: TextStyle,
    hostView: android.view.View,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit,
    modifier: Modifier = Modifier
) {
    val coordsHolder = remember { TileCoordsHolder() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .onPlaced { coordsHolder.coords = it }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = {
                    val c = coordsHolder.coords
                    onLaunchApp(app.packageName, if (c != null && c.isAttached) c.boundsInRoot() else null)
                },
                onLongClick = {
                    hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val c = coordsHolder.coords
                    onLongPressApp(app, if (c != null && c.isAttached) c.boundsInRoot() else null)
                }
            )
            .padding(horizontal = 2.dp)
            .testTag("app_tile_${app.packageName}")
    ) {
        Box(contentAlignment = Alignment.Center) {
            AppIconImage(
                packageName = app.packageName,
                label = app.label,
                iconProvider = iconProvider,
                size = iconSize,
                iconShape = iconShape,
                iconCacheVersion = iconCacheVersion
            )
            if (badgeCount > 0) {
                NotificationBadgePill(
                    count = badgeCount,
                    mode = badgeMode,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                )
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
                text = app.label,
                style = labelTextStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 1x1 Home Grid Tile for pinned shortcuts (Browser Web Apps / PWAs, Gmail actions,
 * WhatsApp direct chats, or any ShortcutInfo pinned from Android apps).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PinnedShortcutTile(
    shortcut: DesktopItem.PinnedShortcut,
    shortcutIconProvider: (String, String) -> ImageBitmap?,
    appIconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    showLabel: Boolean = true,
    iconSize: Dp = HOME_ICON_SIZE,
    topInset: Dp = 0.dp,
    dragCallbacks: TileDragCallbacks? = null,
    onClick: () -> Unit,
    onLongClick: (anchorBounds: Rect?) -> Unit,
    modifier: Modifier = Modifier,
    labelTextStyle: TextStyle? = null,
    dragThresholdPxOverride: Float? = null
) {
    val view = LocalView.current
    val dragThresholdPx = dragThresholdPxOverride ?: run {
        val density = LocalDensity.current
        remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    }
    val coordsHolder = remember { TileCoordsHolder() }

    val callbacks = remember { PinnedTileCallbackRef() }
    callbacks.onClick = onClick
    callbacks.onLongClick = onLongClick
    callbacks.dragCallbacks = dragCallbacks

    val pointerPressedState = remember { mutableStateOf(false) }

    val gestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(shortcut.id) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { coordsHolder.coords },
                    onTap = { callbacks.onClick() },
                    onPressedChange = { pointerPressedState.value = it },
                    onPressHoldChange = { held ->
                        callbacks.dragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = { bounds ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callbacks.onLongClick(bounds)
                    },
                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                        callbacks.dragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabOffset, bounds)
                    },
                    onDragMove = { fingerPos ->
                        callbacks.dragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        callbacks.dragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        callbacks.dragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        callbacks.dragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = { callbacks.onClick() },
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val c = coordsHolder.coords
                    val bounds = if (c != null && c.isAttached) c.boundsInRoot() else null
                    callbacks.onLongClick(bounds)
                }
            )
    }

    val shortcutBmp = remember(shortcut.packageName, shortcut.shortcutId, iconCacheVersion) {
        shortcutIconProvider(shortcut.packageName, shortcut.shortcutId)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (showLabel) Arrangement.Top else Arrangement.Center,
        modifier = modifier
            .then(gestureModifier)
            .padding(horizontal = 2.dp)
            .testTag("pinned_shortcut_${shortcut.id}")
    ) {
        if (showLabel && topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        PressScaleBox(
            pressedProvider = { pointerPressedState.value },
            contentAlignment = Alignment.Center
        ) {
            AppIconImage(
                packageName = shortcut.packageName,
                label = shortcut.label,
                iconProvider = appIconProvider,
                size = iconSize,
                iconShape = iconShape,
                iconCacheVersion = iconCacheVersion,
                bitmapOverride = shortcutBmp
            )
            // Tiny parent-app badge on bottom-right when shortcut has its own distinct icon
            if (shortcutBmp != null) {
                val parentBmp = remember(shortcut.packageName, iconCacheVersion) {
                    appIconProvider(shortcut.packageName)
                }
                if (parentBmp != null) {
                    Image(
                        bitmap = parentBmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 2.dp, y = 2.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(1.2.dp, Color(0xDD14161A), CircleShape)
                    )
                }
            }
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
                    text = shortcut.label,
                    style = labelTextStyle ?: rememberHomeLabelTextStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private class CompactFolderCallbackRef {
    var onOpenFolder: () -> Unit = {}
    var onOpenFolderWithBounds: ((Rect?) -> Unit)? = null
    var onLongClick: (Rect?) -> Unit = {}
    var dragCallbacks: TileDragCallbacks? = null
}

private class LargeFolderCallbackRef {
    var folder: DesktopItem.FolderItem? = null
    var onOpenFolder: () -> Unit = {}
    var onOpenFolderWithBounds: ((Rect?) -> Unit)? = null
    var onLongClickFolder: (Rect?) -> Unit = {}
    var onLaunchApp: (String) -> Unit = {}
    var onLaunchAppWithBounds: ((String, Rect?) -> Unit)? = null
    var dragCallbacks: TileDragCallbacks? = null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactFolderTile(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    badgeCount: Int = 0,
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    iconSize: Dp = HOME_ICON_SIZE,
    topInset: Dp = 0.dp,
    isDropTargetHighlighted: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onOpenFolder: () -> Unit,
    onOpenFolderWithBounds: ((Rect?) -> Unit)? = null,
    onLongClick: (anchorBounds: Rect?) -> Unit,
    modifier: Modifier = Modifier,
    labelTextStyle: TextStyle? = null,
    dragThresholdPxOverride: Float? = null
) {
    val view = LocalView.current
    val dragThresholdPx = dragThresholdPxOverride ?: run {
        val density = LocalDensity.current
        remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    }
    val coordsHolder = remember { TileCoordsHolder() }

    val callbacks = remember { CompactFolderCallbackRef() }
    callbacks.onOpenFolder = onOpenFolder
    callbacks.onOpenFolderWithBounds = onOpenFolderWithBounds
    callbacks.onLongClick = onLongClick
    callbacks.dragCallbacks = dragCallbacks

    val pointerPressedState = remember { mutableStateOf(false) }

    val fireOpenFolder = {
        val cb = callbacks.onOpenFolderWithBounds
        if (cb != null) {
            val c = coordsHolder.coords
            cb(if (c != null && c.isAttached) c.boundsInRoot() else null)
        } else {
            callbacks.onOpenFolder()
        }
    }

    val gestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(folder.id) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { coordsHolder.coords },
                    onTap = { fireOpenFolder() },
                    onPressedChange = { pointerPressedState.value = it },
                    onPressHoldChange = { held ->
                        callbacks.dragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = { bounds ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callbacks.onLongClick(bounds)
                    },
                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                        callbacks.dragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabOffset, bounds)
                    },
                    onDragMove = { fingerPos ->
                        callbacks.dragCallbacks?.onDragMove?.invoke(fingerPos)
                    },
                    onDragEnd = {
                        callbacks.dragCallbacks?.onDragEnd?.invoke()
                    },
                    onDragCancel = {
                        callbacks.dragCallbacks?.onDragCancel?.invoke()
                    },
                    isRootTrackingDrag = {
                        callbacks.dragCallbacks?.isRootTrackingDrag?.invoke() == true
                    }
                )
            }
    } else {
        Modifier
            .onPlaced { coordsHolder.coords = it }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = fireOpenFolder,
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val c = coordsHolder.coords
                    val bounds = if (c != null && c.isAttached) c.boundsInRoot() else null
                    callbacks.onLongClick(bounds)
                }
            )
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
        modifier = modifier
            .then(gestureModifier)
            .padding(horizontal = 2.dp)
            .testTag("compact_folder_${folder.id}")
    ) {
        if (topInset > 0.dp) {
            Spacer(modifier = Modifier.height(topInset))
        }
        PressScaleBox(pressedProvider = { pointerPressedState.value }) {
            CompactFolderPreviewGrid(
                folder = folder,
                appMap = appMap,
                iconProvider = iconProvider,
                iconCacheVersion = iconCacheVersion,
                iconShape = iconShape,
                iconSize = iconSize,
                isDropTargetHighlighted = isDropTargetHighlighted
            )
            if (badgeCount > 0) {
                NotificationBadgePill(
                    count = badgeCount,
                    mode = badgeMode,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                )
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
                style = labelTextStyle ?: rememberHomeLabelTextStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun CompactFolderPreviewGrid(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    iconSize: Dp,
    isDropTargetHighlighted: Boolean
) {
    val folderContainerShape = iconShape.toComposeShape()
    val miniIconSize = ((iconSize - 15.dp) / 3f).coerceIn(10.dp, 16.dp)
    Box(
        modifier = Modifier
            .size(iconSize)
            .clip(folderContainerShape)
            .background(FolderGlassSurface)
            .then(
                if (isDropTargetHighlighted) {
                    Modifier.border(1.8.dp, MaterialTheme.colorScheme.primary, folderContainerShape)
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
                                    size = miniIconSize,
                                    iconShape = iconShape,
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

private fun resolveLargeFolderSlotTap(
    localPos: Offset,
    boxHolder: TileCoordsHolder,
    cardHolder: TileCoordsHolder,
    callbacks: LargeFolderCallbackRef,
    cardPaddingPx: Float
) {
    fun fireOpenFolder() {
        val cb = callbacks.onOpenFolderWithBounds
        if (cb != null) {
            val c = boxHolder.coords ?: cardHolder.coords
            cb(if (c != null && c.isAttached) c.boundsInRoot() else null)
        } else {
            callbacks.onOpenFolder()
        }
    }

    val boxCoords = boxHolder.coords
    val boxW = boxCoords?.size?.width?.toFloat() ?: 0f
    val boxH = boxCoords?.size?.height?.toFloat() ?: 0f
    val activeFolder = callbacks.folder ?: return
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
                idx == 8 && overflow -> fireOpenFolder()
                idx in 0 until activeFolder.appPackages.size -> {
                    val pkg = activeFolder.appPackages[idx]
                    val launchWithBounds = callbacks.onLaunchAppWithBounds
                    if (launchWithBounds != null && boxCoords != null && boxCoords.isAttached) {
                        val b = boxCoords.boundsInRoot()
                        val slotW = innerW / 3f
                        val slotH = innerH / 3f
                        val slotLeft = b.left + cardPaddingPx + c * slotW
                        val slotTop = b.top + cardPaddingPx + r * slotH
                        launchWithBounds(
                            pkg,
                            Rect(slotLeft, slotTop, slotLeft + slotW, slotTop + slotH)
                        )
                    } else {
                        callbacks.onLaunchApp(pkg)
                    }
                }
                else -> fireOpenFolder()
            }
            return
        }
    }
    fireOpenFolder()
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
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    badgeCount: Int = 0,
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    cellWidth: Dp,
    cellHeight: Dp,
    topInset: Dp,
    iconSize: Dp = HOME_ICON_SIZE,
    isDropTargetHighlighted: Boolean = false,
    dragCallbacks: TileDragCallbacks? = null,
    onLaunchApp: (String) -> Unit,
    onLaunchAppWithBounds: ((String, Rect?) -> Unit)? = null,
    onOpenFolder: () -> Unit,
    onOpenFolderWithBounds: ((Rect?) -> Unit)? = null,
    onLongClickFolder: (anchorBounds: Rect?) -> Unit,
    modifier: Modifier = Modifier,
    labelTextStyle: TextStyle? = null,
    dragThresholdPxOverride: Float? = null
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val dragThresholdPx = dragThresholdPxOverride ?: remember(density) { with(density) { DRAG_START_THRESHOLD.toPx() } }
    val cardPaddingPx = remember(density) { with(density) { 10.dp.toPx() } }
    val cardHolder = remember { TileCoordsHolder() }
    val boxHolder = remember { TileCoordsHolder() }

    val callbacks = remember { LargeFolderCallbackRef() }
    callbacks.folder = folder
    callbacks.onOpenFolder = onOpenFolder
    callbacks.onOpenFolderWithBounds = onOpenFolderWithBounds
    callbacks.onLongClickFolder = onLongClickFolder
    callbacks.onLaunchApp = onLaunchApp
    callbacks.onLaunchAppWithBounds = onLaunchAppWithBounds
    callbacks.dragCallbacks = dragCallbacks

    val cardPressedState = remember { mutableStateOf(false) }

    val horizontalInset = ((cellWidth - iconSize) / 2f).coerceIn(4.dp, 12.dp)
    val maxAllowedCardHeight = (cellHeight * 2 - topInset - HOME_LABEL_GAP - HOME_LABEL_HEIGHT)
        .coerceAtLeast(100.dp)
    val alignedCardHeight = (cellHeight + iconSize).coerceAtMost(maxAllowedCardHeight)
    val cardWidth = (cellWidth * 2 - horizontalInset * 2).coerceAtLeast(100.dp)
    val slotIconSize = min(
        (cardWidth - 32.dp) / 3f,
        (alignedCardHeight - 32.dp) / 3f
    ).coerceAtLeast(20.dp)

    val cardGestureModifier = if (dragCallbacks != null) {
        Modifier
            .onPlaced { boxHolder.coords = it }
            .pointerInput(folder.id) {
                detectLauncherTileGestures(
                    dragThresholdPx = dragThresholdPx,
                    getLayoutCoords = { boxHolder.coords ?: cardHolder.coords },
                    onTap = { localPos ->
                        resolveLargeFolderSlotTap(localPos, boxHolder, cardHolder, callbacks, cardPaddingPx)
                    },
                    onPressedChange = { cardPressedState.value = it },
                    onPressHoldChange = { held ->
                        callbacks.dragCallbacks?.onPressHoldChange?.invoke(held)
                    },
                    onLongPressMenu = { bounds ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callbacks.onLongClickFolder(bounds)
                    },
                    onDragStart = { pointerId, fingerPos, _, fallbackBounds ->
                        val c = cardHolder.coords
                        val cardBounds = if (c != null && c.isAttached) c.boundsInRoot() else fallbackBounds
                        val grabInCard = Offset(
                            x = (fingerPos.x - cardBounds.left).coerceIn(0f, cardBounds.width.coerceAtLeast(1f)),
                            y = (fingerPos.y - cardBounds.top).coerceIn(0f, cardBounds.height.coerceAtLeast(1f))
                        )
                        callbacks.dragCallbacks?.onDragStart?.invoke(pointerId, fingerPos, grabInCard, cardBounds)
                    },
                    onDragMove = { fingerPos -> callbacks.dragCallbacks?.onDragMove?.invoke(fingerPos) },
                    onDragEnd = { callbacks.dragCallbacks?.onDragEnd?.invoke() },
                    onDragCancel = { callbacks.dragCallbacks?.onDragCancel?.invoke() },
                    isRootTrackingDrag = { callbacks.dragCallbacks?.isRootTrackingDrag?.invoke() == true }
                )
            }
    } else {
        Modifier
            .onPlaced { boxHolder.coords = it }
            .pointerInput(folder.id, "locked") {
                detectLauncherTileGestures(
                    dragThresholdPx = Float.MAX_VALUE,
                    getLayoutCoords = { boxHolder.coords },
                    onTap = { localPos ->
                        resolveLargeFolderSlotTap(localPos, boxHolder, cardHolder, callbacks, cardPaddingPx)
                    },
                    onPressedChange = { cardPressedState.value = it },
                    onLongPressMenu = { bounds ->
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        callbacks.onLongClickFolder(bounds)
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
                .then(cardGestureModifier)
        ) {
            PressScaleBox(
                pressedProvider = { cardPressedState.value },
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(LARGE_FOLDER_SHAPE)
                        .background(FolderGlassSurface)
                        .then(
                            if (isDropTargetHighlighted) {
                                Modifier.border(1.8.dp, MaterialTheme.colorScheme.primary, LARGE_FOLDER_SHAPE)
                            } else {
                                Modifier
                            }
                        )
                        .padding(10.dp)
                ) {
                    LargeFolderIconGrid(
                        folder = folder,
                        appMap = appMap,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        slotIconSize = slotIconSize
                    )
                }
            }
            if (badgeCount > 0) {
                NotificationBadgePill(
                    count = badgeCount,
                    mode = badgeMode,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                )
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
                    onClick = {
                        val cb = callbacks.onOpenFolderWithBounds
                        if (cb != null) {
                            val c = boxHolder.coords ?: cardHolder.coords
                            cb(if (c != null && c.isAttached) c.boundsInRoot() else null)
                        } else {
                            callbacks.onOpenFolder()
                        }
                    },
                    onLongClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        val c = boxHolder.coords ?: cardHolder.coords
                        callbacks.onLongClickFolder(if (c != null && c.isAttached) c.boundsInRoot() else null)
                    }
                )
        ) {
            Text(
                text = folder.name,
                style = labelTextStyle ?: rememberHomeLabelTextStyle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun LargeFolderIconGrid(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    slotIconSize: Dp
) {
    val hasOverflow = folder.appPackages.size > 9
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
                                LargeFolderOverflowTile(
                                    folderId = folder.id,
                                    overflowApps = folder.appPackages.drop(8).take(4),
                                    appMap = appMap,
                                    iconProvider = iconProvider,
                                    iconCacheVersion = iconCacheVersion,
                                    iconShape = iconShape,
                                    slotIconSize = slotIconSize
                                )
                            }

                            idx < folder.appPackages.size -> {
                                val pkg = folder.appPackages[idx]
                                AppIconImage(
                                    packageName = pkg,
                                    label = appMap[pkg]?.label ?: pkg,
                                    iconProvider = iconProvider,
                                    size = slotIconSize,
                                    iconShape = iconShape,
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

@Composable
private fun LargeFolderOverflowTile(
    folderId: String,
    overflowApps: List<String>,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    slotIconSize: Dp
) {
    val slotShape = iconShape.toComposeShape()
    val overflowSubSize = ((slotIconSize - 8.dp) / 2f).coerceAtLeast(8.dp)
    Box(
        modifier = Modifier
            .size(slotIconSize)
            .clip(slotShape)
            .background(Color(0x2EFFFFFF))
            .padding(3.dp)
            .testTag("large_folder_more_$folderId")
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
                                    iconShape = iconShape,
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

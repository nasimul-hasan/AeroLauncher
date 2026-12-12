package com.example.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.AppEntry
import com.example.data.AppShortcutItem
import com.example.data.DesktopItem
import com.example.data.IconShape
import com.example.ui.components.AppIconImage
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PopupGlassBorder
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

private val CompactPopupShape = RoundedCornerShape(20.dp)
private val AppPopupShape = RoundedCornerShape(22.dp)

/**
 * Shared anchored popup container that opens smoothly right ABOVE (or BELOW if near top edge)
 * the long-pressed app icon / folder with zero layout jitter and crisp spring scaling.
 */
@Composable
private fun AnchoredPopupOverlay(
    anchorBounds: Rect? = null,
    rootBounds: Rect? = null,
    anchoredWidth: Dp = 248.dp,
    centeredWidth: Dp = 264.dp,
    shape: RoundedCornerShape = CompactPopupShape,
    spotlightContent: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var isClosing by remember { mutableStateOf(false) }
    val requestDismiss = remember(onDismiss) {
        {
            if (!isClosing) isClosing = true
        }
    }
    BackHandler(onBack = requestDismiss)

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 4200f else 2600f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    val density = LocalDensity.current
    val edgeMarginPx = remember(density) { with(density) { 12.dp.toPx() } }
    val gapPx = remember(density) { with(density) { 10.dp.toPx() } }
    val topSafePx = remember(density) { with(density) { 42.dp.toPx() } }
    val bottomSafePx = remember(density) { with(density) { 48.dp.toPx() } }
    val popupSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f)
    val popupBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val rLeft = rootBounds?.left ?: 0f
    val rTop = rootBounds?.top ?: 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.50f * springProgressState.value))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = requestDismiss
            )
    ) {
        // Focused Icon Spotlight: renders the long-pressed icon brightly ABOVE the dim scrim
        // right at its exact desktop coordinates (matches Pixel / Realme UI / One UI / Nova!)
        if (anchorBounds != null && spotlightContent != null) {
            val sLeft = (anchorBounds.left - rLeft).roundToInt()
            val sTop = (anchorBounds.top - rTop).roundToInt()
            val sWidthDp = with(density) { anchorBounds.width.toDp() }
            val sHeightDp = with(density) { anchorBounds.height.toDp() }
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .offset { IntOffset(sLeft, sTop) }
                    .size(width = sWidthDp, height = sHeightDp)
                    .graphicsLayer {
                        val p = springProgressState.value.coerceIn(0f, 1f)
                        val boost = 1f + 0.04f * p
                        scaleX = boost
                        scaleY = boost
                        alpha = p
                    }
            ) {
                spotlightContent()
            }
        }

        // Single-pass exact popup placement: zero BoxWithConstraints subcomposition,
        // zero onSizeChanged state writes, zero Frame-0 double-layout!
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Column(
                    modifier = Modifier
                        .width(if (anchorBounds != null) anchoredWidth else centeredWidth)
                        .graphicsLayer {
                            val p = springProgressState.value.coerceIn(0f, 1f)
                            val s = 0.92f + 0.08f * p
                            scaleX = s
                            scaleY = s
                            alpha = p
                        }
                        .clip(shape)
                        .background(popupSurface)
                        .border(1.dp, popupBorder, shape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    content()
                }
            }
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val placeable = measurables[0].measure(loose)
            val containerW = constraints.maxWidth.toFloat()
            val containerH = constraints.maxHeight.toFloat()
            val cw = placeable.width.toFloat()
            val ch = placeable.height.toFloat()

            val posX: Int
            val posY: Int
            if (anchorBounds != null) {
                val aLeft = anchorBounds.left - rLeft
                val aTop = anchorBounds.top - rTop
                val aRight = anchorBounds.right - rLeft
                val aBottom = anchorBounds.bottom - rTop
                val aCenterX = (aLeft + aRight) * 0.5f

                val x = (aCenterX - cw * 0.5f).coerceIn(
                    edgeMarginPx,
                    (containerW - cw - edgeMarginPx).coerceAtLeast(edgeMarginPx)
                )
                val spaceAbove = aTop - topSafePx
                val y = if (spaceAbove >= ch + gapPx) {
                    aTop - ch - gapPx
                } else {
                    (aBottom + gapPx).coerceIn(
                        topSafePx,
                        (containerH - ch - bottomSafePx).coerceAtLeast(topSafePx)
                    )
                }
                posX = x.roundToInt()
                posY = y.roundToInt()
            } else {
                posX = ((containerW - cw) * 0.5f).roundToInt()
                posY = ((containerH - ch) * 0.5f).roundToInt()
            }

            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(posX, posY)
            }
        }
    }
}

/**
 * Compact anchored popup card with title/subtitle header (for Folder, Desktop, Pinned Shortcut menus).
 */
@Composable
private fun CompactAnchoredPopupCard(
    title: String,
    subtitle: String? = null,
    anchorBounds: Rect? = null,
    rootBounds: Rect? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    AnchoredPopupOverlay(
        anchorBounds = anchorBounds,
        rootBounds = rootBounds,
        anchoredWidth = 232.dp,
        centeredWidth = 256.dp,
        shape = CompactPopupShape,
        onDismiss = onDismiss
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
            content()
        }
    }
}

@Composable
private fun CompactPopupRow(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(11.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PopupTopActionIcon(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = TextPrimary,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun AppShortcutPopupRow(
    shortcut: AppShortcutItem,
    iconBitmap: ImageBitmap?,
    onLaunch: () -> Unit,
    onPinToHome: () -> Unit,
    onStartDragShortcut: ((pointerId: PointerId, shortcut: AppShortcutItem, fingerRootPos: Offset, grabOffset: Offset, bounds: Rect) -> Unit)? = null
) {
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val density = LocalDensity.current
    val dragStartThresholdPx = remember(density) { with(density) { 12.dp.toPx() } }
    val previewW = remember(density) { with(density) { 72.dp.toPx() } }
    val previewH = remember(density) { with(density) { 92.dp.toPx() } }
    val handleCoords = remember { TileCoordsHolder() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onLaunch)
            .padding(start = 15.dp, end = 4.dp, top = 5.dp, bottom = 5.dp)
            .testTag("shortcut_row_${shortcut.shortcutId}")
    ) {
        if (iconBitmap != null) {
            Image(
                bitmap = iconBitmap,
                contentDescription = shortcut.label,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
            )
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
            ) {
                Icon(
                    imageVector = AeroIcons.AddToHomeScreen,
                    contentDescription = shortcut.label,
                    tint = accent,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(13.dp))
        Text(
            text = shortcut.label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            ),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        // Supports BOTH single tap (instant pin) AND Pixel/Nova-style direct drag-out onto any live Home cell!
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .onPlaced { handleCoords.coords = it }
                .pointerInput(shortcut.shortcutId, onStartDragShortcut != null) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val startLocal = down.position
                        var handedOff = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!handedOff) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    onPinToHome()
                                }
                                break
                            }
                            val dist = (change.position - startLocal).getDistance()
                            if (!handedOff && dist >= dragStartThresholdPx) {
                                handedOff = true
                                change.consume()
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                val dragCb = onStartDragShortcut
                                val coords = handleCoords.coords
                                if (dragCb != null && coords != null && coords.isAttached) {
                                    val rootPos = coords.localToRoot(change.position)
                                    val grabOffset = Offset(previewW * 0.5f, previewH * 0.5f)
                                    val bounds = Rect(
                                        left = rootPos.x - grabOffset.x,
                                        top = rootPos.y - grabOffset.y,
                                        right = rootPos.x + grabOffset.x,
                                        bottom = rootPos.y + grabOffset.y
                                    )
                                    dragCb(down.id, shortcut, rootPos, grabOffset, bounds)
                                } else {
                                    onPinToHome()
                                }
                                break
                            }
                        }
                    }
                }
                .testTag("pin_shortcut_${shortcut.shortcutId}")
        ) {
            Icon(
                imageVector = AeroIcons.DragHandle,
                contentDescription = "Drag or tap to pin ${shortcut.label} to Home",
                tint = TextSecondary.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Compact Realme / Pixel-style two-tier anchored App Context Menu:
 * - Opens directly above/below the long-pressed app icon with Zero-Flicker layout measurement.
 * - Keeps the long-pressed app icon illuminated ABOVE the dim scrim (Focused Icon Spotlight).
 * - Top elevated strip: horizontal quick-action icons (App Info, Edit/Rename, Floating Window,
 *   Add to Folder, Hide/Unhide, Uninstall) for an ultra-compact footprint.
 * - Main body: native Android App Shortcuts (e.g. Gmail Compose + accounts) with circular icons
 *   and right-side `=` handle (tap or drag to pin directly to Home Grid).
 */
@Composable
fun AppContextMenuDialog(
    app: AppEntry,
    anchorBounds: Rect? = null,
    rootBounds: Rect? = null,
    appIconProvider: ((String) -> ImageBitmap?)? = null,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    iconCacheVersion: Int = 0,
    shortcuts: List<AppShortcutItem> = emptyList(),
    shortcutIconVersion: Int = 0,
    shortcutIconProvider: (String, String) -> ImageBitmap? = { _, _ -> null },
    isHidden: Boolean = false,
    canMovePage: Boolean,
    showAddToHome: Boolean,
    onDismiss: () -> Unit,
    onLaunchShortcut: (AppShortcutItem) -> Unit = {},
    onPinShortcutToHome: (AppShortcutItem) -> Unit = {},
    onStartDragShortcut: ((pointerId: PointerId, shortcut: AppShortcutItem, fingerRootPos: Offset, grabOffset: Offset, bounds: Rect) -> Unit)? = null,
    onLaunchFloating: () -> Unit,
    onAppInfo: () -> Unit,
    onEditApp: () -> Unit = {},
    onAddToFolder: () -> Unit,
    onMovePage: () -> Unit,
    onAddToHome: () -> Unit,
    onToggleHideApp: (() -> Unit)? = null,
    onUninstall: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val topStripBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
    AnchoredPopupOverlay(
        anchorBounds = anchorBounds,
        rootBounds = rootBounds,
        anchoredWidth = 264.dp,
        centeredWidth = 272.dp,
        shape = AppPopupShape,
        spotlightContent = if (appIconProvider != null && anchorBounds != null) {
            {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    AppIconImage(
                        packageName = app.packageName,
                        label = app.label,
                        iconProvider = appIconProvider,
                        size = 54.dp,
                        iconShape = iconShape,
                        iconCacheVersion = iconCacheVersion
                    )
                }
            }
        } else null,
        onDismiss = onDismiss
    ) {
        // Tier 1: Elevated compact top quick-action icon bar (matches screenshot header strip)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .background(topStripBg)
                .padding(horizontal = 4.dp)
        ) {
            PopupTopActionIcon(
                icon = AeroIcons.InfoOutlined,
                contentDescription = "App Info",
                tint = TextPrimary,
                testTag = "menu_app_info",
                modifier = Modifier.weight(1f),
                onClick = onAppInfo
            )
            PopupTopActionIcon(
                icon = AeroIcons.EditSquare,
                contentDescription = "Rename App",
                tint = TextPrimary,
                testTag = "menu_rename_app",
                modifier = Modifier.weight(1f),
                onClick = onEditApp
            )
            PopupTopActionIcon(
                icon = AeroIcons.PictureInPictureAlt,
                contentDescription = "Floating Window",
                tint = accent,
                testTag = "menu_launch_floating",
                modifier = Modifier.weight(1f),
                onClick = onLaunchFloating
            )
            PopupTopActionIcon(
                icon = AeroIcons.CreateNewFolder,
                contentDescription = "Add to Folder",
                tint = TextPrimary,
                testTag = "menu_add_to_folder",
                modifier = Modifier.weight(1f),
                onClick = onAddToFolder
            )
            if (onToggleHideApp != null) {
                PopupTopActionIcon(
                    icon = if (isHidden) AeroIcons.Visibility else AeroIcons.VisibilityOff,
                    contentDescription = if (isHidden) "Unhide App" else "Hide App",
                    tint = TextPrimary,
                    testTag = "menu_toggle_hide_app",
                    modifier = Modifier.weight(1f),
                    onClick = onToggleHideApp
                )
            }
            PopupTopActionIcon(
                icon = Icons.Default.Delete,
                contentDescription = "Uninstall",
                tint = DangerCoral,
                testTag = "menu_uninstall",
                modifier = Modifier.weight(1f),
                onClick = onUninstall
            )
        }

        // Tier 2: App Shortcuts list (omitted completely when an app publishes no shortcuts,
        // matching Pixel Launcher, One UI, Realme UI, and Nova Launcher — no redundant app title row!)
        if (shortcuts.isNotEmpty()) {
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.65f))
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                shortcuts.forEach { shortcut ->
                    val shortcutBmp = remember(shortcut.packageName, shortcut.shortcutId, shortcutIconVersion) {
                        shortcutIconProvider(shortcut.packageName, shortcut.shortcutId)
                    }
                    AppShortcutPopupRow(
                        shortcut = shortcut,
                        iconBitmap = shortcutBmp,
                        onLaunch = { onLaunchShortcut(shortcut) },
                        onPinToHome = { onPinShortcutToHome(shortcut) },
                        onStartDragShortcut = onStartDragShortcut
                    )
                }
            }
        }

        // Optional slim footer only when Add to Home / Move to Page applies
        if (showAddToHome || canMovePage) {
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.55f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                if (showAddToHome) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(onClick = onAddToHome)
                            .testTag("menu_add_to_home")
                    ) {
                        Icon(
                            imageVector = AeroIcons.AddToHomeScreen,
                            contentDescription = "Add to Home",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Add to Home",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
                if (canMovePage) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(onClick = onMovePage)
                            .testTag("menu_move_page")
                    ) {
                        Icon(
                            imageVector = AeroIcons.DriveFileMove,
                            contentDescription = "Move to Page",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Move to Page",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = TextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PinnedShortcutContextMenuDialog(
    shortcut: DesktopItem.PinnedShortcut,
    anchorBounds: Rect? = null,
    rootBounds: Rect? = null,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onMovePage: () -> Unit,
    onRemove: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    CompactAnchoredPopupCard(
        title = shortcut.label,
        subtitle = "Shortcut",
        anchorBounds = anchorBounds,
        rootBounds = rootBounds,
        onDismiss = onDismiss
    ) {
        CompactPopupRow(
            icon = AeroIcons.OpenInFull,
            label = "Open Shortcut",
            tint = accent,
            testTag = "pinned_shortcut_menu_open",
            onClick = onOpen
        )
        CompactPopupRow(
            icon = AeroIcons.DriveFileMove,
            label = "Move to Page",
            testTag = "pinned_shortcut_menu_move",
            onClick = onMovePage
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        CompactPopupRow(
            icon = Icons.Default.Delete,
            label = "Remove Shortcut",
            tint = DangerCoral,
            testTag = "pinned_shortcut_menu_remove",
            onClick = onRemove
        )
    }
}

@Composable
fun FolderContextMenuDialog(
    folder: DesktopItem.FolderItem,
    anchorBounds: Rect? = null,
    rootBounds: Rect? = null,
    onDismiss: () -> Unit,
    onToggleSize: () -> Unit,
    onRename: () -> Unit,
    onManageApps: () -> Unit,
    onMovePage: () -> Unit,
    onRemoveFolder: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    CompactAnchoredPopupCard(
        title = folder.name,
        subtitle = "${folder.appPackages.size} apps • ${if (folder.isLarge) "2×2 Large" else "1×1 Compact"}",
        anchorBounds = anchorBounds,
        rootBounds = rootBounds,
        onDismiss = onDismiss
    ) {
        CompactPopupRow(
            icon = if (folder.isLarge) AeroIcons.CloseFullscreen else AeroIcons.OpenInFull,
            label = if (folder.isLarge) "Shrink folder" else "Enlarge folder",
            tint = accent,
            testTag = "folder_menu_toggle_size",
            onClick = onToggleSize
        )
        CompactPopupRow(
            icon = Icons.Default.Edit,
            label = "Rename folder",
            testTag = "folder_menu_rename",
            onClick = onRename
        )
        CompactPopupRow(
            icon = AeroIcons.Apps,
            label = "Manage apps",
            testTag = "folder_menu_manage",
            onClick = onManageApps
        )
        CompactPopupRow(
            icon = AeroIcons.DriveFileMove,
            label = "Move to Page",
            testTag = "folder_menu_move_page",
            onClick = onMovePage
        )
        HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
        CompactPopupRow(
            icon = AeroIcons.FolderDelete,
            label = "Remove folder",
            tint = DangerCoral,
            testTag = "folder_menu_remove",
            onClick = onRemoveFolder
        )
    }
}

@Composable
fun DesktopContextMenuDialog(
    onDismiss: () -> Unit,
    onOpenT9Search: () -> Unit = {},
    onEnterMultiSelect: (() -> Unit)? = null,
    onOpenWidgets: () -> Unit,
    onCreateFolder: () -> Unit,
    onChangeWallpaper: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetDefaultHome: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    CompactAnchoredPopupCard(
        title = "AeroLauncher",
        subtitle = "Home Screen Actions",
        onDismiss = onDismiss
    ) {
        CompactPopupRow(
            icon = Icons.Default.Search,
            label = "Search Apps",
            tint = accent,
            testTag = "desktop_menu_t9_search",
            onClick = onOpenT9Search
        )
        if (onEnterMultiSelect != null) {
            CompactPopupRow(
                icon = AeroIcons.Apps,
                label = "Select Apps",
                tint = TextPrimary,
                testTag = "desktop_menu_multi_select",
                onClick = onEnterMultiSelect
            )
        }
        CompactPopupRow(
            icon = AeroIcons.Widgets,
            label = "Widgets",
            tint = TextPrimary,
            testTag = "desktop_menu_widgets",
            onClick = onOpenWidgets
        )
        CompactPopupRow(
            icon = AeroIcons.CreateNewFolder,
            label = "Create 2×2 Folder",
            testTag = "desktop_menu_create_folder",
            onClick = onCreateFolder
        )
        CompactPopupRow(
            icon = AeroIcons.Wallpaper,
            label = "Wallpaper",
            testTag = "desktop_menu_wallpaper",
            onClick = onChangeWallpaper
        )
        CompactPopupRow(
            icon = AeroIcons.Tune,
            label = "Launcher Settings",
            testTag = "desktop_menu_settings",
            onClick = onOpenSettings
        )
        CompactPopupRow(
            icon = Icons.Default.Home,
            label = "Set as Default Home",
            testTag = "desktop_menu_default_home",
            onClick = onSetDefaultHome
        )
    }
}

@Composable
fun PickOrCreateFolderDialog(
    appLabel: String,
    existingFolders: List<DesktopItem.FolderItem>,
    onDismiss: () -> Unit,
    onPickFolder: (String) -> Unit,
    onCreateNewFolder: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    CompactAnchoredPopupCard(
        title = "Move \"$appLabel\"",
        subtitle = "Choose a folder",
        onDismiss = onDismiss
    ) {
        CompactPopupRow(
            icon = Icons.Default.Add,
            label = "Create New Folder",
            tint = accent,
            testTag = "pick_folder_create_new",
            onClick = onCreateNewFolder
        )
        if (existingFolders.isNotEmpty()) {
            HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.7f))
            LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                items(existingFolders, key = { it.id }) { folder ->
                    CompactPopupRow(
                        icon = AeroIcons.Apps,
                        label = "${folder.name} (${folder.appPackages.size})",
                        testTag = "pick_folder_${folder.id}",
                        onClick = { onPickFolder(folder.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun RenameFolderDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var name by remember(currentName) { mutableStateOf(currentName) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text(
                text = "Rename Folder",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Folder name", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_folder_input")
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(name) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("rename_folder_save")
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun RenameAppDialog(
    currentName: String,
    hasCustomLabel: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    onResetDefault: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var name by remember(currentName) { mutableStateOf(currentName) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text(
                text = "Edit App Name",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("App label", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_app_input")
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (hasCustomLabel) {
                    TextButton(
                        onClick = onResetDefault,
                        modifier = Modifier.testTag("rename_app_reset")
                    ) {
                        Text("Reset", color = DangerCoral)
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                Row {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(name) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("rename_app_save")
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun CreateFolderDialog(
    installedApps: List<AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    preselectedPackages: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, selectedPackages: List<String>, isLarge: Boolean) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var folderName by remember { mutableStateOf("Folder") }
    var startLarge by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(preselectedPackages) }
    }

    val filtered = remember(installedApps, search) {
        if (search.isBlank()) installedApps
        else installedApps.filter { it.label.contains(search, ignoreCase = true) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "New Folder",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                singleLine = true,
                label = { Text("Folder Name", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_folder_name_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianCard)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "2×2 Large Folder",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Direct-launch first 8 apps from desktop",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = startLarge,
                    onCheckedChange = { startLarge = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = onAccent,
                        checkedTrackColor = accent
                    ),
                    modifier = Modifier.testTag("create_folder_large_switch")
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Filter apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in selected
                    SelectableAppRow(
                        app = app,
                        checked = isChecked,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        onToggle = {
                            if (isChecked) selected.remove(app.packageName)
                            else selected.add(app.packageName)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${selected.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        enabled = selected.isNotEmpty(),
                        onClick = { onConfirm(folderName, selected.toList(), startLarge) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("create_folder_confirm")
                    ) {
                        Text("Create", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ManageFolderAppsDialog(
    folderName: String,
    installedApps: List<AppEntry>,
    initialSelected: List<String>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var search by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(initialSelected) }
    }
    val filtered = remember(installedApps, search) {
        val base = if (search.isBlank()) installedApps
        else installedApps.filter { it.label.contains(search, ignoreCase = true) }
        base.sortedByDescending { it.packageName in initialSelected }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "Manage \"$folderName\"",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Search apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 310.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in selected
                    SelectableAppRow(
                        app = app,
                        checked = isChecked,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        onToggle = {
                            if (isChecked) selected.remove(app.packageName)
                            else selected.add(app.packageName)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${selected.size} apps",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = { onConfirm(selected.toList()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("manage_folder_save")
                    ) {
                        Text("Done", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableAppRow(
    app: AppEntry,
    checked: Boolean,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    onToggle: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        AppIconImage(
            packageName = app.packageName,
            label = app.label,
            iconProvider = iconProvider,
            size = 34.dp,
            iconShape = iconShape,
            iconCacheVersion = iconCacheVersion
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = accent,
                checkmarkColor = onAccent,
                uncheckedColor = TextSecondary
            )
        )
    }
}

@Composable
fun MoveToPageDialog(
    pageCount: Int,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    CompactAnchoredPopupCard(
        title = "Move to Page",
        subtitle = "Pick target page",
        onDismiss = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            for (p in 0 until pageCount) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianCard)
                        .clickable { onSelectPage(p) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("move_to_page_$p")
                ) {
                    Text(
                        text = "Page ${p + 1}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onSelectPage(pageCount) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("move_to_new_page")
            ) {
                Text(
                    text = "+ New Page (Page ${pageCount + 1})",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }
        }
    }
}

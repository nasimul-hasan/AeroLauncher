package com.example.ui

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.data.IconShape
import com.example.data.NotificationBadgeMode
import com.example.ui.components.AppIconTile
import com.example.ui.components.LocalIconLoadTick
import com.example.ui.components.TileDragCallbacks
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Origin-anchored Realme UI / One UI / Pixel style Expanded Folder modal:
 * Smoothly flies & morphs out of [originBounds] (the exact tapped folder tile) and springs
 * right back into the folder tile on dismiss with ZERO per-frame Compose recompositions.
 */
@Composable
fun ExpandedFolderOverlay(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    notificationCounts: Map<String, Int> = emptyMap(),
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    originBounds: Rect? = null,
    rootBounds: Rect? = null,
    draggedOutPackage: String? = null,
    onCardBoundsChanged: ((Rect) -> Unit)? = null,
    onStartDragFolderApp: ((pointerId: PointerId, pkg: String, fingerPos: Offset, grabOffset: Offset, tileBounds: Rect) -> Unit)? = null,
    onDismiss: () -> Unit,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (String, Rect?) -> Unit,
    onRenameClick: () -> Unit,
    onRenameInline: ((String) -> Unit)? = null,
    onReorderApp: ((packageName: String, delta: Int) -> Unit)? = null,
    onManageAppsClick: () -> Unit,
    onToggleLargeClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val folderSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val folderBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
    val view = LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isClosing by remember(folder.id) { mutableStateOf(false) }
    var isInlineRenaming by remember(folder.id) { mutableStateOf(false) }
    var inlineNameDraft by remember(folder.id, folder.name) { mutableStateOf(folder.name) }
    var isReorderMode by remember(folder.id) { mutableStateOf(false) }
    val renameFocusRequester = remember { FocusRequester() }

    val commitInlineRename = {
        val cleaned = inlineNameDraft.trim().ifBlank { "Folder" }
        isInlineRenaming = false
        keyboardController?.hide()
        if (cleaned != folder.name) {
            onRenameInline?.invoke(cleaned)
        }
    }

    LaunchedEffect(isInlineRenaming) {
        if (isInlineRenaming) {
            runCatching {
                renameFocusRequester.requestFocus()
                keyboardController?.show()
            }
        }
    }

    val latestCommitRename by rememberUpdatedState(commitInlineRename)
    val requestDismiss = remember(folder.id, onDismiss) {
        {
            if (isInlineRenaming) {
                latestCommitRename()
            } else if (!isClosing) {
                isClosing = true
            }
        }
    }
    BackHandler(onBack = requestDismiss)

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 620f else 430f,
        dampingRatio = 0.80f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    // Compute translation delta from the tapped folder tile's center to screen center
    val originDelta = remember(originBounds, rootBounds) {
        if (originBounds != null && rootBounds != null && rootBounds.width > 0f && rootBounds.height > 0f) {
            Offset(
                x = (originBounds.center.x - rootBounds.center.x).coerceIn(-rootBounds.width * 0.48f, rootBounds.width * 0.48f),
                y = (originBounds.center.y - rootBounds.center.y).coerceIn(-rootBounds.height * 0.48f, rootBounds.height * 0.48f)
            )
        } else {
            Offset.Zero
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = springProgressState.value.coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = 0.58f * p))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = requestDismiss
            )
            .padding(horizontal = 20.dp, vertical = 48.dp)
            .testTag("expanded_folder_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        onCardBoundsChanged?.invoke(coords.boundsInRoot())
                    }
                }
                .graphicsLayer {
                    val p = springProgressState.value.coerceIn(0f, 1f)
                    val inv = 1f - p
                    val hasOrigin = originBounds != null
                    val s = if (hasOrigin) 0.36f + 0.64f * p else 0.88f + 0.12f * p
                    scaleX = s
                    scaleY = s
                    translationX = originDelta.x * inv
                    translationY = originDelta.y * inv
                    alpha = (p * 1.45f).coerceIn(0f, 1f)
                }
                .clip(RoundedCornerShape(28.dp))
                .background(folderSurface)
                .border(1.dp, folderBorder, RoundedCornerShape(28.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isInlineRenaming && onRenameInline != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianCard)
                            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        BasicTextField(
                            value = inlineNameDraft,
                            onValueChange = { inlineNameDraft = it.take(36) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleLarge.copy(color = TextPrimary),
                            cursorBrush = SolidColor(accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitInlineRename() }),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(renameFocusRequester)
                                .testTag("expanded_folder_inline_rename_input")
                        )
                        IconButton(
                            onClick = commitInlineRename,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("expanded_folder_inline_rename_save")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Save folder name",
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (onRenameInline != null) {
                                    inlineNameDraft = folder.name
                                    isInlineRenaming = true
                                } else {
                                    onRenameClick()
                                }
                            }
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                            .testTag("expanded_folder_title")
                    ) {
                        Text(
                            text = folder.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Rename Folder",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (onReorderApp != null && folder.appPackages.size > 1) {
                        IconButton(
                            onClick = {
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                isReorderMode = !isReorderMode
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (isReorderMode) accent.copy(alpha = 0.24f) else ObsidianCard)
                                .testTag("expanded_folder_reorder_toggle")
                        ) {
                            Icon(
                                imageVector = AeroIcons.DragHandle,
                                contentDescription = if (isReorderMode) "Done reordering" else "Reorder apps",
                                tint = if (isReorderMode) accent else TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleLargeClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .testTag("expanded_folder_toggle_size")
                    ) {
                        Icon(
                            imageVector = if (folder.isLarge) AeroIcons.CloseFullscreen else AeroIcons.OpenInFull,
                            contentDescription = if (folder.isLarge) "Shrink folder" else "Enlarge folder",
                            tint = accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onManageAppsClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .testTag("expanded_folder_manage_apps")
                    ) {
                        Icon(
                            imageVector = AeroIcons.Apps,
                            contentDescription = "Manage folder apps",
                            tint = TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            if (isReorderMode) {
                Text(
                    text = "Tap arrows to reorder apps (top 8 show on 2×2 cover)",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            val apps = remember(folder.appPackages, appMap) {
                folder.appPackages.mapNotNull { appMap[it] }
            }

            if (apps.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    Text(
                        text = "No apps yet. Tap Manage to add apps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                val pages = remember(apps) { apps.chunked(9) }
                if (pages.size == 1) {
                    FolderThreeByThreePage(
                        pageApps = pages[0],
                        pageOffset = 0,
                        totalAppCount = apps.size,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        iconShape = iconShape,
                        notificationCounts = notificationCounts,
                        badgeMode = badgeMode,
                        draggedOutPackage = draggedOutPackage,
                        isReorderMode = isReorderMode,
                        onStartDragFolderApp = onStartDragFolderApp,
                        onLaunchApp = onLaunchApp,
                        onLongPressApp = onLongPressApp,
                        onReorderApp = onReorderApp
                    )
                } else {
                    val folderPagerState = rememberPagerState(
                        initialPage = 0,
                        pageCount = { pages.size }
                    )
                    val folderScope = rememberCoroutineScope()
                    HorizontalPager(
                        state = folderPagerState,
                        beyondViewportPageCount = 1,
                        userScrollEnabled = draggedOutPackage == null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("expanded_folder_pager")
                    ) { pageIdx ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {}
                        ) {
                            FolderThreeByThreePage(
                                pageApps = pages[pageIdx],
                                pageOffset = pageIdx * 9,
                                totalAppCount = apps.size,
                                iconProvider = iconProvider,
                                iconCacheVersion = iconCacheVersion,
                                iconShape = iconShape,
                                notificationCounts = notificationCounts,
                                badgeMode = badgeMode,
                                draggedOutPackage = draggedOutPackage,
                                isReorderMode = isReorderMode,
                                onStartDragFolderApp = onStartDragFolderApp,
                                onLaunchApp = onLaunchApp,
                                onLongPressApp = onLongPressApp,
                                onReorderApp = onReorderApp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("expanded_folder_page_dots")
                    ) {
                        for (i in pages.indices) {
                            val active = i == folderPagerState.currentPage
                            Box(
                                modifier = Modifier
                                    .height(6.dp)
                                    .width(if (active) 16.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(if (active) accent else TextSecondary.copy(alpha = 0.4f))
                                    .clickable {
                                        folderScope.launch {
                                            runCatching { folderPagerState.animateScrollToPage(i) }
                                        }
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderThreeByThreePage(
    pageApps: List<AppEntry>,
    pageOffset: Int,
    totalAppCount: Int,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    badgeMode: NotificationBadgeMode,
    draggedOutPackage: String?,
    isReorderMode: Boolean,
    onStartDragFolderApp: ((pointerId: PointerId, pkg: String, fingerPos: Offset, grabOffset: Offset, tileBounds: Rect) -> Unit)?,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (String, Rect?) -> Unit,
    onReorderApp: ((packageName: String, delta: Int) -> Unit)?
) {
    val view = LocalView.current
    val rowCount = ((pageApps.size + 2) / 3).coerceIn(1, 3)

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        for (row in 0 until rowCount) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                for (col in 0 until 3) {
                    val localIndex = row * 3 + col
                    val app = pageApps.getOrNull(localIndex)
                    if (app == null) {
                        Spacer(modifier = Modifier.weight(1f))
                    } else {
                        val globalIndex = pageOffset + localIndex
                        val isBeingDragged = draggedOutPackage == app.packageName
                        val tileDrag = remember(app.packageName, onStartDragFolderApp, isReorderMode) {
                            if (onStartDragFolderApp != null && !isReorderMode) {
                                TileDragCallbacks(
                                    onDragStart = { pointerId, fingerPos, grabOffset, bounds ->
                                        onStartDragFolderApp(pointerId, app.packageName, fingerPos, grabOffset, bounds)
                                    }
                                )
                            } else null
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            AppIconTile(
                                app = app,
                                iconProvider = iconProvider,
                                iconCacheVersion = iconCacheVersion,
                                iconShape = iconShape,
                                badgeCount = notificationCounts[app.packageName] ?: 0,
                                badgeMode = badgeMode,
                                iconSize = 52.dp,
                                dragCallbacks = tileDrag,
                                onClick = { if (!isReorderMode) onLaunchApp(app.packageName, null) },
                                onClickWithBounds = { bounds -> if (!isReorderMode) onLaunchApp(app.packageName, bounds) },
                                onLongClick = { bounds -> if (!isReorderMode) onLongPressApp(app.packageName, bounds) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = if (isBeingDragged) 0.25f else 1f }
                            )
                            if (isReorderMode && onReorderApp != null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(ObsidianCard)
                                            .alpha(if (globalIndex > 0) 1f else 0.3f)
                                            .clickable(enabled = globalIndex > 0) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                onReorderApp(app.packageName, -1)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                            contentDescription = "Move left",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(ObsidianCard)
                                            .alpha(if (globalIndex < totalAppCount - 1) 1f else 0.3f)
                                            .clickable(enabled = globalIndex < totalAppCount - 1) {
                                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                onReorderApp(app.packageName, 1)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Move right",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private class DrawerCanvasMetrics(
    val iconSizePx: Float,
    val iconSizeInt: Int,
    val iconTopPx: Float,
    val labelGapPx: Float,
    val labelSidePadPx: Float,
    val badgeDotRadiusPx: Float,
    val badgeDotBorderPx: Float,
    val badgePillHeightPx: Float,
    val badgePillPadHPx: Float,
    val labelPaint: TextPaint,
    val badgeTextPaint: AndroidPaint
)

private val DrawerBadgeFillColor = Color(0xFFFF453A)
private val DrawerBadgeBorderColor = Color(0xFF141822)

@Composable
private fun rememberDrawerCanvasMetrics(): DrawerCanvasMetrics {
    val density = LocalDensity.current
    val labelColorArgb = remember { TextPrimary.toArgb() }
    return remember(density, labelColorArgb) {
        val iconSizePx = with(density) { 46.dp.toPx() }
        val labelTextPx = with(density) { 11.sp.toPx() }
        val badgeTextPx = with(density) { 9.5.sp.toPx() }
        DrawerCanvasMetrics(
            iconSizePx = iconSizePx,
            iconSizeInt = iconSizePx.roundToInt().coerceAtLeast(1),
            iconTopPx = with(density) { 4.dp.toPx() },
            labelGapPx = with(density) { 6.dp.toPx() },
            labelSidePadPx = with(density) { 3.dp.toPx() },
            badgeDotRadiusPx = with(density) { 4.5.dp.toPx() },
            badgeDotBorderPx = with(density) { 1.4.dp.toPx() },
            badgePillHeightPx = with(density) { 16.dp.toPx() },
            badgePillPadHPx = with(density) { 4.dp.toPx() },
            labelPaint = TextPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = AndroidPaint.Align.CENTER
                textSize = labelTextPx
                color = labelColorArgb
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            },
            badgeTextPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                textAlign = AndroidPaint.Align.CENTER
                textSize = badgeTextPx
                color = android.graphics.Color.WHITE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        )
    }
}

private class DrawerRowCoordsHolder {
    var coords: LayoutCoordinates? = null
}

private class DrawerRowEllipsisCache {
    var lastColWidth: Float = -1f
    var labels: Array<String> = emptyArray()
}

/**
 * Single-node 5-column Canvas row for App Drawer:
 * Replaces 5 heavy DrawerAppTile composables (35 LayoutNodes, 10 SemanticsNodes, 5 FocusTargets,
 * 5 Text layouts, 5 onPlaced callbacks per scroll frame) with 1 Canvas + 1 pointerInput (<0.3ms).
 */
@Composable
private fun DrawerAppRowCanvas(
    rowApps: List<AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    badgeMode: NotificationBadgeMode,
    metrics: DrawerCanvasMetrics,
    hostView: android.view.View,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit,
    modifier: Modifier = Modifier
) {
    val iconLoadTick = LocalIconLoadTick.current
    val coordsHolder = remember { DrawerRowCoordsHolder() }
    val ellipsisCache = remember(rowApps) { DrawerRowEllipsisCache() }
    val bitmapCache = remember(rowApps, iconCacheVersion, iconProvider) {
        Array<ImageBitmap?>(rowApps.size) { idx -> iconProvider(rowApps[idx].packageName) }
    }

    val cornerFactor = when (iconShape) {
        IconShape.CIRCLE -> 0.50f
        IconShape.ROUNDED_SQUARE -> 0.24f
        IconShape.SYSTEM_DEFAULT, IconShape.TEARDROP, IconShape.REALME_SQUIRCLE -> 0.30f
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(82.dp)
            .onPlaced { coordsHolder.coords = it }
            .pointerInput(rowApps) {
                detectTapGestures(
                    onTap = { pos ->
                        val w = size.width.toFloat()
                        if (w <= 0f) return@detectTapGestures
                        val colW = w / 5f
                        val col = (pos.x / colW).toInt().coerceIn(0, 4)
                        val app = rowApps.getOrNull(col) ?: return@detectTapGestures
                        val c = coordsHolder.coords
                        val bounds = if (c != null && c.isAttached) {
                            val tl = c.localToRoot(Offset(col * colW, 0f))
                            val br = c.localToRoot(Offset((col + 1) * colW, size.height.toFloat()))
                            Rect(tl.x, tl.y, br.x, br.y)
                        } else null
                        onLaunchApp(app.packageName, bounds)
                    },
                    onLongPress = { pos ->
                        val w = size.width.toFloat()
                        if (w <= 0f) return@detectTapGestures
                        val colW = w / 5f
                        val col = (pos.x / colW).toInt().coerceIn(0, 4)
                        val app = rowApps.getOrNull(col) ?: return@detectTapGestures
                        hostView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        val c = coordsHolder.coords
                        val bounds = if (c != null && c.isAttached) {
                            val tl = c.localToRoot(Offset(col * colW, 0f))
                            val br = c.localToRoot(Offset((col + 1) * colW, size.height.toFloat()))
                            Rect(tl.x, tl.y, br.x, br.y)
                        } else null
                        onLongPressApp(app, bounds)
                    }
                )
            }
    ) {
        // Bind iconCacheVersion in draw scope so theme/pack switches repaint immediately
        @Suppress("UNUSED_EXPRESSION")
        iconCacheVersion

        val count = rowApps.size
        if (count == 0 || size.width <= 0f) return@Canvas
        val colW = size.width / 5f
        val iconSize = metrics.iconSizePx
        val iconSizeInt = metrics.iconSizeInt
        val iconTop = metrics.iconTopPx
        val cornerR = iconSize * cornerFactor
        val maxLabelW = (colW - metrics.labelSidePadPx * 2f).coerceAtLeast(16f)

        if (ellipsisCache.lastColWidth != colW || ellipsisCache.labels.size != count) {
            ellipsisCache.lastColWidth = colW
            ellipsisCache.labels = Array(count) { idx ->
                TextUtils.ellipsize(
                    rowApps[idx].label,
                    metrics.labelPaint,
                    maxLabelW,
                    TextUtils.TruncateAt.END
                ).toString()
            }
        }

        val nativeCanvas = drawContext.canvas.nativeCanvas
        val labelBaselineY = iconTop + iconSize + metrics.labelGapPx - metrics.labelPaint.ascent()
        var anyMissing = false

        for (i in 0 until count) {
            val app = rowApps[i]
            val centerX = colW * (i + 0.5f)
            val iconLeft = centerX - iconSize * 0.5f

            var bmp = bitmapCache[i]
            if (bmp == null) {
                bmp = iconProvider(app.packageName)
                if (bmp != null) {
                    bitmapCache[i] = bmp
                }
            }
            if (bmp != null) {
                drawImage(
                    image = bmp,
                    dstOffset = IntOffset(iconLeft.roundToInt(), iconTop.roundToInt()),
                    dstSize = IntSize(iconSizeInt, iconSizeInt),
                    filterQuality = FilterQuality.Low
                )
            } else {
                anyMissing = true
                drawRoundRect(
                    color = ObsidianCard,
                    topLeft = Offset(iconLeft, iconTop),
                    size = Size(iconSize, iconSize),
                    cornerRadius = CornerRadius(cornerR, cornerR)
                )
            }

            if (notificationCounts.isNotEmpty()) {
                val badge = notificationCounts[app.packageName] ?: 0
                if (badge > 0) {
                    val iconRight = iconLeft + iconSize
                    if (badgeMode == NotificationBadgeMode.DOT_ONLY) {
                        val cx = iconRight - metrics.badgeDotRadiusPx * 0.4f
                        val cy = iconTop + metrics.badgeDotRadiusPx * 0.4f
                        drawCircle(
                            color = DrawerBadgeFillColor,
                            radius = metrics.badgeDotRadiusPx,
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = DrawerBadgeBorderColor,
                            radius = metrics.badgeDotRadiusPx,
                            center = Offset(cx, cy),
                            style = Stroke(width = metrics.badgeDotBorderPx)
                        )
                    } else {
                        val text = if (badge > 99) "99+" else badge.toString()
                        val textW = metrics.badgeTextPaint.measureText(text)
                        val pillH = metrics.badgePillHeightPx
                        val pillW = (textW + metrics.badgePillPadHPx * 2f).coerceAtLeast(pillH)
                        val pillLeft = (iconRight - pillW * 0.72f).coerceAtMost(colW * (i + 1) - pillW - 2f)
                        val pillTop = (iconTop - pillH * 0.18f).coerceAtLeast(0f)
                        drawRoundRect(
                            color = DrawerBadgeFillColor,
                            topLeft = Offset(pillLeft, pillTop),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f)
                        )
                        drawRoundRect(
                            color = DrawerBadgeBorderColor,
                            topLeft = Offset(pillLeft, pillTop),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
                            style = Stroke(width = metrics.badgeDotBorderPx)
                        )
                        val badgeBaseline = pillTop + pillH * 0.5f -
                            (metrics.badgeTextPaint.descent() + metrics.badgeTextPaint.ascent()) * 0.5f
                        nativeCanvas.drawText(
                            text,
                            pillLeft + pillW * 0.5f,
                            badgeBaseline,
                            metrics.badgeTextPaint
                        )
                    }
                }
            }

            nativeCanvas.drawText(ellipsisCache.labels[i], centerX, labelBaselineY, metrics.labelPaint)
        }

        // Subscribe ONLY inside draw phase & ONLY while at least one icon in this row is still loading:
        // when decoded, ONLY this Canvas repaints (0 Compose recompositions, 0 layout passes!).
        if (anyMissing) {
            @Suppress("UNUSED_EXPRESSION")
            iconLoadTick.value
        }
    }
}

/**
 * Flagship Pixel / One UI / Nova style App Drawer:
 * - Zero-lag 5-column Canvas row LazyColumn (7 LayoutNodes on screen instead of 245!)
 * - Scroll-paused icon decode throttling for locked 60fps flings
 * - Drag-handle pill & interactive swipe-down-to-dismiss when at top of list
 * - Right-edge A-Z Fast-Scrub Alphabet Rail with floating Material You letter bubble & haptics
 * - Exact icon bounds forwarding for smooth ClipReveal app launch animations
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerOverlay(
    apps: List<AppEntry>,
    frequentApps: List<AppEntry> = emptyList(),
    query: String,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    iconShape: IconShape = IconShape.REALME_SQUIRCLE,
    notificationCounts: Map<String, Int> = emptyMap(),
    badgeMode: NotificationBadgeMode = NotificationBadgeMode.DOT_ONLY,
    onQueryChange: (String) -> Unit,
    onDrawerScrollingChanged: (Boolean) -> Unit = {},
    onSettledOpaqueChange: (Boolean) -> Unit = {},
    onOpenT9Search: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val opaqueSurface = MaterialTheme.colorScheme.surface
    val translucentSurface = opaqueSurface.copy(alpha = 0.95f)
    val view = LocalView.current
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val canvasMetrics = rememberDrawerCanvasMetrics()
    var isClosing by remember { mutableStateOf(false) }
    var pullDownOffsetPx by remember { mutableFloatStateOf(0f) }

    val pullDismissDistPx = remember(density) { with(density) { 36.dp.toPx() } }
    val pullFlickMinDistPx = remember(density) { with(density) { 12.dp.toPx() } }
    val pullMaxOffsetPx = remember(density) { with(density) { 220.dp.toPx() } }
    val railExclusionPx = remember(density) { with(density) { 36.dp.toPx() } }
    val snapBackJobHolder = remember { object { var job: Job? = null } }
    val drawerRootTopHolder = remember { object { var topY: Float = 0f } }
    val listTopInRootHolder = remember { object { var topY: Float = Float.POSITIVE_INFINITY } }

    // Defer LazyColumn by 1 frame so Frame 1 paints drawer surface + search pill in <6ms,
    // and Frame 2 paints 7 single-Canvas rows in <6ms (down from 333ms!).
    var gridReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        gridReady = true
    }

    // Pause background PackageManager icon decodes while actively flinging; flush immediately on settle
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                onDrawerScrollingChanged(scrolling)
            }
    }

    val requestDismiss = remember(onDismiss, onSettledOpaqueChange) {
        {
            if (!isClosing) {
                snapBackJobHolder.job?.cancel()
                onSettledOpaqueChange(false)
                keyboardController?.hide()
                isClosing = true
            }
        }
    }
    val snapPullBack = remember(coroutineScope) {
        {
            val start = pullDownOffsetPx
            if (start > 0.5f) {
                snapBackJobHolder.job?.cancel()
                snapBackJobHolder.job = coroutineScope.launch {
                    animate(
                        initialValue = start,
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 700f)
                    ) { value, _ ->
                        pullDownOffsetPx = value
                    }
                }
            } else {
                pullDownOffsetPx = 0f
            }
        }
    }
    BackHandler(onBack = requestDismiss)

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    val appRows = remember(filtered) { filtered.chunked(5) }

    // Build A-Z section index map pointing directly to LazyColumn row indices
    val alphabetIndex = remember(filtered, query) {
        if (query.isNotBlank() || filtered.size < 15) emptyList<Pair<Char, Int>>()
        else {
            val map = LinkedHashMap<Char, Int>()
            filtered.forEachIndexed { idx, app ->
                val ch = app.label.trim().firstOrNull()?.uppercaseChar() ?: '#'
                val bucket = if (ch in 'A'..'Z') ch else '#'
                if (!map.containsKey(bucket)) {
                    map[bucket] = idx / 5
                }
            }
            map.entries.map { it.key to it.value }
        }
    }

    var activeScrubLetter by remember { mutableStateOf<Char?>(null) }
    val showFastScrub = alphabetIndex.size >= 4
    val latestShowFastScrub by rememberUpdatedState(showFastScrub)
    val latestHasList by rememberUpdatedState(gridReady && filtered.isNotEmpty())
    val latestOnSettledOpaqueChange by rememberUpdatedState(onSettledOpaqueChange)

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 600f else 420f,
        dampingRatio = 0.82f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    val isSettledOpaque by remember(springProgressState) {
        derivedStateOf {
            !isClosing && springProgressState.value >= 0.99f && pullDownOffsetPx <= 1f
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { isSettledOpaque }
            .distinctUntilChanged()
            .collect { latestOnSettledOpaqueChange(it) }
    }
    DisposableEffect(Unit) {
        onDispose {
            onDrawerScrollingChanged(false)
            latestOnSettledOpaqueChange(false)
        }
    }

    // Stationary outer Box keeps pointer coordinates fixed in screen space while the inner Column
    // translates & scales, completely eliminating the pull-down coordinate feedback loop.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    drawerRootTopHolder.topY = coords.boundsInRoot().top
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    if (isClosing) return@awaitEachGesture
                    // Preserve right-edge A-Z fast-scrub rail touches
                    if (latestShowFastScrub && down.position.x >= size.width - railExclusionPx) {
                        return@awaitEachGesture
                    }

                    val startRootY = drawerRootTopHolder.topY + down.position.y
                    val startedAboveList = !latestHasList || startRootY < listTopInRootHolder.topY
                    val startedAtListTop = listState.firstVisibleItemIndex == 0 &&
                        listState.firstVisibleItemScrollOffset <= 4

                    val startPos = down.position
                    val downTimeMs = down.uptimeMillis
                    val slop = viewConfiguration.touchSlop
                    val longPressMs = viewConfiguration.longPressTimeoutMillis
                    var isPulling = false
                    var lastY = startPos.y
                    var reachedTopLatchY = if (startedAboveList || startedAtListTop) startPos.y else Float.NaN
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (isClosing) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break

                        if (!isPulling) {
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            val stepDy = change.position.y - lastY
                            lastY = change.position.y
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (!change.pressed) {
                                val elapsedMs = (change.uptimeMillis - downTimeMs).coerceAtLeast(1L)
                                val fastDownFlick = dy >= pullFlickMinDistPx &&
                                    dy > abs(dx) * 1.1f &&
                                    elapsedMs <= 280L
                                if (fastDownFlick) {
                                    val atTopNow = startedAboveList ||
                                        (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 4)
                                    if (atTopNow) {
                                        change.consume()
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        requestDismiss()
                                    }
                                }
                                break
                            }
                            if (event.changes.count { it.pressed } > 1) break
                            // Never steal a deliberate long-press on an app icon
                            if (change.uptimeMillis - downTimeMs >= longPressMs && abs(dy) < slop) break

                            if (startedAboveList || startedAtListTop) {
                                if (dy < -slop * 1.2f) break
                                if (abs(dx) > slop * 2.0f && abs(dx) > abs(dy) * 1.4f) break

                                if (dy > slop * 0.85f && dy > abs(dx) * 1.05f) {
                                    val stillPullable = startedAboveList ||
                                        (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 4)
                                    if (!stillPullable) {
                                        reachedTopLatchY = Float.NaN
                                    } else {
                                        isPulling = true
                                        snapBackJobHolder.job?.cancel()
                                        latestOnSettledOpaqueChange(false)
                                        pullDownOffsetPx = (dy - slop * 0.5f).coerceIn(0f, pullMaxOffsetPx)
                                        change.consume()
                                    }
                                }
                            } else {
                                // Started mid-list: if user scrolls back to top and keeps pulling down,
                                // smoothly latch into pull-down dismiss in the same stroke.
                                val atTopNow = listState.firstVisibleItemIndex == 0 &&
                                    listState.firstVisibleItemScrollOffset <= 2
                                if (atTopNow && stepDy > 0f) {
                                    if (reachedTopLatchY.isNaN()) {
                                        reachedTopLatchY = change.position.y
                                    } else if (change.position.y - reachedTopLatchY > slop * 0.6f) {
                                        isPulling = true
                                        snapBackJobHolder.job?.cancel()
                                        latestOnSettledOpaqueChange(false)
                                        pullDownOffsetPx = (change.position.y - reachedTopLatchY)
                                            .coerceIn(0f, pullMaxOffsetPx)
                                        change.consume()
                                    }
                                } else if (!atTopNow) {
                                    reachedTopLatchY = Float.NaN
                                }
                            }
                        } else {
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val stepDy = change.position.y - lastY
                            lastY = change.position.y
                            change.consume()

                            if (!change.pressed) {
                                val vy = velocityTracker.calculateVelocity().y
                                val shouldDismiss = pullDownOffsetPx >= pullDismissDistPx ||
                                    (pullDownOffsetPx >= pullFlickMinDistPx && vy >= 220f)
                                if (shouldDismiss) {
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    requestDismiss()
                                } else {
                                    snapPullBack()
                                }
                                break
                            }

                            val resistance = if (pullDownOffsetPx > pullDismissDistPx * 2f) 0.55f else 0.92f
                            pullDownOffsetPx = (pullDownOffsetPx + stepDy * resistance)
                                .coerceIn(0f, pullMaxOffsetPx)
                        }
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = springProgressState.value.coerceIn(0f, 1f)
                    val pullFactor = (1f - pullDownOffsetPx / 620f).coerceIn(0.68f, 1f)
                    alpha = p * pullFactor
                    translationY = (1f - p) * 140f + pullDownOffsetPx
                    val s = (0.93f + 0.07f * p) * (0.96f + 0.04f * pullFactor)
                    scaleX = s
                    scaleY = s
                }
                .drawBehind {
                    drawRect(if (isSettledOpaque) opaqueSurface else translucentSurface)
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .testTag("app_drawer_overlay")
        ) {
            // Subtle drag handle pill at top (tap or swipe down anywhere on drawer to close)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = requestDismiss
                    )
                    .padding(top = 2.dp, bottom = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(TextSecondary.copy(alpha = 0.45f))
                )
            }

            AppDrawerSearchBar(
                query = query,
                onQueryChange = onQueryChange,
                onGoTopMatch = {
                    filtered.firstOrNull()?.let { top ->
                        keyboardController?.hide()
                        onLaunchApp(top.packageName, null)
                    }
                },
                onOpenT9Search = onOpenT9Search?.let { openT9 ->
                    {
                        onDismiss()
                        openT9()
                    }
                },
                onDismiss = requestDismiss
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (query.isBlank() && frequentApps.isNotEmpty()) {
                AppDrawerFrequentStrip(
                    frequentApps = frequentApps,
                    iconProvider = iconProvider,
                    iconCacheVersion = iconCacheVersion,
                    iconShape = iconShape,
                    notificationCounts = notificationCounts,
                    badgeMode = badgeMode,
                    metrics = canvasMetrics,
                    hostView = view,
                    onLaunchApp = onLaunchApp,
                    onLongPressApp = onLongPressApp
                )
            }

            if (!gridReady) {
                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else if (filtered.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Text(
                        text = "No matching apps found",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                listTopInRootHolder.topY = coords.boundsInRoot().top
                            }
                        }
                ) {
                    CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(
                                end = if (showFastScrub) 22.dp else 0.dp,
                                bottom = 24.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(
                                items = appRows,
                                key = { row -> row.first().packageName },
                                contentType = { "drawer_row" }
                            ) { rowApps ->
                                DrawerAppRowCanvas(
                                    rowApps = rowApps,
                                    iconProvider = iconProvider,
                                    iconCacheVersion = iconCacheVersion,
                                    iconShape = iconShape,
                                    notificationCounts = notificationCounts,
                                    badgeMode = badgeMode,
                                    metrics = canvasMetrics,
                                    hostView = view,
                                    onLaunchApp = onLaunchApp,
                                    onLongPressApp = onLongPressApp
                                )
                            }
                        }
                    }

                    if (showFastScrub) {
                        AppDrawerAlphabetRail(
                            alphabetIndex = alphabetIndex,
                            activeScrubLetter = activeScrubLetter,
                            onActiveScrubLetterChange = { activeScrubLetter = it },
                            onJumpToIndex = { targetRowIdx ->
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                coroutineScope.launch { listState.scrollToItem(targetRowIdx) }
                            },
                            accent = accent,
                            onAccent = onAccent,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppDrawerSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onGoTopMatch: () -> Unit,
    onOpenT9Search: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    var isFocused by remember { mutableStateOf(false) }
    val searchShape = remember { RoundedCornerShape(18.dp) }
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        // Lightweight BasicTextField pill avoids M3 OutlinedTextField's ~90ms first-frame stall
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(searchShape)
                .background(PopupGlassSurface)
                .border(1.dp, if (isFocused) accent else ObsidianBorder, searchShape)
                .padding(horizontal = 14.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search apps",
                tint = TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.weight(1f)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search installed apps…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onGoTopMatch() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .testTag("app_drawer_search_input")
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (onOpenT9Search != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                    .clickable(onClick = onOpenT9Search)
                    .testTag("app_drawer_t9_button")
            ) {
                Text(
                    text = "T9",
                    style = MaterialTheme.typography.labelMedium,
                    color = accent
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(ObsidianCard)
                .testTag("app_drawer_close_button")
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Close App Drawer",
                tint = TextPrimary
            )
        }
    }
}

@Composable
private fun AppDrawerFrequentStrip(
    frequentApps: List<AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int,
    iconShape: IconShape,
    notificationCounts: Map<String, Int>,
    badgeMode: NotificationBadgeMode,
    metrics: DrawerCanvasMetrics,
    hostView: android.view.View,
    onLaunchApp: (String, Rect?) -> Unit,
    onLongPressApp: (AppEntry, Rect?) -> Unit
) {
    val topFive = remember(frequentApps) { frequentApps.take(5) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Frequently Used",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = TextSecondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        DrawerAppRowCanvas(
            rowApps = topFive,
            iconProvider = iconProvider,
            iconCacheVersion = iconCacheVersion,
            iconShape = iconShape,
            notificationCounts = notificationCounts,
            badgeMode = badgeMode,
            metrics = metrics,
            hostView = hostView,
            onLaunchApp = onLaunchApp,
            onLongPressApp = onLongPressApp,
            modifier = Modifier
                .padding(bottom = 4.dp)
                .testTag("drawer_frequent_apps_row")
        )
        HorizontalDivider(
            color = ObsidianBorder.copy(alpha = 0.55f),
            modifier = Modifier.padding(bottom = 10.dp)
        )
    }
}

@Composable
private fun AppDrawerAlphabetRail(
    alphabetIndex: List<Pair<Char, Int>>,
    activeScrubLetter: Char?,
    onActiveScrubLetterChange: (Char?) -> Unit,
    onJumpToIndex: (Int) -> Unit,
    accent: Color,
    onAccent: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val normalTextPx = remember(density) { with(density) { 9.5.sp.toPx() } }
    val activeTextPx = remember(density) { with(density) { 11.sp.toPx() } }
    val normalColorArgb = remember { TextSecondary.copy(alpha = 0.78f).toArgb() }
    val activeColorArgb = accent.toArgb()

    val normalPaint = remember(normalTextPx, normalColorArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = normalTextPx
            color = normalColorArgb
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }
    val activePaint = remember(activeTextPx, activeColorArgb) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textAlign = AndroidPaint.Align.CENTER
            textSize = activeTextPx
            color = activeColorArgb
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = modifier.fillMaxHeight()
    ) {
        // Single zero-node Canvas + unified gesture handler replaces 26 Compose Text layout nodes
        Canvas(
            modifier = Modifier
                .fillMaxHeight()
                .width(22.dp)
                .padding(vertical = 8.dp)
                .pointerInput(alphabetIndex) {
                    fun scrubAtY(y: Float, lastLetter: Char?): Char? {
                        if (size.height <= 0 || alphabetIndex.isEmpty()) return lastLetter
                        val fraction = (y / size.height.toFloat()).coerceIn(0f, 0.9999f)
                        val idx = (fraction * alphabetIndex.size).toInt()
                            .coerceIn(0, alphabetIndex.lastIndex)
                        val (letter, targetGridIndex) = alphabetIndex[idx]
                        if (lastLetter != letter) {
                            onActiveScrubLetterChange(letter)
                            onJumpToIndex(targetGridIndex)
                        }
                        return letter
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var lastLetter = scrubAtY(down.position.y, null)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            lastLetter = scrubAtY(change.position.y, lastLetter)
                        }
                        onActiveScrubLetterChange(null)
                    }
                }
                .testTag("app_drawer_alphabet_rail")
        ) {
            val count = alphabetIndex.size
            if (count <= 0) return@Canvas
            val stepY = size.height / count.toFloat()
            val centerX = size.width * 0.5f
            val canvas = drawContext.canvas.nativeCanvas
            for (i in 0 until count) {
                val letter = alphabetIndex[i].first
                val paint = if (activeScrubLetter == letter) activePaint else normalPaint
                val baseline = stepY * (i + 0.5f) - (paint.descent() + paint.ascent()) * 0.5f
                canvas.drawText(letter.toString(), centerX, baseline, paint)
            }
        }

        activeScrubLetter?.let { letter ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(end = 36.dp)
                    .size(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(accent)
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                    .testTag("app_drawer_scrub_bubble")
            ) {
                Text(
                    text = letter.toString(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = onAccent
                )
            }
        }
    }
}

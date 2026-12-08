package com.example.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import com.example.data.DesktopItem
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

/**
 * Represents any draggable launcher item (1x1 Home App, 1x1 Folder, 2x2 Large Folder,
 * 5-slot Dock App, or an App inside an Expanded Folder modal).
 */
@Immutable
sealed interface DragSourceItem {
    val colSpan: Int
    val rowSpan: Int
    val packageNameOrNull: String?
    val itemIdOrNull: String?

    @Immutable
    data class GridApp(val shortcut: DesktopItem.AppShortcut) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = shortcut.packageName
        override val itemIdOrNull: String = shortcut.id
    }

    @Immutable
    data class GridFolder(val folder: DesktopItem.FolderItem) : DragSourceItem {
        override val colSpan: Int get() = folder.colSpan
        override val rowSpan: Int get() = folder.rowSpan
        override val packageNameOrNull: String? = null
        override val itemIdOrNull: String = folder.id
    }

    @Immutable
    data class DockApp(val packageName: String, val slotIndex: Int) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = packageName
        override val itemIdOrNull: String? = null
    }

    @Immutable
    data class ExpandedFolderApp(val folderId: String, val packageName: String) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = packageName
        override val itemIdOrNull: String? = null
    }
}

/**
 * Target drop location under the user's finger during an active drag session.
 */
@Immutable
sealed interface DragHoverTarget {
    @Immutable
    data class GridCell(
        val page: Int,
        val col: Int,
        val row: Int,
        val colSpan: Int,
        val rowSpan: Int
    ) : DragHoverTarget

    @Immutable
    data class DockSlot(val slotIndex: Int) : DragHoverTarget

    @Immutable
    data class AddToExistingFolder(
        val folderId: String,
        val page: Int,
        val col: Int,
        val row: Int,
        val colSpan: Int,
        val rowSpan: Int
    ) : DragHoverTarget

    @Immutable
    data class MergeWithApp(
        val targetShortcut: DesktopItem.AppShortcut,
        val isReadyToMerge: Boolean
    ) : DragHoverTarget
}

/**
 * Unified tap + long-press + 12.dp drag-handoff gesture detector.
 *
 * Behavior:
 * 1. Tapping (releasing before longPressTimeoutMillis without moving past touchSlop) calls [onTap].
 * 2. Holding still for longPressTimeoutMillis triggers [onLongPressMenu] (opening the dark context menu
 *    with haptic feedback) while continuing to track the pointer.
 * 3. The moment the user's finger moves more than [dragThresholdPx] (12.dp) while holding (before releasing),
 *    [onDragStart] fires immediately (which dismisses the context menu and lifts the icon into the 60/120fps
 *    top-level overlay), followed by [onDragMove] on every frame and [onDragEnd] on release.
 */
suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectLauncherTileGestures(
    dragThresholdPx: Float,
    getTileRootBounds: () -> Rect?,
    onTap: () -> Unit,
    onLongPressMenu: () -> Unit,
    onDragStart: (fingerRootPos: Offset, grabOffsetInTile: Offset, tileBounds: Rect) -> Unit,
    onDragMove: (fingerRootPos: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val pointerId = down.id
        val startLocalPos = down.position
        val touchSlop = viewConfiguration.touchSlop
        val longPressTimeout = viewConfiguration.longPressTimeoutMillis

        var releasedBeforeLongPress = false
        var cancelledBeforeLongPress = false

        try {
            withTimeout(longPressTimeout) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == pointerId }
                    if (change == null || !change.pressed) {
                        releasedBeforeLongPress = true
                        break
                    }
                    if (change.isConsumed || (change.position - startLocalPos).getDistance() > touchSlop) {
                        cancelledBeforeLongPress = true
                        break
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            // Long-press threshold reached while finger stayed steady!
        }

        if (releasedBeforeLongPress) {
            onTap()
            return@awaitEachGesture
        }
        if (cancelledBeforeLongPress) {
            return@awaitEachGesture
        }

        // 1. Open the dark context menu with haptic feedback
        onLongPressMenu()

        // 2. Continue tracking pointer while holding: if finger moves > 12.dp, dismiss menu & enter Drag Mode!
        var isDragging = false
        var anchorTileBounds = getTileRootBounds() ?: Rect(Offset.Zero, Offset(140f, 140f))
        val grabOffset = Offset(
            x = startLocalPos.x.coerceIn(0f, anchorTileBounds.width.coerceAtLeast(1f)),
            y = startLocalPos.y.coerceIn(0f, anchorTileBounds.height.coerceAtLeast(1f))
        )
        var currentFingerRootPos = anchorTileBounds.topLeft + startLocalPos

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == pointerId }
            if (change == null) {
                if (isDragging) onDragCancel()
                break
            }
            if (!change.pressed) {
                if (isDragging) {
                    change.consume()
                    onDragEnd()
                }
                break
            }

            val delta = change.positionChange()
            currentFingerRootPos += delta

            if (!isDragging) {
                val distFromStart = (change.position - startLocalPos).getDistance()
                if (distFromStart > dragThresholdPx) {
                    isDragging = true
                    // Refresh tile bounds right before lifting
                    getTileRootBounds()?.let { anchorTileBounds = it }
                    currentFingerRootPos = anchorTileBounds.topLeft + change.position
                    change.consume()
                    onDragStart(currentFingerRootPos, grabOffset, anchorTileBounds)
                }
            } else {
                if (delta != Offset.Zero) {
                    change.consume()
                    onDragMove(currentFingerRootPos)
                } else {
                    change.consume()
                }
            }
        }
    }
}

package com.example.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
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
 * Fossify-style unified Tap + Long-Press Context Menu + 12.dp Drag Handoff gesture detector.
 *
 * CRITICAL FIX for HorizontalPager / parent clickable coexistence:
 * - Once long-press fires at ~380ms, we immediately consume pointer events (`change.consume()`)
 *   so the parent `HorizontalPager` and parent `combinedClickable` NEVER steal or cancel the
 *   pointer stream when the user moves their finger > 12.dp!
 * - Uses jitter-tolerant touchSlop (`maxOf(touchSlop, dragThresholdPx)`) during the 380ms hold
 *   so natural finger micro-tremors on high-DPI Realme/Pixel screens never cancel the long-press.
 */
suspend fun PointerInputScope.detectLauncherTileGestures(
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
        // Allow natural finger micro-movement during the 380ms hold without aborting long-press
        val holdSlop = maxOf(viewConfiguration.touchSlop * 1.35f, dragThresholdPx * 1.25f)
        val longPressTimeoutMs = 380L

        var releasedBeforeLongPress = false
        var swipedBeforeLongPress = false

        try {
            withTimeout(longPressTimeoutMs) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == pointerId }
                    if (change == null || !change.pressed) {
                        releasedBeforeLongPress = true
                        break
                    }
                    val moved = (change.position - startLocalPos).getDistance()
                    if (change.isConsumed || moved > holdSlop) {
                        swipedBeforeLongPress = true
                        break
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            // Long-press threshold reached!
        }

        if (releasedBeforeLongPress) {
            onTap()
            return@awaitEachGesture
        }
        if (swipedBeforeLongPress) {
            // User swiped quickly before 380ms — let HorizontalPager handle page swipe
            return@awaitEachGesture
        }

        // 1. Long-press achieved: Open the dark context menu with haptic feedback
        onLongPressMenu()

        // 2. Track finger while still holding:
        //    IMPORTANT: Consume every move event from here on so HorizontalPager NEVER hijacks
        //    the gesture when the user moves past 12.dp to start dragging!
        var isDragging = false
        var anchorTileBounds = getTileRootBounds() ?: Rect(Offset.Zero, Offset(160f, 180f))
        val grabOffset = Offset(
            x = startLocalPos.x.coerceIn(16f, anchorTileBounds.width.coerceAtLeast(32f) - 16f),
            y = startLocalPos.y.coerceIn(16f, anchorTileBounds.height.coerceAtLeast(32f) - 16f)
        )

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == pointerId }
            if (change == null) {
                if (isDragging) onDragCancel()
                break
            }

            if (!change.pressed) {
                change.consume()
                if (isDragging) {
                    onDragEnd()
                }
                break
            }

            // Always consume while in post-long-press state so parent HorizontalPager never steals the pointer!
            val posDelta = change.positionChange()
            change.consume()

            val currentRootPos = anchorTileBounds.topLeft + change.position

            if (!isDragging) {
                val distFromStart = (change.position - startLocalPos).getDistance()
                if (distFromStart >= dragThresholdPx) {
                    isDragging = true
                    getTileRootBounds()?.let { anchorTileBounds = it }
                    val freshRootPos = anchorTileBounds.topLeft + change.position
                    onDragStart(freshRootPos, grabOffset, anchorTileBounds)
                }
            } else {
                if (posDelta != Offset.Zero) {
                    onDragMove(currentRootPos)
                }
            }
        }
    }
}

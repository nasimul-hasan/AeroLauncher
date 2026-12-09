package com.example.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import com.example.data.DesktopItem

/**
 * Represents any draggable launcher item (1x1 Home App, 1x1 Folder, 2x2 Large Folder,
 * resizable AppWidget, 5-slot Dock App, or an App inside an Expanded Folder modal).
 */
@Immutable
sealed interface DragSourceItem {
    val colSpan: Int
    val rowSpan: Int
    val packageNameOrNull: String?
    val itemIdOrNull: String?
    val sourcePageOrNull: Int?

    @Immutable
    data class GridApp(val shortcut: DesktopItem.AppShortcut) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = shortcut.packageName
        override val itemIdOrNull: String = shortcut.id
        override val sourcePageOrNull: Int = shortcut.page
    }

    @Immutable
    data class GridFolder(val folder: DesktopItem.FolderItem) : DragSourceItem {
        override val colSpan: Int get() = folder.colSpan
        override val rowSpan: Int get() = folder.rowSpan
        override val packageNameOrNull: String? = null
        override val itemIdOrNull: String = folder.id
        override val sourcePageOrNull: Int = folder.page
    }

    @Immutable
    data class GridWidget(val widget: DesktopItem.WidgetItem) : DragSourceItem {
        override val colSpan: Int get() = widget.colSpan
        override val rowSpan: Int get() = widget.rowSpan
        override val packageNameOrNull: String? = null
        override val itemIdOrNull: String = widget.id
        override val sourcePageOrNull: Int = widget.page
    }

    @Immutable
    data class DockApp(val packageName: String, val slotIndex: Int) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = packageName
        override val itemIdOrNull: String? = null
        override val sourcePageOrNull: Int? = null
    }

    @Immutable
    data class ExpandedFolderApp(val folderId: String, val packageName: String) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String = packageName
        override val itemIdOrNull: String? = null
        override val sourcePageOrNull: Int? = null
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
 * Adapted directly from forkyhome-launcher's proven `AppIcon.kt` gesture detector:
 * - Uses Jetpack Compose's `awaitLongPressOrCancellation(down.id)` so parent
 *   `HorizontalPager` and empty-space gestures NEVER cancel or steal the icon long-press!
 * - Converts local pointer events to root screen coordinates via `activeCoords.localToRoot(pos)`
 *   (with `beyondViewportPageCount = 10` on `HorizontalPager` keeping `activeCoords` attached across all pages).
 * - Wraps the pointer tracking loop in `try / finally` so even if a coroutine is ever cancelled
 *   by composition changes, `onDragEnd()` is guaranteed to execute and never leaves a dragged icon stuck!
 */
suspend fun PointerInputScope.detectLauncherTileGestures(
    dragThresholdPx: Float,
    getLayoutCoords: () -> LayoutCoordinates?,
    onTap: () -> Unit,
    onLongPressMenu: () -> Unit,
    onDragStart: (fingerRootPos: Offset, grabOffsetInTile: Offset, tileBounds: Rect) -> Unit,
    onDragMove: (fingerRootPos: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val longPress = awaitLongPressOrCancellation(down.id)

        if (longPress == null) {
            val up = currentEvent.changes.firstOrNull { it.id == down.id }
            if (up != null && !up.pressed &&
                (up.position - down.position).getDistance() <= viewConfiguration.touchSlop
            ) {
                up.consume()
                onTap()
            }
            return@awaitEachGesture
        }

        // Long-press succeeded! Consume immediately so parent HorizontalPager never steals the gesture.
        longPress.consume()
        currentEvent.changes.forEach { it.consume() }
        onLongPressMenu()

        var dragging = false
        var finishedHandled = false
        val startPos = longPress.position
        val coords = getLayoutCoords()
        val initialBounds = if (coords != null && coords.isAttached) {
            coords.boundsInRoot()
        } else {
            Rect(Offset.Zero, Offset(160f, 180f))
        }
        val grabOffset = Offset(
            x = startPos.x.coerceIn(0f, initialBounds.width.coerceAtLeast(1f)),
            y = startPos.y.coerceIn(0f, initialBounds.height.coerceAtLeast(1f))
        )

        fun LayoutCoordinates?.toRootPos(local: Offset): Offset {
            return if (this != null && this.isAttached) {
                this.localToRoot(local)
            } else {
                initialBounds.topLeft + local
            }
        }
        val initialStartRoot = coords.toRootPos(startPos)

        try {
            var cancelled = false
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    change.consume()
                    break
                }

                val activeCoords = getLayoutCoords() ?: coords
                val rootPos = activeCoords.toRootPos(change.position)
                val movedDist = (rootPos - initialStartRoot).getDistance()

                if (!dragging && movedDist > dragThresholdPx) {
                    dragging = true
                    onDragStart(rootPos, grabOffset, initialBounds)
                    onDragMove(rootPos)
                } else if (dragging) {
                    onDragMove(rootPos)
                }
                change.consume()
            }

            if (dragging) {
                finishedHandled = true
                // Even if pointer event ended abnormally, commit the drop at the last known target
                // rather than leaving the item stranded or snapping back unexpectedly.
                if (cancelled) onDragEnd() else onDragEnd()
            }
        } finally {
            if (dragging && !finishedHandled) {
                finishedHandled = true
                onDragEnd()
            }
        }
    }
}

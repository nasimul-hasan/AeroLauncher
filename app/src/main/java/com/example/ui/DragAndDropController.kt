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
 * Lightweight mutable holder for LayoutCoordinates (ported from forkyhome-launcher's AppIconRef)
 * so `.onPlaced` updates coordinates without triggering Compose state invalidations or recompositions.
 */
class TileCoordsHolder(var coords: LayoutCoordinates? = null)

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
 * Ported directly from forkyhome-launcher's `AppIcon.kt` & `FolderIcon` gesture detector:
 * - Uses `awaitFirstDown(requireUnconsumed = false)` + `awaitLongPressOrCancellation(down.id)`.
 * - The instant long-press succeeds, `onPressHoldChange(true)` locks `HorizontalPager` scrolling
 *   BEFORE any finger movement occurs, and `onLongPressMenu()` opens the dark popup menu.
 * - Uses `movedDist = (change.position - startLocalPos).getDistance() > dragThresholdPx`
 *   (4.dp..6.dp, smaller than Android's 8.dp touchSlop) to immediately dismiss the popup menu
 *   and lift the tile into 60/120fps Drag Mode.
 */
suspend fun PointerInputScope.detectLauncherTileGestures(
    dragThresholdPx: Float,
    getLayoutCoords: () -> LayoutCoordinates?,
    onTap: (localDownPos: Offset) -> Unit,
    onPressHoldChange: (Boolean) -> Unit = {},
    onLongPressMenu: () -> Unit,
    onDragStart: (fingerRootPos: Offset, grabOffsetInTile: Offset, tileBounds: Rect) -> Unit,
    onDragMove: (fingerRootPos: Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downLocalPos = down.position
        val longPress = awaitLongPressOrCancellation(down.id)

        if (longPress == null) {
            val up = currentEvent.changes.firstOrNull { it.id == down.id }
            if (up != null && !up.pressed &&
                (up.position - downLocalPos).getDistance() <= viewConfiguration.touchSlop
            ) {
                up.consume()
                onTap(downLocalPos)
            }
            return@awaitEachGesture
        }

        // Long-press succeeded! Consume immediately and lock HorizontalPager via onPressHoldChange(true).
        longPress.consume()
        currentEvent.changes.forEach { it.consume() }
        onPressHoldChange(true)
        onLongPressMenu()

        var dragging = false
        var finishedHandled = false
        val startLocalPos = longPress.position
        val coords = getLayoutCoords()
        val initialBounds = if (coords != null && coords.isAttached) {
            coords.boundsInRoot()
        } else {
            Rect(Offset.Zero, Offset(160f, 180f))
        }
        val grabOffset = Offset(
            x = startLocalPos.x.coerceIn(0f, initialBounds.width.coerceAtLeast(1f)),
            y = startLocalPos.y.coerceIn(0f, initialBounds.height.coerceAtLeast(1f))
        )

        fun LayoutCoordinates?.toRootPos(local: Offset): Offset {
            return if (this != null && this.isAttached) {
                this.localToRoot(local)
            } else {
                initialBounds.topLeft + local
            }
        }

        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    change.consume()
                    break
                }

                val movedDist = (change.position - startLocalPos).getDistance()
                val activeCoords = getLayoutCoords() ?: coords
                val rootPos = activeCoords.toRootPos(change.position)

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
                onDragEnd()
            }
        } finally {
            onPressHoldChange(false)
            if (dragging && !finishedHandled) {
                finishedHandled = true
                onDragEnd()
            }
        }
    }
}

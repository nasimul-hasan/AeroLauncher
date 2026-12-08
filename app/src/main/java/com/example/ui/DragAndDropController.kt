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

fun LayoutCoordinates?.toRootPos(localPos: Offset): Offset {
    val c = this
    return if (c != null && c.isAttached) {
        c.localToRoot(localPos)
    } else {
        localPos
    }
}

/**
 * Adapted directly from forkyhome-launcher's proven `AppIcon.kt` gesture detector:
 * - Uses Jetpack Compose's battle-tested `awaitLongPressOrCancellation(down.id)` so parent
 *   `HorizontalPager` and empty-space gestures NEVER cancel or steal the icon long-press!
 * - The instant `longPress` succeeds:
 *   1. Consumes `longPress` and `currentEvent.changes`.
 *   2. Calls [onLongPressMenu] (which triggers haptic feedback and opens the dark context menu).
 *   3. Loops on `awaitPointerEvent()` while the finger remains held down:
 *      - The moment `(change.position - startLocalPos).getDistance() > dragThresholdPx` (12.dp),
 *        calls [onDragStart] (which immediately dismisses the dark context menu and lifts the
 *        icon into the 60/120fps overlay layer) and tracks every move via `coords.localToRoot(...)`.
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

            val movedDist = (change.position - startLocalPos).getDistance()
            val activeCoords = getLayoutCoords() ?: coords
            val rootPos = activeCoords.toRootPos(change.position)

            if (!dragging && movedDist > dragThresholdPx) {
                dragging = true
                val freshBounds = if (activeCoords != null && activeCoords.isAttached) {
                    activeCoords.boundsInRoot()
                } else {
                    initialBounds
                }
                onDragStart(rootPos, grabOffset, freshBounds)
                onDragMove(rootPos)
            } else if (dragging) {
                onDragMove(rootPos)
            }
            change.consume()
        }

        if (dragging) {
            if (cancelled) onDragCancel() else onDragEnd()
        }
    }
}

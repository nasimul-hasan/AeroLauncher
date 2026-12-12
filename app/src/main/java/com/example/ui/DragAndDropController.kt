package com.example.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.unit.dp
import com.example.data.DesktopItem
import com.example.util.MyBugLog
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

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
    data class GridPinnedShortcut(val shortcut: DesktopItem.PinnedShortcut) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String? = null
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

    @Immutable
    data class PopupShortcut(val shortcut: com.example.data.AppShortcutItem) : DragSourceItem {
        override val colSpan: Int = 1
        override val rowSpan: Int = 1
        override val packageNameOrNull: String? = null
        override val itemIdOrNull: String? = null
        override val sourcePageOrNull: Int? = null
    }
}

/**
 * Top drag-bar drop actions (Pixel Launcher / Realme UI / Nova Launcher style).
 */
enum class DragTopAction {
    APP_INFO,
    UNINSTALL,
    REMOVE_FROM_HOME,
    REMOVE_SHORTCUT,
    REMOVE_FOLDER,
    REMOVE_WIDGET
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

    @Immutable
    data class TopAction(val action: DragTopAction) : DragHoverTarget
}

/**
 * Holds a single in-flight spring snap-back animation from release position to target cell coordinates.
 */
@Immutable
data class SnapBackAnimationState(
    val source: DragSourceItem,
    val hoverTarget: DragHoverTarget? = null,
    val fromOffset: Offset,
    val targetOffset: Offset,
    val tileWidthPx: Float,
    val tileHeightPx: Float,
    val onCommit: () -> Unit
)

/**
 * Zero-recomposition state holder for active Drag-and-Drop sessions.
 *
 * - `fingerPos` is read ONLY inside the top-level DragFloatingOverlay's `graphicsLayer {}`
 *   (draw/layer phase) and inside the 50ms edge-scroll polling loop — so moving the finger
 *   across the screen triggers ZERO recompositions of HomeScreen or DesktopPageGrid!
 * - `activePointerId` is tracked directly by the root `HomeScreen` `Box` (`PointerEventPass.Initial`)
 *   so scrolling across pages with `beyondViewportPageCount = 1` NEVER loses the pointer or freezes
 *   when the source tile's page leaves the viewport.
 */
@Stable
class DragOverlayState {
    var activeSource by mutableStateOf<DragSourceItem?>(null)
    var fingerPos by mutableStateOf(Offset.Zero)
    var hoverTarget by mutableStateOf<DragHoverTarget?>(null)
    var isPressHeld by mutableStateOf(false)
    var hasExitedExpandedFolder by mutableStateOf(true)
    var hoveringAppShortcutId by mutableStateOf<String?>(null)
    var mergeRingReady by mutableStateOf(false)
    var snapBack by mutableStateOf<SnapBackAnimationState?>(null)

    // Non-state geometry fields read during drag without invalidating composition
    var grabOffset: Offset = Offset.Zero
    var tileWidthPx: Float = 160f
    var tileHeightPx: Float = 180f
    var activePointerId: PointerId? = null
    var expandedFolderCardBounds: Rect? = null

    val isDragging: Boolean
        get() = activeSource != null

    fun reset() {
        activeSource = null
        hoverTarget = null
        isPressHeld = false
        hasExitedExpandedFolder = true
        hoveringAppShortcutId = null
        mergeRingReady = false
        activePointerId = null
        grabOffset = Offset.Zero
    }
}

/**
 * Reliable long-press + drag detector adapted from forkyhome-launcher's `AppIcon.kt`:
 * - Uses `awaitFirstDown(requireUnconsumed = false)` + `awaitLongPressOrCancellation(down.id)`.
 * - The instant long-press succeeds, `onPressHoldChange(true)` locks `HorizontalPager` scrolling
 *   BEFORE any finger movement occurs, and `onLongPressMenu()` opens the dark popup menu.
 * - The moment finger moves more than `dragThresholdPx` (12.dp), `onDragStart` hands off active
 *   pointer tracking to the root `HomeScreen` `Box` (`activePointerId = down.id`) so cross-page
 *   dragging survives source-page disposal seamlessly!
 */
suspend fun PointerInputScope.detectLauncherTileGestures(
    dragThresholdPx: Float,
    getLayoutCoords: () -> LayoutCoordinates?,
    onTap: (localDownPos: Offset) -> Unit,
    onPressedChange: (Boolean) -> Unit = {},
    onPreLongPressHint: () -> Unit = {},
    onPressHoldChange: (Boolean) -> Unit = {},
    onLongPressMenu: (tileBounds: Rect?) -> Unit,
    onDragStart: (pointerId: PointerId, fingerRootPos: Offset, grabOffsetInTile: Offset, tileBounds: Rect) -> Unit,
    onDragMove: (fingerRootPos: Offset) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onDragCancel: () -> Unit = {},
    isRootTrackingDrag: () -> Boolean = { false }
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val downLocalPos = down.position
        val scrollSlopPx = viewConfiguration.touchSlop
        val tapSlopPx = maxOf(scrollSlopPx * 1.6f, 20.dp.toPx())
        var lastKnownPos = downLocalPos
        var releasedAsTap = false
        var abortedForScroll = false
        var pressFeedbackActive = false
        var longPressChange: PointerInputChange? = null

        val totalLongPressMs = viewConfiguration.longPressTimeoutMillis.coerceAtLeast(250L)
        // Phase 0 (60ms): horizontal page swipes cross touchSlop within ~25-50ms and exit cleanly
        // with ZERO Compose state writes, ZERO tile recomposition, and ZERO page RenderNode invalidation!
        // Phase 1 (next ~100ms): deliberate press/hold engages tactile 0.93f scale bounce.
        // Phase 2 (remaining ms): prefetches app shortcuts off-thread ~240ms before popup opens.
        val pressConfirmMs = 60L
        val preHintMs = 100L.coerceAtMost((totalLongPressMs - pressConfirmMs) / 2L).coerceAtLeast(40L)
        val remainingLongPressMs = (totalLongPressMs - pressConfirmMs - preHintMs).coerceAtLeast(100L)

        var completedBeforeLongPress = false
        try {
            for (phase in 0..2) {
                if (phase == 1) {
                    pressFeedbackActive = true
                    onPressedChange(true)
                } else if (phase == 2) {
                    onPreLongPressHint()
                }
                val phaseTimeoutMs = when (phase) {
                    0 -> pressConfirmMs
                    1 -> preHintMs
                    else -> remainingLongPressMs
                }
                val endedInPhase = withTimeoutOrNull(phaseTimeoutMs) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            abortedForScroll = true
                            break
                        }
                        lastKnownPos = change.position
                        val delta = change.position - downLocalPos
                        val dist = delta.getDistance()

                        if (!change.pressed) {
                            // Finger lifted before long-press timeout -> trigger tap immediately on 1st click
                            // unless an ancestor vertical swipe already claimed this release.
                            if (!change.isConsumed && dist <= tapSlopPx) {
                                change.consume()
                                releasedAsTap = true
                            }
                            break
                        }

                        // Yield cleanly to HorizontalPager / vertical swipe if user moves past scroll slop
                        if (dist > scrollSlopPx && (abs(delta.x) > scrollSlopPx || dist > tapSlopPx)) {
                            abortedForScroll = true
                            break
                        }

                        // Multi-touch cancels single-tile tap/long-press
                        if (event.changes.count { it.pressed } > 1) {
                            abortedForScroll = true
                            break
                        }
                        longPressChange = change
                    }
                    true
                }
                if (endedInPhase != null) {
                    completedBeforeLongPress = true
                    break
                }
            }
        } finally {
            if (pressFeedbackActive) {
                onPressedChange(false)
            }
        }

        if (releasedAsTap) {
            MyBugLog.d("TAP") { "Tile 1st-tap fired pointer=${down.id.value} local=(${downLocalPos.x.toInt()},${downLocalPos.y.toInt()})" }
            onTap(downLocalPos)
            return@awaitEachGesture
        }

        if (completedBeforeLongPress || abortedForScroll) {
            return@awaitEachGesture
        }

        // Long-press timeout elapsed while finger stayed pressed on this tile!
        val lpPos = longPressChange?.position ?: lastKnownPos
        currentEvent.changes.forEach { it.consume() }
        onPressHoldChange(true)
        val coords = getLayoutCoords()
        val initialBounds = if (coords != null && coords.isAttached) {
            coords.boundsInRoot()
        } else {
            Rect(Offset.Zero, Offset(160f, 180f))
        }
        onLongPressMenu(if (coords != null && coords.isAttached) initialBounds else null)
        MyBugLog.d("DRAG") {
            "Tile longPress pointer=${down.id.value} local=(${lpPos.x.toInt()},${lpPos.y.toInt()})"
        }

        var dragging = false
        var handedOffToRoot = false
        var finishedHandled = false
        val startLocalPos = lpPos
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

                // Once root Box owns active drag tracking, let root handle all moves/up cleanly
                // even if this tile's page scrolls away and gets disposed.
                if (handedOffToRoot) {
                    change.consume()
                    continue
                }

                val movedDist = (change.position - startLocalPos).getDistance()
                val activeCoords = getLayoutCoords() ?: coords
                val rootPos = activeCoords.toRootPos(change.position)

                if (!dragging && movedDist > dragThresholdPx) {
                    dragging = true
                    MyBugLog.d("DRAG") {
                        "Tile crossed threshold=${dragThresholdPx.toInt()}px dist=${movedDist.toInt()}px -> handoff pointer=${down.id.value} root=(${rootPos.x.toInt()},${rootPos.y.toInt()})"
                    }
                    onDragStart(down.id, rootPos, grabOffset, initialBounds)
                    if (isRootTrackingDrag()) {
                        handedOffToRoot = true
                    } else {
                        onDragMove(rootPos)
                    }
                } else if (dragging) {
                    onDragMove(rootPos)
                }
                change.consume()
            }

            if (dragging && !handedOffToRoot && !isRootTrackingDrag()) {
                finishedHandled = true
                onDragEnd()
            }
        } finally {
            // Once handed off to root, root's PointerEventPass.Initial exclusively owns UP/reset.
            if (!handedOffToRoot && !isRootTrackingDrag()) {
                onPressHoldChange(false)
                if (dragging && !finishedHandled) {
                    finishedHandled = true
                    MyBugLog.w("DRAG") { "Tile gesture finally fallback -> onDragEnd (root not tracking)" }
                    onDragEnd()
                }
            } else {
                MyBugLog.d("DRAG") { "Tile coroutine exited cleanly (root owns pointer=${down.id.value})" }
            }
        }
    }
}

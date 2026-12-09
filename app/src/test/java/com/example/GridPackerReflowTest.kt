package com.example

import com.example.data.DesktopItem
import com.example.data.GridPacker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridPackerReflowTest {

    @Test
    fun previewReflowOffsets_swaps1x1IconOnSamePage() {
        val dragged = DesktopItem.AppShortcut("app_a", "com.a", page = 1, col = 0, row = 0)
        val target = DesktopItem.AppShortcut("app_b", "com.b", page = 1, col = 2, row = 1)
        val items = listOf(dragged, target)

        val deltas = GridPacker.previewReflowOffsets(
            items = items,
            page = 1,
            draggedItemId = dragged.id,
            hoverCol = 2,
            hoverRow = 1,
            showClockHeader = true
        )

        // Target at (2, 1) should slide smoothly into dragged item's vacated cell (0, 0) -> delta (-2, -1)
        assertEquals(mapOf(target.id to (-2 to -1)), deltas)
    }

    @Test
    fun previewReflowOffsets_shifts1x1IconFromExternalDragToNearestFreeCell() {
        val occupant = DesktopItem.AppShortcut("app_b", "com.b", page = 1, col = 0, row = 0)
        val items = listOf(occupant)

        val deltas = GridPacker.previewReflowOffsets(
            items = items,
            page = 1,
            draggedItemId = null, // External drag from Dock or Expanded Folder
            hoverCol = 0,
            hoverRow = 0,
            showClockHeader = true
        )

        assertTrue(deltas.containsKey(occupant.id))
        val (dx, dy) = deltas.getValue(occupant.id)
        // Nearest free cell from (0, 0) has Manhattan distance 1
        assertEquals(1, kotlin.math.abs(dx) + kotlin.math.abs(dy))
    }

    @Test
    fun previewReflowOffsets_neverDisplaces2x2LargeFolder() {
        val dragged = DesktopItem.AppShortcut("app_a", "com.a", page = 1, col = 0, row = 0)
        val largeFolder = DesktopItem.FolderItem(
            id = "folder_large",
            name = "Social",
            appPackages = listOf("com.x", "com.y"),
            isLarge = true,
            page = 1,
            col = 2,
            row = 1
        )
        val items = listOf(dragged, largeFolder)

        // Hover any of the 4 cells occupied by the 2x2 Large Folder
        for (c in 2..3) {
            for (r in 1..2) {
                val deltas = GridPacker.previewReflowOffsets(
                    items = items,
                    page = 1,
                    draggedItemId = dragged.id,
                    hoverCol = c,
                    hoverRow = r,
                    showClockHeader = true
                )
                assertTrue("2x2 Large Folder must never be displaced at ($c,$r)", deltas.isEmpty())
            }
        }
    }

    @Test
    fun previewReflowOffsets_neverDisplacesMultiCellWidget() {
        val dragged = DesktopItem.AppShortcut("app_a", "com.a", page = 1, col = 0, row = 0)
        val widget = DesktopItem.WidgetItem(
            id = "widget_1",
            appWidgetId = 42,
            providerPackage = "com.weather",
            label = "Weather",
            page = 1,
            col = 1,
            row = 2,
            colSpan = 4,
            rowSpan = 2
        )
        val items = listOf(dragged, widget)

        val deltas = GridPacker.previewReflowOffsets(
            items = items,
            page = 1,
            draggedItemId = dragged.id,
            hoverCol = 3,
            hoverRow = 2,
            showClockHeader = true
        )

        assertTrue("Multi-cell Widget must never be displaced", deltas.isEmpty())
    }
}

package com.example

import android.content.Context
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.data.GridPacker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `app name matches AeroLauncher`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AeroLauncher", appName)
    }

    @Test
    fun `enlarging folder to 2x2 preserves all items without overlap`() {
        val apps = (1..12).map { i ->
            AppEntry("com.test.app$i", "com.test.app$i/.Main", "App $i")
        }
        val initial = GridPacker.packInitialApps(apps, emptyList(), showClockHeader = true)
        val withFolder = GridPacker.createFolderAtPage(
            items = initial.items,
            name = "Tools",
            appPackages = listOf("com.test.app1", "com.test.app2", "com.test.app3"),
            isLarge = false,
            preferredPage = 0,
            showClockHeader = true
        )
        val folder = withFolder.filterIsInstance<DesktopItem.FolderItem>().first()
        val enlarged = GridPacker.toggleFolderSize(
            items = withFolder,
            folderId = folder.id,
            makeLarge = true,
            showClockHeader = true
        )
        val enlargedFolder = enlarged.filterIsInstance<DesktopItem.FolderItem>().first()
        assertTrue(enlargedFolder.isLarge)
        assertEquals(2, enlargedFolder.colSpan)
        assertEquals(2, enlargedFolder.rowSpan)
        assertEquals(10, enlarged.size)
    }

    @Test
    fun `drag and drop grid swap and dock 5-slot swap preserve all apps`() {
        val apps = (1..10).map { i ->
            AppEntry("com.test.app$i", "com.test.app$i/.Main", "App $i")
        }
        val initialDock = (1..5).map { "com.test.app$it" }
        val packed = GridPacker.packInitialApps(apps, initialDock, showClockHeader = false)
        assertEquals(5, packed.dockPackages.size)
        assertEquals(5, packed.items.size)

        // Swap first two grid items
        val first = packed.items[0]
        val second = packed.items[1]
        val swappedGrid = GridPacker.dropGridItemOnCell(
            items = packed.items,
            itemId = first.id,
            targetPage = second.page,
            targetCol = second.col,
            targetRow = second.row,
            showClockHeader = false
        )
        val movedFirst = swappedGrid.first { it.id == first.id }
        val movedSecond = swappedGrid.first { it.id == second.id }
        assertEquals(second.col, movedFirst.col)
        assertEquals(first.col, movedSecond.col)

        // Drop a grid app onto a full 5-slot Dock at slot 2 -> swaps with slot 2
        val gridApp = swappedGrid.filterIsInstance<DesktopItem.AppShortcut>().first()
        val oldDockSlot2Pkg = packed.dockPackages[2]
        val (afterDockSwapItems, afterDockSwapDock) = GridPacker.dropAppOnDock(
            items = swappedGrid,
            dockPackages = packed.dockPackages,
            draggedPackage = gridApp.packageName,
            sourceItemId = gridApp.id,
            sourceFolderId = null,
            sourceDockIndex = null,
            targetDockSlot = 2,
            fallbackPage = 0,
            showClockHeader = false
        )
        assertEquals(5, afterDockSwapDock.size)
        assertEquals(gridApp.packageName, afterDockSwapDock[2])
        assertTrue(afterDockSwapItems.any { it is DesktopItem.AppShortcut && it.packageName == oldDockSlot2Pkg })
    }

    @Test
    fun `drag to merge two 1x1 apps creates a folder at target cell`() {
        val a = DesktopItem.AppShortcut("app_a", "com.test.a", page = 0, col = 1, row = 2)
        val b = DesktopItem.AppShortcut("app_b", "com.test.b", page = 0, col = 3, row = 4)
        val (mergedItems, _) = GridPacker.mergeAppsIntoFolder(
            items = listOf(a, b),
            dockPackages = emptyList(),
            draggedPackage = a.packageName,
            sourceItemId = a.id,
            sourceFolderId = null,
            isFromDock = false,
            targetShortcutId = b.id
        )
        assertEquals(1, mergedItems.size)
        val folder = mergedItems.first() as? DesktopItem.FolderItem
        assertNotNull(folder)
        assertEquals(3, folder!!.col)
        assertEquals(4, folder.row)
        assertEquals(listOf("com.test.b", "com.test.a"), folder.appPackages)
    }

    @Test
    fun `cross-page drag across 4 pages and widget resize preserve layout and serialize cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = com.example.data.LauncherStorage(context)

        val apps = (1..35).map { i ->
            AppEntry("com.test.app$i", "com.test.app$i/.Main", "App $i")
        }
        val packed = GridPacker.packInitialApps(apps, emptyList(), showClockHeader = false)
        val firstItem = packed.items.first { it.page == 0 }

        // Drag item from Page 0 all the way to Page 3 (4th page)
        val afterCrossPageDrag = GridPacker.dropGridItemOnCell(
            items = packed.items,
            itemId = firstItem.id,
            targetPage = 3,
            targetCol = 2,
            targetRow = 3,
            showClockHeader = false
        )
        val landedOnPage4 = afterCrossPageDrag.first { it.id == firstItem.id }
        assertEquals(3, landedOnPage4.page)
        assertEquals(2, landedOnPage4.col)
        assertEquals(3, landedOnPage4.row)

        // Add a 2x2 Widget on Page 0 and resize it to 4x2 without overlapping apps
        val withWidget = GridPacker.placeWidgetAtPage(
            items = afterCrossPageDrag,
            appWidgetId = 777,
            providerPackage = "com.android.deskclock",
            label = "Clock",
            colSpan = 2,
            rowSpan = 2,
            preferredPage = 0,
            showClockHeader = false
        )
        val widget = withWidget.filterIsInstance<DesktopItem.WidgetItem>().first { it.appWidgetId == 777 }
        val resizedItems = GridPacker.resizeWidget(
            items = withWidget,
            widgetId = widget.id,
            newCol = 0,
            newRow = 0,
            newColSpan = 4,
            newRowSpan = 2,
            showClockHeader = false
        )
        val resizedWidget = resizedItems.filterIsInstance<DesktopItem.WidgetItem>().first { it.id == widget.id }
        assertEquals(4, resizedWidget.colSpan)
        assertEquals(2, resizedWidget.rowSpan)

        // Export and re-import JSON backup
        val layout = com.example.data.PersistedLayout(
            items = resizedItems,
            dockPackages = listOf("com.test.app1", "com.test.app2"),
            pageCount = GridPacker.computePageCount(resizedItems)
        )
        val settings = com.example.data.LauncherSettings(
            showHomeLabels = false,
            lockDesktop = true,
            hiddenApps = setOf("com.test.secret")
        )
        val json = storage.exportBackupJson(layout, settings)
        val restored = storage.importBackupJson(json)
        assertNotNull(restored)
        assertEquals(false, restored!!.second.showHomeLabels)
        assertEquals(true, restored.second.lockDesktop)
        assertTrue("com.test.secret" in restored.second.hiddenApps)
        assertTrue(restored.first.items.any { it is DesktopItem.WidgetItem && it.appWidgetId == 777 })
    }

    @Test
    fun `tile coords holder and drag source items preserve coordinates and metadata cleanly`() {
        val shortcut = DesktopItem.AppShortcut("app_com.test.app1", "com.test.app1", page = 0, col = 1, row = 2)
        val source = com.example.ui.DragSourceItem.GridApp(shortcut)
        val holder = com.example.ui.TileCoordsHolder()
        assertEquals(1, source.colSpan)
        assertEquals(1, source.rowSpan)
        assertEquals("com.test.app1", source.packageNameOrNull)
        assertEquals("app_com.test.app1", source.itemIdOrNull)
        assertEquals(null, holder.coords)
    }

    @Test
    fun `untrusted backup json clamps extreme coordinates, lengths, and rejects oversized payloads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = com.example.data.LauncherStorage(context)

        val longLabel = "A".repeat(500)
        val craftedJson = """
            {
              "version": 7,
              "layout": {
                "pageCount": 999999,
                "dock": ["com.a", "com.b", "com.c", "com.d", "com.e", "com.f", "com.g"],
                "items": [
                  {"type": "app", "id": "a1", "packageName": "com.a", "page": 999999, "col": -5, "row": 99},
                  {"type": "folder", "id": "f1", "name": "$longLabel", "isLarge": true, "page": -3, "col": 99, "row": 99, "apps": ["com.a", "com.b"]},
                  {"type": "widget", "id": "w1", "appWidgetId": 42, "providerPackage": "com.w", "label": "$longLabel", "page": 500, "col": 4, "row": 5, "colSpan": 3, "rowSpan": 3}
                ]
              },
              "settings": {
                "handleSizeDp": "NaN",
                "handleOpacity": 999.0,
                "customAppLabels": {"com.a": "$longLabel"}
              }
            }
        """.trimIndent()

        val restored = storage.importBackupJson(craftedJson)
        assertNotNull(restored)
        val (layout, settings) = restored!!
        assertEquals(com.example.data.MAX_DOCK_APPS, layout.dockPackages.size)
        assertTrue(layout.pageCount <= com.example.data.LauncherStorage.MAX_IMPORT_PAGES)
        val app = layout.items.filterIsInstance<DesktopItem.AppShortcut>().first()
        assertEquals(com.example.data.LauncherStorage.MAX_IMPORT_PAGES - 1, app.page)
        assertEquals(0, app.col)
        assertEquals(com.example.data.MAX_GRID_ROWS - 1, app.row)

        val folder = layout.items.filterIsInstance<DesktopItem.FolderItem>().first()
        assertEquals(com.example.data.LauncherStorage.MAX_LABEL_LEN, folder.name.length)
        assertEquals(0, folder.page)
        assertTrue(folder.col <= com.example.data.MAX_GRID_COLUMNS - 2)
        assertTrue(folder.row <= com.example.data.MAX_GRID_ROWS - 2)

        val widget = layout.items.filterIsInstance<DesktopItem.WidgetItem>().first()
        assertTrue(widget.col + widget.colSpan <= com.example.data.MAX_GRID_COLUMNS)
        assertTrue(widget.row + widget.rowSpan <= com.example.data.MAX_GRID_ROWS)

        assertTrue(settings.handleSizeDp.isFinite())
        assertEquals(88f, settings.handleSizeDp, 0.01f)
        assertEquals(0.90f, settings.handleOpacity, 0.01f)
        assertEquals(com.example.data.LauncherStorage.MAX_LABEL_LEN, settings.customAppLabels["com.a"]!!.length)

        // Oversized > 1 MiB backup string must be rejected cleanly
        val hugePayload = "{" + " ".repeat(com.example.data.LauncherStorage.MAX_BACKUP_BYTES + 16) + "}"
        assertEquals(null, storage.importBackupJson(hugePayload))
    }

    @Test
    fun `icon pack appfilter full parser extracts items, dynamic calendars, and mask layers`() {
        val xml = """
            <resources>
                <iconback img1="iconback_1" img2="iconback_2" />
                <iconmask img1="iconmask_1" />
                <iconupon img1="iconupon_1" />
                <scale factor="0.82" />
                <item component="ComponentInfo{com.whatsapp/com.whatsapp.Main}" drawable="whatsapp_custom" />
                <calendar component="ComponentInfo{com.google.android.calendar/com.android.calendar.AllInOneActivity}" prefix="calendar_" />
            </resources>
        """.trimIndent()

        val parser = android.util.Xml.newPullParser()
        parser.setInput(java.io.StringReader(xml))
        val parsed = com.example.data.AppFilterParseResult()
        com.example.data.IconPackManager.parseAppFilterXmlFull(parser, parsed)
        val maskSpec = parsed.toMaskSpec()

        assertEquals("whatsapp_custom", parsed.componentToDrawable["com.whatsapp/com.whatsapp.Main"])
        assertEquals("whatsapp_custom", parsed.packageToDrawable["com.whatsapp"])
        assertEquals(
            "calendar_",
            parsed.calendarComponentPrefixes["com.google.android.calendar/com.android.calendar.AllInOneActivity"]
        )
        assertEquals("calendar_", parsed.calendarPackagePrefixes["com.google.android.calendar"])
        assertEquals(listOf("iconback_1", "iconback_2"), maskSpec.iconBacks)
        assertEquals(listOf("iconmask_1"), maskSpec.iconMasks)
        assertEquals(listOf("iconupon_1"), maskSpec.iconUpons)
        assertEquals(0.82f, maskSpec.scaleFactor, 0.001f)
        assertTrue(maskSpec.hasMasking)
    }

    @Test
    fun `pinning system shortcut preserves existing 5-slot dock and home items without duplicates`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = com.example.data.LauncherStorage(context)
        val dock = listOf("com.phone", "com.messages", "com.chrome", "com.camera", "com.whatsapp")
        val initialItems = listOf(
            DesktopItem.AppShortcut("app_1", "com.notes", page = 0, col = 0, row = 2),
            DesktopItem.FolderItem(
                id = "folder_1",
                name = "Social",
                appPackages = listOf("com.telegram", "com.instagram"),
                isLarge = true,
                page = 0,
                col = 1,
                row = 2
            )
        )
        storage.saveLayout(
            com.example.data.PersistedLayout(
                items = initialItems,
                dockPackages = dock,
                pageCount = 1
            )
        )

        val afterFirstPin = PinShortcutBridge.persistPinnedShortcutSafely(
            storage = storage,
            packageName = "com.android.chrome",
            shortcutId = "web_1",
            label = "GitHub"
        )
        assertEquals(dock, afterFirstPin.dockPackages)
        assertEquals(3, afterFirstPin.items.size)
        val pinned = afterFirstPin.items.filterIsInstance<DesktopItem.PinnedShortcut>()
        assertEquals(1, pinned.size)
        assertEquals("GitHub", pinned.first().label)

        // Pinning the same shortcut again deduplicates cleanly while preserving Dock & items
        val afterRepeatPin = PinShortcutBridge.persistPinnedShortcutSafely(
            storage = storage,
            packageName = "com.android.chrome",
            shortcutId = "web_1",
            label = "GitHub Home"
        )
        assertEquals(dock, afterRepeatPin.dockPackages)
        assertEquals(3, afterRepeatPin.items.size)
        assertEquals(
            "GitHub",
            afterRepeatPin.items.filterIsInstance<DesktopItem.PinnedShortcut>().first().label
        )

        // Reloading from disk confirms Dock and all desktop items survived intact
        val reloaded = storage.loadLayout()
        assertNotNull(reloaded)
        assertEquals(dock, reloaded!!.dockPackages)
        assertEquals(3, reloaded.items.size)
    }

    @Test
    fun `shrinking grid from 5x6 to 4x5 reflows out-of-bounds items cleanly and persists grid settings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storage = com.example.data.LauncherStorage(context)

        val apps = (1..30).map { i ->
            AppEntry("com.grid.app$i", "com.grid.app$i/.Main", "App $i")
        }
        val packed5x6 = GridPacker.packInitialApps(
            apps = apps,
            dockPackages = emptyList(),
            showClockHeader = false,
            gridCols = 5,
            gridRows = 6
        )
        // Confirm some apps start in col 4 and row 5
        assertTrue(packed5x6.items.any { it.col == 4 })
        assertTrue(packed5x6.items.any { it.row == 5 })

        // Shrink to 4x5 via reconcileWithInstalledApps -> zero out-of-bounds, zero overlaps, all 30 preserved
        val reflowed4x5 = GridPacker.reconcileWithInstalledApps(
            layout = packed5x6,
            installedApps = apps,
            showClockHeader = false,
            appDrawerEnabled = false,
            gridCols = 4,
            gridRows = 5
        )
        assertEquals(30, reflowed4x5.items.size)
        assertTrue(reflowed4x5.items.all { it.col in 0..3 && it.row in 0..4 })
        val occupied = reflowed4x5.items.map { Triple(it.page, it.col, it.row) }
        assertEquals(occupied.size, occupied.toSet().size)

        // Expand to 5x7 and verify backup round-trip persists custom grid & icon scale
        val customSettings = com.example.data.LauncherSettings(
            gridColumns = 5,
            gridRows = 7,
            iconScale = 1.10f
        )
        val json = storage.exportBackupJson(reflowed4x5, customSettings)
        val restored = storage.importBackupJson(json)
        assertNotNull(restored)
        assertEquals(5, restored!!.second.gridColumns)
        assertEquals(7, restored.second.gridRows)
        assertEquals(1.10f, restored.second.iconScale, 0.001f)
    }

    @Test
    fun `dragged popup shortcut drops at exact cell and shifts colliding icon without overlap`() {
        val existing = listOf(
            DesktopItem.AppShortcut("app_1", "com.test.a", page = 0, col = 2, row = 2),
            DesktopItem.AppShortcut("app_2", "com.test.b", page = 0, col = 0, row = 0)
        )
        val updated = GridPacker.placePinnedShortcutAtCell(
            items = existing,
            packageName = "com.whatsapp",
            shortcutId = "chat_42",
            label = "Mom",
            targetPage = 0,
            targetCol = 2,
            targetRow = 2,
            showClockHeader = false,
            gridCols = 5,
            gridRows = 6
        )
        assertEquals(3, updated.size)
        val pinned = updated.filterIsInstance<DesktopItem.PinnedShortcut>().first()
        assertEquals(0, pinned.page)
        assertEquals(2, pinned.col)
        assertEquals(2, pinned.row)
        val occupied = updated.map { Triple(it.page, it.col, it.row) }
        assertEquals(3, occupied.toSet().size)
    }

    @Test
    fun `multi-select batch move transfers selected items cleanly to target page without overlap`() {
        val items = listOf(
            DesktopItem.AppShortcut("a1", "com.a1", page = 0, col = 0, row = 0),
            DesktopItem.AppShortcut("a2", "com.a2", page = 0, col = 1, row = 0),
            DesktopItem.AppShortcut("a3", "com.a3", page = 1, col = 0, row = 0),
            DesktopItem.AppShortcut("stay", "com.stay", page = 0, col = 2, row = 0)
        )
        val moved = GridPacker.batchMoveItemsToPage(
            items = items,
            itemIds = setOf("a1", "a2", "a3"),
            targetPage = 2,
            showClockHeader = false,
            gridCols = 4,
            gridRows = 5
        )
        assertEquals(4, moved.size)
        val onPage2 = moved.filter { it.page == 2 }
        assertEquals(3, onPage2.size)
        assertEquals(0, moved.first { it.id == "stay" }.page)
        val occupied = moved.map { Triple(it.page, it.col, it.row) }
        assertEquals(4, occupied.toSet().size)
    }
}



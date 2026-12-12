package com.example.data

import java.util.UUID
import kotlin.math.abs

/**
 * 2D occupancy grid engine for AeroLauncher's 5x6 home screen pages.
 * Keeps 1x1 shortcuts/folders and 2x2 Large Folders cleanly packed with zero collisions
 * across taps, resizes, and smooth Drag-and-Drop operations.
 */
object GridPacker {

    fun minRowForPage(page: Int, showClockHeader: Boolean): Int {
        return if (page == 0 && showClockHeader) PAGE_ONE_HEADER_ROWS else 0
    }

    fun buildOccupancy(
        items: List<DesktopItem>,
        page: Int,
        showClockHeader: Boolean,
        ignoreItemId: String? = null,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Array<BooleanArray> {
        val grid = Array(gridRows) { BooleanArray(gridCols) }
        val minRow = minRowForPage(page, showClockHeader).coerceAtMost(gridRows)
        for (r in 0 until minRow) {
            for (c in 0 until gridCols) {
                grid[r][c] = true
            }
        }
        items.forEach { item ->
            if (item.page == page && item.id != ignoreItemId) {
                markOccupied(grid, item.col, item.row, item.colSpan, item.rowSpan, gridCols, gridRows)
            }
        }
        return grid
    }

    private fun markOccupied(
        grid: Array<BooleanArray>,
        col: Int,
        row: Int,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ) {
        for (r in row until (row + rowSpan).coerceAtMost(gridRows)) {
            for (c in col until (col + colSpan).coerceAtMost(gridCols)) {
                if (r >= 0 && c >= 0) {
                    grid[r][c] = true
                }
            }
        }
    }

    private fun fits(
        grid: Array<BooleanArray>,
        col: Int,
        row: Int,
        colSpan: Int,
        rowSpan: Int,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Boolean {
        if (col < 0 || row < 0) return false
        if (col + colSpan > gridCols || row + rowSpan > gridRows) return false
        for (r in row until row + rowSpan) {
            for (c in col until col + colSpan) {
                if (grid[r][c]) return false
            }
        }
        return true
    }

    fun findNextFreeSpot(
        items: List<DesktopItem>,
        startPage: Int,
        colSpan: Int,
        rowSpan: Int,
        showClockHeader: Boolean,
        ignoreItemId: String? = null,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Triple<Int, Int, Int> {
        var page = startPage.coerceAtLeast(0)
        val safeColSpan = colSpan.coerceIn(1, gridCols)
        val safeRowSpan = rowSpan.coerceIn(1, gridRows)
        while (page < 64) {
            val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId, gridCols, gridRows)
            val startRow = minRowForPage(page, showClockHeader)
            for (r in startRow..(gridRows - safeRowSpan)) {
                for (c in 0..(gridCols - safeColSpan)) {
                    if (fits(grid, c, r, safeColSpan, safeRowSpan, gridCols, gridRows)) {
                        return Triple(page, c, r)
                    }
                }
            }
            page++
        }
        return Triple(page, 0, 0)
    }

    /**
     * Finds the nearest free spot on [preferredPage] closest to ([anchorCol], [anchorRow]),
     * falling back to subsequent pages if the preferred page has no space.
     */
    fun findNearestFreeSpot(
        items: List<DesktopItem>,
        preferredPage: Int,
        anchorCol: Int,
        anchorRow: Int,
        colSpan: Int,
        rowSpan: Int,
        showClockHeader: Boolean,
        ignoreItemId: String? = null,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Triple<Int, Int, Int> {
        val page = preferredPage.coerceAtLeast(0)
        val safeColSpan = colSpan.coerceIn(1, gridCols)
        val safeRowSpan = rowSpan.coerceIn(1, gridRows)
        val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId, gridCols, gridRows)
        val startRow = minRowForPage(page, showClockHeader)

        var bestCol = -1
        var bestRow = -1
        var bestDist = Int.MAX_VALUE

        for (r in startRow..(gridRows - safeRowSpan)) {
            for (c in 0..(gridCols - safeColSpan)) {
                if (fits(grid, c, r, safeColSpan, safeRowSpan, gridCols, gridRows)) {
                    val dist = abs(c - anchorCol) + abs(r - anchorRow)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestCol = c
                        bestRow = r
                    }
                }
            }
        }

        if (bestCol >= 0 && bestRow >= 0) {
            return Triple(page, bestCol, bestRow)
        }
        return findNextFreeSpot(
            items = items,
            startPage = page + 1,
            colSpan = safeColSpan,
            rowSpan = safeRowSpan,
            showClockHeader = showClockHeader,
            ignoreItemId = ignoreItemId,
            gridCols = gridCols,
            gridRows = gridRows
        )
    }

    fun itemAtCell(
        items: List<DesktopItem>,
        page: Int,
        col: Int,
        row: Int,
        ignoreItemId: String? = null
    ): DesktopItem? {
        return items.firstOrNull { item ->
            item.page == page &&
                item.id != ignoreItemId &&
                col in item.col until (item.col + item.colSpan) &&
                row in item.row until (item.row + item.rowSpan)
        }
    }

    /**
     * Computes live 1x1 neighbor reflow cell deltas `(deltaCol, deltaRow)` while hovering a
     * dragged 1x1 icon over an occupied 1x1 cell (outside the center folder-merge zone).
     * Strictly keeps 2x2 Large Folders and multi-cell Widgets collision-safe (never displaced).
     */
    fun previewReflowOffsets(
        items: List<DesktopItem>,
        page: Int,
        draggedItemId: String?,
        hoverCol: Int,
        hoverRow: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Map<String, Pair<Int, Int>> {
        val occupant = itemAtCell(
            items = items,
            page = page,
            col = hoverCol,
            row = hoverRow,
            ignoreItemId = draggedItemId
        ) ?: return emptyMap()

        // Keep 2x2 Large Folders and multi-cell Widgets collision-safe — never reflow them!
        if (occupant.colSpan != 1 || occupant.rowSpan != 1) return emptyMap()

        val dragged = draggedItemId?.let { id -> items.firstOrNull { it.id == id } }
        val minRow = minRowForPage(page, showClockHeader)

        // If dragging a 1x1 item on the same page, smoothly swap the displaced icon into the vacated spot
        if (dragged != null &&
            dragged.page == page &&
            dragged.colSpan == 1 &&
            dragged.rowSpan == 1 &&
            dragged.row >= minRow
        ) {
            val dCol = dragged.col - occupant.col
            val dRow = dragged.row - occupant.row
            if (dCol != 0 || dRow != 0) {
                return mapOf(occupant.id to (dCol to dRow))
            }
            return emptyMap()
        }

        // Otherwise slide the displaced 1x1 icon to the nearest free 1x1 spot on the same page
        val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId = draggedItemId, gridCols = gridCols, gridRows = gridRows)
        if (hoverRow in 0 until gridRows && hoverCol in 0 until gridCols) {
            grid[hoverRow][hoverCol] = true
        }
        var bestCol = -1
        var bestRow = -1
        var bestDist = Int.MAX_VALUE
        for (r in minRow until gridRows) {
            for (c in 0 until gridCols) {
                if (!grid[r][c]) {
                    val dist = abs(c - occupant.col) + abs(r - occupant.row)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestCol = c
                        bestRow = r
                    }
                }
            }
        }
        if (bestCol >= 0 && bestRow >= 0 && (bestCol != occupant.col || bestRow != occupant.row)) {
            return mapOf(occupant.id to ((bestCol - occupant.col) to (bestRow - occupant.row)))
        }
        return emptyMap()
    }

    /**
     * Moves or swaps a dragged Home Grid item (1x1 shortcut, 1x1 folder, or 2x2 Large Folder)
     * onto ([targetPage], [targetCol], [targetRow]) cleanly without ever overlapping 2x2 Large Folders.
     */
    fun dropGridItemOnCell(
        items: List<DesktopItem>,
        itemId: String,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val item = items.firstOrNull { it.id == itemId } ?: return items
        val clampedPage = targetPage.coerceAtLeast(0)
        val minRow = minRowForPage(clampedPage, showClockHeader)
        val clampedCol = targetCol.coerceIn(0, (gridCols - item.colSpan).coerceAtLeast(0))
        val clampedRow = targetRow.coerceIn(minRow, (gridRows - item.rowSpan).coerceAtLeast(minRow))

        if (item.page == clampedPage && item.col == clampedCol && item.row == clampedRow) {
            return items
        }

        val moved = relocateItem(item, clampedPage, clampedCol, clampedRow)
        val others = items.filter { it.id != itemId }
        val colliding = others.filter { it.page == clampedPage && overlaps(moved, it) }

        if (colliding.isEmpty()) {
            return others + moved
        }

        // Clean 1-for-1 swap when dropping onto a single same-sized item
        if (colliding.size == 1) {
            val other = colliding.first()
            if (other.colSpan == item.colSpan && other.rowSpan == item.rowSpan) {
                val origMinRow = minRowForPage(item.page, showClockHeader)
                if (item.row >= origMinRow &&
                    item.col + other.colSpan <= gridCols &&
                    item.row + other.rowSpan <= gridRows
                ) {
                    val swappedOther = relocateItem(other, item.page, item.col, item.row)
                    val remaining = others.filter { it.id != other.id }
                    val conflictOnOrig = remaining.any { it.page == swappedOther.page && overlaps(swappedOther, it) }
                    if (!conflictOnOrig) {
                        return remaining + moved + swappedOther
                    }
                }
            }
        }

        // Shift / displace colliding items cleanly (never overlapping any 2x2 Large Folder)
        val placed = others.filterNot { it in colliding }.toMutableList()
        placed.add(moved)

        val origGrid = buildOccupancy(placed, item.page, showClockHeader, gridCols = gridCols, gridRows = gridRows)
        val origMinRow = minRowForPage(item.page, showClockHeader)

        // Place larger items (2x2) first so they claim valid 2x2 spaces before 1x1 items fill gaps
        val sortedDisplaced = colliding.sortedByDescending { it.colSpan * it.rowSpan }
        sortedDisplaced.forEach { displaced ->
            val canUseOrigSpot = item.row >= origMinRow &&
                fits(origGrid, item.col, item.row, displaced.colSpan, displaced.rowSpan, gridCols, gridRows)
            if (canUseOrigSpot) {
                val relocated = relocateItem(displaced, item.page, item.col, item.row)
                placed.add(relocated)
                markOccupied(origGrid, relocated.col, relocated.row, relocated.colSpan, relocated.rowSpan, gridCols, gridRows)
            } else {
                val (p, c, r) = findNearestFreeSpot(
                    items = placed,
                    preferredPage = clampedPage,
                    anchorCol = displaced.col,
                    anchorRow = displaced.row,
                    colSpan = displaced.colSpan,
                    rowSpan = displaced.rowSpan,
                    showClockHeader = showClockHeader,
                    gridCols = gridCols,
                    gridRows = gridRows
                )
                placed.add(relocateItem(displaced, p, c, r))
            }
        }

        return placed
    }

    /**
     * Merges a dragged 1x1 app (from Home Grid, Dock, or another Folder) with a target 1x1 AppShortcut
     * to create a new 1x1 Folder right at the target shortcut's cell.
     */
    fun mergeAppsIntoFolder(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetShortcutId: String
    ): Pair<List<DesktopItem>, List<String>> {
        val target = items.filterIsInstance<DesktopItem.AppShortcut>()
            .firstOrNull { it.id == targetShortcutId } ?: return items to dockPackages

        if (target.packageName == draggedPackage) return items to dockPackages

        val updatedDock = if (isFromDock) {
            dockPackages.filterNot { it == draggedPackage }
        } else {
            dockPackages
        }

        val cleanedItems = items
            .filterNot { it.id == target.id || (sourceItemId != null && it.id == sourceItemId) }
            .mapNotNull { item ->
                if (sourceFolderId != null && item is DesktopItem.FolderItem && item.id == sourceFolderId) {
                    val remaining = item.appPackages.filterNot { it == draggedPackage }
                    if (remaining.isEmpty()) null else item.copy(appPackages = remaining)
                } else {
                    item
                }
            }

        val newFolder = DesktopItem.FolderItem(
            id = "folder_${UUID.randomUUID().toString().take(8)}",
            name = "Folder",
            appPackages = listOf(target.packageName, draggedPackage).distinct(),
            isLarge = false,
            page = target.page,
            col = target.col,
            row = target.row
        )
        return (cleanedItems + newFolder) to updatedDock
    }

    /**
     * Adds a dragged 1x1 app (from Home Grid, Dock, or another Folder) directly into an existing
     * 1x1 or 2x2 Large Folder.
     */
    fun addDraggedAppToFolder(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetFolderId: String
    ): Pair<List<DesktopItem>, List<String>> {
        if (sourceFolderId == targetFolderId) return items to dockPackages
        val targetExists = items.any { it is DesktopItem.FolderItem && it.id == targetFolderId }
        if (!targetExists) return items to dockPackages

        val updatedDock = if (isFromDock) {
            dockPackages.filterNot { it == draggedPackage }
        } else {
            dockPackages
        }

        val updatedItems = items
            .filterNot { sourceItemId != null && it.id == sourceItemId }
            .mapNotNull { item ->
                when {
                    item is DesktopItem.FolderItem && item.id == targetFolderId -> {
                        item.copy(appPackages = (item.appPackages + draggedPackage).distinct())
                    }
                    sourceFolderId != null && item is DesktopItem.FolderItem && item.id == sourceFolderId -> {
                        val remaining = item.appPackages.filterNot { it == draggedPackage }
                        if (remaining.isEmpty()) null else item.copy(appPackages = remaining)
                    }
                    else -> item
                }
            }

        return updatedItems to updatedDock
    }

    /**
     * Drops a 1x1 app onto the 5-slot Dock Bar.
     * - Reorders cleanly if dragged from within the Dock.
     * - Inserts into the target slot if Dock has < 5 apps.
     * - Swaps with the targeted Dock slot if Dock already has 5 apps, placing the displaced Dock app
     *   into the vacated Home Grid cell (or nearest free spot).
     */
    fun dropAppOnDock(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        draggedPackage: String,
        sourceItemId: String?,
        sourceFolderId: String?,
        sourceDockIndex: Int?,
        targetDockSlot: Int,
        fallbackPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Pair<List<DesktopItem>, List<String>> {
        val dock = dockPackages.toMutableList()

        // Reorder within Dock
        if (sourceDockIndex != null && sourceDockIndex in dock.indices) {
            val clampedSlot = targetDockSlot.coerceIn(0, dock.lastIndex)
            if (clampedSlot == sourceDockIndex) return items to dockPackages
            val pkg = dock.removeAt(sourceDockIndex)
            dock.add(clampedSlot, pkg)
            return items to dock
        }

        val sourceShortcut = sourceItemId?.let { id ->
            items.filterIsInstance<DesktopItem.AppShortcut>().firstOrNull { it.id == id }
        }

        // Remove source app from Home Grid or source Folder
        val updatedItems = items
            .filterNot { it is DesktopItem.AppShortcut && (it.id == sourceItemId || it.packageName == draggedPackage) }
            .mapNotNull { item ->
                if (sourceFolderId != null && item is DesktopItem.FolderItem && item.id == sourceFolderId) {
                    val remaining = item.appPackages.filterNot { it == draggedPackage }
                    if (remaining.isEmpty()) null else item.copy(appPackages = remaining)
                } else {
                    item
                }
            }
            .toMutableList()

        // If already in dock, just reposition it
        val existingDockIdx = dock.indexOf(draggedPackage)
        if (existingDockIdx >= 0) {
            dock.removeAt(existingDockIdx)
            val insertIdx = targetDockSlot.coerceIn(0, dock.size)
            dock.add(insertIdx, draggedPackage)
            return updatedItems to dock
        }

        if (dock.size < MAX_DOCK_APPS) {
            val insertIdx = targetDockSlot.coerceIn(0, dock.size)
            dock.add(insertIdx, draggedPackage)
            return updatedItems to dock
        }

        // Dock is full (5 apps): swap with targeted slot!
        val slotIdx = targetDockSlot.coerceIn(0, dock.lastIndex)
        val displacedPkg = dock[slotIdx]
        dock[slotIdx] = draggedPackage

        // Place displaced Dock app into vacated grid spot (or nearest free spot on current page)
        val alreadyOnGrid = updatedItems.any {
            (it is DesktopItem.AppShortcut && it.packageName == displacedPkg) ||
                (it is DesktopItem.FolderItem && displacedPkg in it.appPackages)
        }
        if (!alreadyOnGrid) {
            val targetPlacement = if (sourceShortcut != null) {
                val grid = buildOccupancy(updatedItems, sourceShortcut.page, showClockHeader, gridCols = gridCols, gridRows = gridRows)
                val minRow = minRowForPage(sourceShortcut.page, showClockHeader)
                if (sourceShortcut.row >= minRow && fits(grid, sourceShortcut.col, sourceShortcut.row, 1, 1, gridCols, gridRows)) {
                    Triple(sourceShortcut.page, sourceShortcut.col, sourceShortcut.row)
                } else {
                    findNearestFreeSpot(
                        items = updatedItems,
                        preferredPage = sourceShortcut.page,
                        anchorCol = sourceShortcut.col,
                        anchorRow = sourceShortcut.row,
                        colSpan = 1,
                        rowSpan = 1,
                        showClockHeader = showClockHeader,
                        gridCols = gridCols,
                        gridRows = gridRows
                    )
                }
            } else {
                findNextFreeSpot(
                    items = updatedItems,
                    startPage = fallbackPage,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showClockHeader,
                    gridCols = gridCols,
                    gridRows = gridRows
                )
            }
            updatedItems.add(
                DesktopItem.AppShortcut(
                    id = "app_$displacedPkg",
                    packageName = displacedPkg,
                    page = targetPlacement.first,
                    col = targetPlacement.second,
                    row = targetPlacement.third
                )
            )
        }

        return updatedItems to dock
    }

    /**
     * Drops an app dragged out of the Dock or out of an Expanded Folder onto a Home Grid cell,
     * cleanly shifting any occupied item using the grid packer without overlapping 2x2 folders.
     */
    fun dropExternalAppOnGrid(
        items: List<DesktopItem>,
        dockPackages: List<String>,
        draggedPackage: String,
        sourceFolderId: String?,
        isFromDock: Boolean,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): Pair<List<DesktopItem>, List<String>> {
        val updatedDock = if (isFromDock) {
            dockPackages.filterNot { it == draggedPackage }
        } else {
            dockPackages
        }

        val cleanedItems = items
            .filterNot { it is DesktopItem.AppShortcut && it.packageName == draggedPackage }
            .mapNotNull { item ->
                if (sourceFolderId != null && item is DesktopItem.FolderItem && item.id == sourceFolderId) {
                    val remaining = item.appPackages.filterNot { it == draggedPackage }
                    if (remaining.isEmpty()) null else item.copy(appPackages = remaining)
                } else {
                    item
                }
            }

        val clampedPage = targetPage.coerceAtLeast(0)
        val minRow = minRowForPage(clampedPage, showClockHeader)
        val clampedCol = targetCol.coerceIn(0, (gridCols - 1).coerceAtLeast(0))
        val clampedRow = targetRow.coerceIn(minRow, (gridRows - 1).coerceAtLeast(minRow))

        val newShortcut = DesktopItem.AppShortcut(
            id = "app_$draggedPackage",
            packageName = draggedPackage,
            page = clampedPage,
            col = clampedCol,
            row = clampedRow
        )

        val colliding = cleanedItems.filter { it.page == clampedPage && overlaps(newShortcut, it) }
        if (colliding.isEmpty()) {
            return (cleanedItems + newShortcut) to updatedDock
        }

        // If landing on a 2x2 Large Folder, avoid displacing the 2x2 folder — place at nearest free cell
        if (colliding.any { it.colSpan > 1 || it.rowSpan > 1 }) {
            val (p, c, r) = findNearestFreeSpot(
                items = cleanedItems,
                preferredPage = clampedPage,
                anchorCol = clampedCol,
                anchorRow = clampedRow,
                colSpan = 1,
                rowSpan = 1,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            return (cleanedItems + newShortcut.copy(page = p, col = c, row = r)) to updatedDock
        }

        // Shift occupied 1x1 item(s) to nearest free cell
        val placed = cleanedItems.filterNot { it in colliding }.toMutableList()
        placed.add(newShortcut)
        colliding.forEach { displaced ->
            val (p, c, r) = findNearestFreeSpot(
                items = placed,
                preferredPage = clampedPage,
                anchorCol = displaced.col,
                anchorRow = displaced.row,
                colSpan = displaced.colSpan,
                rowSpan = displaced.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            placed.add(relocateItem(displaced, p, c, r))
        }
        return placed to updatedDock
    }

    fun packInitialApps(
        apps: List<AppEntry>,
        dockPackages: List<String>,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): PersistedLayout {
        val dockSet = dockPackages.toSet()
        val items = mutableListOf<DesktopItem>()
        apps.filter { it.packageName !in dockSet }.forEach { app ->
            val (page, col, row) = findNextFreeSpot(
                items = items,
                startPage = 0,
                colSpan = 1,
                rowSpan = 1,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            items.add(
                DesktopItem.AppShortcut(
                    id = "app_${app.packageName}",
                    packageName = app.packageName,
                    page = page,
                    col = col,
                    row = row
                )
            )
        }
        return PersistedLayout(
            items = items,
            dockPackages = dockPackages.take(MAX_DOCK_APPS),
            pageCount = computePageCount(items)
        )
    }

    fun reconcileWithInstalledApps(
        layout: PersistedLayout,
        installedApps: List<AppEntry>,
        showClockHeader: Boolean,
        appDrawerEnabled: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): PersistedLayout {
        val installedSet = installedApps.map { it.packageName }.toSet()
        val validDock = layout.dockPackages.filter { it in installedSet }.distinct().take(MAX_DOCK_APPS)
        val cleanedItems = mutableListOf<DesktopItem>()
        val placedPackages = mutableSetOf<String>()
        placedPackages.addAll(validDock)

        layout.items.forEach { item ->
            when (item) {
                is DesktopItem.AppShortcut -> {
                    if (item.packageName in installedSet && item.packageName !in validDock) {
                        cleanedItems.add(item)
                        placedPackages.add(item.packageName)
                    }
                }
                is DesktopItem.PinnedShortcut -> {
                    if (item.packageName in installedSet) {
                        cleanedItems.add(item)
                    }
                }
                is DesktopItem.FolderItem -> {
                    val remaining = item.appPackages.filter { it in installedSet }.distinct()
                    if (remaining.isNotEmpty()) {
                        cleanedItems.add(item.copy(appPackages = remaining))
                        placedPackages.addAll(remaining)
                    }
                }
                is DesktopItem.WidgetItem -> {
                    val safeSpanC = item.colSpan.coerceIn(1, gridCols)
                    val safeSpanR = item.rowSpan.coerceIn(1, gridRows)
                    cleanedItems.add(item.copy(colSpan = safeSpanC, rowSpan = safeSpanR))
                }
            }
        }

        val safeItems = resolveBoundsAndHeaderCollisions(
            items = cleanedItems,
            showClockHeader = showClockHeader,
            gridCols = gridCols,
            gridRows = gridRows
        ).toMutableList()

        if (!appDrawerEnabled) {
            installedApps.filter { it.packageName !in placedPackages }.forEach { app ->
                val (page, col, row) = findNextFreeSpot(
                    items = safeItems,
                    startPage = 0,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showClockHeader,
                    gridCols = gridCols,
                    gridRows = gridRows
                )
                safeItems.add(
                    DesktopItem.AppShortcut(
                        id = "app_${app.packageName}",
                        packageName = app.packageName,
                        page = page,
                        col = col,
                        row = row
                    )
                )
            }
        }

        return PersistedLayout(
            items = safeItems,
            dockPackages = validDock,
            pageCount = computePageCount(safeItems)
        )
    }

    fun resolveHeaderCollisions(
        items: List<DesktopItem>,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        return resolveBoundsAndHeaderCollisions(items, showClockHeader, gridCols, gridRows)
    }

    private fun resolveBoundsAndHeaderCollisions(
        items: List<DesktopItem>,
        showClockHeader: Boolean,
        gridCols: Int,
        gridRows: Int
    ): List<DesktopItem> {
        val staying = mutableListOf<DesktopItem>()
        val needsRelocation = mutableListOf<DesktopItem>()
        items.forEach { item ->
            val minRow = minRowForPage(item.page, showClockHeader)
            val outOfBounds = item.col < 0 ||
                item.row < minRow ||
                item.col + item.colSpan > gridCols ||
                item.row + item.rowSpan > gridRows
            val overlapsExisting = staying.any { it.page == item.page && overlaps(it, item) }
            if (outOfBounds || overlapsExisting) {
                needsRelocation.add(item)
            } else {
                staying.add(item)
            }
        }
        if (needsRelocation.isEmpty()) return items
        needsRelocation.sortedByDescending { it.colSpan * it.rowSpan }.forEach { item ->
            val (p, c, r) = findNearestFreeSpot(
                items = staying,
                preferredPage = item.page,
                anchorCol = item.col.coerceIn(0, (gridCols - item.colSpan).coerceAtLeast(0)),
                anchorRow = item.row.coerceIn(minRowForPage(item.page, showClockHeader), (gridRows - item.rowSpan).coerceAtLeast(0)),
                colSpan = item.colSpan,
                rowSpan = item.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            staying.add(relocateItem(item, p, c, r))
        }
        return staying
    }

    fun toggleFolderSize(
        items: List<DesktopItem>,
        folderId: String,
        makeLarge: Boolean,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val target = items.filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == folderId } ?: return items

        if (target.isLarge == makeLarge) return items

        if (!makeLarge) {
            return items.map {
                if (it.id == folderId && it is DesktopItem.FolderItem) {
                    it.copy(isLarge = false)
                } else {
                    it
                }
            }
        }

        val minRow = minRowForPage(target.page, showClockHeader)
        val anchorCol = target.col.coerceIn(0, (gridCols - 2).coerceAtLeast(0))
        val anchorRow = target.row.coerceIn(minRow, (gridRows - 2).coerceAtLeast(minRow))
        val enlarged = target.copy(isLarge = true, col = anchorCol, row = anchorRow)

        val remaining = items.filter { it.id != folderId }
        val nonOverlapping = mutableListOf<DesktopItem>(enlarged)
        val displaced = mutableListOf<DesktopItem>()

        remaining.forEach { other ->
            if (other.page == enlarged.page && overlaps(enlarged, other)) {
                displaced.add(other)
            } else {
                nonOverlapping.add(other)
            }
        }

        displaced.forEach { item ->
            val (p, c, r) = findNextFreeSpot(
                items = nonOverlapping,
                startPage = enlarged.page,
                colSpan = item.colSpan,
                rowSpan = item.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            nonOverlapping.add(relocateItem(item, p, c, r))
        }

        return nonOverlapping
    }

    fun moveItemToPage(
        items: List<DesktopItem>,
        itemId: String,
        targetPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val item = items.firstOrNull { it.id == itemId } ?: return items
        val others = items.filter { it.id != itemId }
        val (p, c, r) = findNextFreeSpot(
            items = others,
            startPage = targetPage.coerceAtLeast(0),
            colSpan = item.colSpan,
            rowSpan = item.rowSpan,
            showClockHeader = showClockHeader,
            gridCols = gridCols,
            gridRows = gridRows
        )
        return others + relocateItem(item, p, c, r)
    }

    fun batchMoveItemsToPage(
        items: List<DesktopItem>,
        itemIds: Set<String>,
        targetPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        if (itemIds.isEmpty()) return items
        val toMove = items.filter { it.id in itemIds }
            .sortedWith(compareByDescending<DesktopItem> { it.colSpan * it.rowSpan }.thenBy { it.page }.thenBy { it.row }.thenBy { it.col })
        if (toMove.isEmpty()) return items
        val placed = items.filterNot { it.id in itemIds }.toMutableList()
        val safeTarget = targetPage.coerceAtLeast(0)
        toMove.forEach { item ->
            val (p, c, r) = findNextFreeSpot(
                items = placed,
                startPage = safeTarget,
                colSpan = item.colSpan,
                rowSpan = item.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            placed.add(relocateItem(item, p, c, r))
        }
        return placed
    }

    fun createFolderAtPage(
        items: List<DesktopItem>,
        name: String,
        appPackages: List<String>,
        isLarge: Boolean,
        preferredPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val pkgSet = appPackages.toSet()
        val filtered = items.filterNot {
            it is DesktopItem.AppShortcut && it.packageName in pkgSet
        }
        val span = if (isLarge) 2 else 1
        val (p, c, r) = findNextFreeSpot(
            items = filtered,
            startPage = preferredPage.coerceAtLeast(0),
            colSpan = span,
            rowSpan = span,
            showClockHeader = showClockHeader,
            gridCols = gridCols,
            gridRows = gridRows
        )
        val folder = DesktopItem.FolderItem(
            id = "folder_${UUID.randomUUID().toString().take(8)}",
            name = name.ifBlank { "Folder" },
            appPackages = appPackages.distinct(),
            isLarge = isLarge,
            page = p,
            col = c,
            row = r
        )
        return filtered + folder
    }

    fun removeFolderAndRestoreApps(
        items: List<DesktopItem>,
        folderId: String,
        dockPackages: List<String>,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val folder = items.filterIsInstance<DesktopItem.FolderItem>()
            .firstOrNull { it.id == folderId } ?: return items
        val dockSet = dockPackages.toSet()
        val updated = items.filter { it.id != folderId }.toMutableList()
        val alreadyOnDesktop = updated.flatMap {
            when (it) {
                is DesktopItem.AppShortcut -> listOf(it.packageName)
                is DesktopItem.PinnedShortcut -> emptyList()
                is DesktopItem.FolderItem -> it.appPackages
                is DesktopItem.WidgetItem -> emptyList()
            }
        }.toSet()

        folder.appPackages
            .filter { it !in dockSet && it !in alreadyOnDesktop }
            .forEach { pkg ->
                val (p, c, r) = findNextFreeSpot(
                    items = updated,
                    startPage = folder.page,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showClockHeader,
                    gridCols = gridCols,
                    gridRows = gridRows
                )
                updated.add(
                    DesktopItem.AppShortcut(
                        id = "app_$pkg",
                        packageName = pkg,
                        page = p,
                        col = c,
                        row = r
                    )
                )
            }
        return updated
    }

    fun placeWidgetAtPage(
        items: List<DesktopItem>,
        appWidgetId: Int,
        providerPackage: String,
        label: String,
        colSpan: Int,
        rowSpan: Int,
        preferredPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val safeColSpan = colSpan.coerceIn(1, gridCols)
        val safeRowSpan = rowSpan.coerceIn(1, gridRows)
        val (p, c, r) = findNextFreeSpot(
            items = items,
            startPage = preferredPage.coerceAtLeast(0),
            colSpan = safeColSpan,
            rowSpan = safeRowSpan,
            showClockHeader = showClockHeader,
            gridCols = gridCols,
            gridRows = gridRows
        )
        val widget = DesktopItem.WidgetItem(
            id = "widget_$appWidgetId",
            appWidgetId = appWidgetId,
            providerPackage = providerPackage,
            label = label.ifBlank { "Widget" },
            page = p,
            col = c,
            row = r,
            colSpan = safeColSpan,
            rowSpan = safeRowSpan
        )
        return items + widget
    }

    fun resizeWidget(
        items: List<DesktopItem>,
        widgetId: String,
        newCol: Int,
        newRow: Int,
        newColSpan: Int,
        newRowSpan: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val target = items.filterIsInstance<DesktopItem.WidgetItem>()
            .firstOrNull { it.id == widgetId } ?: return items

        val minRow = minRowForPage(target.page, showClockHeader)
        val safeColSpan = newColSpan.coerceIn(1, gridCols)
        val safeRowSpan = newRowSpan.coerceIn(1, (gridRows - minRow).coerceAtLeast(1))
        val safeCol = newCol.coerceIn(0, (gridCols - safeColSpan).coerceAtLeast(0))
        val safeRow = newRow.coerceIn(minRow, (gridRows - safeRowSpan).coerceAtLeast(minRow))

        val resized = target.copy(
            col = safeCol,
            row = safeRow,
            colSpan = safeColSpan,
            rowSpan = safeRowSpan
        )
        val others = items.filter { it.id != widgetId }
        val nonOverlapping = mutableListOf<DesktopItem>(resized)
        val displaced = mutableListOf<DesktopItem>()

        others.forEach { other ->
            if (other.page == resized.page && overlaps(resized, other)) {
                displaced.add(other)
            } else {
                nonOverlapping.add(other)
            }
        }

        displaced.sortedByDescending { it.colSpan * it.rowSpan }.forEach { item ->
            val (p, c, r) = findNearestFreeSpot(
                items = nonOverlapping,
                preferredPage = resized.page,
                anchorCol = item.col,
                anchorRow = item.row,
                colSpan = item.colSpan,
                rowSpan = item.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            nonOverlapping.add(relocateItem(item, p, c, r))
        }
        return nonOverlapping
    }

    fun computePageCount(items: List<DesktopItem>): Int {
        return maxOf(1, (items.maxOfOrNull { it.page } ?: 0) + 1)
    }

    private fun overlaps(a: DesktopItem, b: DesktopItem): Boolean {
        val aRight = a.col + a.colSpan
        val aBottom = a.row + a.rowSpan
        val bRight = b.col + b.colSpan
        val bBottom = b.row + b.rowSpan
        return a.col < bRight && aRight > b.col && a.row < bBottom && aBottom > b.row
    }

    fun placePinnedShortcutAtPage(
        items: List<DesktopItem>,
        packageName: String,
        shortcutId: String,
        label: String,
        preferredPage: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val existing = items.filterIsInstance<DesktopItem.PinnedShortcut>()
            .firstOrNull { it.packageName == packageName && it.shortcutId == shortcutId }
        if (existing != null) return items
        val (p, c, r) = findNextFreeSpot(
            items = items,
            startPage = preferredPage.coerceAtLeast(0),
            colSpan = 1,
            rowSpan = 1,
            showClockHeader = showClockHeader,
            gridCols = gridCols,
            gridRows = gridRows
        )
        val shortcut = DesktopItem.PinnedShortcut(
            id = "pin_${packageName}_${shortcutId}_${UUID.randomUUID().toString().take(6)}",
            packageName = packageName,
            shortcutId = shortcutId,
            label = label.ifBlank { "Shortcut" },
            page = p,
            col = c,
            row = r
        )
        return items + shortcut
    }

    /**
     * Places a dragged popup shortcut directly at ([targetPage], [targetCol], [targetRow]),
     * shifting any single colliding 1x1 icon cleanly (never displacing 2x2 folders or widgets).
     */
    fun placePinnedShortcutAtCell(
        items: List<DesktopItem>,
        packageName: String,
        shortcutId: String,
        label: String,
        targetPage: Int,
        targetCol: Int,
        targetRow: Int,
        showClockHeader: Boolean,
        gridCols: Int = GRID_COLUMNS,
        gridRows: Int = GRID_ROWS
    ): List<DesktopItem> {
        val existing = items.filterIsInstance<DesktopItem.PinnedShortcut>()
            .firstOrNull { it.packageName == packageName && it.shortcutId == shortcutId }
        val baseItems = if (existing != null) items.filterNot { it.id == existing.id } else items
        val clampedPage = targetPage.coerceAtLeast(0)
        val minRow = minRowForPage(clampedPage, showClockHeader)
        val clampedCol = targetCol.coerceIn(0, (gridCols - 1).coerceAtLeast(0))
        val clampedRow = targetRow.coerceIn(minRow, (gridRows - 1).coerceAtLeast(minRow))

        val shortcut = (existing?.copy(
            label = label.ifBlank { existing.label },
            page = clampedPage,
            col = clampedCol,
            row = clampedRow
        )) ?: DesktopItem.PinnedShortcut(
            id = "pin_${packageName}_${shortcutId}_${UUID.randomUUID().toString().take(6)}",
            packageName = packageName,
            shortcutId = shortcutId,
            label = label.ifBlank { "Shortcut" },
            page = clampedPage,
            col = clampedCol,
            row = clampedRow
        )

        val colliding = baseItems.filter { it.page == clampedPage && overlaps(shortcut, it) }
        if (colliding.isEmpty()) {
            return baseItems + shortcut
        }
        if (colliding.any { it.colSpan > 1 || it.rowSpan > 1 }) {
            val (p, c, r) = findNearestFreeSpot(
                items = baseItems,
                preferredPage = clampedPage,
                anchorCol = clampedCol,
                anchorRow = clampedRow,
                colSpan = 1,
                rowSpan = 1,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            return baseItems + shortcut.copy(page = p, col = c, row = r)
        }
        val placed = baseItems.filterNot { it in colliding }.toMutableList()
        placed.add(shortcut)
        colliding.forEach { displaced ->
            val (p, c, r) = findNearestFreeSpot(
                items = placed,
                preferredPage = clampedPage,
                anchorCol = displaced.col,
                anchorRow = displaced.row,
                colSpan = displaced.colSpan,
                rowSpan = displaced.rowSpan,
                showClockHeader = showClockHeader,
                gridCols = gridCols,
                gridRows = gridRows
            )
            placed.add(relocateItem(displaced, p, c, r))
        }
        return placed
    }

    private fun relocateItem(item: DesktopItem, page: Int, col: Int, row: Int): DesktopItem {
        return when (item) {
            is DesktopItem.AppShortcut -> item.copy(page = page, col = col, row = row)
            is DesktopItem.PinnedShortcut -> item.copy(page = page, col = col, row = row)
            is DesktopItem.FolderItem -> item.copy(page = page, col = col, row = row)
            is DesktopItem.WidgetItem -> item.copy(page = page, col = col, row = row)
        }
    }
}

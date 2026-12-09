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
        ignoreItemId: String? = null
    ): Array<BooleanArray> {
        val grid = Array(GRID_ROWS) { BooleanArray(GRID_COLUMNS) }
        val minRow = minRowForPage(page, showClockHeader)
        for (r in 0 until minRow) {
            for (c in 0 until GRID_COLUMNS) {
                grid[r][c] = true
            }
        }
        items.forEach { item ->
            if (item.page == page && item.id != ignoreItemId) {
                markOccupied(grid, item.col, item.row, item.colSpan, item.rowSpan)
            }
        }
        return grid
    }

    private fun markOccupied(
        grid: Array<BooleanArray>,
        col: Int,
        row: Int,
        colSpan: Int,
        rowSpan: Int
    ) {
        for (r in row until (row + rowSpan).coerceAtMost(GRID_ROWS)) {
            for (c in col until (col + colSpan).coerceAtMost(GRID_COLUMNS)) {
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
        rowSpan: Int
    ): Boolean {
        if (col < 0 || row < 0) return false
        if (col + colSpan > GRID_COLUMNS || row + rowSpan > GRID_ROWS) return false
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
        ignoreItemId: String? = null
    ): Triple<Int, Int, Int> {
        var page = startPage.coerceAtLeast(0)
        while (page < 64) {
            val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId)
            val startRow = minRowForPage(page, showClockHeader)
            for (r in startRow..(GRID_ROWS - rowSpan)) {
                for (c in 0..(GRID_COLUMNS - colSpan)) {
                    if (fits(grid, c, r, colSpan, rowSpan)) {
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
        ignoreItemId: String? = null
    ): Triple<Int, Int, Int> {
        val page = preferredPage.coerceAtLeast(0)
        val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId)
        val startRow = minRowForPage(page, showClockHeader)

        var bestCol = -1
        var bestRow = -1
        var bestDist = Int.MAX_VALUE

        for (r in startRow..(GRID_ROWS - rowSpan)) {
            for (c in 0..(GRID_COLUMNS - colSpan)) {
                if (fits(grid, c, r, colSpan, rowSpan)) {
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
            colSpan = colSpan,
            rowSpan = rowSpan,
            showClockHeader = showClockHeader,
            ignoreItemId = ignoreItemId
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
        showClockHeader: Boolean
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
        val grid = buildOccupancy(items, page, showClockHeader, ignoreItemId = draggedItemId)
        if (hoverRow in 0 until GRID_ROWS && hoverCol in 0 until GRID_COLUMNS) {
            grid[hoverRow][hoverCol] = true
        }
        var bestCol = -1
        var bestRow = -1
        var bestDist = Int.MAX_VALUE
        for (r in minRow until GRID_ROWS) {
            for (c in 0 until GRID_COLUMNS) {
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
        showClockHeader: Boolean
    ): List<DesktopItem> {
        val item = items.firstOrNull { it.id == itemId } ?: return items
        val clampedPage = targetPage.coerceAtLeast(0)
        val minRow = minRowForPage(clampedPage, showClockHeader)
        val clampedCol = targetCol.coerceIn(0, GRID_COLUMNS - item.colSpan)
        val clampedRow = targetRow.coerceIn(minRow, GRID_ROWS - item.rowSpan)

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
                    item.col + other.colSpan <= GRID_COLUMNS &&
                    item.row + other.rowSpan <= GRID_ROWS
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

        val origGrid = buildOccupancy(placed, item.page, showClockHeader)
        val origMinRow = minRowForPage(item.page, showClockHeader)

        // Place larger items (2x2) first so they claim valid 2x2 spaces before 1x1 items fill gaps
        val sortedDisplaced = colliding.sortedByDescending { it.colSpan * it.rowSpan }
        sortedDisplaced.forEach { displaced ->
            val canUseOrigSpot = item.row >= origMinRow &&
                fits(origGrid, item.col, item.row, displaced.colSpan, displaced.rowSpan)
            if (canUseOrigSpot) {
                val relocated = relocateItem(displaced, item.page, item.col, item.row)
                placed.add(relocated)
                markOccupied(origGrid, relocated.col, relocated.row, relocated.colSpan, relocated.rowSpan)
            } else {
                val (p, c, r) = findNearestFreeSpot(
                    items = placed,
                    preferredPage = clampedPage,
                    anchorCol = displaced.col,
                    anchorRow = displaced.row,
                    colSpan = displaced.colSpan,
                    rowSpan = displaced.rowSpan,
                    showClockHeader = showClockHeader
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
        showClockHeader: Boolean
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
                val grid = buildOccupancy(updatedItems, sourceShortcut.page, showClockHeader)
                val minRow = minRowForPage(sourceShortcut.page, showClockHeader)
                if (sourceShortcut.row >= minRow && fits(grid, sourceShortcut.col, sourceShortcut.row, 1, 1)) {
                    Triple(sourceShortcut.page, sourceShortcut.col, sourceShortcut.row)
                } else {
                    findNearestFreeSpot(
                        items = updatedItems,
                        preferredPage = sourceShortcut.page,
                        anchorCol = sourceShortcut.col,
                        anchorRow = sourceShortcut.row,
                        colSpan = 1,
                        rowSpan = 1,
                        showClockHeader = showClockHeader
                    )
                }
            } else {
                findNextFreeSpot(
                    items = updatedItems,
                    startPage = fallbackPage,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showClockHeader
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
     * cleanly shifting any occupied item using the 5x6 grid packer without overlapping 2x2 folders.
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
        showClockHeader: Boolean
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
        val clampedCol = targetCol.coerceIn(0, GRID_COLUMNS - 1)
        val clampedRow = targetRow.coerceIn(minRow, GRID_ROWS - 1)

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
                showClockHeader = showClockHeader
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
                showClockHeader = showClockHeader
            )
            placed.add(relocateItem(displaced, p, c, r))
        }
        return placed to updatedDock
    }

    fun packInitialApps(
        apps: List<AppEntry>,
        dockPackages: List<String>,
        showClockHeader: Boolean
    ): PersistedLayout {
        val dockSet = dockPackages.toSet()
        val items = mutableListOf<DesktopItem>()
        apps.filter { it.packageName !in dockSet }.forEach { app ->
            val (page, col, row) = findNextFreeSpot(
                items = items,
                startPage = 0,
                colSpan = 1,
                rowSpan = 1,
                showClockHeader = showClockHeader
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
        appDrawerEnabled: Boolean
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
                    cleanedItems.add(item)
                }
            }
        }

        val safeItems = resolveHeaderCollisions(cleanedItems, showClockHeader).toMutableList()

        if (!appDrawerEnabled) {
            installedApps.filter { it.packageName !in placedPackages }.forEach { app ->
                val (page, col, row) = findNextFreeSpot(
                    items = safeItems,
                    startPage = 0,
                    colSpan = 1,
                    rowSpan = 1,
                    showClockHeader = showClockHeader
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
        showClockHeader: Boolean
    ): List<DesktopItem> {
        if (!showClockHeader) return items
        val staying = mutableListOf<DesktopItem>()
        val colliding = mutableListOf<DesktopItem>()
        items.forEach { item ->
            if (item.page == 0 && item.row < PAGE_ONE_HEADER_ROWS) {
                colliding.add(item)
            } else {
                staying.add(item)
            }
        }
        colliding.forEach { item ->
            val (p, c, r) = findNextFreeSpot(
                items = staying,
                startPage = 0,
                colSpan = item.colSpan,
                rowSpan = item.rowSpan,
                showClockHeader = true
            )
            staying.add(relocateItem(item, p, c, r))
        }
        return staying
    }

    fun toggleFolderSize(
        items: List<DesktopItem>,
        folderId: String,
        makeLarge: Boolean,
        showClockHeader: Boolean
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
        val anchorCol = target.col.coerceIn(0, GRID_COLUMNS - 2)
        val anchorRow = target.row.coerceIn(minRow, GRID_ROWS - 2)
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
                showClockHeader = showClockHeader
            )
            nonOverlapping.add(relocateItem(item, p, c, r))
        }

        return nonOverlapping
    }

    fun moveItemToPage(
        items: List<DesktopItem>,
        itemId: String,
        targetPage: Int,
        showClockHeader: Boolean
    ): List<DesktopItem> {
        val item = items.firstOrNull { it.id == itemId } ?: return items
        val others = items.filter { it.id != itemId }
        val (p, c, r) = findNextFreeSpot(
            items = others,
            startPage = targetPage.coerceAtLeast(0),
            colSpan = item.colSpan,
            rowSpan = item.rowSpan,
            showClockHeader = showClockHeader
        )
        return others + relocateItem(item, p, c, r)
    }

    fun createFolderAtPage(
        items: List<DesktopItem>,
        name: String,
        appPackages: List<String>,
        isLarge: Boolean,
        preferredPage: Int,
        showClockHeader: Boolean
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
            showClockHeader = showClockHeader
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
        showClockHeader: Boolean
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
                    showClockHeader = showClockHeader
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
        showClockHeader: Boolean
    ): List<DesktopItem> {
        val safeColSpan = colSpan.coerceIn(1, GRID_COLUMNS)
        val safeRowSpan = rowSpan.coerceIn(1, GRID_ROWS)
        val (p, c, r) = findNextFreeSpot(
            items = items,
            startPage = preferredPage.coerceAtLeast(0),
            colSpan = safeColSpan,
            rowSpan = safeRowSpan,
            showClockHeader = showClockHeader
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
        showClockHeader: Boolean
    ): List<DesktopItem> {
        val target = items.filterIsInstance<DesktopItem.WidgetItem>()
            .firstOrNull { it.id == widgetId } ?: return items

        val minRow = minRowForPage(target.page, showClockHeader)
        val safeColSpan = newColSpan.coerceIn(1, GRID_COLUMNS)
        val safeRowSpan = newRowSpan.coerceIn(1, GRID_ROWS - minRow)
        val safeCol = newCol.coerceIn(0, GRID_COLUMNS - safeColSpan)
        val safeRow = newRow.coerceIn(minRow, GRID_ROWS - safeRowSpan)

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
                showClockHeader = showClockHeader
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
        showClockHeader: Boolean
    ): List<DesktopItem> {
        val existing = items.filterIsInstance<DesktopItem.PinnedShortcut>()
            .firstOrNull { it.packageName == packageName && it.shortcutId == shortcutId }
        if (existing != null) return items
        val (p, c, r) = findNextFreeSpot(
            items = items,
            startPage = preferredPage.coerceAtLeast(0),
            colSpan = 1,
            rowSpan = 1,
            showClockHeader = showClockHeader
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

    private fun relocateItem(item: DesktopItem, page: Int, col: Int, row: Int): DesktopItem {
        return when (item) {
            is DesktopItem.AppShortcut -> item.copy(page = page, col = col, row = row)
            is DesktopItem.PinnedShortcut -> item.copy(page = page, col = col, row = row)
            is DesktopItem.FolderItem -> item.copy(page = page, col = col, row = row)
            is DesktopItem.WidgetItem -> item.copy(page = page, col = col, row = row)
        }
    }
}

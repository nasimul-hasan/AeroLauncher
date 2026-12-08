package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.ui.components.AppIconTile
import com.example.ui.components.TileDragCallbacks
import com.example.ui.theme.FolderGlassBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ExpandedFolderOverlay(
    folder: DesktopItem.FolderItem,
    appMap: Map<String, AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    draggedOutPackage: String? = null,
    onStartDragFolderApp: ((pkg: String, fingerPos: Offset, grabOffset: Offset, tileBounds: Rect) -> Unit)? = null,
    onMoveDragFolderApp: ((fingerPos: Offset, isOutsideModalCard: Boolean) -> Unit)? = null,
    onEndDragFolderApp: (() -> Unit)? = null,
    onCancelDragFolderApp: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (String) -> Unit,
    onRenameClick: () -> Unit,
    onManageAppsClick: () -> Unit,
    onToggleLargeClick: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var cardBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    val enterProgress by rememberFrameTransition(
        triggerKey = folder.id,
        from = 0f,
        to = 1f,
        durationMs = 150L,
        easing = TransitionTiming::easeOutCubic
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xA6000000).copy(alpha = 0.65f * enterProgress))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 20.dp, vertical = 48.dp)
            .testTag("expanded_folder_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        cardBoundsInRoot = coords.boundsInRoot()
                    }
                }
                .graphicsLayer {
                    val s = 0.93f + 0.07f * enterProgress
                    scaleX = s
                    scaleY = s
                    alpha = enterProgress
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xEB2A2E36))
                .border(1.dp, FolderGlassBorder, RoundedCornerShape(28.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onRenameClick)
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = folder.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Rename Folder",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onToggleLargeClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .testTag("expanded_folder_toggle_size")
                    ) {
                        Icon(
                            imageVector = if (folder.isLarge) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            contentDescription = if (folder.isLarge) "Shrink folder" else "Enlarge folder",
                            tint = SkyAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onManageAppsClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(ObsidianCard)
                            .testTag("expanded_folder_manage_apps")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = "Manage folder apps",
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val apps = remember(folder.appPackages, appMap) {
                folder.appPackages.mapNotNull { appMap[it] }
            }

            if (apps.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                ) {
                    Text(
                        text = "No apps yet. Tap Manage to add apps.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        val isBeingDragged = draggedOutPackage == app.packageName
                        val tileDrag = if (onStartDragFolderApp != null) {
                            TileDragCallbacks(
                                onDragStart = { fingerPos, grabOffset, bounds ->
                                    onStartDragFolderApp(app.packageName, fingerPos, grabOffset, bounds)
                                },
                                onDragMove = { fingerPos ->
                                    val outside = cardBoundsInRoot?.let { !it.contains(fingerPos) } ?: false
                                    onMoveDragFolderApp?.invoke(fingerPos, outside)
                                },
                                onDragEnd = { onEndDragFolderApp?.invoke() },
                                onDragCancel = { onCancelDragFolderApp?.invoke() }
                            )
                        } else null

                        AppIconTile(
                            app = app,
                            iconProvider = iconProvider,
                            iconSize = 50.dp,
                            dragCallbacks = tileDrag,
                            onClick = { onLaunchApp(app.packageName) },
                            onLongClick = { onLongPressApp(app.packageName) },
                            modifier = Modifier.alpha(if (isBeingDragged) 0.25f else 1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppDrawerOverlay(
    apps: List<AppEntry>,
    query: String,
    iconProvider: (String) -> ImageBitmap?,
    onQueryChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onLaunchApp: (String) -> Unit,
    onLongPressApp: (AppEntry) -> Unit
) {
    BackHandler(onBack = onDismiss)

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    val enterProgress by rememberFrameTransition(
        triggerKey = "drawer_open",
        from = 0f,
        to = 1f,
        durationMs = 150L,
        easing = TransitionTiming::easeOutCubic
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = enterProgress
                translationY = (1f - enterProgress) * 42f
            }
            .background(ObsidianBg.copy(alpha = 0.94f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("app_drawer_overlay")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search apps",
                        tint = TextSecondary
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear search",
                                tint = TextSecondary
                            )
                        }
                    }
                },
                placeholder = { Text("Search installed apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkyAccent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedContainerColor = PopupGlassSurface,
                    unfocusedContainerColor = PopupGlassSurface,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("app_drawer_search_input")
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ObsidianCard)
                    .testTag("app_drawer_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close App Drawer",
                    tint = TextPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (filtered.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Text(
                    text = "No matching apps found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    AppIconTile(
                        app = app,
                        iconProvider = iconProvider,
                        iconSize = 46.dp,
                        onClick = { onLaunchApp(app.packageName) },
                        onLongClick = { onLongPressApp(app) }
                    )
                }
            }
        }
    }
}

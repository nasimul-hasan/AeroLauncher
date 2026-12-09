package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.AppEntry
import com.example.data.DesktopItem
import com.example.ui.components.AppIconImage
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.OnSkyAccent
import com.example.ui.theme.PopupGlassBorder
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
private fun DarkRoundedPopupCard(
    title: String,
    subtitle: String? = null,
    headerTrailing: (@Composable () -> Unit)? = null,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    var isClosing by remember { mutableStateOf(false) }
    val requestDismiss = remember(onDismiss) {
        {
            if (!isClosing) isClosing = true
        }
    }
    androidx.activity.compose.BackHandler(onBack = requestDismiss)

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 4200f else 2600f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.53f * springProgressState.value))
            }
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = requestDismiss
            )
            .padding(horizontal = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = springProgressState.value
                    val s = 0.93f + 0.07f * p
                    scaleX = s
                    scaleY = s
                    alpha = p
                }
                .clip(RoundedCornerShape(22.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 2.dp, bottom = 2.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                headerTrailing?.invoke()
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = ObsidianBorder)
            content()
        }
    }
}

@Composable
private fun PopupActionRow(
    icon: ImageVector,
    label: String,
    tint: Color = TextPrimary,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = tint
        )
    }
}

@Composable
fun AppContextMenuDialog(
    app: AppEntry,
    isInDock: Boolean,
    isHidden: Boolean = false,
    canMovePage: Boolean,
    showAddToHome: Boolean,
    onDismiss: () -> Unit,
    onOpenLauncherSettings: () -> Unit,
    onLaunchFloating: () -> Unit,
    onAppInfo: () -> Unit,
    onAddToFolder: () -> Unit,
    onToggleDock: () -> Unit,
    onMovePage: () -> Unit,
    onAddToHome: () -> Unit,
    onToggleHideApp: (() -> Unit)? = null,
    onUninstall: () -> Unit
) {
    DarkRoundedPopupCard(
        title = app.label,
        subtitle = app.packageName,
        headerTrailing = {
            IconButton(
                onClick = onOpenLauncherSettings,
                modifier = Modifier.testTag("app_menu_open_settings")
            ) {
                Icon(
                    imageVector = AeroIcons.Tune,
                    contentDescription = "Launcher Settings",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        onDismiss = onDismiss
    ) {
        PopupActionRow(
            icon = AeroIcons.PictureInPictureAlt,
            label = "Launch in Floating Window",
            tint = SkyAccent,
            testTag = "menu_launch_floating",
            onClick = onLaunchFloating
        )
        PopupActionRow(
            icon = Icons.Default.Info,
            label = "App Info",
            testTag = "menu_app_info",
            onClick = onAppInfo
        )
        PopupActionRow(
            icon = AeroIcons.CreateNewFolder,
            label = "Add / Move to Folder",
            testTag = "menu_add_to_folder",
            onClick = onAddToFolder
        )
        PopupActionRow(
            icon = AeroIcons.PushPin,
            label = if (isInDock) "Remove from Dock" else "Add to Dock",
            testTag = "menu_toggle_dock",
            onClick = onToggleDock
        )
        if (showAddToHome) {
            PopupActionRow(
                icon = AeroIcons.AddToHomeScreen,
                label = "Add to Home Screen",
                testTag = "menu_add_to_home",
                onClick = onAddToHome
            )
        }
        if (canMovePage) {
            PopupActionRow(
                icon = AeroIcons.DriveFileMove,
                label = "Move to Page",
                testTag = "menu_move_page",
                onClick = onMovePage
            )
        }
        if (onToggleHideApp != null) {
            PopupActionRow(
                icon = if (isHidden) AeroIcons.Visibility else AeroIcons.VisibilityOff,
                label = if (isHidden) "Unhide App" else "Hide App",
                testTag = "menu_toggle_hide_app",
                onClick = onToggleHideApp
            )
        }
        HorizontalDivider(color = ObsidianBorder)
        PopupActionRow(
            icon = Icons.Default.Delete,
            label = "Uninstall",
            tint = DangerCoral,
            testTag = "menu_uninstall",
            onClick = onUninstall
        )
    }
}

/**
 * Realme UI / ColorOS Folder Long-Press Dark Popup Menu:
 * Enlarge/Shrink folder, Rename folder, Manage apps, Move to Page, Remove folder.
 */
@Composable
fun FolderContextMenuDialog(
    folder: DesktopItem.FolderItem,
    onDismiss: () -> Unit,
    onToggleSize: () -> Unit,
    onRename: () -> Unit,
    onManageApps: () -> Unit,
    onMovePage: () -> Unit,
    onRemoveFolder: () -> Unit
) {
    DarkRoundedPopupCard(
        title = folder.name,
        subtitle = "${folder.appPackages.size} apps • ${if (folder.isLarge) "2x2 Large" else "1x1 Compact"}",
        onDismiss = onDismiss
    ) {
        PopupActionRow(
            icon = if (folder.isLarge) AeroIcons.CloseFullscreen else AeroIcons.OpenInFull,
            label = if (folder.isLarge) "Shrink folder" else "Enlarge folder",
            tint = SkyAccent,
            testTag = "folder_menu_toggle_size",
            onClick = onToggleSize
        )
        PopupActionRow(
            icon = Icons.Default.Edit,
            label = "Rename folder",
            testTag = "folder_menu_rename",
            onClick = onRename
        )
        PopupActionRow(
            icon = AeroIcons.Apps,
            label = "Manage apps",
            testTag = "folder_menu_manage",
            onClick = onManageApps
        )
        PopupActionRow(
            icon = AeroIcons.DriveFileMove,
            label = "Move to Page",
            testTag = "folder_menu_move_page",
            onClick = onMovePage
        )
        HorizontalDivider(color = ObsidianBorder)
        PopupActionRow(
            icon = AeroIcons.FolderDelete,
            label = "Remove folder",
            tint = DangerCoral,
            testTag = "folder_menu_remove",
            onClick = onRemoveFolder
        )
    }
}

@Composable
fun DesktopContextMenuDialog(
    onDismiss: () -> Unit,
    onOpenT9Search: () -> Unit = {},
    onOpenWidgets: () -> Unit,
    onCreateFolder: () -> Unit,
    onChangeWallpaper: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetDefaultHome: () -> Unit
) {
    DarkRoundedPopupCard(
        title = "AeroLauncher",
        subtitle = "Home Screen Actions",
        onDismiss = onDismiss
    ) {
        PopupActionRow(
            icon = Icons.Default.Search,
            label = "Quick T9 App Search",
            tint = SkyAccent,
            testTag = "desktop_menu_t9_search",
            onClick = onOpenT9Search
        )
        PopupActionRow(
            icon = AeroIcons.Widgets,
            label = "Widgets",
            tint = TextPrimary,
            testTag = "desktop_menu_widgets",
            onClick = onOpenWidgets
        )
        PopupActionRow(
            icon = AeroIcons.CreateNewFolder,
            label = "Create 2x2 Large Folder",
            testTag = "desktop_menu_create_folder",
            onClick = onCreateFolder
        )
        PopupActionRow(
            icon = AeroIcons.Wallpaper,
            label = "Wallpaper",
            testTag = "desktop_menu_wallpaper",
            onClick = onChangeWallpaper
        )
        PopupActionRow(
            icon = AeroIcons.Tune,
            label = "Launcher Settings",
            testTag = "desktop_menu_settings",
            onClick = onOpenSettings
        )
        PopupActionRow(
            icon = Icons.Default.Home,
            label = "Set as Default Home",
            testTag = "desktop_menu_default_home",
            onClick = onSetDefaultHome
        )
    }
}

@Composable
fun PickOrCreateFolderDialog(
    appLabel: String,
    existingFolders: List<DesktopItem.FolderItem>,
    onDismiss: () -> Unit,
    onPickFolder: (String) -> Unit,
    onCreateNewFolder: () -> Unit
) {
    DarkRoundedPopupCard(
        title = "Move \"$appLabel\"",
        subtitle = "Choose a folder or create a new one",
        onDismiss = onDismiss
    ) {
        PopupActionRow(
            icon = Icons.Default.Add,
            label = "Create New Folder",
            tint = SkyAccent,
            testTag = "pick_folder_create_new",
            onClick = onCreateNewFolder
        )
        if (existingFolders.isNotEmpty()) {
            HorizontalDivider(color = ObsidianBorder)
            LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                items(existingFolders, key = { it.id }) { folder ->
                    PopupActionRow(
                        icon = AeroIcons.Apps,
                        label = "${folder.name} (${folder.appPackages.size})",
                        testTag = "pick_folder_${folder.id}",
                        onClick = { onPickFolder(folder.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun RenameFolderDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(22.dp))
                .padding(20.dp)
        ) {
            Text(
                text = "Rename Folder",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("Folder name", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkyAccent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_folder_input")
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = { onConfirm(name) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SkyAccent,
                        contentColor = OnSkyAccent
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("rename_folder_save")
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun CreateFolderDialog(
    installedApps: List<AppEntry>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    preselectedPackages: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (name: String, selectedPackages: List<String>, isLarge: Boolean) -> Unit
) {
    var folderName by remember { mutableStateOf("Folder") }
    var startLarge by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(preselectedPackages) }
    }

    val filtered = remember(installedApps, search) {
        if (search.isBlank()) installedApps
        else installedApps.filter { it.label.contains(search, ignoreCase = true) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "New Folder",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                singleLine = true,
                label = { Text("Folder Name", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkyAccent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_folder_name_input")
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianCard)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "2x2 Large Folder",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Direct-launch first 8 apps from desktop",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = startLarge,
                    onCheckedChange = { startLarge = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = OnSkyAccent,
                        checkedTrackColor = SkyAccent
                    ),
                    modifier = Modifier.testTag("create_folder_large_switch")
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Filter apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkyAccent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in selected
                    SelectableAppRow(
                        app = app,
                        checked = isChecked,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        onToggle = {
                            if (isChecked) selected.remove(app.packageName)
                            else selected.add(app.packageName)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${selected.size} selected",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        enabled = selected.isNotEmpty(),
                        onClick = { onConfirm(folderName, selected.toList(), startLarge) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SkyAccent,
                            contentColor = OnSkyAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("create_folder_confirm")
                    ) {
                        Text("Create", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ManageFolderAppsDialog(
    folderName: String,
    installedApps: List<AppEntry>,
    initialSelected: List<String>,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val selected = remember {
        mutableStateListOf<String>().apply { addAll(initialSelected) }
    }
    val filtered = remember(installedApps, search) {
        val base = if (search.isBlank()) installedApps
        else installedApps.filter { it.label.contains(search, ignoreCase = true) }
        base.sortedByDescending { it.packageName in initialSelected }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(PopupGlassSurface)
                .border(1.dp, PopupGlassBorder, RoundedCornerShape(24.dp))
                .padding(18.dp)
        ) {
            Text(
                text = "Manage \"$folderName\"",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Search apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SkyAccent,
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 310.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isChecked = app.packageName in selected
                    SelectableAppRow(
                        app = app,
                        checked = isChecked,
                        iconProvider = iconProvider,
                        iconCacheVersion = iconCacheVersion,
                        onToggle = {
                            if (isChecked) selected.remove(app.packageName)
                            else selected.add(app.packageName)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${selected.size} apps",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Row {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = { onConfirm(selected.toList()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SkyAccent,
                            contentColor = OnSkyAccent
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("manage_folder_save")
                    ) {
                        Text("Done", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableAppRow(
    app: AppEntry,
    checked: Boolean,
    iconProvider: (String) -> ImageBitmap?,
    iconCacheVersion: Int = 0,
    onToggle: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 6.dp, vertical = 6.dp)
    ) {
        AppIconImage(
            packageName = app.packageName,
            label = app.label,
            iconProvider = iconProvider,
            size = 34.dp,
            cornerRadius = 9.dp,
            iconCacheVersion = iconCacheVersion
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = SkyAccent,
                checkmarkColor = OnSkyAccent,
                uncheckedColor = TextSecondary
            )
        )
    }
}

@Composable
fun MoveToPageDialog(
    pageCount: Int,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit
) {
    DarkRoundedPopupCard(
        title = "Move to Page",
        subtitle = "Place on an existing or new home screen page",
        onDismiss = onDismiss
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            for (p in 0 until pageCount) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianCard)
                        .clickable { onSelectPage(p) }
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                        .testTag("move_to_page_$p")
                ) {
                    Text(
                        text = "Page ${p + 1}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(SkyAccent.copy(alpha = 0.16f))
                    .border(1.dp, SkyAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable { onSelectPage(pageCount) }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .testTag("move_to_new_page")
            ) {
                Text(
                    text = "+ New Page (Page ${pageCount + 1})",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = SkyAccent
                )
            }
        }
    }
}

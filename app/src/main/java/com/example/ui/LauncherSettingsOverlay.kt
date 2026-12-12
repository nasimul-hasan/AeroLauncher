package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.AppEntry
import com.example.data.IconPackInfo
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.data.SystemPermissionStatus
import com.example.ui.components.AppIconImage
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PopupGlassBorder
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal enum class SettingsCategory(
    val title: String,
    val subtitleHint: String
) {
    HOME_GRID("Home & Grid", "Grid size, icon scale, labels & bars"),
    ICONS_LOOK("Icons & Appearance", "Icon shape, Material You & icon packs"),
    GESTURES_BADGES("Gestures & Badges", "Swipe actions, lock & unread dots"),
    FLOATING_WINDOW("Floating Window", "Edge gesture, Smart Recents & setup"),
    APPS_BACKUP("Apps, Backup & Reset", "Hidden apps, JSON backup & default home")
}

@Composable
fun LauncherSettingsOverlay(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    allApps: List<AppEntry> = emptyList(),
    installedIconPacks: List<IconPackInfo> = emptyList(),
    iconProvider: ((String) -> ImageBitmap?)? = null,
    onDismiss: () -> Unit,
    onSettledOpaqueChange: (Boolean) -> Unit = {},
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onToggleHideApp: (String) -> Unit = {},
    onOpenWidgets: () -> Unit = {},
    onChangeWallpaper: () -> Unit = {},
    onExportBackupJson: () -> String = { "" },
    onImportBackupJson: (String) -> Unit = {},
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit = {},
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onCreateFolder: () -> Unit,
    onResetLayout: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    var activeCategory by remember { mutableStateOf<SettingsCategory?>(null) }
    var isClosing by remember { mutableStateOf(false) }
    val latestOnSettledOpaqueChange by rememberUpdatedState(onSettledOpaqueChange)

    val requestDismiss = remember(onDismiss) {
        {
            if (!isClosing) {
                latestOnSettledOpaqueChange(false)
                isClosing = true
            }
        }
    }

    // Back inside a sub-page returns to the Category Hub; Back on Hub closes Settings.
    BackHandler {
        if (activeCategory != null) {
            activeCategory = null
        } else {
            requestDismiss()
        }
    }

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 2400f else 1600f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

    val isSettledOpaque by remember {
        derivedStateOf { !isClosing && springProgressState.value >= 0.99f }
    }
    LaunchedEffect(isSettledOpaque) {
        latestOnSettledOpaqueChange(isSettledOpaque)
    }
    DisposableEffect(Unit) {
        onDispose { latestOnSettledOpaqueChange(false) }
    }

    var showFreeformDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showHiddenAppsDialog by remember { mutableStateOf(false) }
    val ioScope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val json = onExportBackupJson()
            ioScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                            out.flush()
                            true
                        } ?: false
                    }.getOrDefault(false)
                }
                Toast.makeText(
                    context,
                    if (ok) "Backup exported successfully" else "Failed to export backup",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            ioScope.launch {
                val readResult = withContext(Dispatchers.IO) {
                    readBoundedUtf8Text(context, uri, LauncherStorage.MAX_BACKUP_BYTES)
                }
                when (readResult) {
                    is BoundedReadResult.Success -> {
                        if (readResult.text.isNotBlank()) {
                            onImportBackupJson(readResult.text)
                        } else {
                            Toast.makeText(context, "Backup file is empty", Toast.LENGTH_SHORT).show()
                        }
                    }
                    BoundedReadResult.TooLarge -> {
                        Toast.makeText(context, "Backup file is too large (max 1 MB)", Toast.LENGTH_SHORT).show()
                    }
                    BoundedReadResult.Failed -> {
                        Toast.makeText(context, "Could not read backup file", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val scalePercent = (settings.iconScale * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = springProgressState.value
                alpha = p
                translationY = (1f - p) * 44f
                val s = 0.98f + 0.02f * p
                scaleX = s
                scaleY = s
            }
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("launcher_settings_overlay")
    ) {
        LauncherSettingsTopBar(
            activeCategory = activeCategory,
            settings = settings,
            scalePercent = scalePercent,
            accent = accent,
            onBack = {
                if (activeCategory != null) {
                    activeCategory = null
                } else {
                    requestDismiss()
                }
            },
            onRefreshPermissions = onRefreshPermissions
        )

        LauncherSettingsBody(
            activeCategory = activeCategory,
            settings = settings,
            permissionStatus = permissionStatus,
            allApps = allApps,
            installedIconPacks = installedIconPacks,
            iconProvider = iconProvider,
            onSelectCategory = { activeCategory = it },
            onDismiss = onDismiss,
            onUpdateSettings = onUpdateSettings,
            onOpenWidgets = onOpenWidgets,
            onCreateFolder = onCreateFolder,
            onChangeWallpaper = onChangeWallpaper,
            onOpenNotificationListenerSettings = onOpenNotificationListenerSettings,
            onOpenOverlaySettings = onOpenOverlaySettings,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings,
            onCheckFreeform = {
                onRefreshPermissions()
                showFreeformDialog = true
            },
            onPreviewTapDot = onPreviewTapDot,
            onOpenDefaultHomeSettings = onOpenDefaultHomeSettings,
            onOpenHiddenApps = { showHiddenAppsDialog = true },
            onExportBackup = { exportLauncher.launch("aerolauncher_backup.json") },
            onImportBackup = { importLauncher.launch(arrayOf("application/json", "*/*")) },
            onRequestResetLayout = { showResetConfirm = true },
            modifier = Modifier.weight(1f)
        )
    }

    if (showHiddenAppsDialog || showFreeformDialog || showResetConfirm) {
        LauncherSettingsDialogsHost(
            settings = settings,
            permissionStatus = permissionStatus,
            allApps = allApps,
            iconProvider = iconProvider,
            accent = accent,
            showHiddenAppsDialog = showHiddenAppsDialog,
            showFreeformDialog = showFreeformDialog,
            showResetConfirm = showResetConfirm,
            onDismissHiddenApps = { showHiddenAppsDialog = false },
            onDismissFreeform = { showFreeformDialog = false },
            onDismissReset = { showResetConfirm = false },
            onToggleHideApp = onToggleHideApp,
            onOpenDeveloperOptions = onOpenDeveloperOptions,
            onResetLayout = onResetLayout
        )
    }
}

@Composable
private fun LauncherSettingsTopBar(
    activeCategory: SettingsCategory?,
    settings: LauncherSettings,
    scalePercent: Int,
    accent: Color,
    onBack: () -> Unit,
    onRefreshPermissions: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("settings_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = if (activeCategory != null) "Back to Categories" else "Back to Home",
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeCategory?.title ?: "AeroLauncher Settings",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = activeCategory?.subtitleHint
                        ?: "${settings.gridColumns}×${settings.gridRows} Grid • $scalePercent% Icons • ${settings.iconShape.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onRefreshPermissions,
            modifier = Modifier
                .size(48.dp)
                .testTag("settings_refresh_status")
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Refresh status",
                tint = accent
            )
        }
    }
}

@Composable
private fun LauncherSettingsBody(
    activeCategory: SettingsCategory?,
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    allApps: List<AppEntry>,
    installedIconPacks: List<IconPackInfo>,
    iconProvider: ((String) -> ImageBitmap?)?,
    onSelectCategory: (SettingsCategory) -> Unit,
    onDismiss: () -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenWidgets: () -> Unit,
    onCreateFolder: () -> Unit,
    onChangeWallpaper: () -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCheckFreeform: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenHiddenApps: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onRequestResetLayout: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        when (activeCategory) {
            null -> {
                SettingsCategoryHub(
                    settings = settings,
                    permissionStatus = permissionStatus,
                    installedIconPacks = installedIconPacks,
                    onSelectCategory = onSelectCategory,
                    onOpenWidgets = {
                        onDismiss()
                        onOpenWidgets()
                    },
                    onCreateFolder = onCreateFolder,
                    onChangeWallpaper = onChangeWallpaper
                )
            }

            SettingsCategory.HOME_GRID -> {
                HomeGridSettingsPage(
                    settings = settings,
                    allApps = allApps,
                    iconProvider = iconProvider,
                    onUpdateSettings = onUpdateSettings
                )
            }

            SettingsCategory.ICONS_LOOK -> {
                IconsLookSettingsPage(
                    settings = settings,
                    installedIconPacks = installedIconPacks,
                    onUpdateSettings = onUpdateSettings
                )
            }

            SettingsCategory.GESTURES_BADGES -> {
                GesturesBadgesSettingsPage(
                    settings = settings,
                    permissionStatus = permissionStatus,
                    onUpdateSettings = onUpdateSettings,
                    onOpenNotificationListenerSettings = onOpenNotificationListenerSettings
                )
            }

            SettingsCategory.FLOATING_WINDOW -> {
                FloatingWindowSettingsPage(
                    settings = settings,
                    permissionStatus = permissionStatus,
                    onUpdateSettings = onUpdateSettings,
                    onOpenOverlaySettings = onOpenOverlaySettings,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onCheckFreeform = onCheckFreeform,
                    onPreviewTapDot = onPreviewTapDot
                )
            }

            SettingsCategory.APPS_BACKUP -> {
                AppsBackupSettingsPage(
                    settings = settings,
                    permissionStatus = permissionStatus,
                    onOpenDefaultHomeSettings = onOpenDefaultHomeSettings,
                    onOpenHiddenApps = onOpenHiddenApps,
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup,
                    onCreateFolder = onCreateFolder,
                    onRequestResetLayout = onRequestResetLayout
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun LauncherSettingsDialogsHost(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    allApps: List<AppEntry>,
    iconProvider: ((String) -> ImageBitmap?)?,
    accent: Color,
    showHiddenAppsDialog: Boolean,
    showFreeformDialog: Boolean,
    showResetConfirm: Boolean,
    onDismissHiddenApps: () -> Unit,
    onDismissFreeform: () -> Unit,
    onDismissReset: () -> Unit,
    onToggleHideApp: (String) -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onResetLayout: () -> Unit
) {
    if (showHiddenAppsDialog && iconProvider != null) {
        HiddenAppsManagerDialog(
            allApps = allApps,
            hiddenPackages = settings.hiddenApps,
            iconProvider = iconProvider,
            onToggleHideApp = onToggleHideApp,
            onDismiss = onDismissHiddenApps
        )
    }

    if (showFreeformDialog) {
        AlertDialog(
            onDismissRequest = onDismissFreeform,
            containerColor = PopupGlassSurface,
            title = {
                Text("Floating Window Diagnostics", color = TextPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "• System Freeform Feature: ${if (permissionStatus.isFreeformFeatureSupported) "Supported" else "Restricted by OEM"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (permissionStatus.isFreeformFeatureSupported) StatusEmerald else StatusAmber
                    )
                    Text(
                        text = "• Developer Freeform Flag: ${if (permissionStatus.isFreeformDeveloperSettingEnabled) "Enabled" else "Off"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (permissionStatus.isFreeformDeveloperSettingEnabled) StatusEmerald else TextSecondary
                    )
                    Text(
                        text = "On Realme UI / ColorOS (Android 13), third-party Freeform calls are ignored by the OS. Keep \"Smart Recents Auto-Float\" selected and enable AeroLauncher in Accessibility Settings for reliable floating windows.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onDismissFreeform()
                    onOpenDeveloperOptions()
                }) {
                    Text("Developer Options", color = accent)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissFreeform) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = onDismissReset,
            containerColor = PopupGlassSurface,
            title = { Text("Reset Home Layout?", color = TextPrimary) },
            text = {
                Text(
                    "This restores all installed apps to their default ${settings.gridColumns}×${settings.gridRows} pages and clears custom folders.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDismissReset()
                    onResetLayout()
                }) {
                    Text("Reset", color = DangerCoral, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissReset) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsCategoryHub(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    installedIconPacks: List<IconPackInfo>,
    onSelectCategory: (SettingsCategory) -> Unit,
    onOpenWidgets: () -> Unit,
    onCreateFolder: () -> Unit,
    onChangeWallpaper: () -> Unit
) {
    val scalePercent = (settings.iconScale * 100f).roundToInt()
    val activePackLabel = remember(settings.iconPackPackage, installedIconPacks) {
        if (settings.iconPackPackage.isNullOrBlank()) {
            "System Icons"
        } else {
            installedIconPacks.firstOrNull { it.packageName == settings.iconPackPackage }?.label
                ?: "Custom Pack"
        }
    }

    // Compact 1-tap quick actions strip at top of Hub
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        QuickTileButton(
            icon = AeroIcons.Widgets,
            label = "Widgets",
            testTag = "settings_open_widgets_btn",
            onClick = onOpenWidgets,
            modifier = Modifier.weight(1f)
        )
        QuickTileButton(
            icon = AeroIcons.CreateNewFolder,
            label = "New Folder",
            testTag = "settings_hub_new_folder_btn",
            onClick = onCreateFolder,
            modifier = Modifier.weight(1f)
        )
        QuickTileButton(
            icon = AeroIcons.Wallpaper,
            label = "Wallpaper",
            testTag = "settings_change_wallpaper_btn",
            onClick = onChangeWallpaper,
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(modifier = Modifier.height(2.dp))

    SettingsCategoryCard(
        icon = AeroIcons.Apps,
        title = SettingsCategory.HOME_GRID.title,
        summary = "${settings.gridColumns}×${settings.gridRows} Grid • $scalePercent% Icons • ${if (settings.appDrawerEnabled) "Drawer" else "Standard"}",
        testTag = "settings_cat_home_grid",
        onClick = { onSelectCategory(SettingsCategory.HOME_GRID) }
    )

    SettingsCategoryCard(
        icon = AeroIcons.Wallpaper,
        title = SettingsCategory.ICONS_LOOK.title,
        summary = "${settings.iconShape.label} • $activePackLabel${if (settings.dynamicColorEnabled) " • Dynamic" else ""}",
        testTag = "settings_cat_icons_look",
        onClick = { onSelectCategory(SettingsCategory.ICONS_LOOK) }
    )

    SettingsCategoryCard(
        icon = Icons.Default.Notifications,
        title = SettingsCategory.GESTURES_BADGES.title,
        summary = "${if (settings.notificationBadgesEnabled) settings.notificationBadgeMode.label else "Badges Off"} • ${if (settings.doubleTapToLock) "Double-Tap Lock" else "Swipe Down"}",
        testTag = "settings_cat_gestures_badges",
        onClick = { onSelectCategory(SettingsCategory.GESTURES_BADGES) }
    )

    SettingsCategoryCard(
        icon = AeroIcons.PictureInPictureAlt,
        title = SettingsCategory.FLOATING_WINDOW.title,
        summary = "${settings.floatingMode.label} • ${if (permissionStatus.isAccessibilityEnabled) "Ready" else "Setup needed"}",
        testTag = "settings_cat_floating_window",
        onClick = { onSelectCategory(SettingsCategory.FLOATING_WINDOW) }
    )

    SettingsCategoryCard(
        icon = AeroIcons.Upload,
        title = SettingsCategory.APPS_BACKUP.title,
        summary = "${settings.hiddenApps.size} Hidden • JSON Backup • ${if (permissionStatus.isDefaultHome) "Default Home" else "Set Default"}",
        testTag = "settings_cat_apps_backup",
        onClick = { onSelectCategory(SettingsCategory.APPS_BACKUP) }
    )
}

@Composable
private fun SettingsCategoryCard(
    icon: ImageVector,
    title: String,
    summary: String,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Open $title",
            tint = TextSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
internal fun IconPackOptionRow(
    label: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else ObsidianCard)
            .border(1.dp, if (selected) accent else ObsidianBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = if (selected) AeroIcons.RadioButtonChecked else AeroIcons.RadioButtonUnchecked,
            contentDescription = label,
            tint = if (selected) accent else TextSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) accent else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun QuickTileButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianCard)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HiddenAppsManagerDialog(
    allApps: List<AppEntry>,
    hiddenPackages: Set<String>,
    iconProvider: (String) -> ImageBitmap?,
    onToggleHideApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var search by remember { mutableStateOf("") }
    val filtered = remember(allApps, search, hiddenPackages) {
        val list = if (search.isBlank()) allApps
        else allApps.filter { it.label.contains(search, ignoreCase = true) }
        list.sortedByDescending { it.packageName in hiddenPackages }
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
                text = "Hidden Apps (${hiddenPackages.size})",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = "Checked apps are hidden from the Home screen and App Drawer.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Search apps…", color = TextSecondary) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = accent,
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
                    .heightIn(max = 320.dp)
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val isHidden = app.packageName in hiddenPackages
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onToggleHideApp(app.packageName) }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        AppIconImage(
                            packageName = app.packageName,
                            label = app.label,
                            iconProvider = iconProvider,
                            size = 34.dp,
                            cornerRadius = 9.dp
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
                            checked = isHidden,
                            onCheckedChange = { onToggleHideApp(app.packageName) },
                            colors = CheckboxDefaults.colors(
                                checkedColor = accent,
                                checkmarkColor = onAccent,
                                uncheckedColor = TextSecondary
                            )
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun RecentsTapPreviewMiniScreen(
    tapXPercent: Float,
    tapYPercent: Float,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0B0E14))
            .border(1.2.dp, ObsidianBorder, RoundedCornerShape(14.dp))
            .testTag("recents_tap_preview_canvas")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cardLeft = size.width * 0.16f
            val cardTop = size.height * 0.21f
            val cardW = size.width * 0.68f
            val cardH = size.height * 0.56f
            drawRoundRect(
                color = Color(0xFF232833),
                topLeft = Offset(cardLeft, cardTop),
                size = Size(cardW, cardH),
                cornerRadius = CornerRadius(10f, 10f)
            )
            drawCircle(
                color = Color(0xFF475569),
                radius = 5f,
                center = Offset(cardLeft + 8f, cardTop - 10f)
            )
            drawRoundRect(
                color = Color(0xFF475569),
                topLeft = Offset(cardLeft + 18f, cardTop - 13f),
                size = Size(cardW * 0.42f, 5f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            val cx = size.width * tapXPercent
            val cy = size.height * tapYPercent
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = 14f,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = accent,
                radius = 10f,
                center = Offset(cx, cy),
                style = Stroke(width = 2.2f)
            )
            drawCircle(
                color = Color.White,
                radius = 3.2f,
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
internal fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
    }
}

@Composable
internal fun PermissionActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianCard)
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (granted) StatusEmerald.copy(alpha = 0.16f)
                    else accent.copy(alpha = 0.14f)
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) StatusEmerald else accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.width(5.dp))
                Icon(
                    imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = if (granted) "Granted" else "Needs attention",
                    tint = if (granted) StatusEmerald else StatusAmber,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (granted) StatusEmerald.copy(alpha = 0.16f) else accent)
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (granted) StatusEmerald else onAccent
            )
        }
    }
}

@Composable
internal fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianCard)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = onAccent,
                checkedTrackColor = accent,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = ObsidianSurface
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

private sealed interface BoundedReadResult {
    data class Success(val text: String) : BoundedReadResult
    data object TooLarge : BoundedReadResult
    data object Failed : BoundedReadResult
}

private fun readBoundedUtf8Text(
    context: android.content.Context,
    uri: android.net.Uri,
    maxBytes: Int
): BoundedReadResult {
    return runCatching {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return@runCatching BoundedReadResult.Failed
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    return@runCatching BoundedReadResult.TooLarge
                }
                out.write(buffer, 0, read)
            }
            BoundedReadResult.Success(out.toString(Charsets.UTF_8.name()))
        }
    }.getOrDefault(BoundedReadResult.Failed)
}

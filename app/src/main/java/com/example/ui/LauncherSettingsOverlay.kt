package com.example.ui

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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.rememberCoroutineScope
import com.example.data.AppEntry
import com.example.data.FloatingMode
import com.example.data.HandlePosition
import com.example.data.IconPackInfo
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.LauncherStorage
import com.example.data.NotificationBadgeMode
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
import com.example.ui.theme.IconShapeGeometry.toComposeShape
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun LauncherSettingsOverlay(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    allApps: List<AppEntry> = emptyList(),
    installedIconPacks: List<IconPackInfo> = emptyList(),
    iconProvider: ((String) -> ImageBitmap?)? = null,
    onDismiss: () -> Unit,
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
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val context = LocalContext.current
    var isClosing by remember { mutableStateOf(false) }
    val requestDismiss = remember(onDismiss) {
        {
            if (!isClosing) isClosing = true
        }
    }
    BackHandler(onBack = requestDismiss)

    val springProgressState = rememberFastOverlayProgress(
        targetValue = if (isClosing) 0f else 1f,
        stiffness = if (isClosing) 2400f else 1600f,
        onSettled = { settled ->
            if (isClosing && settled <= 0.01f) {
                onDismiss()
            }
        }
    )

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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = requestDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to Home",
                        tint = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "AeroLauncher Settings",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "5×6 Grid • Widgets • 2×2 Folders • Floating Window",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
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

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            // SECTION 0A: Visual Personalization & Notification Badges (Phase 2 — Kvaesitso Architecture)
            SettingsSectionCard(title = "Visual Personalization & Badges") {
                Text(
                    text = "Adaptive Icon Shape",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    IconShape.entries.forEach { shape ->
                        val selected = settings.iconShape == shape
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) accent.copy(alpha = 0.18f) else ObsidianCard)
                                .border(
                                    1.dp,
                                    if (selected) accent else ObsidianBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(iconShape = shape) }
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag("icon_shape_${shape.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(28.dp)
                                    .then(
                                        if (shape == IconShape.SYSTEM_DEFAULT) {
                                            Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(
                                                    1.4.dp,
                                                    if (selected) accent else TextSecondary.copy(alpha = 0.7f),
                                                    RoundedCornerShape(8.dp)
                                                )
                                        } else {
                                            Modifier
                                                .clip(shape.toComposeShape())
                                                .background(if (selected) accent else TextSecondary.copy(alpha = 0.55f))
                                        }
                                    )
                            ) {
                                if (shape == IconShape.SYSTEM_DEFAULT) {
                                    Icon(
                                        imageVector = AeroIcons.Android,
                                        contentDescription = null,
                                        tint = if (selected) accent else TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = shape.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) accent else TextPrimary,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Icon Pack (ADW / Nova / Go)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = if (installedIconPacks.isEmpty()) {
                        "No third-party icon packs detected. Install any Play Store icon pack to apply it here."
                    } else {
                        "${installedIconPacks.size} installed icon pack(s) detected"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val isSystemDefault = settings.iconPackPackage.isNullOrBlank()
                    IconPackOptionRow(
                        label = "System Default",
                        subtitle = "Uses masked app icons with selected shape",
                        selected = isSystemDefault,
                        testTag = "icon_pack_default",
                        onClick = { onUpdateSettings { it.copy(iconPackPackage = null) } }
                    )
                    installedIconPacks.forEach { pack ->
                        IconPackOptionRow(
                            label = pack.label,
                            subtitle = pack.packageName,
                            selected = settings.iconPackPackage == pack.packageName,
                            testTag = "icon_pack_${pack.packageName}",
                            onClick = { onUpdateSettings { it.copy(iconPackPackage = pack.packageName) } }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                SettingsToggleRow(
                    title = "Material You Dynamic Color",
                    subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "Adapts Settings, Drawer, Folders & Menus to your wallpaper palette"
                    } else {
                        "Uses AeroLauncher dark accent theme (Android 12+ required for wallpaper palette)"
                    },
                    checked = settings.dynamicColorEnabled,
                    testTag = "switch_dynamic_color",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(dynamicColorEnabled = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Material You Themed Icons",
                    subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        "Applies wallpaper-tinted monochrome icons where supported (Android 13+)"
                    } else {
                        "Requires Android 13+ monochrome Adaptive Icons"
                    },
                    checked = settings.themedIconsEnabled,
                    testTag = "switch_themed_icons",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(themedIconsEnabled = enabled) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsToggleRow(
                    title = "Notification Badges (Local Only)",
                    subtitle = "Shows unread dots or counts on apps & folders without storing notification text",
                    checked = settings.notificationBadgesEnabled,
                    testTag = "switch_notification_badges",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(notificationBadgesEnabled = enabled) }
                    }
                )

                if (settings.notificationBadgesEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NotificationBadgeMode.entries.forEach { mode ->
                            val selected = settings.notificationBadgeMode == mode
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) accent.copy(alpha = 0.2f) else ObsidianCard)
                                    .border(
                                        1.dp,
                                        if (selected) accent else ObsidianBorder,
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onUpdateSettings { it.copy(notificationBadgeMode = mode) }
                                    }
                                    .padding(vertical = 10.dp)
                                    .testTag("badge_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) accent else TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionActionRow(
                        icon = Icons.Default.Notifications,
                        title = "Notification Access",
                        subtitle = if (permissionStatus.hasNotificationListenerPermission) {
                            "Active: counting active app notifications locally on-device"
                        } else {
                            "Enable AeroLauncher in Notification Access to show live unread badges"
                        },
                        granted = permissionStatus.hasNotificationListenerPermission,
                        buttonLabel = if (permissionStatus.hasNotificationListenerPermission) "Active" else "Enable",
                        testTag = "btn_notification_access",
                        onClick = onOpenNotificationListenerSettings
                    )
                }
            }

            // SECTION 0: Home Screen, Widgets, Gestures & Hidden Apps (forkyhome + Fossify features)
            SettingsSectionCard(title = "Home Screen, Widgets & Gestures") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickTileButton(
                        icon = AeroIcons.Widgets,
                        label = "Widgets",
                        testTag = "settings_open_widgets_btn",
                        onClick = {
                            onDismiss()
                            onOpenWidgets()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickTileButton(
                        icon = AeroIcons.Wallpaper,
                        label = "Wallpaper",
                        testTag = "settings_change_wallpaper_btn",
                        onClick = onChangeWallpaper,
                        modifier = Modifier.weight(1f)
                    )
                    QuickTileButton(
                        icon = AeroIcons.VisibilityOff,
                        label = "Hidden (${settings.hiddenApps.size})",
                        testTag = "settings_hidden_apps_btn",
                        onClick = { showHiddenAppsDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Show App Labels on Home Screen",
                    subtitle = if (settings.showHomeLabels) {
                        "App names shown below icons on the 5×6 desktop"
                    } else {
                        "Minimal icon-only desktop (Fossify / Forky clean mode)"
                    },
                    checked = settings.showHomeLabels,
                    testTag = "switch_show_home_labels",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(showHomeLabels = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Lock Home Screen Layout",
                    subtitle = if (settings.lockDesktop) {
                        "Locked: prevents accidental drag-and-drop or resizing"
                    } else {
                        "Unlocked: long-press and move 12.dp to drag icons, folders & widgets"
                    },
                    checked = settings.lockDesktop,
                    testTag = "switch_lock_desktop",
                    onCheckedChange = { locked ->
                        onUpdateSettings { it.copy(lockDesktop = locked) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Swipe Down for Notifications",
                    subtitle = "Swipe down anywhere on Home screen to expand the notification shade",
                    checked = settings.swipeDownNotifications,
                    testTag = "switch_swipe_down_notifications",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(swipeDownNotifications = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Double-Tap Empty Space to Lock Screen",
                    subtitle = if (permissionStatus.isAccessibilityEnabled) {
                        "Double-tap any empty spot on Home to sleep/lock instantly"
                    } else {
                        "Requires AeroLauncher Accessibility Service (enable below)"
                    },
                    checked = settings.doubleTapToLock,
                    testTag = "switch_double_tap_lock",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(doubleTapToLock = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Enable App Drawer",
                    subtitle = if (settings.appDrawerEnabled) {
                        "Drawer Mode: swipe up on Home for all apps"
                    } else {
                        "Standard Mode: all installed apps shown directly on Home pages"
                    },
                    checked = settings.appDrawerEnabled,
                    testTag = "switch_app_drawer",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(appDrawerEnabled = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Page 1 Date & Clock Header",
                    subtitle = "Optional header above Page 1 (OFF by default for tight 5×6 grid)",
                    checked = settings.showClockHeader,
                    testTag = "switch_clock_header",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(showClockHeader = enabled) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onCreateFolder,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = onAccent
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_create_folder_btn")
                    ) {
                        Icon(
                            imageVector = AeroIcons.CreateNewFolder,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Folder", fontWeight = FontWeight.SemiBold)
                    }

                    OutlinedButton(
                        onClick = { showResetConfirm = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_reset_layout_btn")
                    ) {
                        Icon(
                            imageVector = AeroIcons.RestartAlt,
                            contentDescription = null,
                            tint = DangerCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset Grid", color = DangerCoral)
                    }
                }
            }

            // SECTION 1: Floating Window Quick Setup
            SettingsSectionCard(title = "Floating Window Setup (No Root)") {
                PermissionActionRow(
                    icon = AeroIcons.Layers,
                    title = "Grant Overlay Permission",
                    subtitle = "Draws the edge swipe handle & Release pill over apps",
                    granted = permissionStatus.hasOverlayPermission,
                    buttonLabel = if (permissionStatus.hasOverlayPermission) "Granted" else "Grant",
                    testTag = "btn_grant_overlay",
                    onClick = onOpenOverlaySettings
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionActionRow(
                    icon = AeroIcons.AccessibilityNew,
                    title = "Open Accessibility Settings",
                    subtitle = if (permissionStatus.isAccessibilityEnabled) {
                        "Active: Smart Recents Auto-Float & double-tap lock ready"
                    } else {
                        "Android 13+ APK: if blocked, open App Info → ⋮ → Allow restricted settings"
                    },
                    granted = permissionStatus.isAccessibilityEnabled,
                    buttonLabel = if (permissionStatus.isAccessibilityEnabled) "Active" else "Enable",
                    testTag = "btn_open_accessibility",
                    onClick = onOpenAccessibilitySettings
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionActionRow(
                    icon = AeroIcons.PictureInPictureAlt,
                    title = "Check Freeform Support",
                    subtitle = if (permissionStatus.isFreeformFeatureSupported || permissionStatus.isFreeformDeveloperSettingEnabled) {
                        "Freeform API supported; Smart Recents recommended on Realme UI"
                    } else {
                        "Realme UI uses Smart Recents Auto-Float without Developer flags"
                    },
                    granted = permissionStatus.isFreeformFeatureSupported || permissionStatus.isFreeformDeveloperSettingEnabled,
                    buttonLabel = "Check",
                    testTag = "btn_check_freeform",
                    onClick = {
                        onRefreshPermissions()
                        showFreeformDialog = true
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionActionRow(
                    icon = Icons.Default.Home,
                    title = "Default Home Launcher",
                    subtitle = "Set AeroLauncher as your system Home screen",
                    granted = permissionStatus.isDefaultHome,
                    buttonLabel = if (permissionStatus.isDefaultHome) "Default" else "Set Home",
                    testTag = "btn_set_default_home",
                    onClick = onOpenDefaultHomeSettings
                )
            }

            // SECTION 2: Bar Visibility (Floating Bar + System Bars)
            SettingsSectionCard(title = "Bar Visibility (Visible / Invisible)") {
                Text(
                    text = "Floating Gesture Bar Mode",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val isVisibleBar = !settings.invisibleHandle
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isVisibleBar) accent.copy(alpha = 0.2f) else ObsidianCard)
                            .border(
                                1.dp,
                                if (isVisibleBar) accent else ObsidianBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                onUpdateSettings { it.copy(invisibleHandle = false, floatingHandleEnabled = true) }
                            }
                            .padding(vertical = 11.dp)
                            .testTag("btn_bar_mode_visible")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AeroIcons.Visibility,
                                contentDescription = null,
                                tint = if (isVisibleBar) accent else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Bar Visible",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isVisibleBar) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isVisibleBar) accent else TextPrimary
                            )
                        }
                    }

                    val isInvisibleBar = settings.invisibleHandle
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isInvisibleBar) accent.copy(alpha = 0.2f) else ObsidianCard)
                            .border(
                                1.dp,
                                if (isInvisibleBar) accent else ObsidianBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                onUpdateSettings { it.copy(invisibleHandle = true, floatingHandleEnabled = true) }
                            }
                            .padding(vertical = 11.dp)
                            .testTag("btn_bar_mode_invisible")
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AeroIcons.VisibilityOff,
                                contentDescription = null,
                                tint = if (isInvisibleBar) accent else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Bar Invisible",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isInvisibleBar) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isInvisibleBar) accent else TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Top Status Bar Visible",
                    subtitle = if (settings.showStatusBar) {
                        "Visible: clock, battery & notifications shown on Home screen"
                    } else {
                        "Invisible: full-screen immersive desktop (swipe top edge to peek)"
                    },
                    checked = settings.showStatusBar,
                    testTag = "switch_show_status_bar",
                    onCheckedChange = { visible ->
                        onUpdateSettings { it.copy(showStatusBar = visible) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Bottom System Navigation Bar Visible",
                    subtitle = if (settings.showNavigationBar) {
                        "Visible: system gesture pill / navigation buttons shown"
                    } else {
                        "Invisible: hides bottom system bar on Home screen"
                    },
                    checked = settings.showNavigationBar,
                    testTag = "switch_show_navigation_bar",
                    onCheckedChange = { visible ->
                        onUpdateSettings { it.copy(showNavigationBar = visible) }
                    }
                )
            }

            // SECTION 3: Smart Floating Window Engine
            SettingsSectionCard(title = "Floating Window Engine") {
                FloatingMode.entries.forEach { mode ->
                    val selected = settings.floatingMode == mode
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .background(
                                if (selected) accent.copy(alpha = 0.14f) else ObsidianCard
                            )
                            .border(
                                1.dp,
                                if (selected) accent else ObsidianBorder,
                                RoundedCornerShape(15.dp)
                            )
                            .clickable {
                                onUpdateSettings { it.copy(floatingMode = mode) }
                            }
                            .padding(12.dp)
                            .testTag("floating_mode_${mode.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = if (selected) AeroIcons.RadioButtonChecked else AeroIcons.RadioButtonUnchecked,
                            contentDescription = mode.label,
                            tint = if (selected) accent else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (selected) accent else TextPrimary
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                if (settings.floatingMode == FloatingMode.SMART_RECENTS) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "Turbo Direct Recents",
                        subtitle = if (settings.fastDirectRecents) {
                            "Fastest (~0.4s): skips Home step before opening Recents"
                        } else {
                            "Compatibility Mode: goes Home first (use if browsers cancel floating)"
                        },
                        checked = settings.fastDirectRecents,
                        testTag = "switch_fast_direct_recents",
                        onCheckedChange = { fast ->
                            onUpdateSettings { it.copy(fastDirectRecents = fast) }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Recents Wait Limit",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${settings.recentsDelayMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                    Slider(
                        value = settings.recentsDelayMs.toFloat(),
                        onValueChange = { ms ->
                            onUpdateSettings { it.copy(recentsDelayMs = ms.roundToInt()) }
                        },
                        valueRange = 160f..850f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent
                        ),
                        modifier = Modifier.testTag("slider_recents_delay")
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Fallback 3-Dot Tap Position",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Used automatically if Realme UI hides the 3-dot button from Accessibility",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RecentsTapPreviewMiniScreen(
                            tapXPercent = settings.fallbackTapXPercent,
                            tapYPercent = settings.fallbackTapYPercent,
                            modifier = Modifier
                                .width(82.dp)
                                .aspectRatio(9f / 18f)
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tap X", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                Text(
                                    "${(settings.fallbackTapXPercent * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent
                                )
                            }
                            Slider(
                                value = settings.fallbackTapXPercent,
                                onValueChange = { x ->
                                    onUpdateSettings { it.copy(fallbackTapXPercent = x) }
                                },
                                valueRange = 0.10f..0.95f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent
                                ),
                                modifier = Modifier.testTag("slider_fallback_tap_x")
                            )

                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Tap Y", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                Text(
                                    "${(settings.fallbackTapYPercent * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = accent
                                )
                            }
                            Slider(
                                value = settings.fallbackTapYPercent,
                                onValueChange = { y ->
                                    onUpdateSettings { it.copy(fallbackTapYPercent = y) }
                                },
                                valueRange = 0.05f..0.60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = accent,
                                    activeTrackColor = accent
                                ),
                                modifier = Modifier.testTag("slider_fallback_tap_y")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onPreviewTapDot,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_preview_tap_dot")
                    ) {
                        Icon(
                            imageVector = AeroIcons.MyLocation,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Preview Tap Dot on Screen (3.5s)",
                            color = accent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // SECTION 4: Invisible Gesture Zone Config
            SettingsSectionCard(title = "Floating Window Gesture Zone") {
                SettingsToggleRow(
                    title = "Enable In-App Gesture",
                    subtitle = "Swipe up from corner/edge inside apps to float immediately",
                    checked = settings.floatingHandleEnabled,
                    testTag = "switch_floating_handle",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(floatingHandleEnabled = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsToggleRow(
                    title = "Completely Invisible (No Bar Shown)",
                    subtitle = "Zero bar on screen — works like a native system gesture",
                    checked = settings.invisibleHandle,
                    testTag = "switch_invisible_handle",
                    onCheckedChange = { invisible ->
                        onUpdateSettings { it.copy(invisibleHandle = invisible) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Gesture Zone (Bottom-Right Corner recommended)",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))

                val cornerPositions = listOf(HandlePosition.BOTTOM_RIGHT, HandlePosition.BOTTOM_LEFT)
                val edgePositions = listOf(HandlePosition.RIGHT, HandlePosition.LEFT, HandlePosition.BOTTOM)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    cornerPositions.forEach { pos ->
                        val selected = settings.handlePosition == pos
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) accent.copy(alpha = 0.2f) else ObsidianCard
                                )
                                .border(
                                    1.dp,
                                    if (selected) accent else ObsidianBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(handlePosition = pos) }
                                }
                                .padding(vertical = 11.dp)
                                .testTag("handle_pos_${pos.name.lowercase()}")
                        ) {
                            Text(
                                text = pos.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) accent else TextPrimary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    edgePositions.forEach { pos ->
                        val selected = settings.handlePosition == pos
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) accent.copy(alpha = 0.2f) else ObsidianCard
                                )
                                .border(
                                    1.dp,
                                    if (selected) accent else ObsidianBorder,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    onUpdateSettings { it.copy(handlePosition = pos) }
                                }
                                .padding(vertical = 11.dp)
                                .testTag("handle_pos_${pos.name.lowercase()}")
                        ) {
                            Text(
                                text = pos.label.removeSuffix(" Edge").removeSuffix(" Center"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) accent else TextPrimary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Gesture Zone Width",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "${settings.handleSizeDp.roundToInt()} dp",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                }
                Slider(
                    value = settings.handleSizeDp,
                    onValueChange = { size ->
                        onUpdateSettings { it.copy(handleSizeDp = size) }
                    },
                    valueRange = 56f..160f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent
                    ),
                    modifier = Modifier.testTag("slider_handle_size")
                )

                if (!settings.invisibleHandle) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Bar Opacity",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "${(settings.handleOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent
                        )
                    }
                    Slider(
                        value = settings.handleOpacity,
                        onValueChange = { opacity ->
                            onUpdateSettings { it.copy(handleOpacity = opacity) }
                        },
                        valueRange = 0.05f..0.90f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent
                        ),
                        modifier = Modifier.testTag("slider_handle_opacity")
                    )
                }
            }

            // SECTION 5: Backup & Restore (forkyhome-launcher JSON backup feature)
            SettingsSectionCard(title = "Backup & Restore (Layout, Folders & Settings)") {
                Text(
                    text = "Export your 5×6 desktop grid, 2×2 folders, dock, widgets, icon shape, icon pack, and settings to a JSON file, or restore a previous backup.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("aerolauncher_backup.json") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_export_backup_btn")
                    ) {
                        Icon(
                            imageVector = AeroIcons.Upload,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export JSON", color = accent)
                    }

                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_import_backup_btn")
                    ) {
                        Icon(
                            imageVector = AeroIcons.Download,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import JSON", color = TextPrimary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }

    if (showHiddenAppsDialog && iconProvider != null) {
        HiddenAppsManagerDialog(
            allApps = allApps,
            hiddenPackages = settings.hiddenApps,
            iconProvider = iconProvider,
            onToggleHideApp = onToggleHideApp,
            onDismiss = { showHiddenAppsDialog = false }
        )
    }

    if (showFreeformDialog) {
        AlertDialog(
            onDismissRequest = { showFreeformDialog = false },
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
                    showFreeformDialog = false
                    onOpenDeveloperOptions()
                }) {
                    Text("Developer Options", color = accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFreeformDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = PopupGlassSurface,
            title = { Text("Reset Home Layout?", color = TextPrimary) },
            text = {
                Text(
                    "This restores all installed apps to their default 5×6 pages and clears custom folders.",
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onResetLayout()
                }) {
                    Text("Reset", color = DangerCoral, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun IconPackOptionRow(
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
private fun QuickTileButton(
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
private fun RecentsTapPreviewMiniScreen(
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
private fun SettingsSectionCard(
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
private fun PermissionActionRow(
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
private fun SettingsToggleRow(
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


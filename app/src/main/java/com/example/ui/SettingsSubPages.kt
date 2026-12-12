package com.example.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AppEntry
import com.example.data.FloatingMode
import com.example.data.HandlePosition
import com.example.data.HomeGridPreset
import com.example.data.IconPackInfo
import com.example.data.IconShape
import com.example.data.LauncherSettings
import com.example.data.NotificationBadgeMode
import com.example.data.SystemPermissionStatus
import com.example.ui.components.AppIconImage
import com.example.ui.components.HOME_ICON_SIZE
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.IconShapeGeometry.toComposeShape
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
internal fun HomeGridSettingsPage(
    settings: LauncherSettings,
    allApps: List<AppEntry>,
    iconProvider: ((String) -> ImageBitmap?)?,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit
) {
    // Buffer iconScale locally during Slider drag so live preview runs at 60fps without
    // recomposing the entire desktop or writing to disk on every drag tick!
    var draftScale by remember(settings.iconScale) {
        mutableFloatStateOf(settings.iconScale.coerceIn(0.85f, 1.15f))
    }

    SettingsSectionCard(title = "Live Grid & Icon Preview") {
        HomeGridLivePreviewBox(
            gridColumns = settings.gridColumns,
            iconShape = settings.iconShape,
            iconScale = draftScale,
            showHomeLabels = settings.showHomeLabels,
            allApps = allApps,
            iconProvider = iconProvider
        )
        Spacer(modifier = Modifier.height(14.dp))
        HomeGridPresetRow(
            gridColumns = settings.gridColumns,
            gridRows = settings.gridRows,
            onSelectPreset = { cols, rows ->
                onUpdateSettings { it.copy(gridColumns = cols, gridRows = rows) }
            }
        )
        Spacer(modifier = Modifier.height(14.dp))
        HomeIconScaleControl(
            draftScale = draftScale,
            onDraftScaleChange = { draftScale = it },
            onCommitScale = { committed ->
                if (committed != settings.iconScale) {
                    onUpdateSettings { it.copy(iconScale = committed) }
                }
            }
        )
    }

    HomeDesktopBehaviorSection(
        settings = settings,
        onUpdateSettings = onUpdateSettings
    )
}

@Composable
private fun HomeGridLivePreviewBox(
    gridColumns: Int,
    iconShape: IconShape,
    iconScale: Float,
    showHomeLabels: Boolean,
    allApps: List<AppEntry>,
    iconProvider: ((String) -> ImageBitmap?)?
) {
    val accent = MaterialTheme.colorScheme.primary
    val previewApps = remember(allApps, gridColumns) { allApps.take(gridColumns) }
    val previewIconSize = (HOME_ICON_SIZE * iconScale).coerceIn(44.dp, 64.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF101521))
            .border(1.dp, ObsidianBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .testTag("settings_live_grid_preview")
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) {
            for (col in 0 until gridColumns) {
                val sampleApp = previewApps.getOrNull(col)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    if (sampleApp != null && iconProvider != null) {
                        AppIconImage(
                            packageName = sampleApp.packageName,
                            label = sampleApp.label,
                            iconProvider = iconProvider,
                            size = previewIconSize,
                            cornerRadius = 14.dp
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(previewIconSize)
                                .clip(iconShape.toComposeShape())
                                .background(accent.copy(alpha = 0.28f))
                        ) {
                            Icon(
                                imageVector = AeroIcons.Apps,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(previewIconSize * 0.45f)
                            )
                        }
                    }
                    if (showHomeLabels) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = sampleApp?.label ?: "App ${col + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeGridPresetRow(
    gridColumns: Int,
    gridRows: Int,
    onSelectPreset: (Int, Int) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Text(
        text = "Home Screen Grid",
        style = MaterialTheme.typography.titleSmall,
        color = TextPrimary
    )
    Text(
        text = "Changing grid size safely reflows icons without losing apps or folders.",
        style = MaterialTheme.typography.labelSmall,
        color = TextSecondary
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        HomeGridPreset.entries.forEach { preset ->
            val selected = gridColumns == preset.columns && gridRows == preset.rows
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) accent.copy(alpha = 0.18f) else ObsidianCard)
                    .border(
                        1.dp,
                        if (selected) accent else ObsidianBorder,
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectPreset(preset.columns, preset.rows) }
                    .padding(vertical = 11.dp, horizontal = 6.dp)
                    .testTag("grid_preset_${preset.name.lowercase()}")
            ) {
                Text(
                    text = "${preset.columns} × ${preset.rows}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) accent else TextPrimary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when (preset) {
                        HomeGridPreset.COMPACT_4X5 -> "Roomy"
                        HomeGridPreset.STANDARD_5X6 -> "Balanced"
                        HomeGridPreset.DENSE_5X7 -> "Dense"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeIconScaleControl(
    draftScale: Float,
    onDraftScaleChange: (Float) -> Unit,
    onCommitScale: (Float) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val scalePercent = (draftScale * 100f).roundToInt()
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Icon Size Scale",
            style = MaterialTheme.typography.titleSmall,
            color = TextPrimary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (scalePercent != 100) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .clickable {
                            onDraftScaleChange(1.0f)
                            onCommitScale(1.0f)
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("settings_icon_scale_reset")
                )
            }
            Text(
                text = "$scalePercent%",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent
            )
        }
    }
    Slider(
        value = draftScale.coerceIn(0.85f, 1.15f),
        onValueChange = { raw ->
            val snapped = ((raw * 20f).roundToInt() / 20f).coerceIn(0.85f, 1.15f)
            if (snapped != draftScale) {
                onDraftScaleChange(snapped)
            }
        },
        onValueChangeFinished = { onCommitScale(draftScale) },
        valueRange = 0.85f..1.15f,
        steps = 5,
        colors = SliderDefaults.colors(
            thumbColor = accent,
            activeTrackColor = accent
        ),
        modifier = Modifier.testTag("settings_icon_scale_slider")
    )
}

@Composable
private fun HomeDesktopBehaviorSection(
    settings: LauncherSettings,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit
) {
    SettingsSectionCard(title = "Desktop & System Bars") {
        SettingsToggleRow(
            title = "Show App Labels on Home Screen",
            subtitle = if (settings.showHomeLabels) {
                "App names shown below icons on the ${settings.gridColumns}×${settings.gridRows} desktop"
            } else {
                "Minimal icon-only desktop mode"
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
                "Unlocked: long-press to drag icons, folders & widgets"
            },
            checked = settings.lockDesktop,
            testTag = "switch_lock_desktop",
            onCheckedChange = { locked ->
                onUpdateSettings { it.copy(lockDesktop = locked) }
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
            subtitle = "Optional header above Page 1 (OFF by default for maximum grid rows)",
            checked = settings.showClockHeader,
            testTag = "switch_clock_header",
            onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(showClockHeader = enabled) }
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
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
}

@Composable
internal fun IconsLookSettingsPage(
    settings: LauncherSettings,
    installedIconPacks: List<IconPackInfo>,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

    SettingsSectionCard(title = "Icon Shape & Material You") {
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

        Spacer(modifier = Modifier.height(12.dp))
        SettingsToggleRow(
            title = "Material You Dynamic Color",
            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                "Adapts Settings, Drawer, Folders & Menus to your wallpaper palette"
            } else {
                "Uses AeroLauncher dark accent theme (Android 12+ required)"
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
    }

    SettingsSectionCard(title = "Icon Pack (ADW / Nova / Go)") {
        Text(
            text = if (installedIconPacks.isEmpty()) {
                "No third-party icon packs detected. Install any Play Store icon pack to apply it here."
            } else {
                "${installedIconPacks.size} installed icon pack(s) detected — loaded on demand with zero idle overhead."
            },
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val isSystemDefault = settings.iconPackPackage.isNullOrBlank()
            IconPackOptionRow(
                label = "System Default",
                subtitle = "Crisp adaptive icons using selected shape",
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
    }
}

@Composable
internal fun GesturesBadgesSettingsPage(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenNotificationListenerSettings: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

    SettingsSectionCard(title = "Home Screen Gestures") {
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
                "Requires AeroLauncher Accessibility Service (enable in Floating Window settings)"
            },
            checked = settings.doubleTapToLock,
            testTag = "switch_double_tap_lock",
            onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(doubleTapToLock = enabled) }
            }
        )
    }

    SettingsSectionCard(title = "Notification Badges (Local Only)") {
        SettingsToggleRow(
            title = "Enable Notification Badges",
            subtitle = "Shows unread dots or counts on apps & folders without storing notification text",
            checked = settings.notificationBadgesEnabled,
            testTag = "switch_notification_badges",
            onCheckedChange = { enabled ->
                onUpdateSettings { it.copy(notificationBadgesEnabled = enabled) }
            }
        )

        if (settings.notificationBadgesEnabled) {
            Spacer(modifier = Modifier.height(10.dp))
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
}

@Composable
internal fun FloatingWindowSettingsPage(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onCheckFreeform: () -> Unit,
    onPreviewTapDot: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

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
            onClick = onCheckFreeform
        )
    }

    SettingsSectionCard(title = "Floating Gesture Bar Mode") {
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
    }

    SettingsSectionCard(title = "Floating Window Engine") {
        FloatingMode.entries.forEach { mode ->
            val selected = settings.floatingMode == mode
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (selected) accent.copy(alpha = 0.14f) else ObsidianCard)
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
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
                Text("Recents Wait Limit", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Text("${settings.recentsDelayMs} ms", style = MaterialTheme.typography.labelMedium, color = accent)
            }
            Slider(
                value = settings.recentsDelayMs.toFloat(),
                onValueChange = { ms ->
                    onUpdateSettings { it.copy(recentsDelayMs = ms.roundToInt()) }
                },
                valueRange = 160f..850f,
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                modifier = Modifier.testTag("slider_recents_delay")
            )

            Spacer(modifier = Modifier.height(4.dp))
            Text("Fallback 3-Dot Tap Position", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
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
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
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
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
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
                Text("Preview Tap Dot on Screen (3.5s)", color = accent, fontWeight = FontWeight.Medium)
            }
        }
    }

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
                        .background(if (selected) accent.copy(alpha = 0.2f) else ObsidianCard)
                        .border(1.dp, if (selected) accent else ObsidianBorder, RoundedCornerShape(14.dp))
                        .clickable { onUpdateSettings { it.copy(handlePosition = pos) } }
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
                        .background(if (selected) accent.copy(alpha = 0.2f) else ObsidianCard)
                        .border(1.dp, if (selected) accent else ObsidianBorder, RoundedCornerShape(14.dp))
                        .clickable { onUpdateSettings { it.copy(handlePosition = pos) } }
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
            Text("Gesture Zone Width", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text("${settings.handleSizeDp.roundToInt()} dp", style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = settings.handleSizeDp,
            onValueChange = { size ->
                onUpdateSettings { it.copy(handleSizeDp = size) }
            },
            valueRange = 56f..160f,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
            modifier = Modifier.testTag("slider_handle_size")
        )

        if (!settings.invisibleHandle) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Bar Opacity", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Text("${(settings.handleOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = accent)
            }
            Slider(
                value = settings.handleOpacity,
                onValueChange = { opacity ->
                    onUpdateSettings { it.copy(handleOpacity = opacity) }
                },
                valueRange = 0.05f..0.90f,
                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                modifier = Modifier.testTag("slider_handle_opacity")
            )
        }
    }
}

@Composable
internal fun AppsBackupSettingsPage(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenHiddenApps: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onCreateFolder: () -> Unit,
    onRequestResetLayout: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    SettingsSectionCard(title = "Default Launcher & Hidden Apps") {
        PermissionActionRow(
            icon = Icons.Default.Home,
            title = "Default Home Launcher",
            subtitle = "Set AeroLauncher as your system Home screen",
            granted = permissionStatus.isDefaultHome,
            buttonLabel = if (permissionStatus.isDefaultHome) "Default" else "Set Home",
            testTag = "btn_set_default_home",
            onClick = onOpenDefaultHomeSettings
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .clickable(onClick = onOpenHiddenApps)
                .padding(14.dp)
                .testTag("settings_hidden_apps_btn")
        ) {
            Icon(
                imageVector = AeroIcons.VisibilityOff,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hidden Apps (${settings.hiddenApps.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Hide or unhide apps from Home screen & App Drawer",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            Text(
                text = "Manage",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = accent
            )
        }
    }

    SettingsSectionCard(title = "Backup & Restore (JSON)") {
        Text(
            text = "Export your ${settings.gridColumns}×${settings.gridRows} desktop grid, icon scale, folders, dock, widgets, icon pack, and settings to a JSON file, or restore a previous backup.",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedButton(
                onClick = onExportBackup,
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
                onClick = onImportBackup,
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

    SettingsSectionCard(title = "Layout Tools & About") {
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
                onClick = onRequestResetLayout,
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

        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ObsidianCard)
                .padding(12.dp)
        ) {
            Text(
                text = "AeroLauncher v1.1.0",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary
            )
            Text(
                text = "Package: com.nasim.aerolauncher • License: GNU GPL-3.0",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

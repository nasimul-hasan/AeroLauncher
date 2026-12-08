package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FloatingMode
import com.example.data.HandlePosition
import com.example.data.LauncherSettings
import com.example.data.SystemPermissionStatus
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OnSkyAccent
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun LauncherSettingsOverlay(
    settings: LauncherSettings,
    permissionStatus: SystemPermissionStatus,
    onDismiss: () -> Unit,
    onUpdateSettings: ((LauncherSettings) -> LauncherSettings) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenDefaultHomeSettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onPreviewTapDot: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onCreateFolder: () -> Unit,
    onResetLayout: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    var showFreeformDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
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
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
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
                        text = "5×6 Grid • 2×2 Folders • Smart Floating Window",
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
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh status",
                    tint = SkyAccent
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
            // SECTION 1: Floating Window Quick Setup
            SettingsSectionCard(title = "Floating Window Setup (No Root)") {
                PermissionActionRow(
                    icon = Icons.Rounded.Layers,
                    title = "Grant Overlay Permission",
                    subtitle = "Draws the edge swipe handle & Release pill over apps",
                    granted = permissionStatus.hasOverlayPermission,
                    buttonLabel = if (permissionStatus.hasOverlayPermission) "Granted" else "Grant",
                    testTag = "btn_grant_overlay",
                    onClick = onOpenOverlaySettings
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionActionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Open Accessibility Settings",
                    subtitle = "Enables Smart Recents Auto-Float & gesture detection",
                    granted = permissionStatus.isAccessibilityEnabled,
                    buttonLabel = if (permissionStatus.isAccessibilityEnabled) "Active" else "Enable",
                    testTag = "btn_open_accessibility",
                    onClick = onOpenAccessibilitySettings
                )
                Spacer(modifier = Modifier.height(10.dp))
                PermissionActionRow(
                    icon = Icons.Rounded.PictureInPictureAlt,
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
                    icon = Icons.Rounded.Home,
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
                            .background(if (isVisibleBar) SkyAccent.copy(alpha = 0.2f) else ObsidianCard)
                            .border(
                                1.dp,
                                if (isVisibleBar) SkyAccent else ObsidianBorder,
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
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                tint = if (isVisibleBar) SkyAccent else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Bar Visible",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isVisibleBar) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isVisibleBar) SkyAccent else TextPrimary
                            )
                        }
                    }

                    val isInvisibleBar = settings.invisibleHandle
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isInvisibleBar) SkyAccent.copy(alpha = 0.2f) else ObsidianCard)
                            .border(
                                1.dp,
                                if (isInvisibleBar) SkyAccent else ObsidianBorder,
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
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = if (isInvisibleBar) SkyAccent else TextSecondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Bar Invisible",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isInvisibleBar) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isInvisibleBar) SkyAccent else TextPrimary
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
                                if (selected) SkyAccent.copy(alpha = 0.14f) else ObsidianCard
                            )
                            .border(
                                1.dp,
                                if (selected) SkyAccent else ObsidianBorder,
                                RoundedCornerShape(15.dp)
                            )
                            .clickable {
                                onUpdateSettings { it.copy(floatingMode = mode) }
                            }
                            .padding(12.dp)
                            .testTag("floating_mode_${mode.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = mode.label,
                            tint = if (selected) SkyAccent else TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (selected) SkyAccent else TextPrimary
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

                    // Recents Fallback Timeout Slider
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
                            color = SkyAccent
                        )
                    }
                    Slider(
                        value = settings.recentsDelayMs.toFloat(),
                        onValueChange = { ms ->
                            onUpdateSettings { it.copy(recentsDelayMs = ms.roundToInt()) }
                        },
                        valueRange = 160f..850f,
                        colors = SliderDefaults.colors(
                            thumbColor = SkyAccent,
                            activeTrackColor = SkyAccent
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
                                    color = SkyAccent
                                )
                            }
                            Slider(
                                value = settings.fallbackTapXPercent,
                                onValueChange = { x ->
                                    onUpdateSettings { it.copy(fallbackTapXPercent = x) }
                                },
                                valueRange = 0.10f..0.95f,
                                colors = SliderDefaults.colors(
                                    thumbColor = SkyAccent,
                                    activeTrackColor = SkyAccent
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
                                    color = SkyAccent
                                )
                            }
                            Slider(
                                value = settings.fallbackTapYPercent,
                                onValueChange = { y ->
                                    onUpdateSettings { it.copy(fallbackTapYPercent = y) }
                                },
                                valueRange = 0.05f..0.60f,
                                colors = SliderDefaults.colors(
                                    thumbColor = SkyAccent,
                                    activeTrackColor = SkyAccent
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
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = SkyAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Preview Tap Dot on Screen (3.5s)",
                            color = SkyAccent,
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
                                    if (selected) SkyAccent.copy(alpha = 0.2f) else ObsidianCard
                                )
                                .border(
                                    1.dp,
                                    if (selected) SkyAccent else ObsidianBorder,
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
                                color = if (selected) SkyAccent else TextPrimary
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
                                    if (selected) SkyAccent.copy(alpha = 0.2f) else ObsidianCard
                                )
                                .border(
                                    1.dp,
                                    if (selected) SkyAccent else ObsidianBorder,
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
                                color = if (selected) SkyAccent else TextPrimary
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
                        color = SkyAccent
                    )
                }
                Slider(
                    value = settings.handleSizeDp,
                    onValueChange = { size ->
                        onUpdateSettings { it.copy(handleSizeDp = size) }
                    },
                    valueRange = 56f..160f,
                    colors = SliderDefaults.colors(
                        thumbColor = SkyAccent,
                        activeTrackColor = SkyAccent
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
                            color = SkyAccent
                        )
                    }
                    Slider(
                        value = settings.handleOpacity,
                        onValueChange = { opacity ->
                            onUpdateSettings { it.copy(handleOpacity = opacity) }
                        },
                        valueRange = 0.05f..0.90f,
                        colors = SliderDefaults.colors(
                            thumbColor = SkyAccent,
                            activeTrackColor = SkyAccent
                        ),
                        modifier = Modifier.testTag("slider_handle_opacity")
                    )
                }
            }

            // SECTION 5: Home Screen & Layout
            SettingsSectionCard(title = "Home Screen & Layout") {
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
                Spacer(modifier = Modifier.height(10.dp))
                SettingsToggleRow(
                    title = "Page 1 Date & Clock Header",
                    subtitle = "Optional header above Page 1 (OFF by default for tight 5×6 grid)",
                    checked = settings.showClockHeader,
                    testTag = "switch_clock_header",
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(showClockHeader = enabled) }
                    }
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = onCreateFolder,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SkyAccent,
                            contentColor = OnSkyAccent
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_create_folder_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CreateNewFolder,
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
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = DangerCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset Grid", color = DangerCoral)
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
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
                    Text("Developer Options", color = SkyAccent)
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
private fun RecentsTapPreviewMiniScreen(
    tapXPercent: Float,
    tapYPercent: Float,
    modifier: Modifier = Modifier
) {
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
                color = SkyAccent.copy(alpha = 0.28f),
                radius = 14f,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = SkyAccent,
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
            color = SkyAccent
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
                    else SkyAccent.copy(alpha = 0.14f)
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) StatusEmerald else SkyAccent,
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
                    imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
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
                .background(if (granted) StatusEmerald.copy(alpha = 0.16f) else SkyAccent)
                .padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (granted) StatusEmerald else OnSkyAccent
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
                checkedThumbColor = OnSkyAccent,
                checkedTrackColor = SkyAccent
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

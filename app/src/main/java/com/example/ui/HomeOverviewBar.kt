package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private val OverviewBarShape = RoundedCornerShape(26.dp)
private val OverviewPillShape = RoundedCornerShape(999.dp)

/**
 * Realme UI / One UI / Pixel style Home Overview Edit Mode HUD:
 * Shown when the user pinches inward on the desktop or long-presses empty desktop space.
 * The desktop smoothly zooms out to 0.80f behind this HUD while pages remain horizontally swipeable!
 */
@Composable
fun HomeOverviewEditOverlay(
    currentPage: Int,
    pageCount: Int,
    onDone: () -> Unit,
    onEnterMultiSelect: (() -> Unit)? = null,
    onOpenWidgets: () -> Unit,
    onCreateFolder: () -> Unit,
    onChangeWallpaper: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onDone)
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val barSurface = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
    val barBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val enterAnim = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
        )
    }

    Box(modifier = modifier.zIndex(75f)) {
        // Top minimal page badge + Done pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .graphicsLayer {
                    val p = enterAnim.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * -32f
                }
        ) {
            Box(
                modifier = Modifier
                    .clip(OverviewPillShape)
                    .background(barSurface)
                    .border(1.dp, barBorder, OverviewPillShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Page ${currentPage + 1} of $pageCount",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(OverviewPillShape)
                    .background(accent)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("overview_done_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Done editing home",
                    tint = onAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = onAccent
                )
            }
        }

        // Bottom flagship edit toolbar (Widgets, Folder, Wallpaper, Settings)
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .graphicsLayer {
                    val p = enterAnim.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * 64f
                }
                .clip(OverviewBarShape)
                .background(barSurface)
                .border(1.dp, barBorder, OverviewBarShape)
                .padding(horizontal = 10.dp, vertical = 12.dp)
                .testTag("home_overview_bottom_bar")
        ) {
            OverviewToolbarButton(
                icon = AeroIcons.Widgets,
                label = "Widgets",
                tint = accent,
                testTag = "overview_widgets",
                onClick = onOpenWidgets,
                modifier = Modifier.weight(1f)
            )
            if (onEnterMultiSelect != null) {
                OverviewToolbarButton(
                    icon = Icons.Default.Check,
                    label = "Select",
                    tint = TextPrimary,
                    testTag = "overview_multi_select",
                    onClick = onEnterMultiSelect,
                    modifier = Modifier.weight(1f)
                )
            }
            OverviewToolbarButton(
                icon = AeroIcons.CreateNewFolder,
                label = "Folder",
                tint = TextPrimary,
                testTag = "overview_create_folder",
                onClick = onCreateFolder,
                modifier = Modifier.weight(1f)
            )
            OverviewToolbarButton(
                icon = AeroIcons.Wallpaper,
                label = "Wallpaper",
                tint = TextPrimary,
                testTag = "overview_wallpaper",
                onClick = onChangeWallpaper,
                modifier = Modifier.weight(1f)
            )
            OverviewToolbarButton(
                icon = Icons.Default.Settings,
                label = "Settings",
                tint = TextPrimary,
                testTag = "overview_settings",
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun OverviewToolbarButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp
            ),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

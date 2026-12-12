package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.ui.theme.DangerCoral
import com.example.ui.theme.PopupGlassBorder
import com.example.ui.theme.PopupGlassSurface
import com.example.ui.theme.TextPrimary

@Immutable
data class TopActionPillSpec(
    val action: DragTopAction,
    val label: String,
    val icon: ImageVector,
    val isDestructive: Boolean
)

/**
 * Resolves the exact Pixel / Realme UI / Nova style top drag-bar pills for the currently dragged item.
 */
fun resolveTopDragActions(
    source: DragSourceItem,
    appDrawerEnabled: Boolean
): List<TopActionPillSpec> = when (source) {
    is DragSourceItem.GridApp -> buildList {
        add(TopActionPillSpec(DragTopAction.APP_INFO, "App Info", Icons.Default.Info, false))
        if (appDrawerEnabled) {
            add(TopActionPillSpec(DragTopAction.REMOVE_FROM_HOME, "Remove", Icons.Default.Close, false))
        }
        add(TopActionPillSpec(DragTopAction.UNINSTALL, "Uninstall", Icons.Default.Delete, true))
    }
    is DragSourceItem.DockApp -> buildList {
        add(TopActionPillSpec(DragTopAction.APP_INFO, "App Info", Icons.Default.Info, false))
        add(TopActionPillSpec(DragTopAction.REMOVE_FROM_HOME, "Remove", Icons.Default.Close, false))
        add(TopActionPillSpec(DragTopAction.UNINSTALL, "Uninstall", Icons.Default.Delete, true))
    }
    is DragSourceItem.ExpandedFolderApp -> listOf(
        TopActionPillSpec(DragTopAction.APP_INFO, "App Info", Icons.Default.Info, false),
        TopActionPillSpec(DragTopAction.UNINSTALL, "Uninstall", Icons.Default.Delete, true)
    )
    is DragSourceItem.GridPinnedShortcut -> listOf(
        TopActionPillSpec(DragTopAction.REMOVE_SHORTCUT, "Remove", Icons.Default.Close, true)
    )
    is DragSourceItem.PopupShortcut -> listOf(
        TopActionPillSpec(DragTopAction.REMOVE_SHORTCUT, "Cancel", Icons.Default.Close, false)
    )
    is DragSourceItem.GridFolder -> listOf(
        TopActionPillSpec(DragTopAction.REMOVE_FOLDER, "Remove Folder", Icons.Default.Delete, true)
    )
    is DragSourceItem.GridWidget -> listOf(
        TopActionPillSpec(DragTopAction.REMOVE_WIDGET, "Remove Widget", Icons.Default.Delete, true)
    )
}

private val PILL_SHAPE = RoundedCornerShape(999.dp)

/**
 * Sleek glassmorphic Top Drag-to-Action Pill Bar (Pixel Launcher / Realme UI / Nova Launcher style):
 * Springs down from the top edge ONLY while a drag is active (zero idle cost).
 */
@Composable
fun DragTopActionBar(
    source: DragSourceItem,
    appDrawerEnabled: Boolean,
    hoveredAction: DragTopAction?,
    onActionBoundsChanged: (DragTopAction, Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = remember(source, appDrawerEnabled) {
        resolveTopDragActions(source, appDrawerEnabled)
    }
    val accent = MaterialTheme.colorScheme.primary
    val enterAnim = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        enterAnim.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .zIndex(90f)
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .graphicsLayer {
                val p = enterAnim.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * -48f
            }
            .testTag("drag_top_action_bar")
    ) {
        actions.forEach { spec ->
            val isHovered = hoveredAction == spec.action
            val activeTint = if (spec.isDestructive) DangerCoral else accent
            val bgColor = if (isHovered) activeTint.copy(alpha = 0.92f) else PopupGlassSurface
            val borderColor = if (isHovered) activeTint else PopupGlassBorder
            val contentColor = if (isHovered) Color.White else if (spec.isDestructive) DangerCoral else TextPrimary

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(42.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            onActionBoundsChanged(spec.action, coords.boundsInRoot())
                        }
                    }
                    .graphicsLayer {
                        val s = if (isHovered) 1.07f else 1.0f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(PILL_SHAPE)
                    .background(bgColor)
                    .border(1.dp, borderColor, PILL_SHAPE)
                    .padding(horizontal = 16.dp)
                    .testTag("drag_top_action_${spec.action.name.lowercase()}")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = spec.label,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = spec.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = contentColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

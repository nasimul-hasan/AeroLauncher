package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember

/**
 * Lightweight native Compose physics spring progress helper for overlays & popup menus.
 *
 * Uses Jetpack Compose's native [Animatable] + critically-damped [spring] (zero overshoot):
 * - Automatically obeys Android's Animator Duration Scale (0.5x = ultra-snappy, 0x = instant 0ms)
 *   with ZERO Settings.Global Binder IPC calls and ZERO manual frame loops!
 * - Read `.value` ONLY inside `Modifier.graphicsLayer {}` or `Modifier.drawBehind {}`
 *   so transitions trigger ZERO Compose recompositions.
 */
@Composable
fun rememberFastOverlayProgress(
    targetValue: Float,
    stiffness: Float = Spring.StiffnessHigh,
    dampingRatio: Float = Spring.DampingRatioNoBouncy,
    onSettled: ((Float) -> Unit)? = null
): State<Float> {
    val anim = remember { Animatable(0f) }

    LaunchedEffect(targetValue, stiffness, dampingRatio) {
        if (anim.value != targetValue) {
            anim.animateTo(
                targetValue = targetValue,
                animationSpec = spring(
                    dampingRatio = dampingRatio,
                    stiffness = stiffness
                )
            )
        }
        onSettled?.invoke(targetValue)
    }

    return anim.asState()
}

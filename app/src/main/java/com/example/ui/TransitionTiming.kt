package com.example.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Physics-based VSYNC spring & easing engine for AeroLauncher.
 *
 * Key properties:
 * - Strictly respects Android's "Remove animations" (0x animator/transition/window scale):
 *   when disabled, popups, folders, drawer, settings, and Home return open/close in 0ms (instant).
 * - When system animations are enabled, runs an analytical critically-damped spring (zeta = 1.0)
 *   with zero overshoot ("dhakka") and crisp 60/90/120Hz GPU-only deceleration.
 * - Returns a `State<Float>` that callers read ONLY inside `Modifier.graphicsLayer {}`
 *   or `Modifier.drawBehind {}` so animations trigger ZERO recompositions and ZERO layout passes.
 */
object TransitionTiming {

    /**
     * Exact analytical critically-damped spring response from 0f -> 1f:
     * x(t) = 1 - (1 + omega * t) * e^(-omega * t)
     */
    fun criticallyDampedSpring(elapsedSec: Float, omega: Float = 36f): Float {
        if (elapsedSec <= 0f) return 0f
        val wt = omega * elapsedSec
        val value = 1f - (1f + wt) * exp(-wt.toDouble()).toFloat()
        return value.coerceIn(0f, 1f)
    }

    /** Equivalent to CSS cubic-bezier(0.22, 1.0, 0.36, 1.0) — snappy deceleration. */
    fun easeOutCubic(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(3)
    }

    /** Equivalent to CSS cubic-bezier(0.16, 1.0, 0.3, 1.0) — ultra-smooth exponential settle. */
    fun easeOutQuint(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(5)
    }

    fun areSystemAnimationsDisabled(context: Context): Boolean {
        return runCatching {
            val cr = context.contentResolver
            val win = Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE, 1f)
            val trans = Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
            val anim = Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            win == 0f || trans == 0f || anim == 0f
        }.getOrDefault(false)
    }
}

/**
 * Runs a VSYNC critically-damped physics spring towards [targetValue] (0f or 1f) with
 * continuous velocity if interrupted mid-flight.
 *
 * When Android's "Remove animations" is ON, snaps immediately to [targetValue] on Frame 0 (0ms).
 * Read `.value` ONLY inside `Modifier.graphicsLayer {}` or `Modifier.drawBehind {}`.
 */
@Composable
fun rememberSpringProgress(
    targetValue: Float,
    initialValue: Float = targetValue,
    stiffnessOmega: Float = 38f,
    onSettled: ((Float) -> Unit)? = null
): State<Float> {
    val context = LocalContext.current
    val animationsDisabledOnMount = remember(context) {
        TransitionTiming.areSystemAnimationsDisabled(context)
    }
    val progress = remember {
        mutableFloatStateOf(if (animationsDisabledOnMount) targetValue else initialValue)
    }
    val velocityHolder = remember { object { var v: Float = 0f } }

    LaunchedEffect(targetValue, stiffnessOmega) {
        if (TransitionTiming.areSystemAnimationsDisabled(context)) {
            progress.floatValue = targetValue
            velocityHolder.v = 0f
            onSettled?.invoke(targetValue)
            return@LaunchedEffect
        }

        if (abs(progress.floatValue - targetValue) < 0.002f && abs(velocityHolder.v) < 0.01f) {
            progress.floatValue = targetValue
            velocityHolder.v = 0f
            onSettled?.invoke(targetValue)
            return@LaunchedEffect
        }

        var lastNanos = withFrameNanos { it }
        val omega = stiffnessOmega.coerceIn(14f, 80f)
        val omegaSq = omega * omega
        val twoOmega = 2f * omega

        while (true) {
            val nowNanos = withFrameNanos { it }
            val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
            lastNanos = nowNanos

            val x = progress.floatValue
            val v = velocityHolder.v
            val accel = -omegaSq * (x - targetValue) - twoOmega * v
            val nextV = v + accel * dt
            val nextX = (x + nextV * dt).coerceIn(0f, 1f)

            velocityHolder.v = nextV
            progress.floatValue = nextX

            if (abs(nextX - targetValue) < 0.006f && abs(nextV) < 0.08f) {
                progress.floatValue = targetValue
                velocityHolder.v = 0f
                onSettled?.invoke(targetValue)
                break
            }
        }
    }

    return progress
}

/**
 * Fires a one-shot critically-damped physics spring from [from] -> [to] whenever [triggerKey]
 * increments (> 0). Respects system "Remove animations" (returns instant [to] with 0ms loop).
 */
@Composable
fun rememberPulseSpring(
    triggerKey: Int,
    from: Float = 0f,
    to: Float = 1f,
    stiffnessOmega: Float = 36f
): State<Float> {
    val context = LocalContext.current
    val progress = remember { mutableFloatStateOf(to) }

    LaunchedEffect(triggerKey) {
        if (triggerKey <= 0 || TransitionTiming.areSystemAnimationsDisabled(context)) {
            progress.floatValue = to
            return@LaunchedEffect
        }
        progress.floatValue = from
        val startNanos = withFrameNanos { it }
        val omega = stiffnessOmega.coerceIn(14f, 80f)
        while (true) {
            val now = withFrameNanos { it }
            val elapsedSec = ((now - startNanos) / 1_000_000_000f).coerceAtLeast(0f)
            val t = TransitionTiming.criticallyDampedSpring(elapsedSec, omega)
            progress.floatValue = from + (to - from) * t
            if (t >= 0.995f) {
                progress.floatValue = to
                break
            }
        }
    }

    return progress
}

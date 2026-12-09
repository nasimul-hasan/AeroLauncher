package com.example.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Physics-based VSYNC spring & easing engine for AeroLauncher.
 *
 * Key properties:
 * - Analytical critically-damped spring (zeta = 1.0): zero overshoot ("dhakka"),
 *   continuous velocity, silk-smooth deceleration at 60/90/120Hz.
 * - Driven via `withFrameNanos` so transitions remain silky even when Android / Realme UI
 *   "Remove animations" (0x animator scale) is turned ON.
 * - Returns a `State<Float>` that callers MUST read ONLY inside `Modifier.graphicsLayer {}`
 *   or `Modifier.drawBehind {}` (draw/layer phase) so animations trigger ZERO recompositions
 *   and ZERO layout passes!
 */
object TransitionTiming {

    /**
     * Exact analytical critically-damped spring response from 0f -> 1f:
     * x(t) = 1 - (1 + omega * t) * e^(-omega * t)
     *
     * @param elapsedSec seconds since animation start
     * @param omega angular frequency (higher = snappier; 22f ≈ 240ms settle, 28f ≈ 180ms settle, 34f ≈ 140ms settle)
     */
    fun criticallyDampedSpring(elapsedSec: Float, omega: Float = 26f): Float {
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
 * continuous velocity if interrupted mid-flight (e.g. closing an overlay while it is still opening).
 *
 * IMPORTANT: Read `.value` ONLY inside `Modifier.graphicsLayer {}` or `Modifier.drawBehind {}`
 * to keep animations 100% in the GPU draw phase with zero Compose recompositions!
 */
@Composable
fun rememberSpringProgress(
    targetValue: Float,
    initialValue: Float = targetValue,
    stiffnessOmega: Float = 26f,
    onSettled: ((Float) -> Unit)? = null
): State<Float> {
    val progress = remember { mutableFloatStateOf(initialValue) }
    val velocityHolder = remember { object { var v: Float = 0f } }

    LaunchedEffect(targetValue, stiffnessOmega) {
        if (abs(progress.floatValue - targetValue) < 0.002f && abs(velocityHolder.v) < 0.01f) {
            progress.floatValue = targetValue
            velocityHolder.v = 0f
            onSettled?.invoke(targetValue)
            return@LaunchedEffect
        }

        var lastNanos = withFrameNanos { it }
        val omega = stiffnessOmega.coerceIn(10f, 60f)
        val omegaSq = omega * omega
        val twoOmega = 2f * omega

        while (true) {
            val nowNanos = withFrameNanos { it }
            // Cap dt to 33ms so a single OS frame hitch never causes spring overshoot/explosion
            val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.033f)
            lastNanos = nowNanos

            // Semi-implicit Euler integration for critically damped spring: a = -w^2*(x - target) - 2*w*v
            val x = progress.floatValue
            val v = velocityHolder.v
            val accel = -omegaSq * (x - targetValue) - twoOmega * v
            val nextV = v + accel * dt
            val nextX = (x + nextV * dt).coerceIn(0f, 1f)

            velocityHolder.v = nextV
            progress.floatValue = nextX

            if (abs(nextX - targetValue) < 0.003f && abs(nextV) < 0.04f) {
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
 * increments (> 0). Returns a `State<Float>` to be read ONLY in `graphicsLayer {}`.
 */
@Composable
fun rememberPulseSpring(
    triggerKey: Int,
    from: Float = 0f,
    to: Float = 1f,
    stiffnessOmega: Float = 28f
): State<Float> {
    val progress = remember { mutableFloatStateOf(to) }

    LaunchedEffect(triggerKey) {
        if (triggerKey <= 0) {
            progress.floatValue = to
            return@LaunchedEffect
        }
        progress.floatValue = from
        val startNanos = withFrameNanos { it }
        val omega = stiffnessOmega.coerceIn(12f, 60f)
        while (true) {
            val now = withFrameNanos { it }
            val elapsedSec = ((now - startNanos) / 1_000_000_000f).coerceAtLeast(0f)
            val t = TransitionTiming.criticallyDampedSpring(elapsedSec, omega)
            progress.floatValue = from + (to - from) * t
            if (t >= 0.996f) {
                progress.floatValue = to
                break
            }
        }
    }

    return progress
}

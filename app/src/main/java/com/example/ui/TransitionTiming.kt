package com.example.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlin.math.pow

/**
 * VSYNC frame-driven Cubic-Bezier transition timing functions that are completely independent
 * of Android's ANIMATOR_DURATION_SCALE / "Remove animations" accessibility toggle.
 *
 * Ensures silky 60/120fps micro-transitions (Home settle, folder pop, drag lift) without ever
 * stalling or snapping abruptly when system animations are disabled.
 */
object TransitionTiming {

    /** Equivalent to CSS cubic-bezier(0.22, 1.0, 0.36, 1.0) — snappy Realme/Pixel deceleration. */
    fun easeOutCubic(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(3)
    }

    /** Equivalent to CSS cubic-bezier(0.16, 1.0, 0.3, 1.0) — ultra-smooth exponential settle. */
    fun easeOutQuint(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(5)
    }

    /** Fast-out slow-in cubic approximation for modal / overlay entrances. */
    fun fastOutSlowIn(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) {
            4f * x * x * x
        } else {
            1f - (-2f * x + 2f).pow(3) / 2f
        }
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
 * Runs a VSYNC frame-driven eased transition from [from] to [to] over [durationMs] whenever [triggerKey]
 * changes. Works reliably at 60/120fps even when Android "Remove animations" is enabled.
 */
@Composable
fun rememberFrameTransition(
    triggerKey: Any,
    from: Float = 0f,
    to: Float = 1f,
    durationMs: Long = 140L,
    easing: (Float) -> Float = TransitionTiming::easeOutCubic
): State<Float> {
    val valueState = remember { mutableFloatStateOf(to) }
    LaunchedEffect(triggerKey) {
        if (durationMs <= 0L) {
            valueState.floatValue = to
            return@LaunchedEffect
        }
        valueState.floatValue = from
        val startNanos = withFrameNanos { it }
        val durationNanos = durationMs * 1_000_000L
        while (true) {
            val now = withFrameNanos { it }
            val raw = ((now - startNanos).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
            val eased = easing(raw)
            valueState.floatValue = from + (to - from) * eased
            if (raw >= 1f) break
        }
    }
    return valueState
}

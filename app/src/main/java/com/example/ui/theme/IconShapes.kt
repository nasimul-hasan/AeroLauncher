package com.example.ui.theme

import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import com.example.data.IconShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Unified adaptive icon shape geometry shared between:
 * 1. Off-thread bitmap masking in `AppRepository.kt` (`buildAndroidIconMaskPath`)
 * 2. Compose placeholder / tile clipping in `DesktopTiles.kt` (`toComposeShape`)
 *
 * Adapted from Kvaesitso's adaptive shape masking so icons look 100% uniform across
 * the 5×6 Home Grid, Dock, App Drawer, Search, and 1×1 / 2×2 Large Folders.
 */
object IconShapeGeometry {

    val SquircleComposeShape: Shape = GenericShape { size, _ ->
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rx = w * 0.5f
        val ry = h * 0.5f
        // Superellipse n = 4.2 gives the iconic Realme UI / ColorOS / Pixel squircle curve
        val exp = 2.0 / 4.2
        val steps = 48
        for (i in 0..steps) {
            val theta = (2.0 * PI * i) / steps
            val ct = cos(theta)
            val st = sin(theta)
            val x = cx + (sign(ct) * abs(ct).pow(exp)).toFloat() * rx
            val y = cy + (sign(st) * abs(st).pow(exp)).toFloat() * ry
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    val RoundedSquareComposeShape: Shape = RoundedCornerShape(percent = 22)
    val SystemDefaultComposeShape: Shape = RoundedCornerShape(percent = 26)
    val TeardropComposeShape: Shape = RoundedCornerShape(
        topStartPercent = 50,
        topEndPercent = 50,
        bottomStartPercent = 50,
        bottomEndPercent = 14
    )

    fun IconShape.toComposeShape(): Shape = when (this) {
        IconShape.REALME_SQUIRCLE -> SquircleComposeShape
        IconShape.ROUNDED_SQUARE -> RoundedSquareComposeShape
        IconShape.CIRCLE -> CircleShape
        IconShape.TEARDROP -> TeardropComposeShape
        IconShape.SYSTEM_DEFAULT -> SystemDefaultComposeShape
    }

    /**
     * Builds an exact Android [AndroidPath] for off-thread bitmap masking in [com.example.data.AppRepository].
     * Returns null only for [IconShape.SYSTEM_DEFAULT] when system drawables should keep native geometry.
     */
    fun buildAndroidMaskPath(shape: IconShape, sizePx: Float): AndroidPath? {
        val path = AndroidPath()
        val rect = RectF(0f, 0f, sizePx, sizePx)
        when (shape) {
            IconShape.SYSTEM_DEFAULT -> return null
            IconShape.CIRCLE -> {
                path.addOval(rect, AndroidPath.Direction.CW)
            }
            IconShape.ROUNDED_SQUARE -> {
                val r = sizePx * 0.22f
                path.addRoundRect(rect, r, r, AndroidPath.Direction.CW)
            }
            IconShape.TEARDROP -> {
                val big = sizePx * 0.50f
                val small = sizePx * 0.14f
                val radii = floatArrayOf(
                    big, big,     // top-left
                    big, big,     // top-right
                    small, small, // bottom-right (teardrop tip)
                    big, big      // bottom-left
                )
                path.addRoundRect(rect, radii, AndroidPath.Direction.CW)
            }
            IconShape.REALME_SQUIRCLE -> {
                val c = sizePx * 0.5f
                val exp = 2.0 / 4.2
                val steps = 64
                for (i in 0..steps) {
                    val theta = (2.0 * PI * i) / steps
                    val ct = cos(theta)
                    val st = sin(theta)
                    val x = c + (sign(ct) * abs(ct).pow(exp)).toFloat() * c
                    val y = c + (sign(st) * abs(st).pow(exp)).toFloat() * c
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
        }
        return path
    }
}

package com.metroplayer.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.cos
import kotlin.math.sin

/** Одна снежинка: положение (доли экрана), размер (доли ширины), поворот, яркость. */
private class BackdropFlake(val x: Float, val y: Float, val size: Float, val rot: Float, val a: Float)

private val FLAKES = listOf(
    BackdropFlake(0.88f, 0.05f, 0.30f, 12f, 1.0f), BackdropFlake(0.10f, 0.12f, 0.12f, 40f, 0.7f),
    BackdropFlake(0.62f, 0.20f, 0.17f, 5f, 0.8f), BackdropFlake(0.05f, 0.30f, 0.26f, 25f, 0.9f),
    BackdropFlake(0.92f, 0.38f, 0.14f, 50f, 0.7f), BackdropFlake(0.45f, 0.45f, 0.34f, 18f, 1.0f),
    BackdropFlake(0.12f, 0.55f, 0.10f, 33f, 0.6f), BackdropFlake(0.80f, 0.60f, 0.28f, 8f, 0.95f),
    BackdropFlake(0.30f, 0.70f, 0.20f, 45f, 0.8f), BackdropFlake(0.95f, 0.78f, 0.12f, 20f, 0.65f),
    BackdropFlake(0.55f, 0.85f, 0.15f, 55f, 0.75f), BackdropFlake(0.08f, 0.90f, 0.32f, 10f, 1.0f),
    BackdropFlake(0.72f, 0.96f, 0.22f, 30f, 0.85f)
)

private fun DrawScope.flake(cx: Float, cy: Float, r: Float, rotDeg: Float, color: Color) {
    val w = r * 0.16f
    rotate(rotDeg, Offset(cx, cy)) {
        for (i in 0 until 6) {
            val ang = Math.toRadians(i * 60.0)
            val dx = cos(ang).toFloat()
            val dy = sin(ang).toFloat()
            drawLine(color, Offset(cx, cy), Offset(cx + dx * r, cy + dy * r), w, StrokeCap.Round)
            // две пары веточек на каждом луче
            for (k in listOf(0.55f, 0.82f)) {
                val bx = cx + dx * r * k
                val by = cy + dy * r * k
                val bl = r * (if (k < 0.7f) 0.34f else 0.22f)
                for (side in listOf(-1, 1)) {
                    val a2 = ang + side * Math.toRadians(52.0)
                    drawLine(color, Offset(bx, by), Offset(bx + cos(a2).toFloat() * bl, by + sin(a2).toFloat() * bl), w * 0.8f, StrokeCap.Round)
                }
            }
        }
    }
}

/**
 * Тусклые крупные снежинки на фоне экрана (как в меню OpenVK). Ставится ДО verticalScroll,
 * чтобы снежинки не двигались вместе с прокруткой.
 */
fun Modifier.snowflakeBackdrop(color: Color, enabled: Boolean = true): Modifier = if (!enabled) this else drawBehind {
    FLAKES.forEach { f ->
        flake(f.x * size.width, f.y * size.height, f.size * size.width / 2f, f.rot, color.copy(alpha = color.alpha * f.a))
    }
}

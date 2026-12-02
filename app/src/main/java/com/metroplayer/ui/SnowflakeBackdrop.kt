package com.metroplayer.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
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

/**
 * Снежинка как в меню OpenVK: толстые лучи с обрубленными концами, у каждого луча по две пары коротких
 * веточек «ёлочкой», края мягкие. Все линии — один контур, поэтому в центре прозрачность не складывается.
 */
private fun DrawScope.flake(cx: Float, cy: Float, r: Float, rotDeg: Float, color: Color) {
    val path = Path()
    for (i in 0 until 6) {
        val ang = Math.toRadians(rotDeg + i * 60.0)
        val dx = cos(ang).toFloat()
        val dy = sin(ang).toFloat()
        path.moveTo(cx, cy)
        path.lineTo(cx + dx * r, cy + dy * r)
        for ((k, len) in listOf(0.42f to 0.34f, 0.70f to 0.26f)) {
            val bx = cx + dx * r * k
            val by = cy + dy * r * k
            for (side in listOf(-1, 1)) {
                val a2 = ang + side * Math.toRadians(45.0)
                path.moveTo(bx, by)
                path.lineTo(bx + cos(a2).toFloat() * r * len, by + sin(a2).toFloat() * r * len)
            }
        }
    }
    val w = r * 0.12f
    // мягкий край: слои от широкого и почти прозрачного к узкому и плотному
    val layers = listOf(1.9f to 0.07f, 1.75f to 0.07f, 1.6f to 0.08f, 1.45f to 0.09f, 1.3f to 0.10f, 1.15f to 0.12f, 1f to 0.30f)
    for ((m, al) in layers) {
        drawPath(path, color.copy(alpha = color.alpha * al), style = Stroke(w * m, cap = StrokeCap.Butt, join = StrokeJoin.Round))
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

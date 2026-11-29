package com.metroplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Снег на полоске перемотки. Лежит на уже сыгранной части дорожки (за бегунком) и нарастает, пока трек
 * играет. Если перемотать назад, снег, который оказался впереди бегунка, осыпается вниз.
 * Новый трек начинается с нулевой позиции, поэтому прежний снег тоже осыпается.
 */
class SeekSnow {
    val columns = 56
    val pile = FloatArray(columns)
    private class Drop(var x: Float, var y: Float, var vy: Float, val r: Float, var life: Float)

    private val drops = ArrayList<Drop>()

    /** Меняется каждый кадр: по нему перерисовывается Canvas. */
    var tick by mutableLongStateOf(0L)

    fun clear() {
        pile.fill(0f)
        drops.clear()
    }

    fun step(dt: Float, frac: Float, width: Float, density: Float, rnd: Random) {
        if (width <= 0f) return
        val maxH = 7f * density
        for (i in 0 until columns) {
            val center = (i + 0.5f) / columns
            val shape = (0.55f + 0.45f * sin(i * 0.9f) * cos(i * 0.37f + 1f)).coerceIn(0.3f, 1f)
            val target = maxH * shape
            if (center <= frac) {
                // за бегунком: снег медленно нарастает
                if (pile[i] < target) pile[i] = min(target, pile[i] + maxH * dt / 5f)
            } else if (pile[i] > 0f) {
                // впереди бегунка снега быть не должно: он осыпается
                val cut = min(pile[i], maxH * dt / 0.4f)
                val top = pile[i]
                pile[i] -= cut
                if (drops.size < 160 && rnd.nextFloat() < 0.7f) {
                    drops.add(
                        Drop(
                            x = (i + rnd.nextFloat()) / columns * width,
                            y = -top * rnd.nextFloat(),
                            vy = rnd.nextFloat() * 30f * density,
                            r = (1.2f + rnd.nextFloat() * 1.6f) * density,
                            life = 1f
                        )
                    )
                }
            }
        }
        val it = drops.iterator()
        while (it.hasNext()) {
            val d = it.next()
            d.vy += 900f * density * dt
            d.y += d.vy * dt
            d.life -= dt / 0.75f
            if (d.life <= 0f) it.remove()
        }
    }

    /** [baseY] — верхний край дорожки. */
    fun draw(scope: DrawScope, baseY: Float) = with(scope) {
        val w = size.width
        val n = columns
        var any = false
        for (v in pile) if (v > 0.3f) {
            any = true
            break
        }
        if (any) {
            val path = Path()
            path.moveTo(0f, baseY)
            for (i in 0 until n) {
                val cx = (i + 0.5f) * w / n
                val cy = baseY - pile[i] * 1.4f
                val nx = (i + 1f) * w / n
                val ny = if (i < n - 1) baseY - (pile[i] + pile[i + 1]) / 2f else baseY
                path.quadraticBezierTo(cx, cy, nx, ny)
            }
            path.lineTo(w, baseY)
            path.close()
            drawPath(path, Color.White.copy(alpha = 0.97f))
            // тонкий контур, чтобы снег было видно и на светлой теме
            drawPath(path, Color(0xFF8FA3B8).copy(alpha = 0.45f), style = Stroke(width = 1f * density))
        }
        for (d in drops) {
            drawCircle(Color.White.copy(alpha = d.life.coerceIn(0f, 1f)), d.r, Offset(d.x, baseY + d.y))
        }
    }
}

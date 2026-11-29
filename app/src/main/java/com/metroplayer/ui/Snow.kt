package com.metroplayer.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.metroplayer.data.Store
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Сколько снега уже «налипло» (0…1). Растёт, пока идёт снег; плитки и панель рисуют по нему сугробы. */
class SnowHolder {
    var amount by mutableFloatStateOf(0f)
}

val LocalSnow = compositionLocalOf<SnowHolder?> { null }

/** Снежная шапка на верхнем крае элемента. */
fun DrawScope.drawSnowCap(amount: Float, maxHeightPx: Float) {
    val h = maxHeightPx * amount.coerceIn(0f, 1f)
    if (h < 1.5f) return
    val w = size.width
    val path = Path()
    path.moveTo(0f, 0f)
    path.lineTo(w, 0f)
    path.lineTo(w, h * 0.5f)
    var x = w
    while (x > 0f) {
        val nx = (x - 9f).coerceAtLeast(0f)
        val wave = 0.55f + 0.45f * sin(nx * 0.043f) * cos(nx * 0.017f + 1f)
        path.lineTo(nx, h * wave.coerceIn(0.25f, 1f))
        x = nx
    }
    path.close()
    drawPath(path, Color.White.copy(alpha = 0.96f))
}

/** Сугроб на верхнем крае элемента (пока снег не идёт — ничего не рисуется). */
@Composable
fun Modifier.snowCap(maxHeight: Dp = 14.dp): Modifier {
    val holder = LocalSnow.current ?: return this
    val px = with(LocalDensity.current) { maxHeight.toPx() }
    return this.drawWithContent {
        drawContent()
        drawSnowCap(holder.amount, px)
    }
}

/** Включает и выключает снег (пасхалка): долгое нажатие на заголовок «музыка» или на экран «о приложении». */
@Composable
fun rememberSnowToggle(store: Store): () -> Unit {
    val ctx: Context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    return remember(store) {
        {
            store.chooseSnow(!store.snow)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            Toast.makeText(ctx, if (store.snow) "❄ снег пошёл" else "снег растаял", Toast.LENGTH_SHORT).show()
        }
    }
}

private class Flake(var x: Float, var y: Float, val speed: Float, val radius: Float, val phase: Float, val sway: Float)

/**
 * Падающий снег поверх всего приложения. Часть снежинок оседает внизу экрана сугробом, а на плитках
 * и нижней панели постепенно вырастают снежные шапки. Касания не перехватывает.
 */
@Composable
fun SnowOverlay(holder: SnowHolder) {
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableLongStateOf(0L) }
    val flakes = remember { ArrayList<Flake>() }
    val cols = 40
    val pile = remember { FloatArray(40) }
    val maxPile = 16f * density
    val statusH = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()

    LaunchedEffect(size) {
        if (size.width == 0 || size.height == 0) return@LaunchedEffect
        val w = size.width.toFloat()
        val h = size.height.toFloat()
        val rnd = Random(7)
        flakes.clear()
        repeat(80) {
            flakes.add(
                Flake(
                    x = rnd.nextFloat() * w,
                    y = rnd.nextFloat() * h,
                    speed = (40f + rnd.nextFloat() * 70f) * density,
                    radius = (1.5f + rnd.nextFloat() * 2.5f) * density,
                    phase = rnd.nextFloat() * 6.28f,
                    sway = 0.6f + rnd.nextFloat() * 1.2f
                )
            )
        }
        var last = 0L
        var clock = 0f
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
                clock += dt
                for (f in flakes) {
                    f.y += f.speed * dt
                    f.x += sin(clock * f.sway + f.phase) * 18f * density * dt
                    if (f.x < 0f) f.x += w else if (f.x > w) f.x -= w
                    val col = (f.x / w * cols).toInt().coerceIn(0, cols - 1)
                    if (f.y >= h - pile[col]) {
                        val add = f.radius * 0.3f
                        pile[col] = min(maxPile, pile[col] + add)
                        if (col > 0) pile[col - 1] = min(maxPile, pile[col - 1] + add * 0.4f)
                        if (col < cols - 1) pile[col + 1] = min(maxPile, pile[col + 1] + add * 0.4f)
                        f.y = -f.radius
                        f.x = rnd.nextFloat() * w
                    }
                }
                // сугроб подравнивается, чтобы выглядел мягким, а не столбиками
                for (i in 1 until cols - 1) {
                    val avg = (pile[i - 1] + pile[i + 1]) / 2f
                    if (pile[i] > avg + 3f * density) {
                        pile[i] -= 6f * dt
                        pile[i - 1] += 3f * dt
                        pile[i + 1] += 3f * dt
                    }
                }
                holder.amount = (holder.amount + dt / 80f).coerceAtMost(1f)
                frame = now
            }
        }
    }

    Canvas(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        val tick = frame   // подписка: перерисовываемся каждый кадр
        if (tick == 0L) return@Canvas
        val w = this.size.width
        val h = this.size.height
        val white = Color.White
        for (f in flakes) {
            drawCircle(white.copy(alpha = 0.9f), radius = f.radius, center = Offset(f.x, f.y))
        }
        val path = Path()
        path.moveTo(0f, h)
        path.lineTo(0f, h - pile[0])
        for (i in 0 until cols) {
            path.lineTo((i + 0.5f) * w / cols, h - min(pile[i], maxPile * 1.2f))
        }
        path.lineTo(w, h - pile[cols - 1])
        path.lineTo(w, h)
        path.close()
        drawPath(path, white.copy(alpha = 0.95f))

        // сугроб на строке состояния: холмик лежит на нижней кромке полоски (чуть заходит на неё
        // снизу вверх, под значки не лезет) и свисает на экран приложения; растёт вместе со снегом
        if (statusH > 0f) {
            val k = holder.amount.coerceIn(0f, 1f)
            val up = statusH * 0.24f * k
            val down = 8f * density * k
            if (up + down > 1.5f) {
                val top = Path()
                val step = 8f * density
                top.moveTo(0f, statusH + down * 0.4f)
                var x = 0f
                while (x <= w) {
                    val wave = 0.55f + 0.45f * sin(x * 0.011f + 0.6f) * cos(x * 0.0047f + 1.3f)
                    top.lineTo(x, statusH - up * wave.coerceIn(0.2f, 1f))
                    x += step
                }
                top.lineTo(w, statusH + down * 0.4f)
                x = w
                while (x >= 0f) {
                    val wave = 0.5f + 0.5f * sin(x * 0.037f + 2f) * cos(x * 0.019f)
                    top.lineTo(x, statusH + down * wave.coerceIn(0.15f, 1f))
                    x -= step
                }
                top.close()
                drawPath(top, white.copy(alpha = 0.96f))
            }
        }
    }
}

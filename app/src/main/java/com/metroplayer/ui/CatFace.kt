package com.metroplayer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Настроение кота: определяет форму глаз и рта. */
enum class CatMood { NORMAL, HAPPY, SURPRISED, SLEEPY, WINK, LOVE, SMUG }

private val EyeYellow = Color(0xFFFFC400)
private val HeartRed = Color(0xFFE5254B)
private val Fur = Color(0xFF0B0B0B)

private fun heartPath(cx: Float, cy: Float, sz: Float) = Path().apply {
    moveTo(cx, cy + sz * 0.9f)
    cubicTo(cx - sz * 1.5f, cy - sz * 0.1f, cx - sz * 0.7f, cy - sz * 1.2f, cx, cy - sz * 0.4f)
    cubicTo(cx + sz * 0.7f, cy - sz * 1.2f, cx + sz * 1.5f, cy - sz * 0.1f, cx, cy + sz * 0.9f)
    close()
}

/**
 * Чёрный кот с жёлтыми глазами, нарисованный кодом (без картинок). Сам моргает (иногда дважды), оглядывается,
 * шевелит ухом; настроение плавно меняет глаза: радость «^ ^», удивление, сонливость, подмигивание, сердечки.
 * Рисуется в квадрате 100×100 условных единиц.
 */
@Composable
fun CatFace(mood: CatMood, modifier: Modifier = Modifier) {
    // целевые значения для настроения
    val lidT = when (mood) { CatMood.SLEEPY -> 0.55f; CatMood.SMUG -> 0.38f; else -> 0f }
    val happyLT = if (mood == CatMood.HAPPY) 1f else 0f
    val happyRT = if (mood == CatMood.HAPPY || mood == CatMood.WINK) 1f else 0f
    val pupilWT = when (mood) { CatMood.SURPRISED -> 5.0f; CatMood.SMUG -> 1.5f; else -> 1.8f }
    val pupilHT = when (mood) { CatMood.SURPRISED -> 5.2f; else -> 7.4f }
    val heartT = if (mood == CatMood.LOVE) 1f else 0f
    val sizeT = if (mood == CatMood.SURPRISED) 1.16f else 1f
    val smileT = when (mood) { CatMood.HAPPY, CatMood.LOVE, CatMood.WINK -> 1f; CatMood.SMUG -> 0.6f; else -> 0f }

    val lid by animateFloatAsState(lidT, tween(260), label = "lid")
    val hl by animateFloatAsState(happyLT, tween(200), label = "hl")
    val hr by animateFloatAsState(happyRT, tween(200), label = "hr")
    val pw by animateFloatAsState(pupilWT, tween(220), label = "pw")
    val ph by animateFloatAsState(pupilHT, tween(220), label = "ph")
    val heart by animateFloatAsState(heartT, tween(220), label = "heart")
    val es by animateFloatAsState(sizeT, tween(180), label = "es")
    val smile by animateFloatAsState(smileT, tween(240), label = "smile")

    val blink = remember { Animatable(1f) }
    val lookX = remember { Animatable(0f) }
    val lookY = remember { Animatable(0f) }
    val ear = remember { Animatable(0f) }

    // моргание: раз в 2–5 секунд, иногда дважды подряд
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            repeat(if (Random.nextInt(5) == 0) 2 else 1) {
                blink.animateTo(0.05f, tween(70))
                blink.animateTo(1f, tween(120))
                delay(130)
            }
        }
    }
    // взгляд: время от времени смотрит в сторону и возвращается
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(1800, 4200))
            val tx = Random.nextFloat() * 5f - 2.5f
            val ty = Random.nextFloat() * 3f - 1.5f
            launch { lookX.animateTo(tx, tween(280)) }
            lookY.animateTo(ty, tween(280))
            if (Random.nextInt(3) == 0) {
                delay(900)
                launch { lookX.animateTo(0f, tween(300)) }
                lookY.animateTo(0f, tween(300))
            }
        }
    }
    // ухо иногда дёргается
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(6000, 11000))
            ear.animateTo(-9f, tween(80))
            ear.animateTo(3f, tween(90))
            ear.animateTo(0f, tween(120))
        }
    }

    Canvas(modifier) {
        val u = size.minDimension / 100f
        scale(u, Offset.Zero) {
            drawCat(lid, hl, hr, pw, ph, heart, es, smile, blink.value, lookX.value, lookY.value, ear.value)
        }
    }
}


private fun DrawScope.drawCat(
    lid: Float, hl: Float, hr: Float, pw: Float, ph: Float, heart: Float, es: Float, smile: Float,
    blink: Float, lx: Float, ly: Float, earAng: Float
) {
    // уши
    fun ear(right: Boolean) {
        val x = { v: Float -> if (right) 100f - v else v }
        val outer = Path().apply { moveTo(x(19f), 50f); lineTo(x(22f), 12f); lineTo(x(46f), 33f); close() }
        val inner = Path().apply { moveTo(x(25f), 40f); lineTo(x(26.5f), 21f); lineTo(x(39f), 33f); close() }
        val draw = {
            drawPath(outer, Fur)
            drawPath(outer, Color.White.copy(alpha = 0.12f), style = Stroke(1.2f))
            drawPath(inner, Color(0xFF2A1A1F))
        }
        if (right) rotate(earAng, Offset(78f, 40f)) { draw() } else draw()
    }
    ear(false); ear(true)

    // голова
    val head = Path().apply { addOval(Rect(16f, 30f, 84f, 86f)) }
    drawPath(head, Fur)
    drawPath(head, Color.White.copy(alpha = 0.12f), style = Stroke(1.2f))

    // глаза
    fun eye(cx: Float, happy: Float) {
        val cy = 56f
        val rx = 9.6f * es
        val ry = 8.6f * es
        val open = (blink).coerceIn(0.05f, 1f)
        val eyeA = 1f - happy
        if (eyeA > 0.01f) {
            val h = ry * open
            drawOval(EyeYellow.copy(alpha = eyeA), Offset(cx - rx, cy - h), Size(rx * 2, h * 2))
            val pA = eyeA * ((open - 0.25f) / 0.75f).coerceIn(0f, 1f)
            val px = cx + lx
            val py = cy + ly
            val pxw = pw * es
            val phh = ph * es * open.coerceAtLeast(0.3f)
            drawOval(Fur.copy(alpha = pA * (1f - heart)), Offset(px - pxw, py - phh), Size(pxw * 2, phh * 2))
            if (heart > 0.01f) drawPath(heartPath(px, py + 0.5f, 5.2f * es), HeartRed.copy(alpha = heart * pA))
            drawCircle(Color.White.copy(alpha = 0.85f * pA * (1f - heart)), 1.5f * es, Offset(px + 2.4f, py - 3f))
            // веко: для сонного и хитрого взгляда закрывает верх глаза плоской линией
            if (lid > 0.01f) {
                val top = cy - ry - 1f
                drawRect(Fur, Offset(cx - rx - 1f, top), Size(rx * 2 + 2f, 2f * ry * lid + 1f))
            }
        }
        if (happy > 0.01f) {
            val arc = Path().apply {
                moveTo(cx - 8.5f, 59f)
                quadraticBezierTo(cx, 47f, cx + 8.5f, 59f)
            }
            drawPath(arc, EyeYellow.copy(alpha = happy), style = Stroke(4.6f, cap = StrokeCap.Round))
        }
    }
    eye(36f, hl)
    eye(64f, hr)

    // нос и рот
    drawPath(Path().apply { moveTo(47.5f, 65f); lineTo(52.5f, 65f); lineTo(50f, 68.2f); close() }, Color(0xFFE58CA0))
    val mouthC = Color(0xFF7A7A7A)
    val ctrlY = 74.5f + 2.5f * smile
    val endY = 71.5f - 1.5f * smile
    val mouth = Path().apply {
        moveTo(50f, 68.2f); lineTo(50f, 70.5f)
        moveTo(50f, 70.5f); quadraticBezierTo(46.5f, ctrlY, 42.5f, endY)
        moveTo(50f, 70.5f); quadraticBezierTo(53.5f, ctrlY, 57.5f, endY)
    }
    drawPath(mouth, mouthC, style = Stroke(1.3f, cap = StrokeCap.Round))

    // усы
    val wh = Color.White.copy(alpha = 0.55f)
    val whiskers = Path().apply {
        moveTo(30f, 66f); lineTo(6f, 62f)
        moveTo(30f, 69f); lineTo(5f, 70f)
        moveTo(31f, 72f); lineTo(8f, 78f)
        moveTo(70f, 66f); lineTo(94f, 62f)
        moveTo(70f, 69f); lineTo(95f, 70f)
        moveTo(69f, 72f); lineTo(92f, 78f)
    }
    drawPath(whiskers, wh, style = Stroke(0.9f, cap = StrokeCap.Round))
}

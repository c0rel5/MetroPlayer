package com.metroplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.metroplayer.tr

/** Экран показывается один раз за запуск процесса, а не при каждом повороте. */
private var farewellDone = false

/** Экран при входе: корзина цветом акцента, значок приложения и сообщение о конце поддержки. */
@Composable
fun FarewellOverlay() {
    var visible by remember { mutableStateOf(!farewellDone) }
    if (!visible) return
    val close = { farewellDone = true; visible = false }
    BackHandler(onBack = close)

    val c = Metro.colors
    Box(
        Modifier
            .fillMaxSize()
            .then(c.bgBrush?.let { Modifier.background(it) } ?: Modifier.background(c.bg))
            // не пропускает нажатия на экран под этим
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            TrashArt(c.accent, Modifier.fillMaxWidth().aspectRatio(620f / 520f))
            Spacer(Modifier.height(32.dp))
            MText(
                tr("Поддержка прекратилась"), 30,
                Modifier.fillMaxWidth(), align = TextAlign.Center
            )
            Spacer(Modifier.height(12.dp))
            MText(
                tr("Обновлений больше не будет, но музыка никуда не делась. Спасибо, что слушали вместе с Metro Player ♥"), 17,
                Modifier.fillMaxWidth(), color = c.subtle, align = TextAlign.Center, lh = 1.4f
            )
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier.skinBorder(2.dp, c.accent).clickable(onClick = close)
                    .padding(horizontal = 40.dp, vertical = 12.dp)
            ) {
                MText(tr("понятно"), 18, weight = FontWeight.Normal)
            }
        }
    }
}

/** Рисунок из прощального поста; координаты взяты из него (область 620×520 с точки 250, 165). */
@Composable
private fun TrashArt(accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val k = size.width / 620f
        scale(k, k, Offset.Zero) {
            translate(-250f, -165f) {
                drawBin(accent)
                drawAppIcon()
            }
        }
    }
}

private fun DrawScope.drawBin(accent: Color) {
    val line = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val thin = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    fun shape(vararg p: Float, closed: Boolean = false) = Path().apply {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        if (closed) close()
    }

    // верх, заднее ребро и переднее
    drawPath(shape(268f, 236f, 435f, 180f, 668f, 257f, 505f, 312f, closed = true), accent, style = line)
    drawPath(shape(435f, 180f, 437f, 290f), accent, style = line)
    drawPath(shape(505f, 312f, 492f, 632f), accent, style = line)
    // бока и дно
    val body = Path().apply {
        moveTo(268f, 236f)
        lineTo(308f, 572f)
        quadraticBezierTo(310f, 581f, 320f, 583f)
        lineTo(492f, 632f)
        lineTo(612f, 594f)
    }
    drawPath(body, accent, style = line)
    drawPath(shape(668f, 257f, 622f, 556f), accent, style = line)
    drawPath(shape(310f, 554f, 491f, 609f, 615f, 569f), accent, style = thin)
    // значок переработки
    drawPath(shape(344f, 371f, 362f, 350f, 402f, 359f, 419f, 390f, 437f, 395f, 429f, 429f, 388f, 403f, 403f, 399f, 392f, 380f, 377f, 392f, closed = true), accent, style = thin)
    drawPath(shape(316f, 413f, 329f, 394f, 351f, 395f, 364f, 434f, 351f, 434f, 369f, 449f, 368f, 481f, 333f, 473f, closed = true), accent, style = thin)
    drawPath(shape(382f, 471f, 413f, 450f, 413f, 464f, 427f, 468f, 420f, 443f, 447f, 440f, 458f, 469f, 438f, 503f, 413f, 500f, 411f, 510f, closed = true), accent, style = thin)
}

private fun DrawScope.drawAppIcon() {
    rotate(12f, Offset(735f, 545f)) {
        drawRoundRect(Color(0xFF1BA1E2), Offset(622f, 432f), Size(226f, 226f), CornerRadius(52f))
        drawCircle(Color.White, 60f, Offset(735f, 545f), style = Stroke(7f))
    }
    // нота (как в значке приложения), без наклона плитки
    translate(702f, 514f) {
        scale(2.7f, 2.7f, Offset.Zero) {
            val note = Path().apply {
                moveTo(9f, 18f); lineTo(9f, 5f); lineTo(20f, 3f); lineTo(20f, 16f)
            }
            val s = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(note, Color.White, style = s)
            drawCircle(Color.White, 3f, Offset(6f, 18f), style = s)
            drawCircle(Color.White, 3f, Offset(17f, 16f), style = s)
        }
    }
}

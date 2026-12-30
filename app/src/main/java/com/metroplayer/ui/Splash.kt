package com.metroplayer.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.metroplayer.R

/** Заставка показывается один раз за запуск процесса, а не при каждом повороте экрана. */
private var splashDone = false

/** Заставка на секунду при запуске: логотип Metro Player в новогодней шапке на фоне огоньков. */
@Composable
fun SplashOverlay() {
    var visible by remember { mutableStateOf(!splashDone) }
    if (!visible) return
    // 24 марта — день рождения автора: свой фон и праздничный колпак вместо новогоднего
    val birthday = remember {
        val now = java.util.Calendar.getInstance()
        now.get(java.util.Calendar.MONTH) == java.util.Calendar.MARCH &&
            now.get(java.util.Calendar.DAY_OF_MONTH) == 24
    }
    var leaving by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (leaving) 0f else 1f, tween(300), label = "splash") {
        if (leaving) { splashDone = true; visible = false }
    }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1000)
        leaving = true
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha }
            .background(Color.Black)
            // не пропускает нажатия на экран под заставкой
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        // фон: огоньки на окне; затемнение, чтобы белый логотип читался
        Image(painterResource(if (birthday) R.drawable.splash_bday else R.drawable.splash_bg), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_launcher_fg_metro), null, Modifier.size(220.dp))
            if (birthday) {
                // основание колпака стоит на верхнем левом краю кольца
                PartyHat(
                    Modifier.size(70.dp, 90.dp).align(Alignment.TopStart).graphicsLayer {
                        translationX = 51.dp.toPx()
                        translationY = -23.dp.toPx()
                        transformOrigin = TransformOrigin(0.5f, 0.9f)
                        rotationZ = -25f
                    }
                )
            } else {
                // кольцо логотипа занимает 56/108 размера картинки; шапка сидит на его верхнем левом краю
                SantaHat(Modifier.size(86.dp).align(Alignment.TopStart).graphicsLayer { translationX = 28.dp.toPx(); translationY = 12.dp.toPx() })
            }
        }
    }
}

@Composable
private fun SantaHat(modifier: Modifier) {
    Canvas(modifier.rotate(-24f)) {
        val w = size.width
        val h = size.height
        val red = Color(0xFFE5252A)
        val redDark = Color(0xFFB71C1C)
        val white = Color(0xFFF4F4F4)
        // колпак
        val hat = Path().apply {
            moveTo(w * 0.10f, h * 0.70f)
            cubicTo(w * 0.12f, h * 0.30f, w * 0.40f, h * 0.06f, w * 0.78f, h * 0.20f)
            cubicTo(w * 0.92f, h * 0.30f, w * 0.96f, h * 0.55f, w * 0.96f, h * 0.70f)
            close()
        }
        drawPath(hat, red)
        // тень на колпаке
        val shade = Path().apply {
            moveTo(w * 0.60f, h * 0.22f)
            cubicTo(w * 0.85f, h * 0.30f, w * 0.96f, h * 0.55f, w * 0.96f, h * 0.70f)
            lineTo(w * 0.78f, h * 0.70f)
            cubicTo(w * 0.80f, h * 0.50f, w * 0.72f, h * 0.32f, w * 0.60f, h * 0.22f)
            close()
        }
        drawPath(shade, redDark.copy(alpha = 0.55f))
        // меховая опушка
        drawRoundRect(
            white, Offset(w * 0.02f, h * 0.62f), Size(w * 1.0f, h * 0.26f),
            androidx.compose.ui.geometry.CornerRadius(h * 0.13f)
        )
        // помпон
        drawCircle(white, h * 0.11f, Offset(w * 0.10f, h * 0.20f))
    }
}

@Composable
private fun PartyHat(modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cone = Path().apply {
            moveTo(w * 0.5f, h * 0.12f)
            lineTo(w * 0.94f, h * 0.86f)
            quadraticBezierTo(w * 0.5f, h * 0.98f, w * 0.06f, h * 0.86f)
            close()
        }
        drawPath(cone, Color(0xFF1BA1E2))
        // полоски обрезаются по конусу
        clipPath(cone) {
            for (i in 0..3) {
                val y = h * (0.30f + i * 0.20f)
                drawLine(Color(0xFFFFC928), Offset(0f, y + h * 0.10f), Offset(w, y - h * 0.08f), h * 0.07f)
            }
        }
        // кромка и помпон
        drawRoundRect(
            Color(0xFFE5252A), Offset(w * 0.02f, h * 0.84f), Size(w * 0.96f, h * 0.12f),
            androidx.compose.ui.geometry.CornerRadius(h * 0.06f)
        )
        drawCircle(Color(0xFFE5252A), h * 0.11f, Offset(w * 0.5f, h * 0.12f))
    }
}

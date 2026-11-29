package com.metroplayer.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.metroplayer.MetroApp
import com.metroplayer.R
import kotlinx.coroutines.delay

private const val DISCORD_URL = "https://discord.gg/M2hG5FhXWe"

internal val AccentPalette = listOf(
    0xFFA4C400, 0xFF60A917, 0xFF008A00, 0xFF00ABA9, 0xFF1BA1E2,
    0xFF0050EF, 0xFF6A00FF, 0xFFAA00FF, 0xFFF472D0, 0xFFD80073,
    0xFFA20025, 0xFFE51400, 0xFFFA6800, 0xFFF0A30A, 0xFFE3C800,
    0xFF825A2C, 0xFF6D8764, 0xFF647687, 0xFF76608A, 0xFF87794E
).map { it.toInt() }

/** «Живая» плитка: грани сменяются каждые [periodMs] мс (с задержкой старта, чтобы плитки не мигали разом). */
@Composable
private fun FlipTile(
    w: Dp,
    h: Dp,
    color: Color,
    periodMs: Long,
    startDelayMs: Long,
    faces: List<@Composable BoxScope.() -> Unit>,
    onClick: (() -> Unit)? = null
) {
    var face by remember { mutableIntStateOf(0) }
    val count = faces.size
    LaunchedEffect(count) {
        delay(startDelayMs)
        while (true) {
            delay(periodMs)
            face = (face + 1) % count
        }
    }
    Box(
        Modifier
            .size(w, h)
            .metroPress(tilt = true, onClick = onClick ?: { face = (face + 1) % count })
            .skinBg(color)
            .clipToBounds()
    ) {
        AnimatedContent(
            targetState = face,
            transitionSpec = { slideInVertically { it } togetherWith slideOutVertically { -it } },
            label = "aboutTile"
        ) { f ->
            Box(Modifier.fillMaxSize().padding(12.dp)) { faces[f % count](this) }
        }
    }
}

/** Официальный контур логотипа Discord (viewBox 24×24); глаза вырезаны чётно-нечётным заполнением. */
private const val DISCORD_PATH = "M 20.317 4.370 C 18.761 3.656 17.119 3.146 15.432 2.855 C 15.400 2.849 15.369 2.864 15.353 2.892 C 15.142 3.267 14.909 3.756 14.745 4.141 C 12.900 3.865 11.065 3.865 9.258 4.141 C 9.095 3.748 8.852 3.267 8.641 2.892 C 8.625 2.864 8.593 2.850 8.562 2.855 C 6.875 3.146 5.233 3.655 3.677 4.370 C 3.664 4.375 3.652 4.385 3.645 4.397 C 0.533 9.046 -0.319 13.580 0.099 18.058 C 0.102 18.080 0.113 18.100 0.130 18.114 C 2.183 19.622 4.172 20.537 6.123 21.143 C 6.154 21.153 6.188 21.142 6.208 21.116 C 6.669 20.485 7.081 19.820 7.433 19.122 C 7.443 19.102 7.444 19.080 7.436 19.059 C 7.428 19.039 7.412 19.023 7.392 19.016 C 6.739 18.768 6.118 18.466 5.520 18.124 C 5.498 18.110 5.483 18.087 5.482 18.062 C 5.480 18.036 5.492 18.011 5.512 17.996 C 5.638 17.902 5.764 17.804 5.884 17.704 C 5.906 17.686 5.936 17.682 5.962 17.694 C 9.889 19.487 14.142 19.487 18.023 17.694 C 18.049 17.682 18.079 17.685 18.101 17.703 C 18.222 17.802 18.347 17.902 18.474 17.996 C 18.495 18.011 18.506 18.036 18.505 18.061 C 18.504 18.087 18.490 18.110 18.468 18.123 C 17.869 18.473 17.243 18.771 16.595 19.015 C 16.574 19.023 16.558 19.039 16.550 19.059 C 16.543 19.079 16.544 19.102 16.554 19.122 C 16.914 19.820 17.326 20.484 17.779 21.115 C 17.798 21.141 17.832 21.153 17.863 21.143 C 19.824 20.537 21.813 19.621 23.865 18.114 C 23.883 18.101 23.895 18.081 23.897 18.059 C 24.397 12.882 23.059 8.385 20.348 4.398 C 20.342 4.385 20.330 4.375 20.317 4.370 Z M 8.020 15.331 C 6.837 15.331 5.863 14.245 5.863 12.912 C 5.863 11.579 6.819 10.493 8.020 10.493 C 9.231 10.493 10.196 11.589 10.177 12.912 C 10.177 14.246 9.221 15.331 8.020 15.331 Z M 15.995 15.331 C 14.812 15.331 13.838 14.245 13.838 12.912 C 13.838 11.579 14.793 10.493 15.995 10.493 C 17.206 10.493 18.171 11.589 18.152 12.912 C 18.152 14.246 17.206 15.331 15.995 15.331 Z"

/** Значок Discord: настоящий логотип, белый, масштабируется под любой размер. */
@Composable
private fun DiscordGlyph(modifier: Modifier = Modifier, size: Dp = 64.dp, color: Color = Color.White) {
    val logo = remember {
        PathParser().parsePathString(DISCORD_PATH).toPath().apply { fillType = PathFillType.EvenOdd }
    }
    androidx.compose.foundation.Canvas(modifier.size(size)) {
        val k = this.size.minDimension / 24f
        withTransform({ scale(k, k, Offset.Zero) }) { drawPath(logo, color) }
    }
}

/** Грань плитки Discord: логотип слева, крупный заголовок и подпись справа. */
@Composable
private fun DiscordRow(modifier: Modifier, title: String, caption: String) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DiscordGlyph(size = 76.dp)
        Spacer(Modifier.width(18.dp))
        Column {
            MText(title, 34, color = Color.White, lh = 1f, maxLines = 1)
            MText(caption, 14, Modifier.padding(top = 6.dp), FontWeight.SemiBold, Color.White.copy(alpha = 0.85f), maxLines = 2)
        }
    }
}

@Composable
private fun BoxScope.Big(text: String) =
    MText(text, 44, Modifier.align(Alignment.TopStart), color = Color.White, lh = 1f, maxLines = 1)

@Composable
private fun BoxScope.Label(text: String) =
    MText(text, 16, Modifier.align(Alignment.BottomStart), FontWeight.SemiBold, Color.White, maxLines = 2)

@Composable
private fun CreditPerson(name: String, role: String) {
    val c = Metro.colors
    MText(name, 24, Modifier.padding(top = 14.dp), color = c.fg, maxLines = 1)
    MText(role, 14, Modifier.padding(top = 2.dp), color = c.subtle)
}

@Composable
private fun CreditRow(label: String, value: String) {
    val c = Metro.colors
    Column(Modifier.padding(top = 12.dp)) {
        MText(label, 14, color = c.subtle)
        MText(value, 20, Modifier.padding(top = 1.dp), color = c.fg)
    }
}

@Composable
fun AboutScreen(app: MetroApp, push: (Screen) -> Unit) {
    val c = Metro.colors
    val store = app.store
    val repo = app.repo
    val ctx = LocalContext.current

    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }
    val loader = remember { GifLoader.get(ctx) }

    val formats = remember(repo.tracks) {
        repo.tracks.filter { it.format.isNotEmpty() }
            .groupingBy { it.format }.eachCount()
            .entries.sortedByDescending { it.value }
    }
    val accent = c.accent
    val accentDark = lerp(accent, Color.Black, 0.25f)
    val accentDeep = lerp(accent, Color.Black, 0.45f)

    val toggleSnow = rememberSnowToggle(store)
    Column(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { toggleSnow() }) }
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        MText("МУЗЫКА", 12, Modifier.padding(top = 24.dp), FontWeight.SemiBold, c.subtle, spacing = 2f)
        MText("о приложении", 46, Modifier.padding(top = 4.dp, bottom = 20.dp), lh = 1.1f, maxLines = 1)

        // ── живые плитки ──
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tile = (maxWidth - 6.dp) / 2
            val wide = tile * 2 + 6.dp
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlipTile(
                    wide, tile, accent, 4500, 0,
                    listOf(
                        { Big("Metro"); Label("Metro Player") },
                        { Big("v$version"); Label("версия приложения") },
                        { Big("corei5"); Label("автор") }
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlipTile(
                        tile, tile, accentDark, 5000, 1200,
                        listOf(
                            { Big("${repo.tracks.size}"); Label("треков в библиотеке") },
                            { Big("${repo.artists.size}"); Label("исполнителей") },
                            { Big("${repo.albums.size}"); Label("альбомов") }
                        )
                    )
                    FlipTile(
                        tile, tile, accentDeep, 5500, 2400,
                        if (formats.isEmpty()) {
                            listOf<@Composable BoxScope.() -> Unit>({ Big("—"); Label("форматов нет") })
                        } else {
                            formats.take(4).map { (f, n) ->
                                val face: @Composable BoxScope.() -> Unit = { Big(".$f"); Label("$n шт.") }
                                face
                            }
                        }
                    )
                }
            }
        }

        // ── акцент ──
        MText("цвет акцента", 14, Modifier.padding(top = 28.dp), color = c.subtle)
        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AccentPalette.chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { argb ->
                        val selected = store.accent == argb
                        Box(
                            Modifier
                                .size(54.dp)
                                .background(Color(argb))
                                .then(if (selected) Modifier.border(3.dp, c.fg) else Modifier)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    store.setAccent(argb)
                                }
                        )
                    }
                }
            }
        }
        MText(
            "по умолчанию для темы", 18,
            Modifier
                .padding(top = 16.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { store.setAccent(0) },
            color = if (store.accent == 0) c.accent else c.inactive
        )

        // ── гифка (над подписью автора) ──
        Spacer(Modifier.height(28.dp))
        AsyncImage(
            model = R.raw.author,
            imageLoader = loader,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth(0.7f).align(Alignment.CenterHorizontally)
        )

        // ── кредиты ──
        MText("КРЕДИТЫ", 12, Modifier.padding(top = 28.dp), FontWeight.SemiBold, c.subtle, spacing = 2f)

        MText("разработчики", 34, Modifier.padding(top = 4.dp), color = c.accent)
        CreditPerson("corei5", "идея, дизайн и разработка")

        MText("тестер", 34, Modifier.padding(top = 28.dp), color = c.accent)
        CreditPerson("meoww", "тестирование · aka vanilla")

        MText("разработка", 34, Modifier.padding(top = 28.dp), color = c.accent)
        CreditRow("язык", "Kotlin 2.0")
        CreditRow("интерфейс", "Jetpack Compose")
        CreditRow("стиль", "Metro / Windows Phone")
        CreditRow("плеер", "AndroidX Media3 (ExoPlayer)")
        CreditRow("картинки и gif", "Coil")
        CreditRow("тексты песен", "lrclib.net")
        CreditRow("шрифт", "Segoe UI")
        CreditRow("платформа", "Android 8.0+ (API 26)")
        CreditRow("сборка", "Gradle · GitHub Actions")

        MText("Metro Player v$version", 14, Modifier.padding(top = 28.dp), color = c.subtle)
        MText("сделано с любовью к музыке", 14, Modifier.padding(top = 2.dp), color = c.inactive)

        // ── Discord-сервер проекта (самый низ экрана): широкая живая плитка с логотипом ──
        val openDiscord = {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Toast.makeText(ctx, "не удалось открыть ссылку", Toast.LENGTH_SHORT).show()
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 28.dp)) {
            FlipTile(
                maxWidth, 132.dp, Color(0xFF5865F2), 4200, 600,
                listOf(
                    {
                        DiscordRow(Modifier.align(Alignment.CenterStart), "Discord", "сервер проекта")
                    },
                    {
                        DiscordRow(Modifier.align(Alignment.CenterStart), "заходи", "общаемся, ищем баги, делимся идеями")
                    },
                    {
                        DiscordRow(Modifier.align(Alignment.CenterStart), "Metro Player", "нажмите, чтобы открыть сервер")
                    }
                ),
                onClick = openDiscord
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}

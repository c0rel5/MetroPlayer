package com.metroplayer.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metroplayer.MetroApp
import com.metroplayer.data.ClipMaker
import com.metroplayer.data.ClipOptions
import com.metroplayer.data.ClipResult
import com.metroplayer.data.LrcParser
import com.metroplayer.data.Lyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val clipLengths = listOf(10, 15, 20, 30)

/** Экран создания видео-отрывка: выбираем кусок песни, длину и вид, дальше всё делает ClipMaker. */
@Composable
fun ClipScreen(app: MetroApp, trackId: Long, startMs0: Long) {
    val c = Metro.colors
    val ctx = LocalContext.current
    val track = app.repo.find(trackId)
    if (track == null) {
        EmptyHint("трек не найден")
        return
    }
    val scope = rememberCoroutineScope()

    var lengthIdx by remember { mutableIntStateOf(1) }
    val lengthMs = clipLengths[lengthIdx] * 1000L
    val maxStart = (track.durationMs - lengthMs).coerceAtLeast(0L)
    var startMs by remember { mutableLongStateOf(startMs0.coerceIn(0L, maxStart)) }
    var withLyrics by remember { mutableStateOf(true) }
    var bgStyle by remember { mutableIntStateOf(0) }
    var lyricsData by remember { mutableStateOf<Lyrics?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ClipResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(trackId) {
        val raw = app.lyrics.load(trackId)
        lyricsData = raw?.let { LrcParser.parse(it) }
    }
    val hasLyrics = lyricsData?.synced == true
    val safeStart = startMs.coerceIn(0L, maxStart)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        MText("ВИДЕО", 12, Modifier.padding(top = 24.dp), FontWeight.SemiBold, c.subtle, spacing = 2f)
        MText("отрывок песни", 46, Modifier.padding(top = 4.dp, bottom = 16.dp), lh = 1.1f)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(track, Modifier.size(84.dp))
            Column(Modifier.padding(start = 16.dp)) {
                MText(track.title, 20, maxLines = 1)
                MText(track.artist, 16, color = c.subtle, maxLines = 1)
            }
        }

        MText("ОТРЫВОК", 12, Modifier.padding(top = 24.dp, bottom = 8.dp), FontWeight.SemiBold, c.accent, spacing = 2f)
        MText(
            "с ${fmt(safeStart)} до ${fmt(safeStart + lengthMs)}",
            18, Modifier.padding(bottom = 8.dp)
        )
        SeekBar(
            positionMs = safeStart,
            durationMs = maxStart.coerceAtLeast(1L),
            onSeek = { startMs = it },
            modifier = Modifier.fillMaxWidth()
        )
        MetroTextButton("взять текущее место", null, Modifier.padding(top = 12.dp)) {
            startMs = app.player.positionMs().coerceIn(0L, maxStart)
        }
        OptionGroup(
            "длина",
            clipLengths.mapIndexed { i, s -> "$s с" to i },
            lengthIdx,
            Modifier.padding(top = 16.dp, bottom = 8.dp)
        ) { lengthIdx = it }

        MText("ВИД", 12, Modifier.padding(top = 16.dp, bottom = 8.dp), FontWeight.SemiBold, c.accent, spacing = 2f)
        SettingToggle(
            "текст песни в видео",
            if (hasLyrics) "Строки появляются в такт музыке." else "Для этого трека нет текста с синхронизацией. Загрузите его на вкладке «текст».",
            withLyrics && hasLyrics
        ) { if (hasLyrics) withLyrics = !withLyrics }
        Spacer(Modifier.height(12.dp))
        OptionGroup(
            "фон",
            listOf("чёрный (Metro)" to 0, "цвет акцента" to 1, "размытая обложка" to 2),
            bgStyle,
            Modifier.padding(bottom = 16.dp)
        ) { bgStyle = it }

        if (working) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(c.inactive)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(6.dp).background(c.accent))
            }
            androidx.compose.foundation.layout.Row(
                Modifier.padding(top = 10.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                MetroProgressRing(22.dp)
                MText(
                    "создаём видео… ${(progress * 100).toInt()}%", 16,
                    Modifier.padding(start = 12.dp), color = c.subtle
                )
            }
            MText("Не закрывайте этот экран, пока идёт создание.", 14, Modifier.padding(top = 4.dp), color = c.subtle)
            MetroTextButton("отмена", null, Modifier.padding(top = 12.dp)) { job?.cancel() }
        } else {
            MetroTextButton("создать видео", null) {
                error = null
                result = null
                progress = 0f
                job = scope.launch {
                    working = true
                    try {
                        val opt = ClipOptions(
                            startMs = safeStart,
                            lengthMs = minOf(lengthMs, track.durationMs),
                            withLyrics = withLyrics && hasLyrics,
                            background = bgStyle,
                            accent = c.accent.toArgb()
                        )
                        result = ClipMaker.make(ctx, track, lyricsData, app.lyrics.offset(trackId), opt) { progress = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.message ?: "не удалось создать видео"
                    } finally {
                        working = false
                    }
                }
            }
        }

        error?.let { MText(it, 16, Modifier.padding(top = 12.dp), color = c.accent) }

        result?.let { r ->
            MText("видео готово", 22, Modifier.padding(top = 20.dp), FontWeight.SemiBold, c.accent)
            MText("Сохранено: ${r.location}", 16, Modifier.padding(top = 4.dp), color = c.subtle)
            if (r.silent) {
                MText(
                    "Видео получилось без звука: формат этого трека не удалось прочитать.",
                    14, Modifier.padding(top = 4.dp), color = c.subtle
                )
            }
            val uri = r.uri
            if (uri != null) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MetroTextButton("поделиться", null) {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(
                            Intent.createChooser(send, "Поделиться видео")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    MetroTextButton("открыть", null) {
                        val view = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "video/mp4")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            ctx.startActivity(view)
                        } catch (e: Exception) {
                            error = "нет приложения для просмотра видео"
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }
}

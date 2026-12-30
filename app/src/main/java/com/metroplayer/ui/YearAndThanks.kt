package com.metroplayer.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metroplayer.MetroApp
import com.metroplayer.data.YearCard
import com.metroplayer.data.YearRecap
import com.metroplayer.isRu
import com.metroplayer.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
private fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    val c = Metro.colors
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        MText(tr("МУЗЫКА"), 12, Modifier.padding(top = 24.dp), FontWeight.SemiBold, c.subtle, spacing = 2f)
        MText(title, 46, Modifier.padding(top = 4.dp, bottom = 16.dp), lh = 1.1f, maxLines = 2)
        content()
        Spacer(Modifier.height(48.dp))
    }
}

@Composable
private fun Fact(index: Int, value: String, label: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .metroEnter(index)
            .background(Metro.colors.accent)
            .padding(16.dp)
    ) {
        MText(value, 34, color = Color.White, lh = 1.1f, maxLines = 2)
        MText(label, 14, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun Header(text: String) =
    MText(text, 12, Modifier.padding(top = 22.dp, bottom = 6.dp), FontWeight.SemiBold, Metro.colors.accent, spacing = 2f)

@Composable
fun YearScreen(app: MetroApp) {
    val c = Metro.colors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val year = remember { YearRecap.defaultYear() }
    val r = remember(app.playLog.version, app.repo.tracks) {
        YearRecap.build(app.playLog, year) { app.repo.find(it)?.artist }
    }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val top = r.topTracks.mapNotNull { (id, n) -> app.repo.find(id)?.let { it to n } }
    val minutes = r.listenMs / 60_000L

    Page(tr("итоги %s", year)) {
        if (r.isEmpty) {
            MText(tr("Пока нечего подводить: послушайте несколько треков при включённой статистике."), 16, color = c.subtle)
            return@Page
        }
        Fact(0, "$minutes", tr("минут музыки"))
        Fact(1, "${r.plays}", tr("прослушиваний"))
        Fact(2, tr("%s треков · %s исполнителей", r.tracks, r.artists), tr("вы открыли за год"))
        Fact(3, "${r.activeDays}", tr("дней с музыкой"))
        Fact(4, "${r.longestStreak}", tr("самая длинная серия, дней подряд"))
        val locale = if (isRu()) Locale("ru") else Locale.ENGLISH
        if (r.bestMonth > 0) {
            val month = java.time.Month.of(r.bestMonth)
                .getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale)
            Fact(5, month, tr("самый музыкальный месяц"))
        }
        if (r.dayPart >= 0) {
            Fact(6, listOf(tr("ночь"), tr("утро"), tr("день"), tr("вечер"))[r.dayPart], tr("ваше время для музыки"))
        }
        r.recordDay?.let {
            Fact(7, 
                it.format(DateTimeFormatter.ofPattern("d MMMM", locale)),
                tr("рекордный день: %s мин", r.recordDayMs / 60_000L)
            )
        }

        if (r.topArtists.isNotEmpty()) {
            Header(tr("ИСПОЛНИТЕЛИ"))
            r.topArtists.forEachIndexed { i, (name, n) ->
                MText("${i + 1}  $name · $n", 20, Modifier.padding(top = 6.dp), maxLines = 1)
            }
        }
        if (top.isNotEmpty()) {
            Header(tr("ЧАЩЕ ВСЕГО"))
            top.take(5).forEachIndexed { i, (t, n) ->
                MText("${i + 1}  ${t.title} · $n", 20, Modifier.padding(top = 6.dp), maxLines = 1)
            }
        }

        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (top.isNotEmpty()) {
                MetroTextButton(
                    if (saved) tr("плейлист сохранён") else tr("сохранить топ года в плейлист"),
                    null, Modifier.fillMaxWidth()
                ) {
                    if (!saved) {
                        val name = tr("топ %s", year)
                        // повторное сохранение заменяет старый плейлист, а не плодит копии
                        app.store.playlists.filter { it.name == name }.forEach { app.store.deletePlaylist(it.id) }
                        val id = app.store.createPlaylist(name)
                        top.forEach { app.store.addToPlaylist(id, it.first.id) }
                        saved = true
                    }
                }
            }
            MetroTextButton(tr("поделиться"), null, Modifier.fillMaxWidth()) {
                if (!busy) {
                    busy = true
                    val artists = r.topArtists.map { it.first }
                    val titles = top.map { it.first.title }
                    val accent = c.accent.toArgb()
                    scope.launch {
                        val uri = withContext(Dispatchers.IO) {
                            try {
                                YearCard.save(ctx.applicationContext, year, minutes, r.plays, artists, titles, accent)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        val send = Intent(Intent.ACTION_SEND)
                        if (uri != null) {
                            send.type = "image/png"
                            send.putExtra(Intent.EXTRA_STREAM, uri)
                            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } else {
                            send.type = "text/plain"
                            send.putExtra(Intent.EXTRA_TEXT, tr("Мои итоги %s в Metro Player: %s минут музыки", year, minutes))
                        }
                        try {
                            ctx.startActivity(Intent.createChooser(send, tr("поделиться")))
                        } catch (e: Exception) {
                            Toast.makeText(ctx, tr("не удалось поделиться"), Toast.LENGTH_SHORT).show()
                        }
                        busy = false
                    }
                }
            }
        }
    }
}

@Composable
fun ThanksScreen() {
    val c = Metro.colors
    Page(tr("спасибо")) {
        MText(
            tr("Это финальное обновление Metro Player. Приложение начиналось как небольшая идея, а выросло благодаря тем, кто им пользуется."),
            18, color = c.fg
        )
        Header(tr("СЛУШАТЕЛЯМ"))
        MText(
            tr("Спасибо каждому, кто установил плеер, обновлял его, писал о багах и предлагал идеи. Без вас не было бы ни этих версий, ни этого экрана."),
            18, color = c.fg
        )
        Header(tr("ТЕСТЕРУ"))
        MText("meoww", 34, color = c.accent)
        MText(tr("aka vanilla"), 14, color = c.subtle)
        MText(
            tr("Спасибо за терпение, за каждую проверенную сборку и за найденные ошибки, которые не дошли до остальных."),
            18, Modifier.padding(top = 8.dp), color = c.fg
        )
        Header(tr("ЧТО ДАЛЬШЕ"))
        MText(
            tr("Новых обновлений больше не будет. С наступающим Новым годом и хорошей музыки!"),
            18, color = c.fg
        )
        MText("— corei5", 22, Modifier.padding(top = 18.dp), color = c.accent)
    }
}

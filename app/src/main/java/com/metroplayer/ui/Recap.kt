package com.metroplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metroplayer.MetroApp
import com.metroplayer.data.YearRecap
import com.metroplayer.isRu
import com.metroplayer.tr
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** «Итоги года»: крупные плитки по данным журнала прослушиваний. */
@Composable
fun RecapScreen(app: MetroApp, push: (Screen) -> Unit) {
    val c = Metro.colors
    val log = app.playLog
    val repo = app.repo
    val version = log.version
    val year = remember { YearRecap.yearFor(LocalDate.now()) }
    val recap = remember(version, repo.tracks) {
        YearRecap.build(log.plays, log.listens, year) { repo.find(it)?.artist }
    }
    var saved by remember { mutableStateOf(false) }
    val pad = Modifier.padding(horizontal = 24.dp)
    val locale = if (isRu()) Locale("ru") else Locale.ENGLISH

    ListFrame(
        app, tr("ИТОГИ ГОДА"), year.toString(), push,
        menuItems = listOf(MenuEntry(tr("настройки")) { push(Screen.Settings) })
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (recap == null) {
                MText(tr("За этот год пока нечего подводить: послушайте несколько треков."), 16, pad, color = c.subtle)
                return@Column
            }

            @Composable
            fun big(value: String, label: String) {
                Column(pad.padding(bottom = 6.dp).fillMaxWidth().background(c.accent).padding(16.dp)) {
                    MText(value, 40, color = Color.White, lh = 1.1f, maxLines = 2)
                    MText(label, 14, color = Color.White.copy(alpha = 0.85f))
                }
            }

            big(fmtTotal(recap.listenMs), tr("музыки за год"))
            big("${recap.plays}", tr("прослушиваний"))
            big("${recap.tracks} · ${recap.artists}", tr("разных треков · исполнителей"))
            big(plural(recap.bestStreak, tr("день"), tr("дня"), tr("дней")), tr("самая длинная серия подряд"))
            recap.bestMonth?.let { big(it.getDisplayName(TextStyle.FULL_STANDALONE, locale), tr("самый музыкальный месяц")) }
            MText(
                tr("считаем с %s", recap.since.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))),
                12, pad.padding(top = 4.dp), color = c.subtle
            )

            val top = recap.topTracks.mapNotNull { (id, n) -> repo.find(id)?.let { it to n } }
            if (top.isNotEmpty()) {
                MText(tr("ГЛАВНЫЕ ТРЕКИ"), 12, pad.padding(top = 24.dp, bottom = 4.dp), FontWeight.SemiBold, c.accent, spacing = 2f)
                val queue = top.map { it.first }
                top.take(5).forEachIndexed { i, (t, n) ->
                    TrackRow(
                        title = t.title,
                        subtitle = "${t.artist} · ${plural(n, tr("раз"), tr("раза"), tr("раз"))}",
                        highlighted = app.player.state.current?.id == t.id,
                        onClick = {
                            app.player.playTracks(queue, i)
                            push(Screen.NowPlaying)
                        }
                    )
                }
                MetroTextButton(
                    if (saved) tr("плейлист сохранён") else tr("сохранить топ в плейлист"),
                    null, pad.padding(top = 8.dp)
                ) {
                    if (!saved) {
                        val id = app.store.createPlaylist(tr("топ %s", year))
                        queue.forEach { app.store.addToPlaylist(id, it.id) }
                        saved = true
                    }
                }
            }

            if (recap.topArtists.isNotEmpty()) {
                MText(tr("ГЛАВНЫЕ ИСПОЛНИТЕЛИ"), 12, pad.padding(top = 24.dp, bottom = 4.dp), FontWeight.SemiBold, c.accent, spacing = 2f)
                recap.topArtists.forEachIndexed { i, (name, n) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .metroPress(onClick = { push(Screen.ArtistTracks(name)) })
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MText("${i + 1}", 22, color = c.accent)
                        MText(name, 22, Modifier.weight(1f), maxLines = 1)
                        MText("${n}", 16, color = c.subtle)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

package com.metroplayer.ui

import com.metroplayer.tr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.focusRequester
import com.metroplayer.MetroApp
import com.metroplayer.data.LrcParser
import com.metroplayer.player.PlayerState
import kotlinx.coroutines.launch

@Composable
private fun TextButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Metro.colors
    MText(
        label, 18,
        Modifier
            .padding(top = 14.dp)
            .metroPress(onClick = { if (enabled) onClick() })
            .skinBorder(2.dp, if (enabled) c.fg else c.inactive)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        color = if (enabled) c.fg else c.inactive
    )
}

@Composable
private fun LinkText(label: String, onClick: () -> Unit) {
    MText(
        label, 18,
        Modifier
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(vertical = 8.dp),
        color = Metro.colors.subtle
    )
}

/** Вкладка «текст»: обычный или синхронный (LRC) текст песни. */
@Composable
fun LyricsPage(app: MetroApp, st: PlayerState, pos: Long) {
    val c = Metro.colors
    val track = st.current
    val scope = rememberCoroutineScope()

    var raw by remember(track?.id) { mutableStateOf<String?>(null) }
    var loaded by remember(track?.id) { mutableStateOf(false) }
    var busy by remember(track?.id) { mutableStateOf(false) }
    var msg by remember(track?.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(track?.id, app.lyrics.version) {
        raw = track?.let { app.lyrics.load(it.id) }
        loaded = true
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val tr = track
        if (uri != null && tr != null) {
            scope.launch {
                val txt = app.lyrics.readUri(uri)
                if (txt.isNullOrBlank()) {
                    msg = tr("не удалось прочитать файл")
                } else {
                    app.lyrics.save(tr.id, txt)
                    raw = txt
                    msg = null
                }
            }
        }
    }

    val search: () -> Unit = {
        val tr = track
        if (tr != null && !busy) {
            busy = true
            msg = null
            scope.launch {
                val res = app.lyrics.fetchOnline(tr)
                busy = false
                if (res == null) {
                    msg = tr("не найдено (или нет сети)")
                } else {
                    app.lyrics.save(tr.id, res)
                    raw = res
                }
            }
        }
    }

    var askName by remember(track?.id) { mutableStateOf(false) }
    val searchByName: (String, String) -> Unit = { title, artist ->
        val tr = track
        if (tr != null && !busy) {
            busy = true
            msg = null
            scope.launch {
                val res = app.lyrics.fetchByName(title, artist, tr.durationMs)
                busy = false
                if (res == null) {
                    msg = tr("не удалось найти по этому названию")
                } else {
                    app.lyrics.save(tr.id, res)
                    raw = res
                }
            }
        }
    }
    if (askName && track != null) {
        LyricsNameDialog(track.title, onSearch = { t, a -> askName = false; searchByName(t, a) }, onDismiss = { askName = false })
    }

    if (track == null) {
        EmptyHint(tr("ничего не играет"))
        return
    }
    if (!loaded) return

    val text = raw
    if (text == null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp)) {
            MText(tr("для этого трека текста пока нет"), 20, color = c.subtle)
            if (busy) MetroProgressRing(26.dp, modifier = Modifier.padding(top = 12.dp))
            TextButton(if (busy) tr("поиск…") else tr("найти в интернете"), enabled = !busy, onClick = search)
            TextButton(tr("другое название песни?"), enabled = !busy) { askName = true }
            TextButton(tr("выбрать файл .lrc / .txt")) { picker.launch(arrayOf("*/*")) }
            msg?.let { MText(it, 16, Modifier.padding(top = 16.dp), color = c.accent) }
            MText(
                tr("Синхронный текст подсвечивает строки по ходу песни. Нажмите на строку, чтобы перемотать к ней."),
                14, Modifier.padding(top = 24.dp), color = c.subtle
            )
        }
        return
    }

    val lyrics = remember(text) { LrcParser.parse(text) }
    val lines = lyrics.lines
    val selectMode = app.store.lyricsMode == 1 || !lyrics.synced

    val actions: @Composable () -> Unit = {
        Column(Modifier.padding(top = 20.dp)) {
            if (busy) MetroProgressRing(22.dp, modifier = Modifier.padding(bottom = 6.dp))
            LinkText(if (busy) tr("поиск…") else tr("найти заново")) { search() }
            LinkText(tr("другое название песни?")) { askName = true }
            LinkText(tr("выбрать файл .lrc / .txt")) { picker.launch(arrayOf("*/*")) }
            LinkText(tr("удалить текст")) {
                scope.launch {
                    app.lyrics.delete(track.id)
                    raw = null
                }
            }
            msg?.let { MText(it, 16, Modifier.padding(top = 8.dp), color = c.accent) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // переключатель режима
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            listOf(tr("синхронно") to 0, tr("выделение") to 1).forEach { (label, mode) ->
                MText(
                    label, 18,
                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        app.store.chooseLyricsMode(mode)
                    },
                    color = if (app.store.lyricsMode == mode) c.accent else c.inactive
                )
            }
        }

        if (!selectMode) {
            val shift = app.lyrics.offset(track.id)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MText(tr("сдвиг: ") + (if (shift > 0) "+" else "") + (shift / 1000.0) + tr(" с"), 14, color = c.subtle)
                MText(
                    "−0.5", 18,
                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        app.lyrics.nudge(track.id, -500)
                    },
                    color = c.fg
                )
                MText(
                    "+0.5", 18,
                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        app.lyrics.nudge(track.id, 500)
                    },
                    color = c.fg
                )
            }
        }

        if (selectMode) {
            // Статичный текст: долгое нажатие выделяет слова, можно копировать.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        lines.forEach { l ->
                            MText(l.text.ifEmpty { " " }, 20, Modifier.fillMaxWidth(), color = c.fg)
                        }
                    }
                }
                actions()
            }
        } else {
            val shift = app.lyrics.offset(track.id)
            val active = lines.indexOfLast { it.timeMs <= pos + shift }
            val listState = rememberLazyListState()
            // Плавная прокрутка: активная строка мягко «плывёт» примерно на треть высоты экрана
            LaunchedEffect(active) {
                if (active < 0) return@LaunchedEffect
                val info = listState.layoutInfo
                val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
                val item = info.visibleItemsInfo.firstOrNull { it.index == active }
                if (item != null) {
                    val delta = item.offset + item.size / 2f - viewport * 0.35f
                    listState.animateScrollBy(delta, tween(650, easing = FastOutSlowInEasing))
                } else {
                    listState.animateScrollToItem(active, -(viewport * 0.3f).toInt())
                }
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 240.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(lines) { i, l ->
                    val on = i == active
                    if (l.text.isEmpty()) {
                        // проигрыш: гифка вместо ноты и в активной, и в соседних строках
                        NoteGif(
                            if (on) 96.dp else 44.dp,
                            Modifier
                                .padding(vertical = 4.dp)
                                .graphicsLayer { alpha = if (on) 1f else 0.5f }
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    app.player.seekTo((l.timeMs - shift).coerceAtLeast(0L))
                                }
                        )
                    } else {
                        // цвет и размер строки меняются плавно
                        val classic = app.store.lyricsAnim == 1
                        val dist = if (active < 0) 3 else kotlin.math.abs(i - active)
                        val targetAlpha = if (classic) 1f else when (dist) {
                            0 -> 1f
                            1 -> 0.6f
                            2 -> 0.42f
                            else -> 0.3f
                        }
                        val targetScale = if (classic) {
                            if (on) 1f else 0.8f
                        } else when (dist) {
                            0 -> 1f
                            1 -> 0.88f
                            else -> 0.8f
                        }
                        val lineColor by animateColorAsState(
                            if (on) c.accent else if (classic) c.inactive else c.fg, tween(400), label = "lyricColor"
                        )
                        val lineScale by animateFloatAsState(
                            targetScale,
                            if (classic) tween(400) else spring(dampingRatio = 0.7f, stiffness = 220f),
                            label = "lyricScale"
                        )
                        val lineAlpha by animateFloatAsState(targetAlpha, tween(450), label = "lyricAlpha")
                        RevealMText(
                            l.text, 26,
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = lineScale
                                    scaleY = lineScale
                                    alpha = lineAlpha
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                }
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    app.player.seekTo((l.timeMs - shift).coerceAtLeast(0L))
                                },
                            color = lineColor,
                            play = on && !classic
                        )
                    }
                }
                item { actions() }
            }
        }
    }
}

/** Окно «другое название песни?»: если в тегах трека название не то, под которым текст есть в базе. */
@Composable
private fun LyricsNameDialog(initialTitle: String, onSearch: (String, String) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(initialTitle) }
    var artist by remember { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val field: @Composable (String, String, (String) -> Unit, Modifier) -> Unit = { label, value, change, mod ->
        MText(label, 14, Modifier.padding(top = 12.dp, bottom = 4.dp), color = androidx.compose.ui.graphics.Color(0xFFBBBBBB))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = change,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 20.sp,
                fontFamily = MetroFont,
                fontWeight = FontWeight.Light
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.White),
            modifier = mod
                .fillMaxWidth()
                .skinBorder(2.dp, androidx.compose.ui.graphics.Color(0xFF8A8A8A))
                .padding(12.dp)
        )
    }
    MetroDialog(tr("Напишите название песни здесь"), onDismiss) {
        field(tr("Название"), title, { title = it.take(100) }, Modifier.focusRequester(focus))
        field(tr("Исполнитель (необязательно)"), artist, { artist = it.take(100) }, Modifier)
        Row(
            Modifier.fillMaxWidth().padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.End)
        ) {
            MText(
                tr("отмена"), 18,
                Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
                color = androidx.compose.ui.graphics.Color.White
            )
            MText(
                tr("искать"), 18,
                Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    if (title.isNotBlank()) onSearch(title, artist)
                },
                color = androidx.compose.ui.graphics.Color.White, weight = FontWeight.SemiBold
            )
        }
    }
}

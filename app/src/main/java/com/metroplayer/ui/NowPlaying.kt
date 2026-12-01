package com.metroplayer.ui

import com.metroplayer.tr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.metroplayer.MetroApp
import com.metroplayer.player.PlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp)) {
        MText(text, 18, color = Metro.colors.subtle)
    }
}

@Composable
fun NowPlayingScreen(app: MetroApp, push: (Screen) -> Unit, onAddToPlaylist: (Long) -> Unit) {
    val st = app.player.state
    val store = app.store
    val pager = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var qMenu by remember { mutableStateOf(false) }
    var castMenu by remember { mutableStateOf(false) }
    var qIndex by remember { mutableStateOf(-1) }

    LaunchedEffect(st.isPlaying, st.current?.id) {
        pos = app.player.positionMs()
        while (st.isPlaying) {
            delay(250)
            pos = app.player.positionMs()
        }
    }

    val cur = st.current
    val items = buildList {
        if (cur != null) {
            add(MenuEntry(if (store.isFavorite(cur.id)) tr("убрать из избранного") else tr("в избранное")) {
                store.toggleFavorite(cur.id)
            })
            add(MenuEntry(tr("в плейлист…")) { onAddToPlaylist(cur.id) })
            add(MenuEntry(tr("видео-отрывок…")) { push(Screen.Clip(cur.id, app.player.positionMs())) })
        }
        add(MenuEntry(if (st.shuffle) tr("перемешать: вкл") else tr("перемешать: выкл")) { app.player.toggleShuffle() })
        add(
            MenuEntry(
                when (st.repeatMode) {
                    Player.REPEAT_MODE_ALL -> tr("повтор: все")
                    Player.REPEAT_MODE_ONE -> tr("повтор: один")
                    else -> tr("повтор: выкл")
                }
            ) { app.player.cycleRepeat() }
        )
        add(MenuEntry(if (store.nowMode == 1) tr("вид: текст") else tr("вид: обложка")) {
            store.chooseNowMode(1 - store.nowMode)
        })
        add(MenuEntry(tr("скорость: %s×", "%.2f".format(java.util.Locale.US, st.speed).trimEnd('0').trimEnd('.'))) { app.player.cycleSpeed() })
        add(
            MenuEntry(
                if (app.player.sleepMinutes == 0) tr("таймер сна: выкл") else tr("таймер сна: %s мин", app.player.sleepMinutes)
            ) { app.player.cycleSleep() }
        )
        add(
            MenuEntry(app.cast.active?.let { tr("играет на: %s", it.name) } ?: tr("воспроизвести на ТВ…")) {
                castMenu = true
                app.cast.startScan()
            }
        )
        add(MenuEntry(tr("настройки")) { push(Screen.Settings) })
    }

    // устройства рядом: список пополняется по мере того, как они находятся
    val castItems = buildList {
        val active = app.cast.active
        add(MenuEntry(if (active == null) tr("этот телефон  ●") else tr("этот телефон")) { app.cast.disconnect() })
        app.cast.devices.forEach { d ->
            val label = if (d.isCast) "${d.name} · Cast" else d.name
            add(MenuEntry(if (d == active) "${label}  ●" else label) { app.cast.connect(d) })
        }
        if (active != null && app.cast.status.isNotEmpty()) {
            add(MenuEntry("● ${app.cast.status}") { castMenu = true })
        }
        app.cast.others.forEach { n ->
            add(MenuEntry(tr("%s (не поддерживается)", n)) {
                app.cast.explain(tr("AirPlay не поддерживается. Поддерживаются Google Cast и DLNA/UPnP."))
                castMenu = true
            })
        }
        if (!app.cast.scanning && app.cast.devices.isEmpty() && app.cast.note.isNotEmpty()) {
            add(MenuEntry(tr("DLNA не найдено: %s", app.cast.note)) { castMenu = true })
        }
        add(
            MenuEntry(if (app.cast.scanning) tr("поиск устройств…") else tr("искать снова"), loading = app.cast.scanning) {
                castMenu = true
                app.cast.startScan()
            }
        )
    }

    // меню трека в очереди (долгое нажатие или «···» в строке)
    val qi = qIndex
    val qTrack = st.queue.getOrNull(qi)
    val queueItems = buildList {
        if (qTrack != null) {
            add(MenuEntry(tr("играть")) { app.player.seekToIndex(qi) })
            add(MenuEntry(if (store.isFavorite(qTrack.id)) tr("убрать из избранного") else tr("в избранное")) {
                store.toggleFavorite(qTrack.id)
            })
            add(MenuEntry(tr("в плейлист…")) { onAddToPlaylist(qTrack.id) })
            add(MenuEntry(tr("убрать из очереди")) { app.player.removeFromQueue(qi) })
        }
    }

    // Нижняя панель лежит ПОВЕРХ страниц и не меняет высоту пейджера. Раньше она «отнимала» высоту у страницы,
    // и при возврате на «сейчас играет» обложка сначала считалась по маленькой высоте, а потом раздувалась.
    // высота панели известна заранее: 76dp + системная навигация (так отступ не меняется ни на кадр)
    val barDp = 76.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        MetroPivot(
            state = pager,
            caption = app.cast.active?.let { tr("МУЗЫКА · %s", it.name.uppercase()) } ?: tr("МУЗЫКА"),
            titles = listOf(tr("сейчас играет"), tr("очередь"), tr("история"), tr("текст")),
            modifier = Modifier.fillMaxSize()
        ) { page ->
            when (page) {
                0 -> NowPage(
                    app, st, pos,
                    onMore = { menu = true },
                    onSeek = { ms ->
                        app.player.seekTo(ms)
                        pos = ms
                    },
                    onOpenLyrics = { scope.launch { pager.animateScrollToPage(3) } }
                )
                // у остальных страниц постоянный отступ снизу под панель — размер не меняется при листании
                1 -> Box(Modifier.fillMaxSize().padding(bottom = barDp)) {
                    QueuePage(app, st) { idx ->
                        qIndex = idx
                        qMenu = true
                    }
                }
                2 -> Box(Modifier.fillMaxSize().padding(bottom = barDp)) { HistoryPage(app) }
                else -> Box(Modifier.fillMaxSize().padding(bottom = barDp)) { LyricsPage(app, st, pos) }
            }
        }
        AnimatedVisibility(
            visible = pager.targetPage != 0,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            MetroBottomBar(onMore = { menu = true }) { PlayerButtons(app) }
        }
        MetroMenu(menu, items) { menu = false }
        MetroMenu(castMenu, castItems, header = tr("воспроизвести на")) { castMenu = false }
        MetroMenu(qMenu, queueItems, header = qTrack?.title) { qMenu = false }
    }
}

@Composable
private fun RoundIconButton(path: String, color: Color, label: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .semantics { contentDescription = label }
            .metroPress(pressScale = 0.86f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        MetroIcon(path, 26.dp, color, filled = filled)
    }
}

@Composable
private fun NowPage(
    app: MetroApp,
    st: PlayerState,
    pos: Long,
    onMore: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenLyrics: () -> Unit
) {
    val c = Metro.colors
    val t = st.current
    val lyrics = rememberLyrics(app, t?.id)
    val lyricsPos = pos + (t?.let { app.lyrics.offset(it.id) } ?: 0L)
    val showLyrics = app.store.nowMode == 1
    val toggleView = { app.store.chooseNowMode(1 - app.store.nowMode) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    val fav = t != null && app.store.isFavorite(t.id)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Spacer(Modifier.height(4.dp))
            // Обложка занимает всё свободное место между шапкой и кнопками (всегда квадрат),
            // поэтому строка текста внизу больше не налезает на кнопки на маленьких экранах.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
            // Тап по обложке: карточка переворачивается вокруг вертикальной оси, и на обратной стороне — текст песни
            AnimatedContent(
                targetState = showLyrics,
                modifier = Modifier.size(side),
                transitionSpec = { fadeIn(tween(160, delayMillis = 150)) togetherWith fadeOut(tween(120)) },
                label = "coverFlip"
            ) { lyricsOn ->
                val rot by transition.animateFloat(
                    transitionSpec = { tween(320, easing = FastOutSlowInEasing) },
                    label = "flipRot"
                ) { s ->
                    when (s) {
                        EnterExitState.PreEnter -> -90f
                        EnterExitState.Visible -> 0f
                        EnterExitState.PostExit -> 90f
                    }
                }
                val flip = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationY = rot
                        cameraDistance = 14f * density
                    }
                if (lyricsOn) {
                    LyricsCoverPanel(
                        lyrics, lyricsPos, onToggle = toggleView, onOpen = onOpenLyrics, modifier = flip,
                        classic = app.store.lyricsAnim == 1
                    )
                } else {
                    Cover(
                        t,
                        flip.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { toggleView() }
                    )
                }
            }
            }
            // при смене трека название и исполнитель «уезжают» влево, новые приезжают справа
            AnimatedContent(
                targetState = Pair(
                    t?.title ?: tr("ничего не играет"),
                    if (t != null) "${t.artist} · ${t.album}" else tr("выберите музыку в коллекции")
                ),
                transitionSpec = {
                    (slideInHorizontally(tween(320)) { it / 4 } + fadeIn(tween(320))) togetherWith
                        (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(200)))
                },
                label = "nowTitle"
            ) { (title, sub) ->
                Column(Modifier.padding(top = 16.dp)) {
                    MText(title, 30, maxLines = 1)
                    MText(sub, 16, Modifier.padding(top = 2.dp), color = c.accent, maxLines = 1)
                }
            }
            SeekBar(pos, st.durationMs, onSeek, Modifier.padding(top = 8.dp), onScrub = { scrub = it })
            Row(Modifier.fillMaxWidth().offset(y = (-8).dp), horizontalArrangement = Arrangement.SpaceBetween) {
                val shown = scrub ?: pos
                MText(fmt(shown), 12, color = if (scrub != null) c.accent else c.subtle)
                MText("-" + fmt((st.durationMs - shown).coerceAtLeast(0L)), 12, color = c.subtle)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MetroCircleButton(56.dp, Ic.PREV, 24.dp, c.fg, tr("предыдущий")) { app.player.previous() }
                MetroCircleButton(
                    72.dp, if (st.isPlaying) Ic.PAUSE else Ic.PLAY, 30.dp, c.fg,
                    if (st.isPlaying) tr("пауза") else tr("играть")
                ) { app.player.togglePlay() }
                MetroCircleButton(56.dp, Ic.NEXT, 24.dp, c.fg, tr("следующий")) { app.player.next() }
            }
            // быстрые режимы: перемешать · повтор · избранное · меню
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (app.store.quickBar) {
                    RoundIconButton(Ic.SHUFFLE, if (st.shuffle) c.accent else c.subtle, tr("перемешать")) { app.player.toggleShuffle() }
                    RoundIconButton(
                        if (st.repeatMode == Player.REPEAT_MODE_ONE) Ic.REPEAT_ONE else Ic.REPEAT,
                        if (st.repeatMode != Player.REPEAT_MODE_OFF) c.accent else c.subtle,
                        tr("повтор")
                    ) { app.player.cycleRepeat() }
                    RoundIconButton(Ic.HEART, if (fav) c.accent else c.subtle, tr("избранное"), filled = fav) {
                        if (t != null) app.store.toggleFavorite(t.id)
                    }
                } else {
                    // пустые места на месте скрытых кнопок: «···» остаётся там же, где и была
                    repeat(3) { Spacer(Modifier.size(52.dp)) }
                }
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { Ellipsis(c.subtle, onMore) }
            }
            Box(Modifier.fillMaxWidth().height(92.dp), contentAlignment = Alignment.Center) {
                if (!showLyrics) LyricsStrip(lyrics, lyricsPos, onOpenLyrics, classic = app.store.lyricsAnim == 1)
            }
        }
    }
}

@Composable
private fun QueuePage(app: MetroApp, st: PlayerState, onMore: (Int) -> Unit) {
    // индексы треков в том порядке, в котором они реально заиграют (при shuffle он не совпадает со списком)
    val order = st.order.filter { it in st.queue.indices }
    if (order.isEmpty()) {
        EmptyHint(tr("очередь пуста"))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            MText(
                tr("в очереди: %s · удерживайте трек для меню", plural(order.size, tr("трек"), tr("трека"), tr("треков"))), 13,
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp), color = Metro.colors.subtle
            )
        }
        itemsIndexed(order) { i, idx ->
            val t = st.queue[idx]
            TrackRow(
                title = t.title,
                subtitle = "${t.artist} · ${fmt(t.durationMs)}",
                highlighted = i == 0 && st.currentIndex >= 0,
                onClick = { app.player.seekToIndex(idx) },
                onLongClick = { onMore(idx) },
                onMore = { onMore(idx) },
                featherIndex = i
            )
        }
    }
}

@Composable
private fun HistoryPage(app: MetroApp) {
    val tracks = app.store.history.mapNotNull { app.repo.find(it) }
    if (tracks.isEmpty()) {
        EmptyHint(tr("история пока пуста"))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(tracks) { i, t ->
            TrackRow(
                title = t.title,
                subtitle = "${t.artist} · ${fmt(t.durationMs)}",
                highlighted = false,
                onClick = { app.player.playTracks(tracks, i) },
                featherIndex = i
            )
        }
    }
}

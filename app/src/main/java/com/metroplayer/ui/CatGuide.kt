package com.metroplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metroplayer.MetroApp
import com.metroplayer.tr
import kotlinx.coroutines.delay

private class GuideStep(val title: String, val body: String, val mood: CatMood)

/**
 * Гид по плееру: после мастера настройки кот Бемоль знакомит с приложением по шагам. Его можно закрыть в любой
 * момент, а потом позвать снова из настроек. Кота можно трогать: он реагирует.
 */
@Composable
fun CatGuide(app: MetroApp, onClose: () -> Unit) {
    val c = Metro.colors
    val name = app.store.userName.trim()
    val steps = remember(name, com.metroplayer.isRu()) {
        listOf(
            GuideStep(
                if (name.isNotEmpty()) tr("Привет, %s!", name) else tr("Привет!"),
                tr("Я Бемоль, ваш кот-проводник по плееру. Покажу, что здесь есть, меньше чем за минуту. Меня можно закрыть в любой момент."),
                CatMood.HAPPY
            ),
            GuideStep(
                tr("Главный экран"),
                tr("Плитки ведут к исполнителям, альбомам, плейлистам и избранному. Меню «···» внизу: поиск, перемешать всё, статистика и обновление библиотеки."),
                CatMood.NORMAL
            ),
            GuideStep(
                tr("Списки треков"),
                tr("Удерживайте трек, и откроется меню: играть следующим, в конец очереди, в плейлист, к исполнителю или к альбому."),
                CatMood.SMUG
            ),
            GuideStep(
                tr("Сейчас играет"),
                tr("Листайте экран влево: очередь, история и текст песни. В меню «···»: скорость, таймер сна, видео-отрывок и избранное."),
                CatMood.SURPRISED
            ),
            GuideStep(
                tr("Тексты песен"),
                tr("Тексты ищутся сами. Нажмите на строку, чтобы перемотать к ней. Если текста нет, нажмите «другое название песни?» и введите своё."),
                CatMood.HAPPY
            ),
            GuideStep(
                tr("Музыка на телевизоре"),
                tr("В меню «···» выберите «воспроизвести на ТВ…». Работают Google Cast и DLNA, телефон и телевизор должны быть в одной сети Wi-Fi."),
                CatMood.SURPRISED
            ),
            GuideStep(
                tr("Настройки"),
                tr("Там эквалайзер, стиль и цвет, статистика, приветствие и многое другое. Всё, что мозолит глаза, можно выключить."),
                CatMood.WINK
            ),
            GuideStep(
                tr("Это всё!"),
                tr("Если что-то забудете, позовите меня в настройках: «гид по плееру с котом». Приятного прослушивания!"),
                CatMood.LOVE
            )
        )
    }
    val last = steps.size - 1
    var page by remember { mutableIntStateOf(0) }
    var woke by remember { mutableStateOf(false) }
    var reaction by remember { mutableStateOf<CatMood?>(null) }
    var pokes by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { delay(900); woke = true }
    LaunchedEffect(pokes) { if (pokes > 0) { delay(1500); reaction = null } }
    LaunchedEffect(page) { reaction = null }

    val mood = reaction ?: if (!woke && page == 0) CatMood.SLEEPY else steps[page].mood
    var shown by remember { mutableStateOf(0f) }
    LaunchedEffect(page) {
        shown = 0f
        animate(0f, 1f, animationSpec = tween(700)) { v, _ -> shown = v }
    }

    BackHandler { if (page > 0) page-- else onClose() }

    val reactions = remember { listOf(CatMood.SURPRISED, CatMood.HAPPY, CatMood.LOVE, CatMood.WINK, CatMood.SMUG) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.97f))
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 24.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .size(124.dp)
                        .background(c.accent)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            pokes++
                            reaction = reactions[pokes % reactions.size]
                        }
                ) {
                    CatFace(mood, Modifier.fillMaxSize().padding(6.dp))
                }
                Column(Modifier.weight(1f).padding(start = 16.dp, top = 6.dp)) {
                    MText(tr("ВАШ ГИД ПО ПЛЕЕРУ"), 12, Modifier, FontWeight.SemiBold, c.subtle, spacing = 2f)
                    MText(tr("Бемоль"), 40, Modifier.padding(top = 2.dp), color = Color.White, lh = 1.1f)
                    if (page < last) {
                        MText(
                            tr("пропустить"), 16,
                            Modifier.metroPress(onClick = onClose).padding(top = 10.dp, bottom = 6.dp),
                            color = c.subtle
                        )
                    }
                }
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
            ) {
                MText(
                    "${page + 1} / ${steps.size}", 12, Modifier.padding(top = 30.dp),
                    FontWeight.SemiBold, c.subtle, spacing = 2f
                )
                MText(steps[page].title, 36, Modifier.padding(top = 4.dp), color = Color.White, lh = 1.1f)
                MText(
                    steps[page].body, 19, Modifier.padding(top = 14.dp),
                    color = Color(0xFFDDDDDD), lh = 1.35f, progress = shown
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    if (page > 0) {
                        MText(
                            tr("назад"), 18,
                            Modifier.metroPress(onClick = { page-- }).padding(vertical = 10.dp, horizontal = 4.dp),
                            color = c.subtle
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (i in steps.indices) {
                        Box(
                            Modifier
                                .size(if (i == page) 10.dp else 7.dp)
                                .background(if (i == page) c.accent else c.inactive)
                        )
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    MText(
                        if (page == last) tr("готово") else tr("далее"), 20,
                        Modifier
                            .metroPress(onClick = { if (page == last) onClose() else page++ })
                            .skinBorder(2.dp, Color.White)
                            .padding(horizontal = 28.dp, vertical = 12.dp),
                        color = Color.White
                    )
                }
            }
        }
    }
}

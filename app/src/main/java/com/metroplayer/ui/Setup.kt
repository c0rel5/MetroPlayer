package com.metroplayer.ui

import com.metroplayer.tr

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metroplayer.MetroApp
import com.metroplayer.SkinIcons

private const val SETUP_PAGES = 6

/**
 * Мастер первой настройки в духе установки Windows: крупные заголовки, по одной теме на странице,
 * кнопка «далее» внизу. Показывается один раз на свежей установке и не появляется при обновлении.
 */
@Composable
fun SetupWizard(app: MetroApp, granted: Boolean, requestPermission: () -> Unit) {
    val c = Metro.colors
    val store = app.store
    var page by rememberSaveable { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(320)) { if (forward) it / 3 else -it / 3 } + fadeIn(tween(320))) togetherWith
                        (slideOutHorizontally(tween(220)) { if (forward) -it / 3 else it / 3 } + fadeOut(tween(180)))
                },
                label = "setupPage"
            ) { p ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = if (p == 0) Arrangement.Center else Arrangement.Top
                ) {
                    when (p) {
                        0 -> WelcomePage()
                        1 -> NamePage(app)
                        2 -> LookPage(app)
                        3 -> HomePage(app)
                        4 -> PlayerPage(app)
                        else -> AccessPage(granted, requestPermission)
                    }
                }
            }
        }

        // нижняя панель: назад · точки · далее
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
                } else {
                    MText(
                        tr("пропустить"), 18,
                        Modifier.metroPress(onClick = { store.finishSetup(false) }).padding(vertical = 10.dp, horizontal = 4.dp),
                        color = c.subtle
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (i in 0 until SETUP_PAGES) {
                    Box(
                        Modifier
                            .size(if (i == page) 10.dp else 7.dp)
                            .background(if (i == page) c.accent else c.inactive)
                    )
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                MText(
                    when (page) {
                        0 -> tr("начать")
                        SETUP_PAGES - 1 -> tr("готово")
                        else -> tr("далее")
                    },
                    20,
                    Modifier
                        .metroPress(onClick = {
                            if (page >= SETUP_PAGES - 1) store.finishSetup(true) else page++
                        })
                        .skinBorder(2.dp, c.fg)
                        .padding(horizontal = 28.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun PageTitle(caption: String, title: String, hint: String? = null) {
    val c = Metro.colors
    MText(caption, 12, Modifier.padding(top = 28.dp), FontWeight.SemiBold, c.subtle, spacing = 2f)
    MText(title, 46, Modifier.padding(top = 4.dp), lh = 1.1f)
    if (hint != null) {
        MText(hint, 16, Modifier.padding(top = 8.dp, bottom = 16.dp), color = c.subtle)
    } else {
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun WelcomePage() {
    val c = Metro.colors
    NoteGif(96.dp)
    MText(tr("добро пожаловать"), 46, Modifier.padding(top = 16.dp), lh = 1.1f)
    MText("Metro Player", 22, Modifier.padding(top = 6.dp), FontWeight.SemiBold, c.accent)
    MText(
        tr("Давайте быстро настроим плеер под вас. Это займёт меньше минуты, ") +
            tr("а всё выбранное можно будет изменить позже в настройках."),
        18, Modifier.padding(top = 16.dp), color = c.subtle
    )
}

@Composable
private fun NamePage(app: MetroApp) {
    val c = Metro.colors
    val store = app.store
    var name by rememberSaveable { androidx.compose.runtime.mutableStateOf(store.userName) }
    PageTitle(
        tr("ШАГ 1 ИЗ 5"), tr("как вас зовут?"),
        tr("Плеер будет здороваться с вами на главном экране: «добрый вечер, имя». Можно оставить пустым.")
    )
    androidx.compose.foundation.text.BasicTextField(
        value = name,
        onValueChange = {
            name = it.take(24)
            store.chooseUserName(name)
        },
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = c.fg,
            fontSize = 26.sp,
            fontFamily = MetroFont,
            fontWeight = FontWeight.Light
        ),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(c.accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done
        ),
        modifier = Modifier.fillMaxWidth().skinBorder(2.dp, c.inactive).padding(14.dp),
        decorationBox = { inner ->
            Box {
                if (name.isEmpty()) MText(tr("ваше имя"), 26, color = c.inactive)
                inner()
            }
        }
    )
    Spacer(Modifier.height(20.dp))
    SettingToggle(
        tr("показывать приветствие"), tr("Его можно отключить в любой момент в настройках."),
        store.greetingOn
    ) { store.chooseGreetingOn(!store.greetingOn) }
}

@Composable
private fun LookPage(app: MetroApp) {
    val c = Metro.colors
    val store = app.store
    PageTitle(tr("ШАГ 2 ИЗ 5"), tr("внешний вид"), tr("Стиль, тема и цвет акцента."))
    OptionGroup(
        tr("стиль"),
        listOf("Metro" to 0, "Windows 7" to 1, "Aero" to 2, "Material You" to 3),
        store.skin,
        Modifier.padding(bottom = 20.dp)
    ) { id ->
        store.chooseSkin(id)
        SkinIcons.apply(app, id)
    }
    OptionGroup(
        tr("тема"),
        listOf(tr("тёмная") to 1, tr("светлая") to 2, tr("как в системе") to 0),
        store.themeMode,
        Modifier.padding(bottom = 20.dp)
    ) { store.setThemeMode(it) }

    MText(tr("цвет акцента"), 14, color = c.subtle)
    Column(Modifier.padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AccentPalette.chunked(6).forEach { rowColors ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rowColors.forEach { argb ->
                    val on = store.accent == argb
                    Box(
                        Modifier
                            .size(44.dp)
                            .metroPress(pressScale = 0.9f) { store.setAccent(argb) }
                            .background(Color(argb))
                            .then(if (on) Modifier.border(3.dp, c.fg) else Modifier)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePage(app: MetroApp) {
    val store = app.store
    PageTitle(tr("ШАГ 3 ИЗ 5"), tr("главный экран"), tr("Какие плитки показывать. Скрытые останутся в меню «···»."))
    SettingToggle(
        tr("значки на плитках"), tr("Рисунок рядом с числом на плитках."),
        store.tileIcons
    ) { store.chooseTileIcons(!store.tileIcons) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        tr("плитка daily mix"), tr("Ежедневная подборка из вашей истории."),
        store.showMixTile
    ) { store.chooseShowMixTile(!store.showMixTile) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        tr("плитка статистики"), tr("Время и количество прослушиваний."),
        store.showStatsTile
    ) { store.chooseShowStatsTile(!store.showStatsTile) }
}

@Composable
private fun PlayerPage(app: MetroApp) {
    val store = app.store
    PageTitle(tr("ШАГ 4 ИЗ 5"), tr("плеер"), tr("Что включить при воспроизведении."))
    SettingToggle(
        tr("кнопки под обложкой"), tr("Перемешать, повтор и избранное на экране «сейчас играет»."),
        store.quickBar
    ) { store.chooseQuickBar(!store.quickBar) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        tr("искать тексты автоматически"), tr("Нужен интернет. Тексты сохраняются на телефоне."),
        store.autoLyrics
    ) { store.chooseAutoLyrics(!store.autoLyrics) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        tr("эквалайзер"), tr("Пять полос и готовые пресеты. Настроить можно в настройках."),
        store.eqOn
    ) { store.chooseEqOn(!store.eqOn) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        tr("вести статистику прослушиваний"), tr("Нужна для статистики и Daily Mix. Данные остаются на телефоне."),
        store.statsOn
    ) { store.chooseStatsOn(!store.statsOn) }
    Spacer(Modifier.height(16.dp))
    OptionGroup(
        tr("анимация текста"),
        listOf(tr("новая — строки плывут, слова загораются") to 0, tr("старая — строки сменяются слайдом") to 1),
        store.lyricsAnim,
        Modifier.padding(bottom = 12.dp)
    ) { store.chooseLyricsAnim(it) }
}

@Composable
private fun AccessPage(granted: Boolean, requestPermission: () -> Unit) {
    val c = Metro.colors
    PageTitle(tr("ШАГ 5 ИЗ 5"), tr("доступ к музыке"), tr("Чтобы плеер увидел ваши треки, ему нужно разрешение на чтение аудиофайлов."))
    if (granted) {
        MText(tr("доступ разрешён"), 22, Modifier.padding(top = 8.dp), FontWeight.SemiBold, c.accent)
        MText(tr("Всё готово. Нажмите «готово», и плеер найдёт вашу музыку."), 16, Modifier.padding(top = 8.dp), color = c.subtle)
    } else {
        MText(
            tr("разрешить доступ"), 20,
            Modifier
                .padding(top = 8.dp)
                .metroPress(onClick = requestPermission)
                .skinBorder(2.dp, c.fg)
                .padding(horizontal = 28.dp, vertical = 12.dp)
        )
        MText(
            tr("Если окно не появилось, разрешение можно включить в настройках приложения Android. ") +
                tr("Музыка останется только на вашем телефоне."),
            14, Modifier.padding(top = 16.dp), color = c.subtle
        )
    }
}

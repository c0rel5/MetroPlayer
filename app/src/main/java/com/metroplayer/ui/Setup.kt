package com.metroplayer.ui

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
                        "назад", 18,
                        Modifier.metroPress(onClick = { page-- }).padding(vertical = 10.dp, horizontal = 4.dp),
                        color = c.subtle
                    )
                } else {
                    MText(
                        "пропустить", 18,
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
                        0 -> "начать"
                        SETUP_PAGES - 1 -> "готово"
                        else -> "далее"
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
    MText("добро пожаловать", 46, Modifier.padding(top = 16.dp), lh = 1.1f)
    MText("Metro Player", 22, Modifier.padding(top = 6.dp), FontWeight.SemiBold, c.accent)
    MText(
        "Давайте быстро настроим плеер под вас. Это займёт меньше минуты, " +
            "а всё выбранное можно будет изменить позже в настройках.",
        18, Modifier.padding(top = 16.dp), color = c.subtle
    )
}

@Composable
private fun NamePage(app: MetroApp) {
    val c = Metro.colors
    val store = app.store
    var name by rememberSaveable { androidx.compose.runtime.mutableStateOf(store.userName) }
    PageTitle(
        "ШАГ 1 ИЗ 5", "как вас зовут?",
        "Плеер будет здороваться с вами на главном экране: «добрый вечер, имя». Можно оставить пустым."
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
                if (name.isEmpty()) MText("ваше имя", 26, color = c.inactive)
                inner()
            }
        }
    )
    Spacer(Modifier.height(20.dp))
    SettingToggle(
        "показывать приветствие", "Его можно отключить в любой момент в настройках.",
        store.greetingOn
    ) { store.chooseGreetingOn(!store.greetingOn) }
}

@Composable
private fun LookPage(app: MetroApp) {
    val c = Metro.colors
    val store = app.store
    PageTitle("ШАГ 2 ИЗ 5", "внешний вид", "Стиль, тема и цвет акцента.")
    OptionGroup(
        "стиль",
        listOf("Metro" to 0, "Windows 7" to 1, "Aero" to 2, "Material You" to 3),
        store.skin,
        Modifier.padding(bottom = 20.dp)
    ) { id ->
        store.chooseSkin(id)
        SkinIcons.apply(app, id)
    }
    OptionGroup(
        "тема",
        listOf("тёмная" to 1, "светлая" to 2, "как в системе" to 0),
        store.themeMode,
        Modifier.padding(bottom = 20.dp)
    ) { store.setThemeMode(it) }

    MText("цвет акцента", 14, color = c.subtle)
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
    PageTitle("ШАГ 3 ИЗ 5", "главный экран", "Какие плитки показывать. Скрытые останутся в меню «···».")
    SettingToggle(
        "значки на плитках", "Рисунок рядом с числом на плитках.",
        store.tileIcons
    ) { store.chooseTileIcons(!store.tileIcons) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        "плитка daily mix", "Ежедневная подборка из вашей истории.",
        store.showMixTile
    ) { store.chooseShowMixTile(!store.showMixTile) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        "плитка статистики", "Время и количество прослушиваний.",
        store.showStatsTile
    ) { store.chooseShowStatsTile(!store.showStatsTile) }
}

@Composable
private fun PlayerPage(app: MetroApp) {
    val store = app.store
    PageTitle("ШАГ 4 ИЗ 5", "плеер", "Что включить при воспроизведении.")
    SettingToggle(
        "кнопки под обложкой", "Перемешать, повтор и избранное на экране «сейчас играет».",
        store.quickBar
    ) { store.chooseQuickBar(!store.quickBar) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        "искать тексты автоматически", "Нужен интернет. Тексты сохраняются на телефоне.",
        store.autoLyrics
    ) { store.chooseAutoLyrics(!store.autoLyrics) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        "эквалайзер", "Пять полос и готовые пресеты. Настроить можно в настройках.",
        store.eqOn
    ) { store.chooseEqOn(!store.eqOn) }
    Spacer(Modifier.height(8.dp))
    SettingToggle(
        "вести статистику прослушиваний", "Нужна для статистики и Daily Mix. Данные остаются на телефоне.",
        store.statsOn
    ) { store.chooseStatsOn(!store.statsOn) }
    Spacer(Modifier.height(16.dp))
    OptionGroup(
        "анимация текста",
        listOf("новая — строки плывут, слова загораются" to 0, "старая — строки сменяются слайдом" to 1),
        store.lyricsAnim,
        Modifier.padding(bottom = 12.dp)
    ) { store.chooseLyricsAnim(it) }
}

@Composable
private fun AccessPage(granted: Boolean, requestPermission: () -> Unit) {
    val c = Metro.colors
    PageTitle("ШАГ 5 ИЗ 5", "доступ к музыке", "Чтобы плеер увидел ваши треки, ему нужно разрешение на чтение аудиофайлов.")
    if (granted) {
        MText("доступ разрешён", 22, Modifier.padding(top = 8.dp), FontWeight.SemiBold, c.accent)
        MText("Всё готово. Нажмите «готово», и плеер найдёт вашу музыку.", 16, Modifier.padding(top = 8.dp), color = c.subtle)
    } else {
        MText(
            "разрешить доступ", 20,
            Modifier
                .padding(top = 8.dp)
                .metroPress(onClick = requestPermission)
                .skinBorder(2.dp, c.fg)
                .padding(horizontal = 28.dp, vertical = 12.dp)
        )
        MText(
            "Если окно не появилось, разрешение можно включить в настройках приложения Android. " +
                "Музыка останется только на вашем телефоне.",
            14, Modifier.padding(top = 16.dp), color = c.subtle
        )
    }
}

package com.metroplayer.data

import com.metroplayer.tr

/** Готовые пресеты эквалайзера. Усиление в дБ для пяти полос (60 Гц · 230 Гц · 910 Гц · 3,6 кГц · 14 кГц). */
object EqPresets {
    class Preset(val id: String, val name: String, val gains: List<Float>)

    const val MAX_DB = 12f

    val labels = listOf(tr("60 Гц"), tr("230 Гц"), tr("910 Гц"), tr("3,6 кГц"), tr("14 кГц"))

    val all = listOf(
        Preset("flat", tr("Нормальный"), listOf(0f, 0f, 0f, 0f, 0f)),
        Preset("bass", tr("Бас"), listOf(6f, 4f, 1f, 0f, 0f)),
        Preset("treble", tr("Высокие"), listOf(0f, 0f, 0f, 3f, 6f)),
        Preset("vshape", tr("V-образный"), listOf(6f, 3f, -2f, 3f, 6f)),
        Preset("rock", tr("Рок"), listOf(4f, 2f, -2f, 2f, 4f)),
        Preset("pop", tr("Поп"), listOf(-1f, 2f, 4f, 2f, -1f)),
        Preset("hiphop", tr("Хип-хоп"), listOf(5f, 4f, 0f, 1f, 3f)),
        Preset("electronic", tr("Электроника"), listOf(4f, 3f, 0f, 2f, 4f)),
        Preset("jazz", tr("Джаз"), listOf(3f, 1f, -1f, 1f, 3f)),
        Preset("classical", tr("Классика"), listOf(3f, 2f, -1f, 2f, 3f)),
        Preset("acoustic", tr("Акустика"), listOf(4f, 3f, 1f, 2f, 3f)),
        Preset("vocal", tr("Вокал"), listOf(-2f, 0f, 3f, 3f, 1f))
    )

    fun byId(id: String): Preset? = all.firstOrNull { it.id == id }
}

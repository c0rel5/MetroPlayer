package com.metroplayer

import java.util.Locale

/** Язык интерфейса берётся из языка устройства: русский — русский, любой другой — английский. Выбрать вручную нельзя. */
fun isRu(): Boolean = Locale.getDefault().language == "ru"

/** Русский текст — ключ; на устройствах не с русским языком подставляется английский. «%s» заменяются аргументами по порядку. */
fun tr(ru: String, vararg args: Any?): String {
    var s = if (isRu()) ru else (EN_STRINGS[ru] ?: ru)
    if (args.isEmpty()) return s
    val sb = StringBuilder()
    var i = 0
    var a = 0
    while (i < s.length) {
        if (s.startsWith("%s", i) && a < args.size) {
            sb.append(args[a++]); i += 2
        } else {
            sb.append(s[i]); i++
        }
    }
    return sb.toString()
}

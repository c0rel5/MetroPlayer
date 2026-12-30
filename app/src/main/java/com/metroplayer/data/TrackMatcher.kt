package com.metroplayer.data

import kotlin.math.abs

/** Что запоминаем о треке в резервной копии: ID из MediaStore на другом телефоне будут другими. */
data class TrackKey(val title: String, val artist: String, val album: String, val durationMs: Long)

/** Находит в библиотеке трек, который соответствует записи из резервной копии. */
class TrackMatcher(tracks: List<Track>) {
    private val byId = tracks.associateBy { it.id }
    private val byName = tracks.groupBy { name(it.title, it.artist) }

    /** ID трека на этом устройстве или null, если такого трека здесь нет. */
    fun find(oldId: Long, key: TrackKey): Long? {
        val wanted = name(key.title, key.artist)
        // на том же телефоне ID не меняется: проверяем его первым
        val same = byId[oldId]
        if (same != null && name(same.title, same.artist) == wanted && close(same, key)) return oldId
        val candidates = byName[wanted].orEmpty().filter { close(it, key) }
        val album = clean(key.album)
        return (candidates.filter { clean(it.album) == album }.ifEmpty { candidates })
            .minByOrNull { abs(it.durationMs - key.durationMs) }?.id
    }

    private fun close(t: Track, key: TrackKey) = abs(t.durationMs - key.durationMs) <= 3000L

    private fun name(title: String, artist: String) = clean(title) + "\u0000" + clean(artist)

    // «неизвестный исполнитель» зависит от языка телефона, поэтому считаем его пустым
    private fun clean(s: String): String {
        val v = s.trim().lowercase()
        return if (v.startsWith("неизвестный ") || v.startsWith("unknown ")) "" else v
    }
}

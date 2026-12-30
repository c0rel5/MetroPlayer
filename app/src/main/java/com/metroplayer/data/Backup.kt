package com.metroplayer.data

import android.net.Uri
import com.metroplayer.MetroApp
import com.metroplayer.SkinIcons
import com.metroplayer.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Резервная копия в одном файле .json: избранное, плейлисты, история, статистика, настройки и тексты песен.
 * Сама музыка и своя гифка в копию не входят. Восстановление ничего не удаляет: данные объединяются.
 */
object Backup {
    private const val MARK = "MetroPlayer"
    private const val MAX_BYTES = 32 * 1024 * 1024

    class Result(val ok: Boolean, val message: String)

    private class Data(
        val settings: JSONObject,
        val tracks: Map<Long, TrackKey>,
        val favorites: List<Long>,
        val history: List<Long>,
        val playlists: List<Playlist>,
        val plays: List<Play>,
        val listens: List<Listen>,
        val lyrics: Map<Long, String>,
        val offsets: Map<Long, Long>
    )

    suspend fun save(app: MetroApp, uri: Uri): Result {
        if (!app.repo.loaded) return Result(false, tr("библиотека ещё загружается, попробуйте чуть позже"))
        return try {
            val store = app.store
            val lyrics = app.lyrics.exportTexts()
            val offsets = app.lyrics.exportOffsets()
            val used = LinkedHashSet<Long>()
            used.addAll(store.favorites)
            used.addAll(store.history)
            store.playlists.forEach { used.addAll(it.trackIds) }
            app.playLog.plays.forEach { used.add(it.id) }
            used.addAll(lyrics.keys)
            used.addAll(offsets.keys)

            val tracks = JSONObject()
            used.forEach { id ->
                app.repo.find(id)?.let { t ->
                    tracks.put(
                        id.toString(),
                        JSONObject().put("t", t.title).put("a", t.artist).put("al", t.album).put("d", t.durationMs)
                    )
                }
            }
            val playlists = JSONArray()
            store.playlists.forEach { p ->
                playlists.put(JSONObject().put("id", p.id).put("n", p.name).put("t", JSONArray(p.trackIds)))
            }
            val plays = JSONArray()
            app.playLog.plays.forEach { plays.put(JSONArray().put(it.time).put(it.id)) }
            val listens = JSONArray()
            app.playLog.listens.forEach { listens.put(JSONArray().put(it.time).put(it.ms)) }
            val texts = JSONObject()
            lyrics.forEach { (id, text) -> texts.put(id.toString(), text) }
            val shifts = JSONObject()
            offsets.forEach { (id, ms) -> shifts.put(id.toString(), ms) }

            val json = JSONObject()
                .put("app", MARK)
                .put("format", 1)
                .put("settings", store.exportSettings())
                .put("tracks", tracks)
                .put("favorites", JSONArray(store.favorites.toList()))
                .put("history", JSONArray(store.history))
                .put("playlists", playlists)
                .put("plays", plays)
                .put("listens", listens)
                .put("lyrics", texts)
                .put("offsets", shifts)
                .toString()

            withContext(Dispatchers.IO) {
                app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
            Result(true, tr("копия сохранена"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result(false, tr("не удалось сохранить копию"))
        }
    }

    suspend fun restore(app: MetroApp, uri: Uri): Result {
        if (!app.repo.loaded) return Result(false, tr("библиотека ещё загружается, попробуйте чуть позже"))
        // сначала читаем файл целиком: если он повреждён, на телефоне ничего не изменится
        val data = withContext(Dispatchers.IO) { read(app, uri) }
            ?: return Result(false, tr("это не похоже на копию Metro Player"))

        val matcher = TrackMatcher(app.repo.tracks)
        val ids = HashMap<Long, Long>()
        data.tracks.forEach { (old, key) -> matcher.find(old, key)?.let { ids[old] = it } }
        val missing = data.tracks.size - ids.size

        app.store.importSettings(data.settings)
        SkinIcons.apply(app, app.store.skin)
        app.store.mergeLibrary(
            data.favorites.mapNotNull { ids[it] },
            data.history.mapNotNull { ids[it] },
            data.playlists.map { p -> Playlist(p.id, p.name, p.trackIds.mapNotNull { ids[it] }) }
        )
        // прослушивания ненайденных треков сохраняем под отрицательным ID, чтобы итоги не уменьшились
        app.playLog.merge(
            data.plays.map { Play(it.time, ids[it.id] ?: -kotlin.math.abs(it.id)) },
            data.listens
        )
        app.lyrics.importAll(
            data.lyrics.mapNotNull { (old, text) -> ids[old]?.let { it to text } }.toMap(),
            data.offsets.mapNotNull { (old, ms) -> ids[old]?.let { it to ms } }.toMap()
        )
        return Result(
            true,
            if (missing > 0) tr("восстановлено. Не найдено треков на этом телефоне: %s", missing) else tr("всё восстановлено")
        )
    }

    private fun read(app: MetroApp, uri: Uri): Data? = try {
        val bytes = app.contentResolver.openInputStream(uri)!!.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(out.size() + n <= MAX_BYTES)
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        require(o.getString("app") == MARK && o.getInt("format") == 1)

        fun longs(a: JSONArray) = (0 until a.length()).map { a.getLong(it) }
        fun pairs(a: JSONArray) = (0 until a.length()).map { a.getJSONArray(it).let { x -> x.getLong(0) to x.getLong(1) } }
        fun keys(x: JSONObject) = x.keys().asSequence().toList()

        val tracks = o.getJSONObject("tracks")
        val playlists = o.getJSONArray("playlists")
        val lyrics = o.getJSONObject("lyrics")
        val offsets = o.getJSONObject("offsets")
        Data(
            settings = o.getJSONObject("settings"),
            tracks = keys(tracks).associate { k ->
                val t = tracks.getJSONObject(k)
                k.toLong() to TrackKey(t.getString("t"), t.getString("a"), t.getString("al"), t.getLong("d"))
            },
            favorites = longs(o.getJSONArray("favorites")),
            history = longs(o.getJSONArray("history")),
            playlists = (0 until playlists.length()).map { i ->
                val p = playlists.getJSONObject(i)
                Playlist(p.getLong("id"), p.getString("n"), longs(p.getJSONArray("t")))
            },
            plays = pairs(o.getJSONArray("plays")).map { Play(it.first, it.second) },
            listens = pairs(o.getJSONArray("listens")).map { Listen(it.first, it.second) },
            lyrics = keys(lyrics).associate { it.toLong() to lyrics.getString(it) },
            offsets = keys(offsets).associate { it.toLong() to offsets.getLong(it) }
        )
    } catch (e: Exception) {
        null
    }
}

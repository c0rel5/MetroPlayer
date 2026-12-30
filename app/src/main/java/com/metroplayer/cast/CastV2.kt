package com.metroplayer.cast

import com.metroplayer.tr

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Минимальный клиент протокола Google Cast (CASTV2): TLS на порт 8009, сообщения CastMessage (protobuf) с длиной
 * в 4 байта. Запускает на устройстве стандартный приёмник Google (Default Media Receiver) и даёт ему адрес
 * музыки с телефона. Без библиотек Google и без Play Services.
 *
 * TLS без проверки сертификата: устройство Cast показывает самоподписанный сертификат, а мы говорим только
 * с адресом из локальной сети, который сами нашли через mDNS.
 */
class CastV2(
    private val host: String,
    private val port: Int,
    private val onEvent: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onClosed: () -> Unit
) {

    private companion object {
        const val NS_CONNECTION = "urn:x-cast:com.google.cast.tp.connection"
        const val NS_HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"
        const val NS_RECEIVER = "urn:x-cast:com.google.cast.receiver"
        const val NS_MEDIA = "urn:x-cast:com.google.cast.media"
        const val APP_DEFAULT_MEDIA = "CC1AD845"
        const val SENDER = "sender-0"
    }

    private class Msg(val src: String, val dst: String, val ns: String, val payload: String)

    private var sock: SSLSocket? = null
    private var out: OutputStream? = null
    private val writeLock = Any()
    private var reqId = 1

    @Volatile private var closed = false
    @Volatile private var sessionId: String? = null
    @Volatile private var transportId: String? = null
    @Volatile private var mediaSessionId: Int? = null
    @Volatile private var loadError: String? = null
    @Volatile private var loading = false

    /** Последнее известное состояние воспроизведения на устройстве: нужно, чтобы выровнять телефон и телевизор. */
    /** Громкость телевизора 0..1 (−1, пока неизвестна). */
    @Volatile var volume = -1f

    @Volatile var remoteState: String = ""
    @Volatile private var remotePosMs = 0L
    @Volatile var remoteAt = 0L
    @Volatile private var remoteRate = 1.0

    /** Позиция на телевизоре сейчас, если он играет (по последнему отчёту плюс прошедшее время), иначе null. */
    fun remotePlayingPosMs(): Long? {
        if (remoteState != "PLAYING") return null
        return remotePosMs + ((SystemClock.elapsedRealtime() - remoteAt) * remoteRate).toLong()
    }

    /** Просит устройство прислать свежий статус (с позицией). */
    fun requestStatus() {
        val id = mediaSessionId ?: return
        send(transportId ?: return, NS_MEDIA, JSONObject().put("type", "GET_STATUS").put("mediaSessionId", id).put("requestId", next()).toString())
    }

    val isOpen get() = !closed && sock != null

    fun open() {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ctx = SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
        val raw = java.net.Socket()
        raw.connect(InetSocketAddress(host, port), 4000)
        val s = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
        s.soTimeout = 0
        s.startHandshake()
        sock = s
        out = s.outputStream
        send("receiver-0", NS_CONNECTION, """{"type":"CONNECT"}""")
        // сразу узнаём текущую громкость телевизора
        send("receiver-0", NS_RECEIVER, JSONObject().put("type", "GET_STATUS").put("requestId", next()).toString())
        Thread { readLoop(DataInputStream(s.inputStream)) }.apply { isDaemon = true; name = "cast-v2-read" }.start()
        Thread {
            while (!closed) {
                try { send("receiver-0", NS_HEARTBEAT, """{"type":"PING"}""") } catch (e: Exception) { break }
                SystemClock.sleep(5000)
            }
        }.apply { isDaemon = true; name = "cast-v2-ping" }.start()
    }

    /** Запускает приёмник и ждёт, пока он ответит. */
    fun launch() {
        if (transportId != null) return
        send("receiver-0", NS_RECEIVER, JSONObject().put("type", "LAUNCH").put("appId", APP_DEFAULT_MEDIA).put("requestId", next()).toString())
        waitFor(10_000) { transportId != null } || error(tr("приёмник не запустился"))
        onEvent(tr("приёмник запущен"))
        send(transportId!!, NS_CONNECTION, """{"type":"CONNECT"}""")
    }

    fun load(url: String, mime: String, title: String, artist: String, album: String, art: String, posMs: Long, autoplay: Boolean, lyricsUrl: String? = null) {
        launch()
        mediaSessionId = null
        remoteState = ""
        loadError = null
        loading = true
        val meta = JSONObject()
            .put("metadataType", 3)
            .put("title", title).put("artist", artist).put("albumName", album)
            .put("images", JSONArray().put(JSONObject().put("url", art)))
        val media = JSONObject().put("contentId", url).put("streamType", "BUFFERED").put("contentType", mime).put("metadata", meta)
        if (lyricsUrl != null) {
            // Текст песни как дорожка субтитров WebVTT: приёмник показывает её на экране телевизора в такт музыке
            media.put("tracks", JSONArray().put(JSONObject()
                .put("trackId", 1).put("type", "TEXT").put("trackContentId", lyricsUrl)
                .put("trackContentType", "text/vtt").put("subtype", "SUBTITLES")
                .put("language", "und").put("name", "Lyrics")))
            media.put("textTrackStyle", JSONObject()
                .put("backgroundColor", "#00000099").put("foregroundColor", "#FFFFFFFF")
                .put("edgeType", "OUTLINE").put("edgeColor", "#000000FF")
                .put("fontScale", 1.6).put("fontStyle", "NORMAL").put("fontFamily", "SANS_SERIF")
                .put("windowType", "NONE"))
        }
        val msg = JSONObject()
            .put("type", "LOAD").put("requestId", next())
            .put("sessionId", sessionId ?: "")
            .put("media", media)
            .put("autoplay", autoplay)
            .put("currentTime", posMs / 1000.0)
        if (lyricsUrl != null) msg.put("activeTrackIds", JSONArray().put(1))
        send(transportId!!, NS_MEDIA, msg.toString())
        onEvent(tr("трек отправлен, жду ответ"))
        waitFor(12_000) { mediaSessionId != null || loadError != null }
        loading = false
        loadError?.let { error(it) }
        if (mediaSessionId == null) error(tr("устройство не ответило на загрузку"))
    }

    /** Громкость телевизора (0..1). */
    fun sendVolume(level: Float) {
        val v = level.coerceIn(0f, 1f)
        volume = v
        send("receiver-0", NS_RECEIVER, JSONObject().put("type", "SET_VOLUME")
            .put("volume", JSONObject().put("level", v.toDouble())).put("requestId", next()).toString())
    }

    fun play() = control("PLAY")
    fun pause() = control("PAUSE")

    fun seek(posMs: Long) {
        val id = mediaSessionId ?: return
        send(transportId ?: return, NS_MEDIA, JSONObject().put("type", "SEEK").put("mediaSessionId", id).put("currentTime", posMs / 1000.0).put("requestId", next()).toString())
    }

    private fun control(type: String) {
        val id = mediaSessionId ?: return
        send(transportId ?: return, NS_MEDIA, JSONObject().put("type", type).put("mediaSessionId", id).put("requestId", next()).toString())
    }

    /** Останавливает приёмник на устройстве и закрывает соединение. */
    fun stop() {
        runCatching {
            val tr = transportId
            val ms = mediaSessionId
            if (tr != null && ms != null) send(tr, NS_MEDIA, JSONObject().put("type", "STOP").put("mediaSessionId", ms).put("requestId", next()).toString())
            sessionId?.let { send("receiver-0", NS_RECEIVER, JSONObject().put("type", "STOP").put("sessionId", it).put("requestId", next()).toString()) }
            // даём команде дойти до телевизора, прежде чем закрывать соединение
            SystemClock.sleep(300)
        }
        close()
    }

    fun close() {
        closed = true
        runCatching { sock?.close() }
    }

    // ---------------------------------------------------------------- приём

    private fun readLoop(input: DataInputStream) {
        try {
            while (!closed) {
                val len = input.readInt()
                if (len <= 0 || len > 1_000_000) break
                val buf = ByteArray(len)
                input.readFully(buf)
                handle(decode(buf) ?: continue)
            }
        } catch (e: Exception) {
            // соединение закрыто
        } finally {
            val wasOpen = !closed
            closed = true
            runCatching { sock?.close() }
            if (wasOpen) onClosed()
        }
    }

    private fun handle(m: Msg) {
        val j = runCatching { JSONObject(m.payload) }.getOrNull() ?: return
        when (m.ns) {
            NS_HEARTBEAT -> if (j.optString("type") == "PING") runCatching { send(m.src, NS_HEARTBEAT, """{"type":"PONG"}""") }
            NS_CONNECTION -> if (j.optString("type") == "CLOSE") { closed = true; runCatching { sock?.close() } }
            NS_RECEIVER -> if (j.optString("type") == "RECEIVER_STATUS") {
                j.optJSONObject("status")?.optJSONObject("volume")?.let { v ->
                    if (v.has("level")) volume = v.getDouble("level").toFloat()
                }
                val apps = j.optJSONObject("status")?.optJSONArray("applications")
                if (apps != null) {
                    for (i in 0 until apps.length()) {
                        val a = apps.getJSONObject(i)
                        if (a.optString("appId") == APP_DEFAULT_MEDIA) {
                            sessionId = a.optString("sessionId")
                            transportId = a.optString("transportId")
                        }
                    }
                }
            }
            NS_MEDIA -> when (j.optString("type")) {
                "MEDIA_STATUS" -> j.optJSONArray("status")?.optJSONObject(0)?.let {
                    if (it.has("mediaSessionId")) mediaSessionId = it.getInt("mediaSessionId")
                    val ps = it.optString("playerState")
                    if (it.has("currentTime")) {
                        remotePosMs = (it.getDouble("currentTime") * 1000).toLong()
                        remoteRate = it.optDouble("playbackRate", 1.0)
                        remoteAt = SystemClock.elapsedRealtime()
                        remoteState = ps
                    } else if (ps.isNotEmpty()) {
                        remoteState = ps
                    }
                    val idle = it.optString("idleReason")
                    onEvent(tr("статус: %s%s", ps, if (idle.isNotEmpty()) " (${idle})" else ""))
                    if (idle == "ERROR") reportError(tr("устройство не смогло воспроизвести трек"))
                }
                "LOAD_FAILED", "INVALID_REQUEST", "LOAD_CANCELLED" -> reportError(tr("устройство отклонило трек (%s%s)", j.optString("type"), j.optString("reason").let { r -> if (r.isEmpty()) "" else ", ${r}" }))
            }
        }
    }

    /** Во время загрузки ошибка возвращается из load(), позже — через onError. */
    private fun reportError(msg: String) {
        if (loading) loadError = msg else onError(msg)
    }

    // ---------------------------------------------------------------- отправка

    private fun next() = synchronized(this) { reqId++ }

    private fun send(dst: String, ns: String, payload: String) {
        val body = encode(SENDER, dst, ns, payload)
        val frame = ByteArray(4 + body.size)
        frame[0] = (body.size ushr 24).toByte(); frame[1] = (body.size ushr 16).toByte()
        frame[2] = (body.size ushr 8).toByte(); frame[3] = body.size.toByte()
        System.arraycopy(body, 0, frame, 4, body.size)
        synchronized(writeLock) {
            val o = out ?: error(tr("нет соединения"))
            o.write(frame)
            o.flush()
        }
    }

    private fun waitFor(timeoutMs: Long, cond: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (cond()) return true
            if (closed) return false
            SystemClock.sleep(80)
        }
        return cond()
    }

    // ---------------------------------------------------------------- protobuf (CastMessage)

    private fun varint(o: ByteArrayOutputStream, value: Int) {
        var v = value
        while (v >= 0x80) { o.write((v and 0x7F) or 0x80); v = v ushr 7 }
        o.write(v)
    }

    private fun str(o: ByteArrayOutputStream, field: Int, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        varint(o, (field shl 3) or 2)
        varint(o, b.size)
        o.write(b)
    }

    private fun encode(src: String, dst: String, ns: String, payload: String): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(0x08); o.write(0x00)          // protocol_version = CASTV2_1_0
        str(o, 2, src); str(o, 3, dst); str(o, 4, ns)
        o.write(0x28); o.write(0x00)          // payload_type = STRING
        str(o, 6, payload)
        return o.toByteArray()
    }

    private fun decode(b: ByteArray): Msg? {
        var i = 0
        fun readVar(): Long {
            var r = 0L; var shift = 0
            while (i < b.size) {
                val x = b[i++].toInt()
                r = r or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
            }
            return r
        }
        var src = ""; var dst = ""; var ns = ""; var payload = ""
        while (i < b.size) {
            val tag = readVar().toInt()
            val field = tag ushr 3
            when (tag and 7) {
                0 -> readVar()
                2 -> {
                    val n = readVar().toInt()
                    if (n < 0 || i + n > b.size) return null
                    val s = String(b, i, n, Charsets.UTF_8)
                    i += n
                    when (field) { 2 -> src = s; 3 -> dst = s; 4 -> ns = s; 6 -> payload = s }
                }
                else -> return null
            }
        }
        return Msg(src, dst, ns, payload)
    }
}

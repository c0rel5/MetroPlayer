package com.metroplayer.cast

import com.metroplayer.tr

import android.content.ContentUris
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metroplayer.data.Track
import com.metroplayer.player.PlayerController
import com.metroplayer.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors
import kotlin.math.abs

/** Устройство в сети, умеющее проигрывать звук по DLNA/UPnP (телевизор, колонка, ресивер). */
data class CastDevice(
    val name: String,
    val location: String,
    val controlUrl: String,
    val serviceType: String,
    /** Для Google Cast: адрес и порт (обычно 8009). У DLNA-устройств port = 0. */
    val host: String = "",
    val port: Int = 0
) {
    val isCast get() = port > 0
}

/**
 * Воспроизведение на устройствах рядом по DLNA/UPnP.
 *
 * Как это работает: телефон находит устройства в Wi-Fi (SSDP), поднимает у себя маленький HTTP-сервер с музыкой,
 * а телевизору командой SetAVTransportURI говорит, откуда её забрать. Локальный плеер при этом продолжает
 * «играть» с нулевой громкостью — так очередь, тексты, уведомление и таймер сна работают как обычно, а
 * play/pause/перемотка/смена трека повторяются на телевизоре.
 */
class CastController(
    private val context: Context,
    private val player: PlayerController,
    private val lyrics: com.metroplayer.data.LyricsStore
) {

    var devices by mutableStateOf<List<CastDevice>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var active by mutableStateOf<CastDevice?>(null)
        private set
    /** Устройства, которые видны в сети, но не понимают DLNA (Google Cast, AirPlay): только для подсказки. */
    var others by mutableStateOf<List<String>>(emptyList())
        private set
    /** Итог последнего поиска, когда ничего не нашли: сколько ответов пришло из сети. */
    var note by mutableStateOf("")
        private set
    /** Что сейчас происходит с трансляцией (для диагностики): «приёмник запущен», «устройство скачивает трек»… */
    var status by mutableStateOf("")
        private set

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var scanJob: Job? = null
    private var cv2: CastV2? = null

    private val token = ByteArray(6).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- поиск

    fun startScan() {
        if (scanning) return
        scanJob = scope.launch {
            withContext(Dispatchers.Main) {
                scanning = true
                devices = listOfNotNull(active)
                others = emptyList()
                note = ""
            }
            discoverOthers()
            withContext(Dispatchers.Main) {
            }
            try {
                discover()
            } catch (e: Exception) {
                // нет сети или Wi-Fi выключен — просто останемся с пустым списком
            } finally {
                withContext(Dispatchers.Main) { scanning = false }
            }
        }
    }

    private suspend fun discover() {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val mlock = wifi.createMulticastLock("metro-cast").apply { setReferenceCounted(false); acquire() }
        val seenLocations = HashSet<String>()
        var heard = 0
        try {
            MulticastSocket().use { sock ->
                sock.soTimeout = 700
                sock.timeToLive = 4
                // Если включён и мобильный интернет, Android может отправить поиск мимо Wi-Fi — привязываем сокет к Wi-Fi
                wifiNetwork()?.let { runCatching { it.bindSocket(sock) } }
                val group = InetAddress.getByName("239.255.255.250")
                val targets = listOf(
                    "urn:schemas-upnp-org:service:AVTransport:1",
                    "urn:schemas-upnp-org:device:MediaRenderer:1",
                    "urn:schemas-upnp-org:service:RenderingControl:1",
                    "upnp:rootdevice"
                )
                fun sendAll() = targets.forEach { st ->
                    val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ${st}\r\n\r\n").toByteArray()
                    runCatching { sock.send(DatagramPacket(msg, msg.size, group, 1900)) }
                }
                sendAll()
                val end = SystemClock.elapsedRealtime() + 4500
                var resent = false
                val buf = ByteArray(2048)
                while (SystemClock.elapsedRealtime() < end) {
                    if (!resent && SystemClock.elapsedRealtime() > end - 3000) { sendAll(); resent = true }
                    val p = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(p)
                    } catch (e: java.net.SocketTimeoutException) {
                        continue
                    }
                    heard++
                    val text = String(p.data, 0, p.length)
                    val loc = text.lineSequence()
                        .firstOrNull { it.startsWith("location:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim() ?: continue
                    if (!seenLocations.add(loc)) continue
                    val dev = runCatching { describe(loc) }.getOrNull() ?: continue
                    withContext(Dispatchers.Main) {
                        if (devices.none { it.location == dev.location || (it.name == dev.name && it.controlUrl == dev.controlUrl) }) {
                            devices = devices + dev
                        }
                    }
                }
            }
        } finally {
            if (mlock.isHeld) mlock.release()
            val n = heard
            withContext(Dispatchers.Main) {
                if (devices.isEmpty()) note = if (n == 0) tr("из сети нет ответов") else tr("ответов: %s, но DLNA-приёмников нет", n)
            }
        }
    }

    private fun wifiNetwork() = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }.getOrNull()

    /** mDNS: находит телевизоры с Google Cast и AirPlay — их мы не поддерживаем, но можем честно сказать, что они есть. */
    private fun discoverOthers() {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val queue = ArrayDeque<NsdServiceInfo>()
        var resolving = false
        fun resolveNext() {
            if (resolving) return
            val si = queue.removeFirstOrNull() ?: return
            resolving = true
            runCatching {
                nsd.resolveService(si, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                        main.post { resolving = false; resolveNext() }
                    }
                    override fun onServiceResolved(r: NsdServiceInfo?) {
                        main.post {
                            resolving = false
                            val host = r?.host?.hostAddress
                            if (r != null && host != null) {
                                val fn = r.attributes?.get("fn")?.let { String(it, Charsets.UTF_8) }
                                val name = fn?.takeIf { it.isNotBlank() } ?: r.serviceName
                                val dev = CastDevice(name, "cast://${host}:${r.port}", "", "", host, r.port)
                                if (devices.none { it.location == dev.location }) devices = devices + dev
                            }
                            resolveNext()
                        }
                    }
                })
            }.onFailure { resolving = false }
        }
        val listeners = listOf("_googlecast._tcp" to true, "_airplay._tcp" to false).map { (type, isCast) ->
            val l = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                override fun onDiscoveryStarted(serviceType: String?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                    val si = serviceInfo ?: return
                    main.post {
                        if (isCast) {
                            queue.add(si)
                            resolveNext()
                        } else {
                            val n = "${si.serviceName} — AirPlay"
                            if (n !in others) others = others + n
                        }
                    }
                }
            }
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) }
            l
        }
        main.postDelayed({ listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } } }, 6000)
    }

    fun explain(msg: String) = main.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }

    /** Читает описание устройства и достаёт имя и адрес управления сервисом AVTransport. */
    private fun describe(location: String): CastDevice? {
        val xml = httpGet(location) ?: return null
        val avt = Regex("<service>(.*?)</service>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .map { it.groupValues[1] }
            .firstOrNull { it.contains("AVTransport", ignoreCase = true) } ?: return null
        val type = tag(avt, "serviceType") ?: return null
        val control = tag(avt, "controlURL") ?: return null
        val name = tag(xml, "friendlyName")?.let(::unescape) ?: tr("устройство")
        val base = tag(xml, "URLBase")?.let { runCatching { URL(it) }.getOrNull() } ?: URL(location)
        return CastDevice(name, location, URL(base, control).toString(), type)
    }

    private fun tag(xml: String, name: String): String? =
        Regex("<${name}>(.*?)</${name}>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(xml)?.groupValues?.get(1)?.trim()

    // ---------------------------------------------------------------- подключение

    fun connect(dev: CastDevice) {
        if (active == dev) return
        stopRemote(active)
        active = dev
        sentId = -1L
        status = tr("подключаюсь…")
        ensureServer()
        player.setVolume(0f)
    }

    /**
     * Кнопки громкости телефона управляют громкостью телевизора (Google Cast). Возвращает новую громкость в процентах
     * или null, если сейчас нечем управлять (нет трансляции или это DLNA-устройство) и кнопки должны работать как обычно.
     */
    fun adjustVolume(delta: Float): Int? {
        val dev = active ?: return null
        if (!dev.isCast) return null
        val c = cv2 ?: return null
        if (!c.isOpen) return null
        val cur = c.volume.takeIf { it >= 0f } ?: 0.5f
        val v = (cur + delta).coerceIn(0f, 1f)
        c.volume = v
        scope.launch { runCatching { c.sendVolume(v) } }
        return Math.round(v * 100f)
    }

    /** Остановить музыку на телевизоре при закрытии приложения: ждёт не дольше секунды. */
    fun shutdown() {
        val dev = active ?: return
        active = null
        sentId = -1L
        val t = Thread {
            runCatching {
                if (dev.isCast) cv2?.stop() else action(dev, "Stop", "<InstanceID>0</InstanceID>")
            }
        }
        t.isDaemon = true
        t.start()
        runCatching { t.join(1200) }
        cv2 = null
    }

    fun disconnect() {
        val dev = active ?: return
        active = null
        sentId = -1L
        status = ""
        player.setVolume(1f)
        stopRemote(dev)
    }

    private fun stopRemote(dev: CastDevice?) {
        dev ?: return
        scope.launch {
            lock.withLock {
                if (dev.isCast) {
                    runCatching { cv2?.stop() }
                    cv2 = null
                } else {
                    runCatching { action(dev, "Stop", "<InstanceID>0</InstanceID>") }
                }
            }
        }
    }

    // ---------------------------------------------------------------- синхронизация (вызывается каждые 500 мс)

    private var sentId = -1L
    private var sentPlaying = false
    private var lastPos = 0L
    private var lastTime = 0L
    // после перемотки телефона из-за подгонки под телевизор не считаем это ручной перемоткой
    private var suppressSeekUntil = 0L
    // после загрузки/перемотки/паузы данные о позиции на телевизоре устаревают: пару секунд им не верим
    private var driftHoldUntil = 0L
    private var lastStatusReq = 0L

    fun sync(st: PlayerState, posMs: Long) {
        val dev = active ?: return
        val t = st.current ?: return
        val now = SystemClock.elapsedRealtime()
        if (t.id != sentId) {
            sentId = t.id
            sentPlaying = st.isPlaying
            driftHoldUntil = now + 3000
            scope.launch { lock.withLock { load(dev, t, posMs, st.isPlaying) } }
        } else {
            if (st.isPlaying != sentPlaying) {
                sentPlaying = st.isPlaying
                val playing = st.isPlaying
                driftHoldUntil = now + 2500
                scope.launch {
                    lock.withLock {
                        runCatching {
                            if (dev.isCast) {
                                if (playing) cv2?.play() else cv2?.pause()
                            } else {
                                val a = if (playing) "Play" else "Pause"
                                action(dev, a, if (playing) "<InstanceID>0</InstanceID><Speed>1</Speed>" else "<InstanceID>0</InstanceID>")
                            }
                        }
                    }
                }
            }
            val expected = lastPos + if (st.isPlaying) ((now - lastTime) * st.speed).toLong() else 0L
            if (now >= suppressSeekUntil && abs(posMs - expected) > 1200L) {
                driftHoldUntil = now + 3000
                cv2?.remoteState = ""
                scope.launch { lock.withLock { runCatching { seek(dev, posMs) } } }
            }
            if (dev.isCast && st.isPlaying) followTv(posMs, now)
        }
        lastPos = posMs
        lastTime = now
    }

    /**
     * Телевизор начинает играть не сразу (загрузка трека, буфер), а телефон уже ушёл вперёд, поэтому звук на ТВ
     * отстаёт от того, что показывает плеер. Раз в пару секунд спрашиваем у ТВ настоящую позицию и, если разница
     * больше полутора секунд, подтягиваем позицию телефона к телевизору (телефон на время трансляции без звука,
     * поэтому перемотка не слышна, а трек на ТВ не прерывается).
     */
    private fun followTv(posMs: Long, now: Long) {
        val c = cv2 ?: return
        if (!c.isOpen || now < driftHoldUntil) return
        if (now - lastStatusReq > 2000L) {
            lastStatusReq = now
            scope.launch { runCatching { c.requestStatus() } }
        }
        val rp = c.remotePlayingPosMs() ?: return
        if (now - c.remoteAt > 4500L) return
        if (abs(rp - posMs) > 1500L) {
            suppressSeekUntil = now + 2500L
            driftHoldUntil = now + 2500L
            lastPos = rp
            lastTime = now
            main.post { player.seekTo(rp.coerceAtLeast(0L)) }
        }
    }

    private suspend fun load(dev: CastDevice, t: Track, posMs: Long, playing: Boolean) {
        val ip = localIp()
        val port = serverPort
        if (ip == null || port == 0) return fail(tr("нет подключения к Wi-Fi"))
        val base = "http://${ip}:${port}"
        val url = "${base}/t/${token}/${t.id}"
        val art = "${base}/a/${token}/${t.id}"
        val mime = mimeOf(t)
        if (dev.isCast) {
            val err = runCatching {
                var c = cv2
                if (c == null || !c.isOpen) {
                    c = CastV2(
                        dev.host, dev.port,
                        onEvent = { ev -> main.post { status = ev } },
                        onError = { msg -> fail("«${dev.name}»: ${msg}") },
                        onClosed = { main.post { if (active == dev) { explain(tr("«%s» отключилось", dev.name)); disconnect() } } }
                    )
                    c.open()
                    cv2 = c
                }
                // текст песни показываем на телевизоре субтитрами, если для трека есть текст с метками времени
                val raw = runCatching { lyrics.load(t.id) }.getOrNull()
                val withLyrics = raw != null && com.metroplayer.data.LrcParser.parse(raw).let { it.synced && it.lines.isNotEmpty() }
                val lurl = if (withLyrics) "${base}/l/${token}/${t.id}" else null
                try {
                    c.load(url, mime, t.title, t.artist, t.album, art, posMs, playing, lurl)
                } catch (e: Exception) {
                    // приёмник не принял дорожку с текстом: пробуем ещё раз без неё, чтобы музыка играла в любом случае
                    if (lurl == null || !c.isOpen) throw e
                    c.load(url, mime, t.title, t.artist, t.album, art, posMs, playing, null)
                }
            }.exceptionOrNull()
            if (err != null) fail(tr("не удалось запустить на «%s»: %s", dev.name, err.message ?: tr("ошибка")))
            return
        }
        val didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>${esc(t.title)}</dc:title>" +
            "<upnp:artist>${esc(t.artist)}</upnp:artist><upnp:album>${esc(t.album)}</upnp:album>" +
            "<upnp:albumArtURI>${art}</upnp:albumArtURI><upnp:class>object.item.audioItem.musicTrack</upnp:class>" +
            "<res protocolInfo=\"http-get:*:${mime}:*\">${url}</res></item></DIDL-Lite>"
        val ok = runCatching {
            action(
                dev, "SetAVTransportURI",
                "<InstanceID>0</InstanceID><CurrentURI>${esc(url)}</CurrentURI><CurrentURIMetaData>${esc(didl)}</CurrentURIMetaData>"
            )
            if (playing) action(dev, "Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")
            if (posMs > 1500L) {
                kotlinx.coroutines.delay(600)
                seek(dev, posMs)
            }
        }.isSuccess
        if (!ok) fail(tr("не удалось запустить на «%s»", dev.name))
    }

    private fun fail(msg: String) {
        main.post {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            // при ошибке возвращаем звук на телефон
            disconnect()
        }
    }

    private fun seek(dev: CastDevice, posMs: Long) {
        if (dev.isCast) { cv2?.seek(posMs); return }
        val s = posMs / 1000
        val target = "%02d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        action(dev, "Seek", "<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>${target}</Target>")
    }

    private fun mimeOf(t: Track): String = normMime(context.contentResolver.getType(t.uri))

    /** Приёмнику Google нужны «чистые» типы: audio/flac, а не audio/x-flac, audio/wav, а не audio/x-wav и т. п. */
    private fun normMime(raw: String?): String {
        val m = raw?.takeIf { it.startsWith("audio/") } ?: return "audio/mpeg"
        return when (m) {
            "audio/x-flac" -> "audio/flac"
            "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "audio/wav"
            "audio/x-m4a", "audio/m4a" -> "audio/mp4"
            "audio/mpeg3", "audio/x-mpeg-3", "audio/mp3" -> "audio/mpeg"
            "audio/x-ogg", "application/ogg" -> "audio/ogg"
            else -> m
        }
    }

    // ---------------------------------------------------------------- SOAP

    private fun action(dev: CastDevice, name: String, args: String): String {
        val body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>" +
            "<u:${name} xmlns:u=\"${dev.serviceType}\">${args}</u:${name}></s:Body></s:Envelope>"
        val c = URL(dev.controlUrl).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 3000
            c.readTimeout = 5000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            c.setRequestProperty("SOAPACTION", "\"${dev.serviceType}#${name}\"")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) error("SOAP ${name}: HTTP ${code}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    private fun httpGet(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 2500
            c.readTimeout = 2500
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else null
        } catch (e: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")

    // ---------------------------------------------------------------- HTTP-сервер с музыкой

    private var server: ServerSocket? = null
    private var serverPort = 0
    private val pool = Executors.newCachedThreadPool()

    private fun ensureServer() {
        if (server?.isClosed == false) return
        val s = ServerSocket(0)
        server = s
        serverPort = s.localPort
        Thread {
            while (!s.isClosed) {
                val sock = try { s.accept() } catch (e: Exception) { break }
                pool.execute { runCatching { serve(sock) } }
            }
        }.apply { isDaemon = true; name = "metro-cast-http" }.start()
    }

    private fun localIp(): String? {
        val all = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
            .filter { it.isUp && !it.isLoopback }
        val cand = all.flatMap { ni -> ni.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { ni.name to it } }
        return (cand.firstOrNull { it.first.startsWith("wlan") || it.first.startsWith("ap") || it.first.startsWith("eth") }
            ?: cand.firstOrNull())?.second?.hostAddress
    }

    private fun serve(sock: Socket) {
        sock.use {
        sock.soTimeout = 15000
        sock.tcpNoDelay = true
        runCatching { sock.sendBufferSize = 256 * 1024 }
        val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val out = sock.getOutputStream()
        val reqLine = input.readLine() ?: return
        val parts = reqLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0]
        var range: String? = null
        while (true) {
            val l = input.readLine() ?: break
            if (l.isEmpty()) break
            if (l.startsWith("range:", ignoreCase = true)) range = l.substringAfter(':').trim()
        }
        if (method == "OPTIONS") {
            out.write(("HTTP/1.1 204 No Content\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range, Content-Type\r\n" +
                "Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
            out.flush()
            return
        }
        val seg = parts[1].substringBefore('?').split('/').filter { it.isNotEmpty() }
        // /t/<токен>/<id> — звук, /a/<токен>/<id> — обложка. Чужие запросы без токена не обслуживаем.
        if (seg.size != 3 || seg[1] != token || (seg[0] != "t" && seg[0] != "a" && seg[0] != "l")) return reply(out, 404, "Not Found")
        val id = seg[2].toLongOrNull() ?: return reply(out, 404, "Not Found")
        if (seg[0] == "a") return serveArt(out, method, id)
        if (seg[0] == "l") return serveLyrics(out, method, id)

        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val afd = try { context.contentResolver.openAssetFileDescriptor(uri, "r") } catch (e: Exception) { null }
            ?: return reply(out, 404, "Not Found")
        afd.use {
            val total = afd.length.takeIf { it >= 0 } ?: return reply(out, 500, "Unknown length")
            var start = 0L
            var end = total - 1
            var partial = false
            range?.removePrefix("bytes=")?.let { r ->
                val a = r.substringBefore('-').toLongOrNull()
                val b = r.substringAfter('-', "").toLongOrNull()
                if (a != null) { start = a; if (b != null) end = minOf(b, total - 1); partial = true }
                else if (b != null) { start = maxOf(0, total - b); partial = true }
                else Unit
            }
            if (start >= total) return reply(out, 416, "Range Not Satisfiable")
            val mime = normMime(context.contentResolver.getType(uri))
            val len = end - start + 1
            if (method != "HEAD" && start == 0L) main.post { status = tr("устройство скачивает трек") }
            val h = StringBuilder()
            h.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            h.append("Content-Type: ${mime}\r\nContent-Length: ${len}\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Expose-Headers: Content-Range, Content-Length, Accept-Ranges\r\n")
            if (partial) h.append("Content-Range: bytes ${start}-${end}/${total}\r\n")
            h.append("transferMode.dlna.org: Streaming\r\n")
            h.append("contentFeatures.dlna.org: DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000\r\n")
            h.append("Connection: close\r\n\r\n")
            out.write(h.toString().toByteArray(Charsets.ISO_8859_1))
            if (method == "HEAD") { out.flush(); return }
            val ch = FileInputStream(afd.fileDescriptor).channel
            ch.position(afd.startOffset + start)
            val ins: InputStream = java.nio.channels.Channels.newInputStream(ch)
            val buf = ByteArray(64 * 1024)
            var left = len
            while (left > 0) {
                val n = ins.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                out.write(buf, 0, n)
                left -= n
            }
            out.flush()
        }
        }
    }

    /** Текст песни как WebVTT: каждая строка показывается от своей метки времени до следующей. */
    private fun serveLyrics(out: java.io.OutputStream, method: String, id: Long) {
        val raw = runCatching { kotlinx.coroutines.runBlocking { lyrics.load(id) } }.getOrNull()
            ?: return reply(out, 404, "Not Found")
        val parsed = com.metroplayer.data.LrcParser.parse(raw)
        if (!parsed.synced) return reply(out, 404, "Not Found")
        val offset = lyrics.offset(id)
        fun ts(ms: Long): String {
            val v = ms.coerceAtLeast(0L)
            return "%02d:%02d:%02d.%03d".format(v / 3_600_000, v / 60_000 % 60, v / 1000 % 60, v % 1000)
        }
        val sb = StringBuilder("WEBVTT\n\n")
        val lines = parsed.lines
        for (i in lines.indices) {
            val text = lines[i].text
            if (text.isBlank()) continue
            val start = lines[i].timeMs + offset
            val next = if (i + 1 < lines.size) lines[i + 1].timeMs + offset else start + 6000
            val end = minOf(next, start + 15_000L).coerceAtLeast(start + 500L)
            sb.append(ts(start)).append(" --> ").append(ts(end)).append('\n').append(text.trim()).append("\n\n")
        }
        val body = sb.toString().toByteArray(Charsets.UTF_8)
        val h = "HTTP/1.1 200 OK\r\nContent-Type: text/vtt; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
            "Access-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n"
        out.write(h.toByteArray(Charsets.ISO_8859_1))
        if (method != "HEAD") out.write(body)
        out.flush()
    }

    private fun serveArt(out: java.io.OutputStream, method: String, id: Long) {
        val art = Uri.parse("content://media/external/audio/albumart")
        // albumId берём из MediaStore по id трека
        val albumId = context.contentResolver.query(
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
            arrayOf(MediaStore.Audio.Media.ALBUM_ID), null, null, null
        )?.use { if (it.moveToFirst()) it.getLong(0) else null } ?: return reply(out, 404, "Not Found")
        val bytes = try {
            context.contentResolver.openInputStream(ContentUris.withAppendedId(art, albumId))?.use { it.readBytes() }
        } catch (e: Exception) { null } ?: return reply(out, 404, "Not Found")
        out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${bytes.size}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n")
            .toByteArray(Charsets.ISO_8859_1))
        if (method != "HEAD") out.write(bytes)
        out.flush()
    }

    private fun reply(out: java.io.OutputStream, code: Int, text: String) {
        out.write("HTTP/1.1 ${code} ${text}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }
}

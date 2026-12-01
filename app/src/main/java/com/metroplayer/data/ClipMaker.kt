package com.metroplayer.data

import com.metroplayer.tr

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Surface
import com.metroplayer.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

class ClipOptions(
    val startMs: Long,
    val lengthMs: Long,
    val withLyrics: Boolean,
    /** 0 — чёрный фон, 1 — цвет акцента, 2 — размытая обложка */
    val background: Int,
    val accent: Int
)

/** [uri] — готовое видео в галерее (Android 10+), [location] — куда оно сохранено, [silent] — получилось без звука. */
class ClipResult(val uri: Uri?, val location: String, val silent: Boolean)

/**
 * Делает вертикальное видео (720×1280, 30 к/с, H.264 + AAC) из отрывка песни:
 * размытая обложка на фоне, сама обложка, название, исполнитель и строки текста в такт музыке.
 * Кадры рисуются обычным Canvas прямо на вход видеокодера, звук берётся из самого трека.
 */
object ClipMaker {
    private const val W = 720
    private const val H = 1280
    private const val FPS = 30

    /** Задержка AAC-кодера (1024 отсчёта при 44,1 кГц ≈ 23 мс): без поправки звук идёт чуть позже картинки. */
    private const val AAC_DELAY_US = 23_000L
    /** Строка выезжает на своё место заранее и к моменту пения уже стоит на месте. */
    private const val GLIDE_MS = 380L

    private class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)
    private class Encoded(val format: MediaFormat, val samples: List<Sample>)
    private class Pcm(val data: ByteArray, val rate: Int, val channels: Int)

    suspend fun make(
        context: Context,
        track: Track,
        lyrics: Lyrics?,
        lyricsShiftMs: Long,
        opt: ClipOptions,
        onProgress: (Float) -> Unit
    ): ClipResult = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val length = opt.lengthMs.coerceIn(3_000L, 60_000L)
        val frames = (length * FPS / 1000L).toInt()
        val tmp = File(app.cacheDir, "clip_${System.currentTimeMillis()}.mp4")
        try {
            val cover = loadCoverBitmap(app, track)
            val renderer = FrameRenderer(
                app, track, cover, if (opt.withLyrics) lyrics else null,
                lyricsShiftMs, opt.startMs, length, opt.accent, opt.background
            )

            // 1) картинка: 0 … 70 %
            val video = encodeVideo(renderer, frames) { onProgress(it * 0.7f) }

            // 2) звук: 70 … 95 %. Если формат не читается, видео получится без звука
            var audio: Encoded? = null
            try {
                audio = encodeAudio(app, track, opt.startMs, length) { onProgress(0.7f + it * 0.25f) }
            } catch (e: IOException) {
                audio = null
            } catch (e: RuntimeException) {
                audio = null
            }
            ensureActive()

            // 3) сборка файла
            mux(tmp, video, audio)
            onProgress(0.97f)

            val name = "MetroPlayer_" + track.title.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifEmpty { "clip" } +
                "_" + System.currentTimeMillis() / 1000
            val (uri, where) = saveToGallery(app, tmp, name)
            onProgress(1f)
            ClipResult(uri, where, audio == null)
        } finally {
            tmp.delete()
        }
    }

    /* ───────────────────────── обложка ───────────────────────── */

    private fun loadCoverBitmap(context: Context, t: Track): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            context.contentResolver.loadThumbnail(t.uri, android.util.Size(720, 720), null)
        } else {
            context.contentResolver.openInputStream(t.artUri)?.use { BitmapFactory.decodeStream(it) }
        }
    } catch (e: Exception) {
        null
    }

    /* ───────────────────────── видео ───────────────────────── */

    private fun CoroutineScope.encodeVideo(renderer: FrameRenderer, frames: Int, onProgress: (Float) -> Unit): Encoded {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 5_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var surface: Surface? = null
        try {
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = enc.createInputSurface()
            surface = input
            enc.start()

            val info = MediaCodec.BufferInfo()
            val out = ArrayList<Sample>()
            var outFormat: MediaFormat? = null
            var count = 0L

            // Достаёт готовые кадры из кодера. Время кадров задаём сами по номеру (кадр / 30 с),
            // потому что рисуем быстрее реального времени.
            fun drain(end: Boolean) {
                var idle = 0
                while (true) {
                    val idx = enc.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!end) return
                        idle++
                        if (idle > 500) throw IOException(tr("видеокодер не отвечает"))
                        continue
                    }
                    idle = 0
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        outFormat = enc.outputFormat
                        continue
                    }
                    if (idx < 0) continue
                    val buf = enc.getOutputBuffer(idx)
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (buf != null && info.size > 0 && !isConfig) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val arr = ByteArray(info.size)
                        buf.get(arr)
                        out.add(Sample(arr, count * 1_000_000L / FPS, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME))
                        count++
                    }
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    enc.releaseOutputBuffer(idx, false)
                    if (eos) return
                }
            }

            for (i in 0 until frames) {
                ensureActive()
                val canvas = try {
                    input.lockHardwareCanvas()
                } catch (e: Exception) {
                    input.lockCanvas(null)
                }
                renderer.draw(canvas, i * 1000L / FPS)
                input.unlockCanvasAndPost(canvas)
                drain(false)
                if (i % 5 == 0) onProgress(i / frames.toFloat())
            }
            enc.signalEndOfInputStream()
            drain(true)
            onProgress(1f)
            // Кодер мог выбросить пару кадров: тогда метки «кадр / 30 с» уехали бы и картинка отстала бы
            // от звука. Выравниваем метки так, чтобы видео длилось ровно столько же, сколько звук.
            if (out.size > 1 && out.size != frames) {
                val total = frames * 1_000_000L / FPS
                for (k in out.indices) {
                    val o = out[k]
                    out[k] = Sample(o.data, k * total / out.size, o.flags)
                }
            }
            return Encoded(outFormat ?: throw IOException(tr("видеокодер не вернул формат")), out)
        } finally {
            try {
                enc.stop()
            } catch (e: Exception) {
                // уже остановлен
            }
            enc.release()
            surface?.release()
        }
    }

    /* ───────────────────────── звук ───────────────────────── */

    /** Читает отрезок песни и превращает его в несжатый 16-битный звук. */
    private fun CoroutineScope.decodeAudio(context: Context, t: Track, startMs: Long, lengthMs: Long, onProgress: (Float) -> Unit): Pcm {
        val ex = MediaExtractor()
        var dec: MediaCodec? = null
        try {
            ex.setDataSource(context, t.uri, null)
            var trackIndex = -1
            var inFormat: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    inFormat = f
                    break
                }
            }
            if (trackIndex < 0 || inFormat == null) throw IOException(tr("в файле нет звука"))
            ex.selectTrack(trackIndex)
            val startUs = startMs * 1000L
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val codec = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME)!!)
            dec = codec
            codec.configure(inFormat, null, null, 0)
            codec.start()

            var rate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            val out = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var wantFrames = -1L        // сколько кадров звука нужно (известно после первого буфера)
            var gotFrames = 0L

            while (!outputDone) {
                ensureActive()
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000L)
                    if (ii >= 0) {
                        val ib = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(ib, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000L)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) pcmEncoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else if (oi >= 0) {
                    val ob = codec.getOutputBuffer(oi)
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        val raw = ByteArray(info.size)
                        ob.get(raw)
                        val shorts = toShorts(raw, pcmEncoding)
                        if (wantFrames < 0) wantFrames = lengthMs * rate / 1000L
                        val framesInChunk = shorts.size / channels
                        val chunkStartUs = info.presentationTimeUs
                        val chunkEndUs = chunkStartUs + framesInChunk * 1_000_000L / rate
                        if (chunkEndUs > startUs) {
                            val skip = if (chunkStartUs < startUs) ((startUs - chunkStartUs) * rate / 1_000_000L).toInt() else 0
                            var take = framesInChunk - skip
                            if (gotFrames + take > wantFrames) take = (wantFrames - gotFrames).toInt()
                            if (take > 0) {
                                val bb = ByteBuffer.allocate(take * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
                                for (k in skip * channels until (skip + take) * channels) bb.putShort(shorts[k])
                                out.write(bb.array())
                                gotFrames += take
                                onProgress((gotFrames / wantFrames.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    if (wantFrames in 0..gotFrames) outputDone = true
                }
            }
            if (channels !in 1..2 || rate > 48_000) throw IOException(tr("формат звука не поддерживается"))
            return Pcm(out.toByteArray(), rate, channels)
        } finally {
            try {
                dec?.stop()
            } catch (e: Exception) {
                // уже остановлен
            }
            dec?.release()
            ex.release()
        }
    }

    private fun toShorts(raw: ByteArray, encoding: Int): ShortArray {
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.nativeOrder())
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val f = bb.asFloatBuffer()
                ShortArray(f.remaining()) { (f.get(it).coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
            }
            else -> {
                val s = bb.asShortBuffer()
                ShortArray(s.remaining()) { s.get(it) }
            }
        }
    }

    /** Звук отрывка → AAC. Лёгкое нарастание в начале и затухание в конце. */
    private fun CoroutineScope.encodeAudio(context: Context, t: Track, startMs: Long, lengthMs: Long, onProgress: (Float) -> Unit): Encoded {
        val pcm = decodeAudio(context, t, startMs, lengthMs) { onProgress(it * 0.5f) }
        if (pcm.data.isEmpty()) throw IOException(tr("не удалось прочитать звук"))

        // нарастание 80 мс и затухание 500 мс
        val bb = ByteBuffer.wrap(pcm.data).order(ByteOrder.LITTLE_ENDIAN)
        val totalFrames = pcm.data.size / (2 * pcm.channels)
        val fadeIn = pcm.rate * 80 / 1000
        val fadeOut = pcm.rate * 500 / 1000
        for (f in 0 until totalFrames) {
            var g = 1f
            if (f < fadeIn) g = f / fadeIn.toFloat()
            val left = totalFrames - f
            if (left < fadeOut) g = min(g, left / fadeOut.toFloat())
            if (g < 1f) {
                for (ch in 0 until pcm.channels) {
                    val pos = (f * pcm.channels + ch) * 2
                    bb.putShort(pos, (bb.getShort(pos) * g).toInt().toShort())
                }
            }
        }

        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.rate, pcm.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()
            val info = MediaCodec.BufferInfo()
            val out = ArrayList<Sample>()
            var outFormat: MediaFormat? = null
            var offset = 0
            var inputDone = false
            var outputDone = false
            var fed = 0L
            val frameBytes = 2 * pcm.channels
            while (!outputDone) {
                ensureActive()
                if (!inputDone) {
                    val ii = enc.dequeueInputBuffer(10_000L)
                    if (ii >= 0) {
                        val ib = enc.getInputBuffer(ii)!!
                        ib.clear()
                        var n = min(ib.remaining(), pcm.data.size - offset)
                        n -= n % frameBytes
                        val ptsUs = fed * 1_000_000L / pcm.rate
                        if (n <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            ib.put(pcm.data, offset, n)
                            enc.queueInputBuffer(ii, 0, n, ptsUs, 0)
                            offset += n
                            fed += n / frameBytes
                            onProgress(0.5f + 0.5f * offset / pcm.data.size)
                        }
                    }
                }
                val oi = enc.dequeueOutputBuffer(info, 10_000L)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outFormat = enc.outputFormat
                } else if (oi >= 0) {
                    val ob = enc.getOutputBuffer(oi)
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (ob != null && info.size > 0 && !isConfig) {
                        ob.position(info.offset)
                        ob.limit(info.offset + info.size)
                        val arr = ByteArray(info.size)
                        ob.get(arr)
                        out.add(Sample(arr, (info.presentationTimeUs - AAC_DELAY_US).coerceAtLeast(0L), 0))
                    }
                    enc.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            return Encoded(outFormat ?: throw IOException(tr("аудиокодер не вернул формат")), out)
        } finally {
            try {
                enc.stop()
            } catch (e: Exception) {
                // уже остановлен
            }
            enc.release()
        }
    }

    /* ───────────────────────── сборка и сохранение ───────────────────────── */

    private fun mux(file: File, video: Encoded, audio: Encoded?) {
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val vTrack = muxer.addTrack(video.format)
            val aTrack = if (audio != null) muxer.addTrack(audio.format) else -1
            muxer.start()
            val bi = MediaCodec.BufferInfo()
            val v = video.samples
            val a = audio?.samples ?: emptyList()
            var i = 0
            var j = 0
            while (i < v.size || j < a.size) {
                val takeVideo = j >= a.size || (i < v.size && v[i].ptsUs <= a[j].ptsUs)
                val s = if (takeVideo) v[i++] else a[j++]
                bi.set(0, s.data.size, s.ptsUs, s.flags)
                muxer.writeSampleData(if (takeVideo) vTrack else aTrack, ByteBuffer.wrap(s.data), bi)
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
    }

    private fun saveToGallery(context: Context, file: File, name: String): Pair<Uri?, String> {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "${name}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MetroPlayer")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException(tr("не удалось сохранить видео"))
            val stream = resolver.openOutputStream(uri) ?: throw IOException(tr("не удалось сохранить видео"))
            stream.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri to tr("Фильмы/MetroPlayer")
        }
        // старые Android: без разрешений можно писать только в папку приложения
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        dir.mkdirs()
        val dest = File(dir, "${name}.mp4")
        file.copyTo(dest, overwrite = true)
        return null to dest.absolutePath
    }

    /* ───────────────────────── отрисовка кадров ───────────────────────── */

    private fun ease(x: Float): Float {
        val u = 1f - x.coerceIn(0f, 1f)
        return 1f - u * u * u
    }

    private fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    /**
     * Кадр в стиле Metro: подпись заглавными, квадратная обложка и живые плитки (нота и время),
     * крупное название, исполнитель цветом акцента и караоке-строки: они плывут вверх, а слова
     * закрашиваются слева направо точно по времени строки. «Входят» плитки и заголовок так же,
     * как открываются экраны в приложении.
     */
    private class FrameRenderer(
        context: Context,
        private val track: Track,
        private val cover: Bitmap?,
        private val lyrics: Lyrics?,
        private val lyricsShiftMs: Long,
        private val startMs: Long,
        private val totalMs: Long,
        accentRaw: Int,
        private val background: Int          // 0 — чёрный, 1 — цвет акцента, 2 — размытая обложка
    ) {
        private val accent = accentRaw or (0xFF shl 24)
        private val onAccent = background == 1
        private val highlight = if (onAccent) Color.WHITE else accent
        private val marginX = 60f

        private val regular: Typeface = try {
            context.resources.getFont(R.font.segoe_ui_unicode)
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        private val bold: Typeface = Typeface.create(regular, Typeface.BOLD)

        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 22f; letterSpacing = 0.22f; color = highlight
        }
        private val captionDimPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 22f; letterSpacing = 0.22f; color = Color.WHITE; alpha = 120; textAlign = Paint.Align.RIGHT
        }
        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 66f; color = Color.WHITE
        }
        private val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 34f; color = highlight
        }
        private val dimLine = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 52f; color = Color.WHITE
        }
        private val brightLine = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 52f; color = Color.WHITE
        }
        private val tileBig = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 52f; color = Color.WHITE; textAlign = Paint.Align.CENTER
        }
        private val tileSmall = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 22f; color = Color.WHITE; alpha = 170; textAlign = Paint.Align.CENTER
        }
        private val noteGlyph = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 110f; color = Color.WHITE; textAlign = Paint.Align.CENTER
        }
        private val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 22f; color = Color.WHITE; alpha = 130
        }
        private val footerRight = TextPaint(footerPaint).apply { textAlign = Paint.Align.RIGHT }

        private val tiny: Bitmap? = cover?.let { Bitmap.createScaledBitmap(it, 24, 24, true) }
        private val hasLines = lyrics != null && lyrics.synced && lyrics.lines.isNotEmpty()

        private val titleLayout: StaticLayout = StaticLayout.Builder
            .obtain(track.title, 0, track.title.length, titlePaint, W - 120)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        private val artistText = TextUtils.ellipsize(track.artist, artistPaint, (W - 120).toFloat(), TextUtils.TruncateAt.END).toString()
        private val dimCache = HashMap<Int, StaticLayout>()
        private val brightCache = HashMap<Int, StaticLayout>()

        fun draw(c: Canvas, tMs: Long) {
            val t = tMs / 1000f
            drawBackground(c)

            // подписи сверху
            c.drawText(tr("СЕЙЧАС ИГРАЕТ"), marginX, 92f, captionPaint)
            c.drawText("METRO PLAYER", W - marginX, 92f, captionDimPaint)

            // обложка «раскрывается» от левого края, плитки заезжают справа
            val coverTop = 140f
            val coverSize = 420f
            c.save()
            c.scale(ease(t / 0.55f).coerceAtLeast(0.001f), 1f, marginX, coverTop + coverSize / 2f)
            drawCoverTile(c, marginX, coverTop, coverSize)
            c.restore()

            val tileX = marginX + coverSize + 10f
            val tileW = W - marginX - tileX
            val tileH = (coverSize - 10f) / 2f
            val tileA = if (onAccent) Color.argb(70, 0, 0, 0) else accent
            val tileB = if (onAccent) Color.argb(120, 0, 0, 0) else Color.rgb(38, 38, 38)

            val dx1 = (1f - ease((t - 0.12f) / 0.5f)) * 260f
            fill.shader = null
            fill.color = tileA
            c.drawRect(tileX + dx1, coverTop, tileX + dx1 + tileW, coverTop + tileH, fill)
            c.drawText("♪", tileX + dx1 + tileW / 2f, coverTop + tileH / 2f + 36f, noteGlyph)

            val dx2 = (1f - ease((t - 0.24f) / 0.5f)) * 260f
            val y2 = coverTop + tileH + 10f
            fill.color = tileB
            c.drawRect(tileX + dx2, y2, tileX + dx2 + tileW, y2 + tileH, fill)
            c.drawText(clock(startMs + tMs), tileX + dx2 + tileW / 2f, y2 + tileH / 2f + 6f, tileBig)
            c.drawText(tr("из ") + clock(track.durationMs), tileX + dx2 + tileW / 2f, y2 + tileH / 2f + 44f, tileSmall)

            // название и исполнитель
            val e = ease((t - 0.3f) / 0.5f)
            val tx = marginX + (1f - e) * 140f
            val titleTop = 620f
            titlePaint.alpha = (e * 255).toInt()
            c.save()
            c.translate(tx, titleTop)
            titleLayout.draw(c)
            c.restore()
            val artistY = titleTop + titleLayout.height + 46f
            artistPaint.alpha = (e * 255).toInt()
            c.drawText(artistText, tx, artistY, artistPaint)

            // нижняя часть: строки текста или заставка из столбиков
            val zoneTop = (artistY + 36f).coerceAtLeast(820f)
            val zoneBottom = H - 150f
            if (hasLines) drawLyrics(c, tMs, zoneTop, zoneBottom) else drawBars(c, t, zoneTop, zoneBottom)

            // прогресс отрывка
            val x1 = W - marginX
            val yb = H - 118f
            fill.color = Color.argb(70, 255, 255, 255)
            c.drawRect(marginX, yb, x1, yb + 5f, fill)
            fill.color = highlight
            c.drawRect(marginX, yb, marginX + (x1 - marginX) * (tMs / totalMs.toFloat()).coerceIn(0f, 1f), yb + 5f, fill)
            c.drawText(clock(tMs), marginX, yb + 40f, footerPaint)
            c.drawText(clock(totalMs), x1, yb + 40f, footerRight)

            // появление и затухание
            val fade = (tMs / 200f).coerceIn(0f, 1f) * ((totalMs - tMs) / 500f).coerceIn(0f, 1f)
            if (fade < 1f) {
                fill.color = Color.argb(((1f - fade) * 255).toInt(), 0, 0, 0)
                c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
            }
        }

        private fun drawBackground(c: Canvas) {
            fill.shader = null
            when {
                background == 1 -> {
                    fill.color = accent
                    c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
                }
                background == 2 && tiny != null -> {
                    c.drawBitmap(tiny, null, Rect(0, 0, W, H), bitmapPaint)
                    fill.color = Color.argb(185, 0, 0, 0)
                    c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
                }
                else -> {
                    fill.color = Color.rgb(8, 8, 8)
                    c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
                }
            }
        }

        /** Квадратная обложка (в Metro углы не скругляют). Если обложки нет — плитка цвета акцента с нотой. */
        private fun drawCoverTile(c: Canvas, left: Float, top: Float, size: Float) {
            if (cover != null) {
                val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val scale = size / min(cover.width, cover.height).toFloat()
                val m = Matrix()
                m.setScale(scale, scale)
                m.postTranslate(left - (cover.width * scale - size) / 2f, top - (cover.height * scale - size) / 2f)
                shader.setLocalMatrix(m)
                fill.shader = shader
                c.drawRect(left, top, left + size, top + size, fill)
                fill.shader = null
            } else {
                fill.shader = null
                fill.color = if (onAccent) Color.argb(90, 0, 0, 0) else accent
                c.drawRect(left, top, left + size, top + size, fill)
                val p = TextPaint(noteGlyph).apply { textSize = size * 0.5f }
                c.drawText("♪", left + size / 2f, top + size * 0.68f, p)
            }
        }

        private fun layoutFor(cache: HashMap<Int, StaticLayout>, paint: TextPaint, k: Int, text: String): StaticLayout =
            cache.getOrPut(k) {
                StaticLayout.Builder.obtain(text, 0, text.length, paint, W - 120)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setMaxLines(2)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()
            }

        /** Караоке: активная строка плывёт на место, слова закрашиваются слева направо за время строки. */
        private fun drawLyrics(c: Canvas, tMs: Long, zoneTop: Float, zoneBottom: Float) {
            val lines = lyrics!!.lines
            val pos = tMs + startMs + lyricsShiftMs
            val idx = lines.indexOfLast { it.timeMs <= pos }
            // Прокрутка идёт с опережением: строка плывёт на место за GLIDE_MS ДО своего времени
            // и к началу пения уже на месте (раньше она только начинала ехать в момент пения).
            val gi = lines.indexOfLast { it.timeMs - GLIDE_MS <= pos }
            var s = if (gi < 0) -1f else gi.toFloat()
            if (gi >= 0) {
                val dt = pos - (lines[gi].timeMs - GLIDE_MS)
                if (dt < GLIDE_MS) {
                    val p = (dt / GLIDE_MS.toFloat()).coerceIn(0f, 1f)
                    s = (gi - 1) + p * p * (3f - 2f * p)
                }
            }
            val slot = 134f
            val baseY = zoneTop + 56f
            c.save()
            c.clipRect(0f, zoneTop, W.toFloat(), zoneBottom)
            for (k in floor(s).toInt() - 1..ceil(s).toInt() + 3) {
                if (k !in lines.indices) continue
                val d = k - s
                val y = baseY + d * slot
                val text = lines[k].text.ifEmpty { "♪" }
                val dim = layoutFor(dimCache, dimLine, k, text)
                val near = (1f - abs(d)).coerceIn(0f, 1f)
                val scale = 0.9f + 0.1f * near
                val stateAlpha = if (k < idx) 0.26f else 0.5f
                dimLine.alpha = (255 * stateAlpha * (1f - 0.18f * min(abs(d), 2f))).toInt()
                c.save()
                c.translate(marginX, y)
                c.scale(scale, scale, 0f, 0f)
                dim.draw(c)
                if (k == idx) {
                    val bright = layoutFor(brightCache, brightLine, k, text)
                    val start = lines[k].timeMs
                    val end = lines.getOrNull(k + 1)?.timeMs ?: (start + 5000L)
                    val gap = (end - start).coerceAtLeast(300L)
                    // Допеваем строку примерно за 75 мс на символ, но не дольше, чем до следующей строки
                    // (раньше заливка растягивалась на весь промежуток, и слова отставали от голоса).
                    val sung = (text.length * 75L).coerceAtLeast(900L)
                    val dur = min(sung, (gap * 0.95f).toLong()).coerceAtLeast(300L)
                    val f = ((pos - start) / dur.toFloat()).coerceIn(0f, 1f)
                    var total = 0f
                    for (li in 0 until bright.lineCount) total += bright.getLineRight(li) - bright.getLineLeft(li)
                    var done = 0f
                    brightLine.alpha = 255
                    for (li in 0 until bright.lineCount) {
                        val l = bright.getLineLeft(li)
                        val w = (bright.getLineRight(li) - l).coerceAtLeast(1f)
                        val filled = ((f * total - done) / w).coerceIn(0f, 1f)
                        done += w
                        if (filled > 0f) {
                            c.save()
                            c.clipRect(l, bright.getLineTop(li).toFloat(), l + w * filled, bright.getLineBottom(li).toFloat())
                            bright.draw(c)
                            c.restore()
                        }
                    }
                }
                c.restore()
                // цветной маркер слева от активной строки
                if (near > 0.02f) {
                    fill.shader = null
                    fill.color = highlight
                    fill.alpha = (255 * near).toInt()
                    c.drawRect(marginX - 24f, y + 8f, marginX - 16f, y + dim.height * scale - 8f, fill)
                    fill.alpha = 255
                }
            }
            c.restore()
        }

        /** Если текста нет: ряд столбиков, как на экране «сейчас играет». */
        private fun drawBars(c: Canvas, t: Float, zoneTop: Float, zoneBottom: Float) {
            val n = 20
            val bw = 22f
            val gap = 8f
            val h = zoneBottom - zoneTop - 30f
            fill.shader = null
            fill.color = highlight
            for (i in 0 until n) {
                val a = 0.5f + 0.5f * sin(t * (2.2f + i * 0.31f) + i * 1.7f)
                val b = 0.6f + 0.4f * sin(t * 0.9f + i * 0.5f)
                val bh = 24f + (h - 24f) * a * b
                val x = marginX + i * (bw + gap)
                c.drawRect(x, zoneBottom - 10f - bh, x + bw, zoneBottom - 10f, fill)
            }
        }
    }
}

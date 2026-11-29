package com.metroplayer.data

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

class ClipOptions(
    val startMs: Long,
    val lengthMs: Long,
    val withLyrics: Boolean,
    val blurBackground: Boolean,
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
                lyricsShiftMs, opt.startMs, length, opt.accent, opt.blurBackground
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
                        if (idle > 500) throw IOException("видеокодер не отвечает")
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
            return Encoded(outFormat ?: throw IOException("видеокодер не вернул формат"), out)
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
            if (trackIndex < 0 || inFormat == null) throw IOException("в файле нет звука")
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
            if (channels !in 1..2 || rate > 48_000) throw IOException("формат звука не поддерживается")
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
        if (pcm.data.isEmpty()) throw IOException("не удалось прочитать звук")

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
                        out.add(Sample(arr, info.presentationTimeUs, 0))
                    }
                    enc.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            return Encoded(outFormat ?: throw IOException("аудиокодер не вернул формат"), out)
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
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/MetroPlayer")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("не удалось сохранить видео")
            val stream = resolver.openOutputStream(uri) ?: throw IOException("не удалось сохранить видео")
            stream.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri to "Фильмы/MetroPlayer"
        }
        // старые Android: без разрешений можно писать только в папку приложения
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        dir.mkdirs()
        val dest = File(dir, "$name.mp4")
        file.copyTo(dest, overwrite = true)
        return null to dest.absolutePath
    }

    /* ───────────────────────── отрисовка кадров ───────────────────────── */

    private class FrameRenderer(
        context: Context,
        private val track: Track,
        private val cover: Bitmap?,
        private val lyrics: Lyrics?,
        private val lyricsShiftMs: Long,
        private val startMs: Long,
        private val totalMs: Long,
        private val accent: Int,
        private val blurBackground: Boolean
    ) {
        private val regular: Typeface = try {
            context.resources.getFont(R.font.segoe_ui_unicode)
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
        private val bold: Typeface = Typeface.create(regular, Typeface.BOLD)

        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 46f; color = Color.WHITE; textAlign = Paint.Align.CENTER
        }
        private val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 32f; color = Color.WHITE; alpha = 200; textAlign = Paint.Align.CENTER
        }
        private val linePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = bold; textSize = 46f; color = Color.WHITE
        }
        private val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = regular; textSize = 24f; color = Color.WHITE; alpha = 140; textAlign = Paint.Align.CENTER
        }
        private val tiny: Bitmap? = cover?.let { Bitmap.createScaledBitmap(it, 24, 24, true) }
        private val gradient = Paint().apply {
            val dark = Color.rgb((Color.red(accent) * 0.22f).toInt(), (Color.green(accent) * 0.22f).toInt(), (Color.blue(accent) * 0.22f).toInt())
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(), accent or (0xFF shl 24), dark, Shader.TileMode.CLAMP)
        }
        private val lineLayouts = HashMap<Int, StaticLayout>()
        private val hasLines = lyrics != null && lyrics.synced && lyrics.lines.isNotEmpty()

        fun draw(c: Canvas, tMs: Long) {
            // фон
            if (blurBackground && tiny != null) {
                c.drawBitmap(tiny, null, Rect(0, 0, W, H), bitmapPaint)
                fill.shader = null
                fill.color = Color.argb(150, 0, 0, 0)
                c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
            } else {
                c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), gradient)
            }

            // обложка
            val cs = if (hasLines) 440f else 580f
            val left = (W - cs) / 2f
            val top = if (hasLines) 110f else 190f
            drawCover(c, left, top, cs)

            // название и исполнитель
            var y = top + cs + 74f
            c.drawText(TextUtils.ellipsize(track.title, titlePaint, (W - 100).toFloat(), TextUtils.TruncateAt.END).toString(), W / 2f, y, titlePaint)
            y += 50f
            c.drawText(TextUtils.ellipsize(track.artist, artistPaint, (W - 100).toFloat(), TextUtils.TruncateAt.END).toString(), W / 2f, y, artistPaint)

            if (hasLines) drawLyrics(c, tMs)

            // полоса прогресса и подпись
            val x0 = 70f
            val x1 = W - 70f
            val yb = H - 150f
            fill.shader = null
            fill.color = Color.argb(90, 255, 255, 255)
            c.drawRect(x0, yb, x1, yb + 5f, fill)
            fill.color = Color.WHITE
            c.drawRect(x0, yb, x0 + (x1 - x0) * (tMs / totalMs.toFloat()).coerceIn(0f, 1f), yb + 5f, fill)
            c.drawText("Metro Player", W / 2f, H - 72f, smallPaint)

            // появление и затухание
            val fade = (tMs / 350f).coerceIn(0f, 1f) * ((totalMs - tMs) / 500f).coerceIn(0f, 1f)
            if (fade < 1f) {
                fill.color = Color.argb(((1f - fade) * 255).toInt(), 0, 0, 0)
                c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), fill)
            }
        }

        private fun drawCover(c: Canvas, left: Float, top: Float, size: Float) {
            val rect = RectF(left, top, left + size, top + size)
            if (cover != null) {
                val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val scale = size / min(cover.width, cover.height).toFloat()
                val m = Matrix()
                m.setScale(scale, scale)
                m.postTranslate(left - (cover.width * scale - size) / 2f, top - (cover.height * scale - size) / 2f)
                shader.setLocalMatrix(m)
                fill.shader = shader
                c.drawRoundRect(rect, 22f, 22f, fill)
                fill.shader = null
            } else {
                fill.shader = null
                fill.color = accent or (0xFF shl 24)
                c.drawRoundRect(rect, 22f, 22f, fill)
                val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = bold; textSize = size * 0.5f; color = Color.WHITE; textAlign = Paint.Align.CENTER
                }
                c.drawText("♪", left + size / 2f, top + size * 0.68f, p)
            }
        }

        private fun layoutFor(k: Int, text: String): StaticLayout =
            lineLayouts.getOrPut(k) {
                StaticLayout.Builder.obtain(text, 0, text.length, linePaint, W - 140)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setMaxLines(3)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build()
            }

        /** Строки плавно «плывут»: активная в центре, соседние меньше и бледнее. */
        private fun drawLyrics(c: Canvas, tMs: Long) {
            val lines = lyrics!!.lines
            val pos = tMs + startMs + lyricsShiftMs
            val idx = lines.indexOfLast { it.timeMs <= pos }
            var s = idx.toFloat()
            if (idx < 0) {
                s = -1f
            } else {
                val dt = pos - lines[idx].timeMs
                if (dt < 380L) {
                    val p = (dt / 380f).coerceIn(0f, 1f)
                    s = (idx - 1) + p * p * (3f - 2f * p)
                }
            }
            val centerY = 1010f
            val slot = 122f
            for (k in floor(s).toInt() - 2..ceil(s).toInt() + 2) {
                if (k !in lines.indices) continue
                val d = k - s
                val ad = abs(d)
                val alpha = (1f - 0.42f * ad).coerceIn(0.16f, 1f)
                val scale = (1f - 0.13f * ad).coerceIn(0.7f, 1f)
                val layout = layoutFor(k, lines[k].text.ifEmpty { "♪" })
                linePaint.alpha = (alpha * 255).toInt()
                c.save()
                c.translate(W / 2f, centerY + d * slot)
                c.scale(scale, scale)
                c.translate(-layout.width / 2f, -layout.height / 2f)
                layout.draw(c)
                c.restore()
            }
        }
    }
}

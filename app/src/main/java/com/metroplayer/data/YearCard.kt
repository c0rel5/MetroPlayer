package com.metroplayer.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.metroplayer.R
import com.metroplayer.tr

/** Картинка 1080×1920 с итогами года, чтобы поделиться. Сохраняется в Pictures/MetroPlayer (Android 10+). */
object YearCard {
    fun save(
        context: Context,
        year: Int,
        minutes: Long,
        plays: Int,
        artists: List<String>,
        tracks: List<String>,
        accent: Int
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val bmp = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val font = try {
            ResourcesCompat.getFont(context, R.font.segoe_ui_unicode)
        } catch (e: Exception) {
            null
        } ?: Typeface.DEFAULT

        fun text(s: String, x: Float, y: Float, size: Float, color: Int, width: Float = 920f) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG)
            p.typeface = font
            p.textSize = size
            p.color = color
            canvas.drawText(TextUtils.ellipsize(s, p, width, TextUtils.TruncateAt.END).toString(), x, y, p)
        }

        text("METRO PLAYER", 80f, 130f, 34f, Color.GRAY)
        text(tr("итоги года"), 80f, 250f, 100f, Color.WHITE)
        text("$year", 80f, 370f, 120f, accent)

        val tile = Paint().apply { color = accent }
        canvas.drawRect(80f, 440f, 530f, 720f, tile)
        canvas.drawRect(550f, 440f, 1000f, 720f, tile)
        text("$minutes", 110f, 580f, 100f, Color.WHITE, 400f)
        text(tr("минут музыки"), 110f, 680f, 36f, Color.WHITE, 400f)
        text("$plays", 580f, 580f, 100f, Color.WHITE, 400f)
        text(tr("прослушиваний"), 580f, 680f, 36f, Color.WHITE, 400f)

        text(tr("ИСПОЛНИТЕЛИ"), 80f, 830f, 34f, accent)
        artists.take(5).forEachIndexed { i, s -> text("${i + 1}  $s", 80f, 905f + i * 72f, 48f, Color.WHITE) }
        text(tr("ЧАЩЕ ВСЕГО"), 80f, 1340f, 34f, accent)
        tracks.take(5).forEachIndexed { i, s -> text("${i + 1}  $s", 80f, 1415f + i * 72f, 48f, Color.WHITE) }

        val resolver = context.contentResolver
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "MetroPlayer_${year}_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MetroPlayer")
            }
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            uri?.let { u ->
                resolver.openOutputStream(u)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                u
            }
        } catch (e: Exception) {
            uri?.let { resolver.delete(it, null, null) }
            null
        } finally {
            bmp.recycle()
        }
    }
}

package ir.nava.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.sin

/** کاور پیش‌فرض زیبا برای آهنگ‌های بدون کاور: گرادیان + موج صدا، بر اساس هش اسم آهنگ/خواننده */
object Cover {
    private val palettes = listOf(
        intArrayOf(0xFF1DB954.toInt(), 0xFF0B3D24.toInt()),
        intArrayOf(0xFF8E2DE2.toInt(), 0xFF2A0A4A.toInt()),
        intArrayOf(0xFFFF6A5E.toInt(), 0xFF5E1410.toInt()),
        intArrayOf(0xFF00C2FF.toInt(), 0xFF073B5E.toInt()),
        intArrayOf(0xFFFFB347.toInt(), 0xFF6B3A00.toInt()),
        intArrayOf(0xFFFF4E9A.toInt(), 0xFF5E0F33.toInt()),
        intArrayOf(0xFF36D1DC.toInt(), 0xFF0B3D4A.toInt()),
        intArrayOf(0xFFB8E356.toInt(), 0xFF2E4A0B.toInt()),
        intArrayOf(0xFF7B61FF.toInt(), 0xFF1E1450.toInt()),
        intArrayOf(0xFFFF8A3D.toInt(), 0xFF571F00.toInt()),
        intArrayOf(0xFF2EE6A8.toInt(), 0xFF06402E.toInt()),
        intArrayOf(0xFFE5484D.toInt(), 0xFF4A0E12.toInt())
    )
    // bounded + thread-safe: placeholder is drawn on the main thread during
    // list binds and from io threads for the player background
    private val cache = android.util.LruCache<String, Bitmap>(96)

    fun paletteFor(seed: String): IntArray =
        palettes[(seed.lowercase().hashCode() and Int.MAX_VALUE) % palettes.size]

    fun placeholder(title: String, artist: String, size: Int = 300): Bitmap {
        val key = "$artist|$title|$size"
        cache[key]?.let { return it }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val (c1, c2) = paletteFor(key)
        val seed = key.hashCode() and Int.MAX_VALUE
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        c.save()
        c.scale(size/300f,size/300f)
        c.rotate((seed % 140 - 70).toFloat(),150f,150f)
        paint.color = Color.argb(120,12,8,29)
        c.drawCircle(196f,126f,121f,paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        // cheap wave lines only: this runs during list binds (ANR source)
        for (i in 0..16) {
            paint.color = Color.argb(70 + i*7,255,235,213)
            val path = Path()
            path.moveTo(-90f,70f+i*13)
            path.cubicTo(105f,320f-i*10,174f,-60f+i*18,390f,120f+i*10)
            c.drawPath(path,paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(255,235,203)
        c.drawCircle(114f,106f,24f,paint)
        c.restore()
        cache.put(key, bmp)
        return bmp
    }

    /** رنگ غالب تقریبی از بیت‌مپ برای پس‌زمینه صفحه پخش */
    fun dominant(bmp: Bitmap?): Int? {
        if (bmp == null) return null
        return try {
            val small = Bitmap.createScaledBitmap(bmp, 8, 8, true)
            var r = 0L; var g = 0L; var b = 0L
            for (x in 0 until 8) for (y in 0 until 8) {
                val p = small.getPixel(x, y)
                r += Color.red(p); g += Color.green(p); b += Color.blue(p)
            }
            Color.rgb((r / 64).toInt(), (g / 64).toInt(), (b / 64).toInt())
        } catch (e: Exception) { null }
    }

    /** Heavy blur for the now-playing background: tiny downscale + box passes. */
    private val blurCache = android.util.LruCache<Int, Bitmap>(24)
    fun blurred(bmp: Bitmap): Bitmap {
        if (bmp.isRecycled) return placeholder("نوا", "")
        val key = bmp.generationId
        blurCache[key]?.let { if (!it.isRecycled) return it }
        val small = Bitmap.createScaledBitmap(bmp, 48, 48, true)
        var cur = small
        repeat(3) {
            val next = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            for (x in 0 until 48) for (y in 0 until 48) {
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dx in -2..2) for (dy in -2..2) {
                    val px = (x + dx).coerceIn(0, 47); val py = (y + dy).coerceIn(0, 47)
                    val c = cur.getPixel(px, py)
                    r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
                }
                next.setPixel(x, y, Color.rgb(r / n, g / n, b / n))
            }
            cur = next
        }
        blurCache.put(key, cur)
        return cur
    }

    fun darken(color: Int, f: Float = 0.35f): Int = Color.rgb(
        (Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())
}

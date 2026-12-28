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
    private val cache = mutableMapOf<String, Bitmap>()

    fun paletteFor(seed: String): IntArray =
        palettes[abs(seed.lowercase().hashCode()) % palettes.size]

    fun placeholder(title: String, artist: String, size: Int = 300): Bitmap {
        val key = "$artist|$title|$size"
        cache[key]?.let { return it }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val (c1, c2) = paletteFor(key)
        val seed = abs(key.hashCode())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        // هاله‌های نرم
        paint.color = Color.argb(46, 255, 255, 255)
        c.drawCircle(size * (0.18f + (seed % 40) / 100f), size * 0.16f, size * 0.34f, paint)
        paint.color = Color.argb(30, 0, 0, 0)
        c.drawCircle(size * 0.9f, size * 0.95f, size * 0.42f, paint)
        // موج صدا (بارهای اکولایزر) وسط کاور
        val bars = 13
        val bw = size * 0.045f
        val gap = size * 0.028f
        val totalW = bars * bw + (bars - 1) * gap
        var x = (size - totalW) / 2f
        paint.color = Color.argb(235, 255, 255, 255)
        for (i in 0 until bars) {
            val phase = sin((i + 1) * 0.9 + (seed % 7)).toFloat()
            val h = size * (0.16f + 0.20f * abs(phase))
            val top = (size - h) / 2f
            c.drawRoundRect(x, top, x + bw, top + h, bw / 2, bw / 2, paint)
            x += bw + gap
        }
        // نت موسیقی کوچک گوشه
        paint.color = Color.argb(200, 255, 255, 255)
        paint.textSize = size * 0.16f
        paint.textAlign = Paint.Align.CENTER
        c.drawText("♪", size * 0.84f, size * 0.24f, paint)
        // موج پایین
        val path = Path()
        path.moveTo(0f, size * 0.92f)
        for (i in 0..20) {
            val px = size * i / 20f
            val py = size * (0.90f + 0.035f * sin(i * 0.8 + seed % 5).toFloat())
            path.lineTo(px, py)
        }
        path.lineTo(size.toFloat(), size.toFloat()); path.lineTo(0f, size.toFloat()); path.close()
        paint.color = Color.argb(52, 255, 255, 255)
        c.drawPath(path, paint)
        if (cache.size > 120) cache.clear()
        cache[key] = bmp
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

    fun darken(color: Int, f: Float = 0.35f): Int = Color.rgb(
        (Color.red(color) * f).toInt(), (Color.green(color) * f).toInt(), (Color.blue(color) * f).toInt())
}

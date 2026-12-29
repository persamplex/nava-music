package ir.nava.music

import android.content.Context
import android.graphics.*
import android.view.View
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList

class Glyph(context: Context, name: String, label: String, var ink: Int, val size: Int = 23): View(context) {
    var symbol = name
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.8f
    }
    init {
        contentDescription = label
        background = RippleDrawable(ColorStateList.valueOf(0x33ffffff), null, null)
        isFocusable = false
    }
    fun set(name: String, color: Int, label: String) {
        symbol = name; ink = color; contentDescription = label; invalidate()
    }
    override fun onDraw(c: Canvas) {
        val scale = size * resources.displayMetrics.density / 24f
        c.save()
        c.translate(width/2f, height/2f)
        c.scale(if (symbol == "prev") -scale else scale, scale)
        c.translate(-12f,-12f)
        pen.color = ink
        pen.style = Paint.Style.STROKE
        fun line(vararg coords: Int) {
            val p = Path()
            p.moveTo(coords[0].toFloat(),coords[1].toFloat())
            for (i in 2 until coords.size step 2) p.lineTo(coords[i].toFloat(), coords[i+1].toFloat())
            c.drawPath(p,pen)
        }
        fun bar(x: Float, y: Float, w: Float, h: Float) {
            pen.style = Paint.Style.FILL
            c.drawRoundRect(x,y,x+w,y+h,w/2,w/2,pen)
        }
        when(symbol) {
            "heart","liked" -> {
                if (symbol == "liked") pen.style = Paint.Style.FILL
                c.drawPath(Path().apply {
                    moveTo(12f,21f)
                    cubicTo(9f,18.7f,2f,14f,2f,8.5f)
                    cubicTo(2f,3.2f,8.5f,1f,12f,6f)
                    cubicTo(15.5f,1f,22f,3.2f,22f,8.5f)
                    cubicTo(22f,14f,15f,18.7f,12f,21f)
                    close()
                },pen)
            }
            "play","next","prev" -> {
                pen.style = Paint.Style.FILL_AND_STROKE
                if (symbol == "play") line(6,4,19,12,6,20,6,4)
                else { line(5,5,15,12,5,19,5,5); bar(17f,4f,3f,16f) }
            }
            "pause" -> { bar(5f,4f,5f,16f); bar(14f,4f,5f,16f) }
            "down" -> line(5,9,12,16,19,9)
            "download" -> { line(12,3,12,15); line(7,10,12,15,17,10); line(4,16,4,20,20,20,20,16) }
            "more" -> {
                pen.style = Paint.Style.FILL
                for (y in listOf(4f,12f,20f)) c.drawCircle(12f,y,2f,pen)
            }
            "close" -> { line(6,6,18,18); line(6,18,18,6) }
            "shuffle" -> { line(3,6,6,6,17,18,21,18); line(3,18,6,18,9,15);line(14,9,17,6,21,6);line(18,3,21,6,18,9);line(18,15,21,18,18,21) }
            "repeat" -> { line(3,13,3,8,5,6,20,6,17,3);line(17,9,20,6);line(21,11,21,16,19,18,4,18,7,21);line(7,15,4,18) }
            "library" -> { line(4,4,4,20);line(9,4,9,20);line(14,5,20,19) }
            "compass" -> { c.drawCircle(12f,12f,10f,pen); line(16,8,14,14,8,16,10,10,16,8) }
            "wave" -> listOf(8,16,22,12,17,7).forEachIndexed { i,h -> bar(i*4f+0.5f,12f-h/2f,3f,h.toFloat()) }
        }
        c.restore()
    }
}

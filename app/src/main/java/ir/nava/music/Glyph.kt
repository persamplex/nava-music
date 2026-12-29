package ir.nava.music

import android.content.Context
import android.graphics.*
import android.view.View
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.animation.ValueAnimator
import android.view.animation.OvershootInterpolator
import android.view.MotionEvent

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
    // play<->pause morph: 0 = play triangle, 1 = pause bars
    private var morph = 0f
    private var morphAnim: ValueAnimator? = null
    var spinner = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private var spinAngle = 0f
    fun set(name: String, color: Int, label: String) {
        val wasPlayPause = symbol == "play" || symbol == "pause"
        symbol = name; ink = color; contentDescription = label
        if (name == "play" || name == "pause") {
            val target = if (name == "pause") 1f else 0f
            if (wasPlayPause && morph != target) {
                morphAnim?.cancel()
                morphAnim = ValueAnimator.ofFloat(morph, target).apply {
                    duration = 320; interpolator = OvershootInterpolator(1.4f)
                    addUpdateListener { morph = it.animatedValue as Float; invalidate() }
                    start()
                }
                // springy scale + slight rotation while morphing
                animate().cancel(); rotation = if (target == 1f) -14f else 14f
                scaleX = 0.82f; scaleY = 0.82f
                animate().rotation(0f).scaleX(1f).scaleY(1f).setDuration(340)
                    .setInterpolator(OvershootInterpolator(2.0f)).start()
            } else morph = target
        }
        invalidate()
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (symbol == "play" || symbol == "pause") {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> animate().scaleX(0.88f).scaleY(0.88f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(OvershootInterpolator(2.4f)).start()
            }
        }
        return super.onTouchEvent(e)
    }
    override fun onDraw(c: Canvas) {
        val scale = size * resources.displayMetrics.density / 24f
        c.save()
        c.translate(width/2f, height/2f)
        c.scale(if (symbol == "prev") -scale else scale, if (symbol.startsWith("dislike")) -scale else scale)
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
            "like","liked","dislike","disliked" -> {
                // thumbs up / down (dislike is drawn flipped vertically)
                if (symbol == "liked" || symbol == "disliked") pen.style = Paint.Style.FILL
                pen.strokeWidth = 1.7f
                c.drawRoundRect(2.5f,11f,6.5f,21.5f,1f,1f,pen)
                c.drawPath(Path().apply {
                    moveTo(6.5f,21.5f)
                    lineTo(6.5f,11f)
                    lineTo(10.8f,11f)
                    lineTo(12.6f,3.6f)
                    cubicTo(12.9f,2.3f,14.7f,2.2f,15.1f,3.5f)
                    lineTo(14.6f,8.6f)
                    lineTo(20.2f,8.6f)
                    cubicTo(21.3f,8.6f,22f,9.6f,21.7f,10.7f)
                    lineTo(19.9f,19.6f)
                    cubicTo(19.7f,20.7f,18.7f,21.5f,17.6f,21.5f)
                    close()
                },pen)
            }
            "next","prev" -> {
                pen.style = Paint.Style.FILL_AND_STROKE
                line(5,5,15,12,5,19,5,5); bar(17f,4f,3f,16f)
            }
            "play","pause" -> {
                // morph triangle -> two bars by interpolating quad vertices
                pen.style = Paint.Style.FILL
                val m = morph.coerceIn(0f, 1.15f)
                fun lerp(a: Float, b: Float) = a + (b - a) * m
                fun quad(x1:Float,y1:Float,x2:Float,y2:Float,x3:Float,y3:Float,x4:Float,y4:Float) {
                    c.drawPath(Path().apply {
                        moveTo(x1,y1); lineTo(x2,y2); lineTo(x3,y3); lineTo(x4,y4); close()
                    }, pen)
                }
                quad(lerp(7f,5f),lerp(4f,4f), lerp(13f,10f),lerp(8f,4f),
                     lerp(13f,10f),lerp(16f,20f), lerp(7f,5f),lerp(20f,20f))
                quad(lerp(13f,14f),lerp(8f,4f), lerp(19f,19f),lerp(12f,4f),
                     lerp(19f,19f),lerp(12f,20f), lerp(13f,14f),lerp(16f,20f))
            }
            "down" -> line(5,9,12,16,19,9)
            "download" -> { line(12,3,12,15); line(7,10,12,15,17,10); line(4,16,4,20,20,20,20,16) }
            "share" -> {
                line(8,11,16,6); line(8,13,16,18)
                pen.style = Paint.Style.FILL
                c.drawCircle(6f,12f,3f,pen); c.drawCircle(18f,5f,3f,pen)
                c.drawCircle(18f,19f,3f,pen)
            }
            "more" -> {
                pen.style = Paint.Style.FILL
                for (y in listOf(4f,12f,20f)) c.drawCircle(12f,y,2f,pen)
            }
            "close" -> { line(6,6,18,18); line(6,18,18,6) }
            "shuffle" -> { line(3,6,6,6,17,18,21,18); line(3,18,6,18,9,15);line(14,9,17,6,21,6);line(18,3,21,6,18,9);line(18,15,21,18,18,21) }
            "repeat" -> { line(3,13,3,8,5,6,20,6,17,3);line(17,9,20,6);line(21,11,21,16,19,18,4,18,7,21);line(7,15,4,18) }
            "menu" -> { line(4,7,20,7); line(4,12,20,12); line(4,17,20,17) }
            "library" -> { line(4,4,4,20);line(9,4,9,20);line(14,5,20,19) }
            "compass" -> { c.drawCircle(12f,12f,10f,pen); line(16,8,14,14,8,16,10,10,16,8) }
            "wave" -> listOf(8,16,22,12,17,7).forEachIndexed { i,h -> bar(i*4f+0.5f,12f-h/2f,3f,h.toFloat()) }
        }
        c.restore()
        if (spinner) {
            val r = minOf(width, height) / 2f - 3f * resources.displayMetrics.density
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 2.6f * resources.displayMetrics.density
            pen.color = ink; pen.alpha = 210
            c.drawArc(width/2f-r, height/2f-r, width/2f+r, height/2f+r,
                spinAngle, 100f, false, pen)
            pen.alpha = 255
            spinAngle = (spinAngle + 9f) % 360f
            postInvalidateOnAnimation()
        }
    }
}

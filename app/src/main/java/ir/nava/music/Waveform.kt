package ir.nava.music

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * SoundCloud/Telegram-style waveform progress: rounded bars of varying height
 * (deterministic per track, seeded by its key so it never changes between
 * visits), played part in accent, rest muted. While loading/buffering a
 * shimmer wave travels along the bars; while playing the current bar pulses.
 * Tap or drag to seek. Progress runs left-to-right like the time labels.
 */
class WaveformView(context: Context) : View(context) {
    var accent: Int = Color.rgb(255, 154, 117)
    var muted: Int = Color.rgb(179, 179, 196)
    var onSeek: ((fraction: Float, finished: Boolean) -> Unit)? = null

    private var bars = FloatArray(0)
    private var trackKey: String? = null
    private var progress = 0f
    private var loading = false
    private var playing = false
    private var phase = 0f
    private var scrubbing = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rect = RectF()
    private val density = resources.displayMetrics.density

    fun setTrack(key: String) {
        if (key == trackKey) return
        trackKey = key
        progress = 0f
        bars = generate(key)
        invalidate()
    }

    fun setProgress(fraction: Float) {
        if (scrubbing) return
        val p = fraction.coerceIn(0f, 1f)
        if (abs(p - progress) > 0.0005f) { progress = p; invalidate() }
    }

    fun setState(isLoading: Boolean, isPlaying: Boolean) {
        if (loading != isLoading || playing != isPlaying) {
            loading = isLoading; playing = isPlaying
            contentDescription = if (loading) "در حال بارگذاری" else "نوار پخش"
            invalidate()
        }
    }

    /** Pseudo-waveform: smoothed random walk + beat accents + gentle envelope. */
    private fun generate(key: String): FloatArray {
        val rnd = Random(key.hashCode().toLong() * 2654435761L)
        val n = 160
        val out = FloatArray(n)
        var level = 0.45f
        for (i in 0 until n) {
            // random walk keeps neighbouring bars related, like real audio
            level += (rnd.nextFloat() - 0.5f) * 0.34f
            level = level.coerceIn(0.12f, 0.92f)
            var v = level
            if (i % 4 == 0) v = (v + 0.22f).coerceAtMost(1f)          // beat accent
            if (rnd.nextFloat() < 0.06f) v *= 0.35f                    // quiet gap
            val envelope = 0.72f + 0.28f * sin(PI * i / (n - 1)).toFloat()
            out[i] = (v * envelope).coerceIn(0.08f, 1f)
        }
        // light smoothing pass
        val smooth = out.copyOf()
        for (i in 1 until n - 1) smooth[i] = (out[i - 1] + out[i] * 2 + out[i + 1]) / 4f
        return smooth
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty() || width == 0) return
        val barW = 3f * density
        val gap = 2.2f * density
        val step = barW + gap
        val count = ((width + gap) / step).toInt().coerceAtLeast(8)
        val midY = height / 2f
        val maxH = height * 0.92f
        val minH = 3f * density
        val playedBars = progress * count
        val headPos = if (loading) ((phase * 0.55f) % 1.3f - 0.15f) * count else -100f

        for (i in 0 until count) {
            // resample the 160 generated bars onto however many fit the width
            val src = bars[(i.toFloat() / count * bars.size).toInt().coerceIn(0, bars.size - 1)]
            var scale = 1f
            var alpha = 1f
            if (loading) {
                // travelling wave: bars swell and brighten as the shimmer passes
                val d = (i - headPos) / (count * 0.16f)
                val glow = exp(-d * d).toFloat()
                scale = 0.55f + 0.5f * glow + 0.12f * sin(phase * 6f - i * 0.35f).toFloat()
                alpha = 0.35f + 0.65f * glow
            } else if (playing && abs(i - playedBars) < 1f) {
                scale = 1f + 0.16f * (0.5f + 0.5f * sin(phase * 9f).toFloat()) // current-bar pulse
            }
            val h = (minH + (maxH - minH) * src * scale).coerceAtMost(height.toFloat())
            val x = i * step
            paint.color = if (i < playedBars) accent else muted
            paint.alpha = ((if (i < playedBars) 255 else 110) * alpha).toInt().coerceIn(0, 255)
            rect.set(x, midY - h / 2f, x + barW, midY + h / 2f)
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
        }
        if (loading || playing) {
            phase += 0.016f
            postInvalidateDelayed(16) // ~60fps, only while animating
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width == 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                scrubbing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                progress = (event.x / width).coerceIn(0f, 1f)
                invalidate()
                onSeek?.invoke(progress, false)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                scrubbing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                onSeek?.invoke(progress, true)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}

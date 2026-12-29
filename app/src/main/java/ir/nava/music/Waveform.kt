package ir.nava.music

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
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
 *
 * Smoothness: the player only reports position a few times per second, so
 * the view predicts the position between reports (rate estimated from the
 * last reports) and redraws every display frame while playing/loading.
 * The fill edge is continuous in pixels: the bar under the playhead is
 * drawn partially filled, so the colour front glides instead of jumping
 * bar to bar.
 */
class WaveformView(context: Context) : View(context) {
    var accent: Int = Color.rgb(255, 154, 117)
    var muted: Int = Color.rgb(179, 179, 196)
    var onSeek: ((fraction: Float, finished: Boolean) -> Unit)? = null

    private var bars = FloatArray(0)
    private var trackKey: String? = null
    private var target = 0f          // last reported progress fraction
    private var display = 0f         // smoothed fraction actually drawn
    private var rate = 0f            // estimated fraction per second while playing
    private var lastReportAt = 0L    // uptime ms of last setProgress
    private var lastReportValue = 0f
    private var lastFrameAt = 0L     // uptime ms of last onDraw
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
        target = 0f; display = 0f; rate = 0f
        lastReportAt = 0L; lastReportValue = 0f
        bars = generate(key)
        invalidate()
    }

    fun setProgress(fraction: Float) {
        if (scrubbing) return
        val p = fraction.coerceIn(0f, 1f)
        val now = SystemClock.uptimeMillis()
        if (lastReportAt > 0L) {
            val dt = (now - lastReportAt) / 1000f
            val dp = p - lastReportValue
            if (dt in 0.05f..1.5f && dp > 0f && dp < 0.05f) {
                val instant = dp / dt
                rate = if (rate == 0f) instant else rate * 0.55f + instant * 0.45f
            } else if (dp <= 0f && playing) {
                // paused-at-same-spot report or a seek backwards: stop predicting
                if (abs(dp) > 0.02f) rate = 0f
            }
        }
        lastReportAt = now; lastReportValue = p; target = p
        // Big jump (seek, track change, resume far away): snap, don't glide.
        if (abs(p - display) > 0.02f) display = p
        invalidate()
    }

    fun setState(isLoading: Boolean, isPlaying: Boolean) {
        if (loading != isLoading || playing != isPlaying) {
            loading = isLoading; playing = isPlaying
            if (!playing) rate = 0f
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

    /** Advance the drawn position smoothly toward where playback really is. */
    private fun advance(now: Long): Float {
        val dt = if (lastFrameAt == 0L) 0.016f
            else ((now - lastFrameAt) / 1000f).coerceIn(0f, 0.1f)
        lastFrameAt = now
        phase += dt
        if (scrubbing) { display = target; return dt }
        if (playing && !loading && rate > 0f) {
            // predict: last report + elapsed * rate, then ease display onto it
            val sinceReport = (now - lastReportAt) / 1000f
            val predicted = (target + rate * sinceReport).coerceIn(0f, 1f)
            display += rate * dt
            // gentle correction (time-constant ~0.35s) so reports never jerk it
            val k = 1f - exp(-dt / 0.35f)
            display += (predicted - display) * k
        } else {
            // paused/loading: ease onto the reported position and settle
            val k = 1f - exp(-dt / 0.12f)
            display += (target - display) * k
            if (abs(target - display) < 0.0002f) display = target
        }
        display = display.coerceIn(0f, 1f)
        return dt
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bars.isEmpty() || width == 0) return
        advance(SystemClock.uptimeMillis())
        val barW = 3f * density
        val gap = 2.2f * density
        val step = barW + gap
        val count = ((width + gap) / step).toInt().coerceAtLeast(8)
        val totalW = count * step - gap
        val startX = (width - totalW) / 2f
        val midY = height / 2f
        val maxH = height * 0.92f
        val minH = 3f * density
        // continuous pixel position of the fill front
        val fillX = startX + display * totalW
        val headPos = if (loading) ((phase * 0.42f) % 1.35f - 0.175f) * count else -100f

        for (i in 0 until count) {
            // resample the 160 generated bars onto however many fit the width
            val src = bars[(i.toFloat() / count * bars.size).toInt().coerceIn(0, bars.size - 1)]
            var scale = 1f
            var alpha = 1f
            if (loading) {
                // travelling wave: bars swell and brighten as the shimmer passes,
                // wide gaussian + slow phase so it glides rather than steps
                val d = (i - headPos) / (count * 0.22f)
                val glow = exp(-d * d).toFloat()
                scale = 0.55f + 0.5f * glow + 0.08f * sin(phase * 4.5f - i * 0.22f).toFloat()
                alpha = 0.35f + 0.65f * glow
            } else if (playing) {
                // soft pulse centred on the (continuous) playhead, fading with distance
                val d = abs(startX + i * step + barW / 2f - fillX) / (step * 2.2f)
                if (d < 1.6f) {
                    val fall = exp(-d * d).toFloat()
                    scale = 1f + 0.14f * fall * (0.5f + 0.5f * sin(phase * 7f).toFloat())
                }
            }
            val h = (minH + (maxH - minH) * src * scale).coerceAtMost(height.toFloat())
            val x = startX + i * step
            rect.set(x, midY - h / 2f, x + barW, midY + h / 2f)
            // how much of this bar is behind the fill front, 0..1 (partial fill)
            val fill = ((fillX - x) / barW).coerceIn(0f, 1f)
            if (fill >= 1f) {
                paint.color = accent
                paint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
            } else if (fill <= 0f) {
                paint.color = muted
                paint.alpha = (110 * alpha).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
            } else {
                // muted base, then accent clipped to the filled slice of the bar
                paint.color = muted
                paint.alpha = (110 * alpha).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
                val save = canvas.save()
                canvas.clipRect(x, 0f, x + barW * fill, height.toFloat())
                paint.color = accent
                paint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
                canvas.restoreToCount(save)
            }
        }
        if (loading || playing || abs(target - display) > 0.0002f) {
            postInvalidateOnAnimation() // vsync-paced, only while animating
        } else {
            lastFrameAt = 0L
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width == 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                scrubbing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                target = (event.x / width).coerceIn(0f, 1f)
                display = target
                invalidate()
                onSeek?.invoke(target, false)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                scrubbing = false
                parent?.requestDisallowInterceptTouchEvent(false)
                lastReportAt = 0L // re-estimate rate from fresh reports after seek
                onSeek?.invoke(target, true)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()
}

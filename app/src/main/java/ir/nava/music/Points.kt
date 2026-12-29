package ir.nava.music

import android.content.Context
import android.graphics.*
import android.view.View
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class PointsState(
    val balance: Int, val canSpin: Boolean, val nextSpinAt: Long,
    val serverTime: Long, val reward: Int = 0, val segment: Int = -1,
    val alreadyClaimed: Boolean = false
)

/** Result for the generic authorized-transfer accounting lifecycle.
 * A transfer implementation must verify its own success before committing. */
data class TransferPointsResult(
    val points: PointsState, val ok: Boolean, val transferState: String,
    val error: String, val idempotent: Boolean, val reservationExpiresAt: Long
) {
    val insufficientPoints: Boolean get() = error == "insufficient_points"
}

object Points {
    val rewards = listOf(1, 2, 3, 5, 2, 10, 3, 20)
    private val io = Executors.newSingleThreadExecutor()
    @Volatile var state: PointsState? = null
    @Volatile private var serverOffset = 0L

    fun cached(ctx: Context): Int =
        ctx.getSharedPreferences("nava_points", Context.MODE_PRIVATE).getInt("balance", 0)

    private fun parse(ctx: Context, j: JSONObject?): PointsState? {
        if (j == null || !j.has("balance")) return null
        val st = PointsState(
            j.optInt("balance"), j.optBoolean("canSpin", false),
            j.optLong("nextSpinAt"), j.optLong("serverTime"),
            j.optInt("reward", 0), j.optInt("segment", -1),
            j.optBoolean("alreadyClaimed", false))
        if (st.serverTime > 0) serverOffset = st.serverTime - System.currentTimeMillis()
        state = st
        ctx.getSharedPreferences("nava_points", Context.MODE_PRIVATE).edit()
            .putInt("balance", st.balance).putLong("nextSpinAt", st.nextSpinAt)
            .putBoolean("canSpin", st.canSpin).apply()
        return st
    }

    fun fetch(ctx: Context, done: (PointsState?) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val st = parse(app, Sync.pointsRequest(app, "GET", "/points", null))
            done(st)
        }
    }

    fun spin(ctx: Context, done: (PointsState?) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            // One claim id per attempt; retrying the same claim is idempotent
            // on the server and can never grant the reward twice.
            val claim = "spin-" + UUID.randomUUID().toString()
            var st = parse(app, Sync.pointsRequest(app, "POST", "/wheel/spin",
                JSONObject().put("claimId", claim)))
            if (st == null) st = parse(app, Sync.pointsRequest(app, "POST", "/wheel/spin",
                JSONObject().put("claimId", claim)))
            done(st)
        }
    }

    fun newTransferId(): String = "transfer-" + UUID.randomUUID().toString()

    // Keep the same ID through retries and persist it until the authorized
    // transfer has completed or been cancelled. Never commit merely because
    // a lookup succeeded or a transfer started.
    fun reserveTransfer(ctx: Context, transferId: String, done: (TransferPointsResult?) -> Unit) {
        transfer(ctx, "reserve", transferId, done)
    }

    fun commitTransfer(ctx: Context, transferId: String, done: (TransferPointsResult?) -> Unit) {
        transfer(ctx, "commit", transferId, done)
    }

    fun releaseTransfer(ctx: Context, transferId: String, done: (TransferPointsResult?) -> Unit) {
        transfer(ctx, "release", transferId, done)
    }

    private fun transfer(ctx: Context, action: String, transferId: String,
                         done: (TransferPointsResult?) -> Unit) {
        val app = ctx.applicationContext
        io.execute {
            val body = JSONObject().put("transferId", transferId)
            val path = "/points/transfer/$action"
            var json = Sync.pointsRequest(app, "POST", path, body)
            if (json == null) json = Sync.pointsRequest(app, "POST", path, body)
            val j = json
            val points = parse(app, j)
            val result = if (j != null && points != null && j.has("transferState")) {
                TransferPointsResult(points, j.optBoolean("ok"), j.optString("transferState"),
                    j.optString("error"), j.optBoolean("idempotent"),
                    j.optLong("reservationExpiresAt"))
            } else null
            done(result)
        }
    }

    fun remainingMs(): Long {
        val st = state ?: return 0L
        return (st.nextSpinAt - (System.currentTimeMillis() + serverOffset)).coerceAtLeast(0L)
    }
}

class WheelView(ctx: Context) : View(ctx) {
    var rotationDeg = 0f
        set(v) { field = v; invalidate() }
    private val colors = intArrayOf(
        Color.rgb(255,154,117), Color.rgb(64,66,88), Color.rgb(255,196,86),
        Color.rgb(58,110,120), Color.rgb(255,154,117), Color.rgb(112,78,160),
        Color.rgb(64,66,88), Color.rgb(230,90,90))
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f
        val r = min(width, height) / 2f - 8f
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        text.textSize = r * 0.16f
        for (i in Points.rewards.indices) {
            paint.style = Paint.Style.FILL; paint.color = colors[i]
            canvas.drawArc(rect, -90f + rotationDeg + i * 45f, 44f, true, paint)
            val mid = Math.toRadians((-90f + rotationDeg + i * 45f + 22.5f).toDouble())
            val tx = cx + (r * 0.72f * cos(mid)).toFloat()
            val ty = cy + (r * 0.72f * sin(mid)).toFloat() + text.textSize / 3f
            canvas.drawText(Points.rewards[i].toString(), tx, ty, text)
        }
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 5f
        paint.color = Color.argb(160,255,255,255)
        canvas.drawCircle(cx, cy, r, paint)
        // hub
        paint.style = Paint.Style.FILL; paint.color = Color.rgb(24,25,36)
        canvas.drawCircle(cx, cy, r * 0.24f, paint)
        paint.style = Paint.Style.STROKE; paint.color = Color.rgb(255,154,117); paint.strokeWidth = 4f
        canvas.drawCircle(cx, cy, r * 0.24f, paint)
        text.textSize = r * 0.13f
        canvas.drawText("نوا", cx, cy + text.textSize / 3f, text)
        // pointer at top
        val path = Path().apply {
            moveTo(cx - r * 0.09f, cy - r - 2f); lineTo(cx + r * 0.09f, cy - r - 2f)
            lineTo(cx, cy - r * 0.82f); close()
        }
        paint.style = Paint.Style.FILL; paint.color = Color.WHITE
        canvas.drawPath(path, paint)
    }
}

package ir.nava.music

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** App-themed presentation only; no network or transfer behavior belongs here. */
internal class NavaDialog(
    private val activity: Activity,
    eyebrow: String,
    title: String,
    message: String,
    private val showProgress: Boolean = false,
    cancelable: Boolean = true,
    positive: String? = null,
    negative: String? = null,
    onPositive: (() -> Unit)? = null
) {
    private val ink = Color.rgb(255,255,255)
    private val muted = Color.rgb(190,190,205)
    private val accent = Color.rgb(255,154,117)
    private val surface = Color.rgb(34,35,46)
    private val outline = Color.rgb(61,62,78)
    private val dark = Color.rgb(15,16,22)
    private val dialog = Dialog(activity)
    private var progressBar: ProgressBar? = null
    private lateinit var status: TextView
    private var percentage: TextView? = null

    private fun dp(n: Int) = (activity.resources.displayMetrics.density * n + .5f).toInt()
    private fun round(color: Int, radius: Int, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1),stroke)
        }
    private fun column() = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) =
        TextView(activity).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun LinearLayout.gap(size: Int) = addView(View(activity),
        LinearLayout.LayoutParams(1,dp(size)))
    private fun LinearLayout.full(view: View) = addView(view,
        LinearLayout.LayoutParams(-1,-2))
    private fun button(label: String, primary: Boolean, clicked: () -> Unit) =
        text(label,15,if(primary) dark else ink,true).apply {
            minHeight = dp(48)
            setPadding(dp(12),dp(10),dp(12),dp(10))
            isFocusable = true
            background = RippleDrawable(
                ColorStateList.valueOf(if(primary) 0x33000000 else 0x33ffffff),
                round(if(primary) accent else surface,16,if(primary) Color.TRANSPARENT else outline),
                null
            )
            setOnClickListener { clicked() }
        }

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(false)
        val card = column().apply {
            background = round(surface,26,outline)
            setPadding(dp(22),dp(20),dp(22),dp(20))
        }
        val mark = Glyph(activity,"wave","",accent,32).apply {
            background = round(dark,18)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(mark,LinearLayout.LayoutParams(dp(60),dp(54)))
        card.gap(9)
        card.full(text(eyebrow,12,accent,true))
        card.gap(6)
        card.full(text(title,22,ink,true))
        card.gap(9)
        status = text(message,15,muted).apply {
            setLineSpacing(dp(4).toFloat(),1f)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        card.full(status)

        if (showProgress) {
            card.gap(18)
            val bar = ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                isIndeterminate = true
                progressTintList = ColorStateList.valueOf(accent)
                indeterminateTintList = ColorStateList.valueOf(accent)
                progressBackgroundTintList = ColorStateList.valueOf(outline)
            }
            progressBar = bar
            card.addView(bar, LinearLayout.LayoutParams(-1,dp(8)))
            percentage = text("",12,accent,true).apply { visibility = View.GONE }
            card.gap(7)
            card.full(percentage!!)
        }
        if (positive != null || negative != null) {
            card.gap(20)
            if (positive != null) card.full(button(positive,true) {
                dialog.dismiss()
                onPositive?.invoke()
            })
            if (positive != null && negative != null) card.gap(8)
            if (negative != null) card.full(button(negative,false) { dialog.dismiss() })
        }
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(card,android.widget.FrameLayout.LayoutParams(-1,-2))
        }
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.66f)
        }
    }

    fun show(): NavaDialog {
        if (activity.isFinishing || activity.isDestroyed) return this
        dialog.show()
        val usableWidth = activity.resources.displayMetrics.widthPixels
        dialog.window?.setLayout(minOf(dp(420),(usableWidth-dp(40)).coerceAtLeast(dp(220))),-2)
        return this
    }
    val isShowing: Boolean get() = dialog.isShowing
    fun dismiss() = dialog.dismiss()
    fun setOnDismissListener(listener: () -> Unit) = dialog.setOnDismissListener { listener() }
    fun setMessage(message: String) { status.text = message }
    fun setProgress(value: Int?, message: String) {
        if (status.text.toString() != message) setMessage(message)
        progressBar?.apply {
            isIndeterminate = value == null
            if (value != null) progress = value.coerceIn(0,100)
        }
        percentage?.apply {
            visibility = if(value == null) View.GONE else View.VISIBLE
            if(value != null) text = value.coerceIn(0,100).toString().map {
                if(it in '0'..'9') "۰۱۲۳۴۵۶۷۸۹"[it-'0'] else it
            }.joinToString("") + "٪"
        }
    }
}

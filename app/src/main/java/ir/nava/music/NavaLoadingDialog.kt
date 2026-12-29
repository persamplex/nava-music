package ir.nava.music

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Small app-themed wait indicator. Only presentation; never starts any work. */
internal class NavaLoadingDialog(private val activity: Activity) {
    private val accent = Color.rgb(255,154,117)
    private val surface = Color.rgb(34,35,46)
    private val dialog = Dialog(activity)
    private var onDismiss: (() -> Unit)? = null
    private val mark = Glyph(activity,"wave","در حال جست‌وجو",accent,27)
    private fun dp(n: Int) = (activity.resources.displayMetrics.density * n + .5f).toInt()

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(false)
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(surface)
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1),Color.rgb(61,62,78))
            }
            setPadding(dp(16),dp(18),dp(16),dp(5))
        }
        mark.background = null
        mark.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        card.addView(mark,LinearLayout.LayoutParams(dp(64),dp(64)))
        val cancel = TextView(activity).apply {
            text = "لغو"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(accent)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        }
        card.addView(cancel,LinearLayout.LayoutParams(-1,-2))
        dialog.setContentView(card)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.50f)
        }
        dialog.setOnDismissListener {
            mark.spinner = false
            onDismiss?.invoke()
        }
    }

    fun show(): NavaLoadingDialog {
        if (!activity.isFinishing && !activity.isDestroyed) {
            dialog.show()
            dialog.window?.setLayout(dp(132),-2)
            mark.spinner = true
        }
        return this
    }
    val isShowing get() = dialog.isShowing
    fun dismiss() = dialog.dismiss()
    fun setOnDismissListener(listener: () -> Unit) { onDismiss = listener }
}

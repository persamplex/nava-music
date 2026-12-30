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
    private val success = TextView(activity).apply {
        text = "✓"
        textSize = 34f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(accent)
        gravity = Gravity.CENTER
        contentDescription = "دانلود تأیید شد"
        visibility = View.GONE
    }
    private val cancel: TextView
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
        card.addView(success,LinearLayout.LayoutParams(dp(64),dp(64)))
        cancel = TextView(activity).apply {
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
    /** After a result is chosen, reservation/queueing is already in progress.
        Do not offer a search cancellation which cannot cancel the OS transfer. */
    fun confirming() {
        if (!dialog.isShowing) return
        dialog.setCancelable(false)
        cancel.setOnClickListener(null)
        cancel.isClickable = false
        cancel.isFocusable = false
        cancel.text = "در حال تأیید"
        mark.contentDescription = "در حال تأیید دانلود"
    }
    /** A positive state only after the existing queue callback succeeds. */
    fun confirmed() {
        if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return
        dialog.setCancelable(false)
        mark.spinner = false
        mark.visibility = View.GONE
        success.visibility = View.VISIBLE
        cancel.setOnClickListener(null)
        cancel.isClickable = false
        cancel.isFocusable = false
        cancel.text = "تأیید شد"
        success.scaleX = .80f
        success.scaleY = .80f
        success.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        success.postDelayed({ if (dialog.isShowing) dialog.dismiss() },750L)
    }
    val isShowing get() = dialog.isShowing
    fun dismiss() = dialog.dismiss()
    fun setOnDismissListener(listener: () -> Unit) { onDismiss = listener }
}

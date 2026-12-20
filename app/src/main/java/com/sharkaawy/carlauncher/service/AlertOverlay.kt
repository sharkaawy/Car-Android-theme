package com.sharkaawy.carlauncher.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The alert banner drawn on top of other apps (Google Maps, a video…) while our UI is not on screen.
 * Plain Views on purpose: no Compose lifecycle plumbing in a Service, and it is cheap on a weak head unit.
 */
class AlertOverlay(private val context: Context, private val onDismiss: () -> Unit) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var numberView: TextView? = null
    private var unitView: TextView? = null
    private var adviceView: TextView? = null
    private var shownKey: String? = null

    fun hasPermission(): Boolean = Settings.canDrawOverlays(context)

    /** [title] says what it is about, [number] + [unit] the value that matters, [advice] what to do. Same look as the in-app card. */
    fun show(title: String, number: String, unit: String, advice: String, danger: Boolean, okText: String) {
        if (!hasPermission()) return
        val key = "$danger|$title"
        if (root != null && shownKey == key) {
            // Same alert and severity: only the numbers move.
            numberView?.text = number
            unitView?.text = unit
            adviceView?.text = advice
            return
        }
        hide()

        val dm = context.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val accent = if (danger) 0xFFFF5252.toInt() else 0xFFFFD740.toInt()
        val ink = 0xFF1A1200.toInt()

        val mark = TextView(context).apply {
            text = "!"
            setTextColor(ink)
            textSize = 40f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72))
        }
        val titleView = TextView(context).apply {
            text = title
            setTextColor(accent)
            textSize = 19f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
        }
        val numberTv = TextView(context).apply {
            text = number
            setTextColor(Color.WHITE)
            textSize = 46f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
            setSingleLine()
        }
        val unitTv = TextView(context).apply {
            text = unit
            setTextColor(Color.argb(190, 255, 255, 255))
            textSize = 22f
            setPadding(dp(8), 0, 0, dp(8))
        }
        val numberRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            addView(numberTv)
            addView(unitTv)
            // A card with no number (the check-engine light) just drops that line.
            visibility = if (number.isEmpty()) View.GONE else View.VISIBLE
        }
        val adviceTv = TextView(context).apply {
            text = advice
            setTextColor(Color.WHITE)
            textSize = 20f
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(18), 0, dp(18), 0) }
            addView(titleView)
            addView(numberRow)
            addView(adviceTv)
        }
        val ok = TextView(context).apply {
            text = okText
            setTextColor(ink)
            textSize = 20f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
            setPadding(dp(24), dp(14), dp(24), dp(14))
            background = GradientDrawable().apply { setColor(accent); cornerRadius = dp(16).toFloat() }
            setOnClickListener { onDismiss() }
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
            background = GradientDrawable().apply {
                setColor(0xF2101826.toInt())
                setStroke(dp(3), accent)
                cornerRadius = dp(28).toFloat()
            }
            setPadding(dp(20), dp(16), dp(20), dp(16))
            addView(mark)
            addView(column)
            addView(ok)
        }

        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            minOf((dm.widthPixels * 0.66f).toInt(), dp(860)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            // Not focusable and not modal: touches outside the card still reach the app underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(12)
        }

        try {
            windowManager.addView(card, params)
            root = card
            numberView = numberTv
            unitView = unitTv
            adviceView = adviceTv
            shownKey = key
        } catch (_: RuntimeException) {
            // Permission revoked meanwhile or the window type is refused on this unit: stay silent, the sound still plays.
        }
    }

    fun hide() {
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
        numberView = null
        unitView = null
        adviceView = null
        shownKey = null
    }
}

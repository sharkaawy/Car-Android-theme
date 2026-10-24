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
    private var label: TextView? = null
    private var shownAsDanger = false

    fun hasPermission(): Boolean = Settings.canDrawOverlays(context)

    fun show(message: String, danger: Boolean, okText: String) {
        if (!hasPermission()) return
        if (root != null && shownAsDanger == danger) {
            label?.text = message // same severity: just refresh the number
            return
        }
        hide()

        val dm = context.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val fg = if (danger) Color.WHITE else 0xFF1A1200.toInt()

        val text = TextView(context).apply {
            this.text = message
            setTextColor(fg)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val ok = TextView(context).apply {
            this.text = okText
            setTextColor(fg)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.argb(46, Color.red(fg), Color.green(fg), Color.blue(fg)))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { onDismiss() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
            background = GradientDrawable().apply {
                setColor(if (danger) 0xF2FF5252.toInt() else 0xF2FFD740.toInt())
                cornerRadius = dp(22).toFloat()
            }
            setPadding(dp(20), dp(14), dp(20), dp(14))
            addView(text)
            addView(ok)
        }

        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            (dm.widthPixels * 0.72f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            // Not focusable and not modal: touches outside the banner still reach the app underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(12)
        }

        try {
            windowManager.addView(row, params)
            root = row
            label = text
            shownAsDanger = danger
        } catch (_: RuntimeException) {
            // Permission revoked meanwhile or the window type is refused on this unit: stay silent, the sound still plays.
        }
    }

    fun hide() {
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
        label = null
    }
}

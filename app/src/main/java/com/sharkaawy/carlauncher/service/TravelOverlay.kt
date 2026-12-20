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
import com.sharkaawy.carlauncher.ui.TravelText

/** The travel card (a break, the engine heating, the next prayer) over the navigation app: a calm card at the top, no sound. */
class TravelOverlay(private val context: Context, private val onOk: () -> Unit, private val onLater: () -> Unit) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var shown: TravelText? = null

    fun show(t: TravelText) {
        if (!Settings.canDrawOverlays(context) || t == shown) return
        hide()
        val dm = context.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        fun button(text: String, filled: Boolean, click: () -> Unit) = TextView(context).apply {
            this.text = text
            setTextColor(if (filled) 0xFF10221A.toInt() else Color.WHITE)
            textSize = 18f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply { setColor(if (filled) t.tone else 0x26FFFFFF); cornerRadius = dp(14).toFloat() }
            setOnClickListener { click() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(10), 0, 0, 0) }
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply { text = t.title; setTextColor(t.tone); textSize = 21f; typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD })
            addView(TextView(context).apply { text = t.body; setTextColor(Color.WHITE); textSize = 17f })
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LOCALE
            background = GradientDrawable().apply { setColor(0xF2101826.toInt()); setStroke(dp(2), t.tone); cornerRadius = dp(24).toFloat() }
            setPadding(dp(20), dp(14), dp(16), dp(14))
            addView(texts)
            t.later?.let { addView(button(it, false, onLater)) }
            addView(button(t.ok, true, onOk))
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            minOf((dm.widthPixels * 0.62f).toInt(), dp(820)), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(12) }
        try { windowManager.addView(card, params); root = card; shown = t } catch (_: RuntimeException) { }
    }

    fun hide() {
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
        shown = null
    }
}

package com.sharkaawy.carlauncher.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * The small pill floating over the navigation app: a home button (back to the launcher) with the speed and the time.
 * It can be dragged anywhere; where it was left is remembered. Plain Views, like [AlertOverlay], to stay cheap.
 */
class NavBubble(
    private val context: Context,
    private val spot: () -> Pair<Int, Int>,
    private val saveSpot: (Int, Int) -> Unit,
    private val onHome: () -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var infoView: TextView? = null

    fun hasPermission(): Boolean = Settings.canDrawOverlays(context)

    /** Shows it (or just updates the text when it is already up). */
    fun show(info: String) {
        if (!hasPermission()) return
        root?.let { infoView?.text = info; return }

        val dm = context.resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
        val accent = 0xFFE3A55C.toInt()

        val home = TextView(context).apply {
            text = "⌂"
            textSize = 26f
            typeface = com.sharkaawy.carlauncher.ui.appTypeface(context, true) ?: Typeface.DEFAULT_BOLD
            setTextColor(0xFF2A1A10.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }
        val infoTv = TextView(context).apply {
            text = info
            textSize = 18f
            setTextColor(Color.WHITE)
            setSingleLine()
            setPadding(dp(12), 0, dp(14), 0)
        }
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xE64A2A5E.toInt(), 0xE62A2F5E.toInt())).apply {
                cornerRadius = dp(32).toFloat()
                setStroke(dp(1), 0x66FFFFFF)
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
            addView(home)
            addView(infoTv)
        }

        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val (sx, sy) = spot()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = if (sx >= 0) sx.coerceIn(0, dm.widthPixels - dp(60)) else dp(14)
            y = if (sy >= 0) sy.coerceIn(0, dm.heightPixels - dp(60)) else dm.heightPixels / 2
        }
        dragToMove(pill, lp, dp(8))

        try {
            windowManager.addView(pill, lp)
            root = pill
            params = lp
            infoView = infoTv
        } catch (_: RuntimeException) {
            // Permission revoked meanwhile, or the unit refuses the window type: no button, nothing else breaks.
        }
    }

    /** A short tap goes home; moving the finger more than [slop] drags the pill instead. */
    @SuppressLint("ClickableViewAccessibility")
    private fun dragToMove(view: View, lp: WindowManager.LayoutParams, slop: Int) {
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        lp.x = (startX + dx).toInt().coerceAtLeast(0); lp.y = (startY + dy).toInt().coerceAtLeast(0)
                        runCatching { windowManager.updateViewLayout(v, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (dragging) saveSpot(lp.x, lp.y) else onHome(); true }
                else -> false
            }
        }
    }

    fun hide() {
        root?.let { runCatching { windowManager.removeView(it) } }
        root = null
        params = null
        infoView = null
    }
}

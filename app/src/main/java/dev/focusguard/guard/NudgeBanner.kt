package dev.focusguard.guard

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import dev.focusguard.design.LookStore
import dev.focusguard.design.Mood

/** A small pill at the top of the screen that cannot be touched and leaves by itself. */
class NudgeBanner(private val service: AccessibilityService) {

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val dismiss = Runnable { hide() }

    fun show(message: String) {
        hide()
        val palette = LookStore.read(service).palette(service)
        val row = LinearLayout(service).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(20), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(40).toFloat()
                setColor(palette.surfaceHigh)
                setStroke(dp(1), palette.accent)
            }
        }
        row.addView(NibView(service, palette, Mood.AWAKE, 1), LinearLayout.LayoutParams(dp(52), dp(52)))
        row.addView(
            TextView(service).apply {
                text = message
                setTextColor(palette.text)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(8), 0, 0, 0)
                maxWidth = dp(260)
            },
        )
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(12)
        }
        // The system refuses windows while the service is reconnecting.
        if (runCatching { windowManager.addView(row, params) }.isFailure) return
        view = row
        handler.postDelayed(dismiss, SHOW_MS)
    }

    fun hide() {
        handler.removeCallbacks(dismiss)
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
    }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    private companion object {
        const val SHOW_MS = 4_000L
    }
}

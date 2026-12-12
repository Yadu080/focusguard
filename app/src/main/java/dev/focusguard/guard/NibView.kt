package dev.focusguard.guard

import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import dev.focusguard.design.Mood
import dev.focusguard.design.NibPainter
import dev.focusguard.design.Palette
import dev.focusguard.design.animationsOn

/** Nib as a plain View. Moves for a short while, then rests so a forgotten screen costs nothing. */
class NibView(context: Context, palette: Palette, private val mood: Mood, private val stage: Int) : View(context) {

    private val painter = NibPainter(palette)
    private val startedMs = SystemClock.uptimeMillis()
    private val animated = context.animationsOn()

    fun elapsedSeconds(): Float = (SystemClock.uptimeMillis() - startedMs) / 1000f

    override fun onDraw(canvas: Canvas) {
        val seconds = if (animated) elapsedSeconds() else 0f
        painter.draw(canvas, width.toFloat(), height.toFloat(), seconds, mood, stage)
        if (animated && seconds < ANIMATE_SECONDS) postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val FRAME_MS = 50L
        const val ANIMATE_SECONDS = 30f
    }
}

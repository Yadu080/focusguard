package dev.focusguard.design

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.provider.Settings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class Mood { AWAKE, FOCUS, HAPPY, SLEEPY }

/** False when the phone's "remove animations" setting is on. */
fun Context.animationsOn(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

/**
 * Nib, FocusGuard's own little sprout creature, drawn with plain canvas calls so the block screen
 * and the Compose screens share it. [draw] depends only on the time, mood and growth stage
 * (0 seed to 4 bloom).
 */
class NibPainter(private val palette: Palette) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private var radius = 0f
    private var bodyShader: Shader? = null
    private var glowShader: Shader? = null

    fun draw(canvas: Canvas, width: Float, height: Float, time: Float, mood: Mood, stage: Int) {
        val size = min(width, height)
        val r = size * 0.25f
        if (r != radius) prepare(r)

        val period = when (mood) {
            Mood.FOCUS -> BREATH_SECONDS
            Mood.SLEEPY -> 6.5f
            else -> 3.6f
        }
        val breath = sin(time * TAU / period)
        val hop = if (mood == Mood.HAPPY) -abs(sin(time * 3.2f)) * r * 0.16f else 0f

        canvas.save()
        canvas.translate(width / 2f, height / 2f + size * 0.08f)

        paint.style = Paint.Style.FILL
        paint.color = OPAQUE
        paint.shader = glowShader
        paint.alpha = (200 + 55 * breath).toInt()
        canvas.drawCircle(0f, 0f, r * 1.6f, paint)
        paint.shader = null

        canvas.translate(0f, hop)
        canvas.save()
        canvas.scale(1f - 0.02f * breath, 1f + 0.035f * breath, 0f, r)
        sprout(canvas, r, time, stage.coerceIn(0, 4))
        body(canvas, r)
        face(canvas, r, time, mood)
        canvas.restore()

        when (mood) {
            Mood.HAPPY -> sparkles(canvas, r, time)
            Mood.SLEEPY -> snores(canvas, r, time)
            Mood.FOCUS -> orbit(canvas, r, time)
            Mood.AWAKE -> Unit
        }
        canvas.restore()
    }

    private fun prepare(r: Float) {
        radius = r
        bodyShader = LinearGradient(
            -r, -r, r * 0.6f, r, palette.nibTop, palette.nibBottom, Shader.TileMode.CLAMP,
        )
        glowShader = RadialGradient(
            0f, 0f, r * 1.6f, alpha(palette.nibTop, 70), alpha(palette.nibTop, 0), Shader.TileMode.CLAMP,
        )
    }

    private fun body(canvas: Canvas, r: Float) {
        paint.color = OPAQUE
        paint.shader = bodyShader
        box.set(-r * 0.64f, r * 0.76f, -r * 0.14f, r * 1.1f)
        canvas.drawOval(box, paint)
        box.set(r * 0.14f, r * 0.76f, r * 0.64f, r * 1.1f)
        canvas.drawOval(box, paint)
        // A soft blob, a little wider towards the bottom.
        path.rewind()
        path.moveTo(0f, -r)
        path.cubicTo(r * 0.72f, -r, r * 1.08f, -r * 0.45f, r * 1.08f, r * 0.18f)
        path.cubicTo(r * 1.08f, r * 0.76f, r * 0.66f, r, 0f, r)
        path.cubicTo(-r * 0.66f, r, -r * 1.08f, r * 0.76f, -r * 1.08f, r * 0.18f)
        path.cubicTo(-r * 1.08f, -r * 0.45f, -r * 0.72f, -r, 0f, -r)
        path.close()
        canvas.drawPath(path, paint)
        paint.shader = null

        paint.color = 0x55FFFFFF
        canvas.save()
        canvas.rotate(-30f, -r * 0.48f, -r * 0.62f)
        box.set(-r * 0.7f, -r * 0.74f, -r * 0.26f, -r * 0.5f)
        canvas.drawOval(box, paint)
        canvas.restore()
    }

    private fun face(canvas: Canvas, r: Float, time: Float, mood: Mood) {
        paint.color = CHEEK
        canvas.drawCircle(-r * 0.68f, r * 0.22f, r * 0.13f, paint)
        canvas.drawCircle(r * 0.68f, r * 0.22f, r * 0.13f, paint)

        paint.strokeWidth = r * 0.075f
        paint.strokeCap = Paint.Cap.ROUND
        val blinking = time % 4.2f > 4.05f
        val eyeY = -r * 0.04f
        for (side in intArrayOf(-1, 1)) {
            val x = side * r * 0.36f
            paint.color = INK
            when {
                mood == Mood.HAPPY -> arc(canvas, x, eyeY + r * 0.05f, r * 0.14f, r * 0.13f, 200f, 140f)
                mood == Mood.FOCUS || mood == Mood.SLEEPY ->
                    arc(canvas, x, eyeY - r * 0.03f, r * 0.14f, r * 0.1f, 20f, 140f)
                blinking -> {
                    paint.style = Paint.Style.STROKE
                    canvas.drawLine(x - r * 0.1f, eyeY, x + r * 0.1f, eyeY, paint)
                    paint.style = Paint.Style.FILL
                }
                else -> {
                    canvas.drawCircle(x, eyeY, r * 0.115f, paint)
                    paint.color = OPAQUE_WHITE
                    canvas.drawCircle(x + r * 0.035f, eyeY - r * 0.04f, r * 0.04f, paint)
                }
            }
        }

        paint.color = INK
        val mouthY = r * 0.27f
        when (mood) {
            Mood.AWAKE -> arc(canvas, 0f, mouthY - r * 0.06f, r * 0.17f, r * 0.13f, 30f, 120f)
            Mood.FOCUS -> arc(canvas, 0f, mouthY - r * 0.04f, r * 0.11f, r * 0.08f, 30f, 120f)
            Mood.HAPPY -> {
                box.set(-r * 0.18f, mouthY - r * 0.17f, r * 0.18f, mouthY + r * 0.17f)
                canvas.drawArc(box, 0f, 180f, true, paint)
            }
            Mood.SLEEPY ->
                canvas.drawCircle(0f, mouthY, r * (0.06f + 0.02f * sin(time * TAU / 6.5f)), paint)
        }
    }

    private fun arc(canvas: Canvas, x: Float, y: Float, rx: Float, ry: Float, start: Float, sweep: Float) {
        paint.style = Paint.Style.STROKE
        box.set(x - rx, y - ry, x + rx, y + ry)
        canvas.drawArc(box, start, sweep, false, paint)
        paint.style = Paint.Style.FILL
    }

    private fun sprout(canvas: Canvas, r: Float, time: Float, stage: Int) {
        val length = r * STEM_LENGTHS[stage]
        val sway = sin(time * 1.6f) * r * 0.07f
        val tipY = -r - length

        paint.color = STEM
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.09f
        paint.strokeCap = Paint.Cap.ROUND
        path.rewind()
        path.moveTo(0f, -r * 0.9f)
        path.quadTo(-sway * 0.6f, -r - length * 0.5f, sway, tipY)
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL

        val flutter = sway / r * 60f
        when (stage) {
            0 -> {
                paint.color = LEAF
                canvas.drawCircle(sway, tipY, r * 0.11f, paint)
            }
            1 -> leaf(canvas, sway, tipY, -30f + flutter, r * 0.52f)
            2 -> {
                leaf(canvas, sway, tipY, -28f + flutter, r * 0.52f)
                leaf(canvas, sway, tipY, 208f + flutter, r * 0.46f)
            }
            else -> {
                leaf(canvas, sway * 0.3f, -r - length * 0.45f, -18f + flutter, r * 0.46f)
                leaf(canvas, sway * 0.3f, -r - length * 0.35f, 198f + flutter, r * 0.42f)
                if (stage == 3) {
                    paint.color = PETAL
                    canvas.drawCircle(sway, tipY, r * 0.16f, paint)
                } else {
                    paint.color = PETAL
                    for (i in 0 until 6) {
                        val a = TAU * i / 6 + time * 0.3f
                        canvas.drawCircle(sway + cos(a) * r * 0.16f, tipY + sin(a) * r * 0.16f, r * 0.11f, paint)
                    }
                    paint.color = POLLEN
                    canvas.drawCircle(sway, tipY, r * 0.11f, paint)
                }
            }
        }
    }

    private fun leaf(canvas: Canvas, x: Float, y: Float, angle: Float, length: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angle)
        path.rewind()
        path.moveTo(0f, 0f)
        path.quadTo(length * 0.5f, -length * 0.42f, length, 0f)
        path.quadTo(length * 0.5f, length * 0.42f, 0f, 0f)
        paint.color = LEAF
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private fun sparkles(canvas: Canvas, r: Float, time: Float) {
        paint.color = palette.text
        for (i in 0 until 4) {
            val a = TAU * i / 4 + time * 0.7f
            val x = cos(a) * r * 1.6f
            val y = sin(a) * r * 1.2f
            val s = r * (0.11f + 0.05f * sin(time * 4f + i * 1.7f))
            path.rewind()
            path.moveTo(x, y - s)
            path.quadTo(x, y, x + s, y)
            path.quadTo(x, y, x, y + s)
            path.quadTo(x, y, x - s, y)
            path.quadTo(x, y, x, y - s)
            canvas.drawPath(path, paint)
        }
    }

    private fun snores(canvas: Canvas, r: Float, time: Float) {
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        for (i in 0 until 3) {
            val p = (time * 0.28f + i / 3f) % 1f
            paint.color = alpha(palette.textMuted, (255 * (1f - p)).toInt())
            paint.textSize = r * (0.24f + 0.2f * p)
            canvas.drawText("z", r * (0.95f + 0.55f * p), -r * (0.55f + 0.9f * p), paint)
        }
    }

    private fun orbit(canvas: Canvas, r: Float, time: Float) {
        paint.color = alpha(palette.accentSecond, 210)
        for (i in 0 until 3) {
            val a = time * 0.9f + TAU * i / 3
            canvas.drawCircle(cos(a) * r * 1.5f, r * 0.25f + sin(a) * r * 0.45f, r * 0.06f, paint)
        }
    }

    private fun alpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    companion object {
        /** One calm breath, in and out. The breathing pause follows the same rhythm. */
        const val BREATH_SECONDS = 5.5f

        private val TAU = (2 * PI).toFloat()
        private val STEM_LENGTHS = floatArrayOf(0.12f, 0.4f, 0.46f, 0.6f, 0.66f)
        private val OPAQUE = 0xFF000000.toInt()
        private val OPAQUE_WHITE = 0xFFFFFFFF.toInt()
        private val INK = 0xFF15171C.toInt()
        private val STEM = 0xFF5FBF78.toInt()
        private val LEAF = 0xFF8BE39B.toInt()
        private val PETAL = 0xFFFF9EC4.toInt()
        private val POLLEN = 0xFFFFD54F.toInt()
        private const val CHEEK = 0x77FF6F91
    }
}

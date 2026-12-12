package dev.focusguard.guard

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.focusguard.R
import dev.focusguard.design.LookStore
import dev.focusguard.design.Mood
import dev.focusguard.design.NibPainter
import dev.focusguard.design.Palette
import dev.focusguard.domain.FocusLog
import dev.focusguard.focus.FocusStore
import java.util.Locale
import kotlin.math.cos

/**
 * Full-screen window drawn by the accessibility service, so no "display over other apps"
 * permission is needed. Plain Views on purpose: the guard process never loads a UI toolkit.
 */
class BlockOverlay(private val service: AccessibilityService) {

    enum class Kind {
        /** Today's time is used up. */
        LIMIT,

        /** A focus round is running. */
        FOCUS,

        /** A breath before opening a limited app. */
        PAUSE,

        /** Deep focus: the whole phone. */
        LOCK,

        /** Closed by a schedule. */
        SCHEDULE,

        /** A system page that would switch uninstall protection off. */
        PROTECT,

        /** Messages, while the unlock code is on its way to the contact. */
        CODE,

        /** A limited app while usage access is off and the limits are meant to hold. */
        NO_ACCESS,
    }

    /** What to put up. */
    class Cover(
        val kind: Kind,
        /** The app underneath. */
        val packageName: String,
        val label: CharSequence = "",
        val icon: Drawable? = null,
        /** When it opens again, already formatted. */
        val time: String = "",
        /** When a locked round ends, for the countdown. */
        val untilMs: Long = 0,
        /** The schedule's name, or the emergency contact's. */
        val note: String = "",
        /** The main button: "Done", "Open" after a breath, or "Pause and unlock". */
        val onDone: () -> Unit = {},
        /** "Not now", "Emergency call", "Cancel the code" or "Allow usage access". */
        val onOther: () -> Unit = {},
    )

    private val windowManager = service.getSystemService(WindowManager::class.java)
    private var view: View? = null

    /** The app the screen is currently up for, or null when it is not showing. */
    var blockedPackage: String? = null
        private set

    var kind: Kind? = null
        private set

    /** False when the system would not take the window, as while the service is reconnecting. */
    fun show(cover: Cover): Boolean {
        hide()
        val palette = LookStore.read(service).palette(service)
        val root = build(palette, cover)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
        }
        try {
            windowManager.addView(root, params)
        } catch (e: WindowManager.BadTokenException) {
            Log.w("FocusGuard", "could not show the block screen", e)
            return false
        }
        view = root
        blockedPackage = cover.packageName
        kind = cover.kind
        return true
    }

    fun hide() {
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        blockedPackage = null
        kind = null
    }

    private fun build(palette: Palette, cover: Cover): View {
        val context = service
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(48), dp(28), dp(40))
            isClickable = true
            // A faint glow of the accent from the top.
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(blend(palette.accent, palette.background, 0.16f), palette.background, palette.background),
            )
        }
        root.addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))

        val asleep = cover.kind == Kind.LIMIT || cover.kind == Kind.SCHEDULE || cover.kind == Kind.NO_ACCESS
        val mood = if (asleep) Mood.SLEEPY else Mood.FOCUS
        val stage = FocusLog.stage(FocusStore.history(context).sumOf { it.minutes })
        val nib = NibView(context, palette, mood, stage)
        val size = if (cover.kind == Kind.LOCK) 200 else 240
        root.addView(nib, LinearLayout.LayoutParams(dp(size), dp(size)))

        val overline = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(10))
        }
        cover.icon?.let { icon ->
            overline.addView(
                ImageView(context).apply { setImageDrawable(icon) },
                LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) },
            )
        }
        overline.addView(
            text(overline(cover), 13f, palette.accent, bold = true).apply { letterSpacing = 0.2f },
        )
        root.addView(overline)

        val title = text(title(cover), if (cover.kind == Kind.LOCK) 56f else 30f, palette.text, bold = true)
        if (cover.kind == Kind.LOCK) title.fontFeatureSettings = "tnum"
        root.addView(title)
        root.addView(
            text(message(cover), 16f, palette.textMuted).apply {
                setPadding(0, dp(12), 0, 0)
                setLineSpacing(0f, 1.25f)
            },
        )
        if (cover.kind == Kind.LIMIT) {
            val lines = context.resources.getStringArray(R.array.block_lines)
            root.addView(text(lines.random(), 14f, palette.accentSecond).apply { setPadding(0, dp(18), 0, 0) })
        }
        root.addView(View(context), LinearLayout.LayoutParams(0, 0, 1.2f))

        when (cover.kind) {
            Kind.PAUSE -> {
                breathe(title, nib)
                val open = button(palette, context.getString(R.string.pause_wait, PAUSE_SECONDS), primary = false) {
                    hide()
                    cover.onDone()
                }
                open.isEnabled = false
                open.alpha = 0.5f
                countDown(open, cover.label, PAUSE_SECONDS)
                root.add(button(palette, context.getString(R.string.pause_leave), primary = true) {
                    hide()
                    cover.onOther()
                })
                root.add(open, gap = 12)
            }
            Kind.LOCK -> {
                tick(title, cover.untilMs)
                root.add(holdButton(palette, context.getString(R.string.lock_pause)) {
                    hide()
                    cover.onDone()
                })
                root.add(button(palette, context.getString(R.string.lock_emergency), primary = false) {
                    cover.onOther()
                }, gap = 12)
            }
            else -> {
                root.add(button(palette, context.getString(R.string.done), primary = true) {
                    hide()
                    cover.onDone()
                })
                val second = when (cover.kind) {
                    Kind.CODE -> R.string.code_cancel
                    Kind.NO_ACCESS -> R.string.access_allow
                    else -> null
                }
                if (second != null) {
                    root.add(button(palette, context.getString(second), primary = false) {
                        hide()
                        cover.onOther()
                    }, gap = 12)
                }
            }
        }
        return root
    }

    private fun overline(cover: Cover): CharSequence = when (cover.kind) {
        Kind.LIMIT -> service.getString(R.string.blocked_overline)
        Kind.FOCUS -> service.getString(R.string.focus_overline)
        Kind.PAUSE -> service.getString(R.string.pause_overline)
        Kind.LOCK -> service.getString(R.string.lock_overline)
        Kind.SCHEDULE -> cover.note.uppercase(Locale.getDefault())
        Kind.PROTECT -> service.getString(R.string.protect_overline)
        Kind.CODE -> service.getString(R.string.code_overline)
        Kind.NO_ACCESS -> service.getString(R.string.access_overline)
    }

    private fun title(cover: Cover): CharSequence = when (cover.kind) {
        Kind.LIMIT, Kind.FOCUS, Kind.SCHEDULE, Kind.NO_ACCESS -> cover.label
        Kind.PAUSE -> service.getString(R.string.breathe_in)
        Kind.LOCK -> clock(cover.untilMs - System.currentTimeMillis())
        Kind.PROTECT -> service.getString(R.string.protect_title)
        Kind.CODE -> service.getString(R.string.code_title, contact(cover))
    }

    private fun message(cover: Cover): CharSequence = when (cover.kind) {
        Kind.LIMIT -> service.getString(R.string.blocked_message, cover.time)
        Kind.FOCUS -> service.getString(R.string.focus_message, cover.time)
        Kind.PAUSE -> service.getString(R.string.pause_message, cover.label)
        Kind.LOCK -> service.getString(R.string.lock_message)
        Kind.SCHEDULE ->
            if (cover.time.isEmpty()) service.getString(R.string.schedule_message_open)
            else service.getString(R.string.schedule_message, cover.time)
        Kind.PROTECT -> service.getString(R.string.protect_message, contact(cover))
        Kind.CODE -> service.getString(R.string.code_message, contact(cover))
        Kind.NO_ACCESS -> service.getString(R.string.access_message)
    }

    private fun contact(cover: Cover) =
        cover.note.ifEmpty { service.getString(R.string.protect_contact_fallback) }

    private fun clock(leftMs: Long): String {
        val seconds = (leftMs.coerceAtLeast(0) + 999) / 1_000
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
    }

    private fun tick(title: TextView, untilMs: Long) {
        title.postDelayed(object : Runnable {
            override fun run() {
                if (!title.isAttachedToWindow) return
                title.text = clock(untilMs - System.currentTimeMillis())
                title.postDelayed(this, 1_000 - System.currentTimeMillis() % 1_000)
            }
        }, 1_000)
    }

    /** "Breathe in" and "breathe out", in step with Nib. */
    private fun breathe(title: TextView, nib: NibView) {
        title.postDelayed(object : Runnable {
            override fun run() {
                if (!title.isAttachedToWindow) return
                val rising = cos(nib.elapsedSeconds() * 2 * Math.PI / NibPainter.BREATH_SECONDS) > 0
                title.setText(if (rising) R.string.breathe_in else R.string.breathe_out)
                title.postDelayed(this, 250)
            }
        }, 250)
    }

    private fun countDown(open: Button, appLabel: CharSequence, seconds: Int) {
        open.postDelayed(object : Runnable {
            private var left = seconds
            override fun run() {
                if (!open.isAttachedToWindow) return
                left--
                if (left > 0) {
                    open.text = service.getString(R.string.pause_wait, left)
                    open.postDelayed(this, 1_000)
                } else {
                    open.text = service.getString(R.string.pause_open, appLabel)
                    open.isEnabled = true
                    open.alpha = 1f
                }
            }
        }, 1_000)
    }

    private fun LinearLayout.add(button: View, gap: Int = 0) = addView(
        button,
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)).apply { topMargin = dp(gap) },
    )

    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(29).toFloat()
        setColor(color)
    }

    private fun button(palette: Palette, label: String, primary: Boolean, onClick: () -> Unit): Button =
        Button(service).apply {
            text = label
            isAllCaps = false
            setTextColor(if (primary) palette.onAccent else palette.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            val fill = pill(if (primary) palette.accent else palette.surfaceHigh)
            background = RippleDrawable(ColorStateList.valueOf(0x33000000), fill, null)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    /**
     * A button that has to be held, so unlocking is a decision rather than a reflex. With a screen
     * reader on, where holding is awkward, an ordinary activation does it.
     */
    private fun holdButton(palette: Palette, label: String, onHeld: () -> Unit): Button {
        val filling = ClipDrawable(pill(palette.accent), Gravity.START, ClipDrawable.HORIZONTAL)
        val button = Button(service).apply {
            text = label
            isAllCaps = false
            setTextColor(palette.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = LayerDrawable(arrayOf(pill(palette.surfaceHigh), filling))
            stateListAnimator = null
        }
        var animator: ValueAnimator? = null
        // Timed by itself, not by the animation, which system settings can speed up or switch off.
        val held = Runnable { onHeld() }
        fun release() {
            button.removeCallbacks(held)
            animator?.cancel()
            animator = null
            filling.level = 0
            button.setTextColor(palette.text)
        }
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    release()
                    animator = ValueAnimator.ofInt(0, 10_000).apply {
                        duration = HOLD_MS
                        interpolator = LinearInterpolator()
                        addUpdateListener {
                            filling.level = it.animatedValue as Int
                            if (filling.level > 5_000) button.setTextColor(palette.onAccent)
                        }
                        start()
                    }
                    button.postDelayed(held, HOLD_MS)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
            }
            true
        }
        button.setOnClickListener {
            val manager = service.getSystemService(AccessibilityManager::class.java)
            if (manager.isTouchExplorationEnabled) onHeld()
        }
        return button
    }

    private fun text(value: CharSequence, sizeSp: Float, color: Int, bold: Boolean = false) =
        TextView(service).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()

    private fun blend(over: Int, under: Int, amount: Float): Int {
        fun mix(a: Int, b: Int) = (a * amount + b * (1 - amount)).toInt()
        return Color.rgb(
            mix(Color.red(over), Color.red(under)),
            mix(Color.green(over), Color.green(under)),
            mix(Color.blue(over), Color.blue(under)),
        )
    }

    private companion object {
        const val PAUSE_SECONDS = 6
        const val HOLD_MS = 1_500L
    }
}

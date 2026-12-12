package dev.focusguard.design

import android.content.Context
import android.content.res.Configuration
import java.io.File

/** Every colour a screen needs, as plain ARGB ints the guard process can use without Compose. */
class Palette(
    val dark: Boolean,
    val background: Int,
    val surface: Int,
    val surfaceHigh: Int,
    val outline: Int,
    val text: Int,
    val textMuted: Int,
    val accent: Int,
    val accentSecond: Int,
    val onAccent: Int,
    val warn: Int,
    val danger: Int,
    /** Nib keeps the same bright colours in light and dark. */
    val nibTop: Int,
    val nibBottom: Int,
)

/** The two colour styles, each in a dark and a light version. */
enum class Look(val title: String, val dark: Palette, val light: Palette) {
    OBSIDIAN(
        title = "Obsidian",
        dark = Palette(
            dark = true,
            background = 0xFF000000.toInt(),
            surface = 0xFF101113.toInt(),
            surfaceHigh = 0xFF1B1D21.toInt(),
            outline = 0xFF2A2D32.toInt(),
            text = 0xFFF4F6EF.toInt(),
            textMuted = 0xFF9BA1A8.toInt(),
            accent = 0xFFC8F560.toInt(),
            accentSecond = 0xFF4FE0B0.toInt(),
            onAccent = 0xFF121800.toInt(),
            warn = 0xFFFFB547.toInt(),
            danger = 0xFFFF6B6B.toInt(),
            nibTop = 0xFFC8F560.toInt(),
            nibBottom = 0xFF4FE0B0.toInt(),
        ),
        light = Palette(
            dark = false,
            background = 0xFFF5F6F0.toInt(),
            surface = 0xFFFFFFFF.toInt(),
            surfaceHigh = 0xFFE8EBDF.toInt(),
            outline = 0xFFD3D7C8.toInt(),
            text = 0xFF15170F.toInt(),
            textMuted = 0xFF54594D.toInt(),
            accent = 0xFF3F6A00.toInt(),
            accentSecond = 0xFF006B52.toInt(),
            onAccent = 0xFFFFFFFF.toInt(),
            warn = 0xFF8A5300.toInt(),
            danger = 0xFFBA1A1A.toInt(),
            nibTop = 0xFFBDEB50.toInt(),
            nibBottom = 0xFF43D4A5.toInt(),
        ),
    ),
    AURORA(
        title = "Aurora",
        dark = Palette(
            dark = true,
            background = 0xFF0A0B16.toInt(),
            surface = 0xFF151729.toInt(),
            surfaceHigh = 0xFF20233A.toInt(),
            outline = 0xFF30345A.toInt(),
            text = 0xFFEEF0FF.toInt(),
            textMuted = 0xFFA3A7C6.toInt(),
            accent = 0xFFB197FC.toInt(),
            accentSecond = 0xFF5BB8FF.toInt(),
            onAccent = 0xFF160A33.toInt(),
            warn = 0xFFFBBF24.toInt(),
            danger = 0xFFFB7185.toInt(),
            nibTop = 0xFFB197FC.toInt(),
            nibBottom = 0xFF5BB8FF.toInt(),
        ),
        light = Palette(
            dark = false,
            background = 0xFFF5F4FF.toInt(),
            surface = 0xFFFFFFFF.toInt(),
            surfaceHigh = 0xFFE8E6F9.toInt(),
            outline = 0xFFD4D1EC.toInt(),
            text = 0xFF15132B.toInt(),
            textMuted = 0xFF55526E.toInt(),
            accent = 0xFF5B3FD6.toInt(),
            accentSecond = 0xFF0A62C2.toInt(),
            onAccent = 0xFFFFFFFF.toInt(),
            warn = 0xFF8A5300.toInt(),
            danger = 0xFFB3261E.toInt(),
            nibTop = 0xFFB197FC.toInt(),
            nibBottom = 0xFF5BB8FF.toInt(),
        ),
    ),
}

enum class Mode(val title: String) { DARK("Dark"), LIGHT("Light"), AUTO("Auto") }

/** What the user chose. */
data class Appearance(val look: Look = Look.OBSIDIAN, val mode: Mode = Mode.DARK) {

    fun palette(systemDark: Boolean): Palette {
        val dark = when (mode) {
            Mode.DARK -> true
            Mode.LIGHT -> false
            Mode.AUTO -> systemDark
        }
        return if (dark) look.dark else look.light
    }

    fun palette(context: Context): Palette = palette(
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES,
    )
}

/** The chosen appearance, in a tiny file both processes can read. */
object LookStore {
    private fun file(context: Context) = File(context.filesDir, "look")

    fun read(context: Context): Appearance {
        val saved = runCatching { file(context).readText().split(",") }.getOrDefault(emptyList())
        return Appearance(
            Look.entries.firstOrNull { it.name == saved.getOrNull(0) } ?: Look.OBSIDIAN,
            Mode.entries.firstOrNull { it.name == saved.getOrNull(1) } ?: Mode.DARK,
        )
    }

    fun write(context: Context, appearance: Appearance) {
        runCatching { file(context).writeText("${appearance.look.name},${appearance.mode.name}") }
    }
}

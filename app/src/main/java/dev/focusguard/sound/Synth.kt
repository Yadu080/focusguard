package dev.focusguard.sound

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

enum class Scene(val title: String) {
    DRIFT("Drift"),
    RAIN("Rain"),
    OCEAN("Ocean"),
    CAMPFIRE("Campfire"),
    HUM("Deep hum"),
}

/**
 * Makes every sound from arithmetic: nothing is downloaded or bundled, and there is nothing to
 * license. Output is mono in [-1, 1].
 */
class Synth(private val scene: Scene, private val sampleRate: Int = 44_100, seed: Long = 0x5EED) {

    private var n = 0L
    private var random = seed or 1L
    private var brown = 0f
    private var low = 0f

    /** A short sound that fades away: a raindrop, a crackle or a music-box note. */
    private class Voice {
        var step = 0.0
        var phase = 0.0
        var level = 0f
        var fade = 0f
        var noisy = false
    }

    private val voices = Array(10) { Voice() }

    private val chords = listOf(
        intArrayOf(48, 55, 59, 62, 64),
        intArrayOf(45, 52, 55, 59, 60),
        intArrayOf(41, 48, 52, 57, 60),
        intArrayOf(43, 50, 55, 59, 64),
    ).map { chord -> DoubleArray(chord.size) { hertz(chord[it]) } }

    private val melody = doubleArrayOf(hertz(72), hertz(74), hertz(76), hertz(79), hertz(81), hertz(84))

    fun fill(out: FloatArray) {
        for (i in out.indices) {
            val scenery = when (scene) {
                Scene.DRIFT -> drift()
                Scene.RAIN -> rain()
                Scene.OCEAN -> ocean()
                Scene.CAMPFIRE -> campfire()
                Scene.HUM -> hum()
            }
            out[i] = (scenery + voices()).coerceIn(-1f, 1f)
            n++
        }
    }

    private fun seconds() = n.toDouble() / sampleRate

    private fun white(): Float {
        random = random xor (random shl 13)
        random = random xor (random ushr 7)
        random = random xor (random shl 17)
        return (random ushr 40).toInt() / 8_388_608f - 1f
    }

    private fun unit() = (white() + 1f) * 0.5f

    private fun chance(perSecond: Float) = unit() < perSecond / sampleRate

    private fun between(from: Float, to: Float) = from + unit() * (to - from)

    private fun brownNoise(): Float {
        brown = (brown + 0.02f * white()) / 1.02f
        return brown * 3.5f
    }

    private fun drift(): Float {
        val t = seconds()
        val length = 9.0
        val index = (t / length).toInt()
        val mix = ((t - index * length) / 3.0).coerceAtMost(1.0).toFloat()
        var sound = pad(chords[index % chords.size], t) * mix
        if (mix < 1f && index > 0) sound += pad(chords[(index - 1) % chords.size], t) * (1f - mix)
        if (chance(0.3f)) {
            spawn(melody[(unit() * melody.size).toInt().coerceAtMost(melody.size - 1)], 0.05f, 1.1f)
        }
        val tremolo = 0.85f + 0.15f * sin(2 * PI * 0.17 * t).toFloat()
        return sound * tremolo
    }

    private fun pad(notes: DoubleArray, t: Double): Float {
        var sum = 0.0
        for (note in notes) sum += sin(2 * PI * note * t) + 0.5 * sin(2 * PI * note * 1.004 * t)
        return (sum * 0.028).toFloat()
    }

    private fun rain(): Float {
        val noise = white()
        low += 0.15f * (noise - low)
        if (chance(14f)) spawn(between(1400f, 4200f).toDouble(), between(0.02f, 0.08f), 0.006f)
        return (noise - low) * 0.15f + brownNoise() * 0.35f
    }

    private fun ocean(): Float {
        val t = seconds()
        val first = (0.5 - 0.5 * cos(2 * PI * t / 9.0)).toFloat()
        val second = (0.5 - 0.5 * cos(2 * PI * t / 13.0 + 1.3)).toFloat()
        val wave = first * 0.65f + second * 0.35f
        low += (0.02f + 0.18f * wave * wave) * (white() - low)
        return low * (0.15f + 0.85f * wave * wave) * 1.1f + brownNoise() * 0.22f
    }

    private fun campfire(): Float {
        low += 0.05f * (white() - low)
        if (chance(8f)) spawn(0.0, between(0.05f, 0.3f), between(0.001f, 0.005f), noisy = true)
        return low * 0.6f + brownNoise() * 0.2f
    }

    private fun hum(): Float {
        val t = seconds()
        low += 0.2f * (brownNoise() - low)
        return low * 0.8f + (sin(2 * PI * 55.0 * t) * 0.04 + sin(2 * PI * 82.5 * t) * 0.02).toFloat()
    }

    private fun spawn(frequency: Double, level: Float, length: Float, noisy: Boolean = false) {
        val voice = voices.minByOrNull { it.level } ?: return
        voice.step = 2 * PI * frequency / sampleRate
        voice.phase = 0.0
        voice.level = level
        voice.fade = exp(-1.0 / (length * sampleRate)).toFloat()
        voice.noisy = noisy
    }

    private fun voices(): Float {
        var sum = 0f
        for (voice in voices) {
            if (voice.level < 0.0005f) {
                voice.level = 0f
                continue
            }
            sum += voice.level * if (voice.noisy) white() else sin(voice.phase).toFloat()
            voice.phase += voice.step
            voice.level *= voice.fade
        }
        return sum
    }

    private fun hertz(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)
}

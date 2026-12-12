package dev.focusguard.sound

import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

class SynthTest {

    private fun render(synth: Synth, seconds: Int = 3): FloatArray =
        FloatArray(44_100 * seconds).also(synth::fill)

    private fun loudness(samples: FloatArray) =
        sqrt(samples.sumOf { (it * it).toDouble() } / samples.size)

    @Test fun everySceneIsAudibleAndNeverClips() {
        Scene.entries.forEach { scene ->
            val samples = render(Synth(scene))
            assertTrue("$scene is silent", loudness(samples) > 0.02)
            assertTrue("$scene is too loud", loudness(samples) < 0.45)
            assertTrue("$scene clips", samples.count { it >= 1f || it <= -1f } < 10)
        }
    }
}

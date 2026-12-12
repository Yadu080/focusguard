package dev.focusguard.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.focusguard.R
import dev.focusguard.design.Mood
import dev.focusguard.design.NibPainter
import dev.focusguard.design.animationsOn
import kotlinx.coroutines.delay

private const val FRAME_MS = 40L

/** Nib, moving only while on screen. The time is read while drawing, so nothing recomposes. */
@Composable
fun Nib(mood: Mood, stage: Int, modifier: Modifier = Modifier) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val painter = remember(palette) { NibPainter(palette) }
    var seconds by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(owner) {
        if (!context.animationsOn()) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val start = SystemClock.uptimeMillis()
            while (true) {
                seconds = (SystemClock.uptimeMillis() - start) / 1000f
                delay(FRAME_MS)
            }
        }
    }
    val description = stringResource(R.string.nib_description)
    Canvas(modifier.semantics { contentDescription = description }) {
        drawIntoCanvas { painter.draw(it.nativeCanvas, size.width, size.height, seconds, mood, stage) }
    }
}

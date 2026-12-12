package dev.focusguard.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/** Figures of equal width, so times do not jitter as they change. */
val TextStyle.tabular: TextStyle get() = copy(fontFeatureSettings = "tnum")

val CardShape = RoundedCornerShape(26.dp)

/** A rounded card with a hairline edge. */
@Composable
fun Modifier.card(): Modifier = clip(CardShape)
    .background(MaterialTheme.colorScheme.surfaceContainer)
    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), CardShape)

@Composable
fun UsageRing(
    progress: Float,
    from: Color,
    to: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val sweep by animateFloatAsState(progress.coerceIn(0f, 1f), tween(600), label = "ring")
    val track = MaterialTheme.colorScheme.outline
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val width = 16.dp.toPx()
            val topLeft = Offset(width / 2, width / 2)
            val arc = Size(size.width - width, size.height - width)
            drawArc(track, 0f, 360f, false, topLeft, arc, style = Stroke(width))
            if (sweep > 0f) {
                rotate(-90f) {
                    drawArc(
                        brush = Brush.sweepGradient(0f to from, sweep to to, 1f to from),
                        startAngle = 0f,
                        sweepAngle = 360f * sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arc,
                        style = Stroke(width, cap = StrokeCap.Round),
                    )
                }
            }
        }
        content()
    }
}

@Composable
fun ProgressLine(progress: Float, color: Color, modifier: Modifier = Modifier) {
    val width by animateFloatAsState(progress.coerceIn(0f, 1f), tween(400), label = "line")
    Box(
        modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Box(Modifier.fillMaxWidth(width).fillMaxHeight().clip(CircleShape).background(color))
    }
}

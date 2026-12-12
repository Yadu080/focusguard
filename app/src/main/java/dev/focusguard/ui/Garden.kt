package dev.focusguard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.domain.Durations
import dev.focusguard.domain.FocusDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.cos
import kotlin.math.sin

/** Rounds in a day that make its plant flower. */
private const val BLOOM = 4

/**
 * Four weeks of focus as a garden: each day grows a plant from its rounds, a flower from four,
 * and a day whose only round was given up leaves a wilted stem.
 */
@Composable
fun GardenCard(history: List<FocusDay>, today: Long) {
    val locale = LocalConfiguration.current.locales[0]
    val colors = MaterialTheme.colorScheme
    val bloom = Color(LocalPalette.current.accentSecond)
    val wilt = Color(LocalPalette.current.warn)
    val days = history.associateBy { it.epochDay }
    // Weeks run Monday to Sunday; the last row is this week.
    val monday = today - (LocalDate.ofEpochDay(today).dayOfWeek.value - 1)
    var chosen by rememberSaveable { mutableStateOf(today) }

    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.garden_title), fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach {
                Text(
                    it.getDisplayName(TextStyle.NARROW, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        for (week in 3 downTo 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (column in 0 until 7) {
                    val day = monday - week * 7 + column
                    val plant = days[day]
                    val spoken = describe(day, plant)
                    Canvas(
                        Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(10.dp))
                            .background(
                                if (day == chosen) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainerHigh.copy(
                                    alpha = if (day > today) 0.3f else 0.7f,
                                ),
                            )
                            .selectable(day == chosen, enabled = day <= today, role = Role.Button) { chosen = day }
                            .clearAndSetSemantics { contentDescription = spoken },
                    ) {
                        if (day <= today) plant(plant, colors.primary, bloom, wilt, colors.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(describe(chosen, days[chosen]), style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(R.string.garden_legend),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun describe(day: Long, plant: FocusDay?): String {
    val date = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE d MMM", LocalConfiguration.current.locales[0]))
    if (plant == null || (plant.rounds == 0 && plant.wilted == 0)) return stringResource(R.string.garden_empty_day, date)
    return stringResource(
        R.string.garden_day, date, Durations.format(plant.minutes.toLong()), plant.rounds, plant.wilted,
    )
}

/** Draws one day's plant standing on a little ground line. */
private fun DrawScope.plant(day: FocusDay?, leaf: Color, bloom: Color, wilt: Color, soil: Color) {
    val w = size.width
    val h = size.height
    val ground = h * 0.84f
    drawLine(soil.copy(alpha = 0.5f), Offset(w * 0.22f, ground), Offset(w * 0.78f, ground), w * 0.06f, StrokeCap.Round)
    val rounds = day?.rounds ?: 0
    when {
        rounds > 0 -> {
            val top = ground - h * (0.22f + 0.09f * minOf(rounds, 5))
            val stem = Stroke(w * 0.07f, cap = StrokeCap.Round)
            drawLine(leaf, Offset(w / 2, ground), Offset(w / 2, top), stem.width, StrokeCap.Round)
            val middle = (ground + top) / 2
            leafAt(Offset(w / 2, middle + h * 0.06f), -35f, w * 0.26f, leaf)
            leafAt(Offset(w / 2, middle - h * 0.04f), -145f, w * 0.24f, leaf)
            if (rounds >= BLOOM) {
                repeat(5) { petal ->
                    val angle = petal * 2 * Math.PI / 5
                    drawCircle(bloom, w * 0.11f, Offset(w / 2 + (cos(angle) * w * 0.12f).toFloat(), top + (sin(angle) * w * 0.12f).toFloat()))
                }
                drawCircle(leaf, w * 0.07f, Offset(w / 2, top))
            } else {
                leafAt(Offset(w / 2, top), -90f, w * 0.2f, leaf)
            }
        }
        (day?.wilted ?: 0) > 0 -> {
            val bend = Path().apply {
                moveTo(w / 2, ground)
                quadraticTo(w / 2, ground - h * 0.42f, w * 0.72f, ground - h * 0.3f)
            }
            drawPath(bend, wilt, style = Stroke(w * 0.07f, cap = StrokeCap.Round))
            leafAt(Offset(w * 0.72f, ground - h * 0.3f), 70f, w * 0.22f, wilt)
        }
        else -> drawCircle(soil.copy(alpha = 0.45f), w * 0.05f, Offset(w / 2, ground - w * 0.08f))
    }
}

/** A pointed oval growing from [from] towards [degrees]. */
private fun DrawScope.leafAt(from: Offset, degrees: Float, length: Float, color: Color) {
    rotate(degrees, from) {
        drawOval(color, Offset(from.x, from.y - length * 0.28f), Size(length, length * 0.56f))
    }
}

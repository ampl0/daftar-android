package ir.daftar.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

val ChartPalette = listOf(
    Color(0xFF2F6B57), Color(0xFFB4593B), Color(0xFFD9A44B), Color(0xFF4E6E8E),
    Color(0xFF7A5C99), Color(0xFF3F8F8A), Color(0xFF9E6B4A), Color(0xFF6E8B57),
    Color(0xFFA8577A), Color(0xFF5C7D9E),
)

/** Donut for category shares, with the largest slice's label in the hole. */
@Composable
fun DonutChart(
    slices: List<Pair<String, Long>>,
    centerLabel: String,
    centerValue: String,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.second }
    Box(modifier = modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
        if (total <= 0L) {
            Text("داده‌ای نیست", style = MaterialTheme.typography.bodyMedium)
            return@Box
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            val stroke = 34.dp.toPx()
            val diameter = minOf(size.width, size.height) - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            var start = -90f
            slices.forEachIndexed { index, slice ->
                val sweep = (slice.second.toFloat() / total) * 360f
                drawArc(
                    color = ChartPalette[index % ChartPalette.size],
                    startAngle = start,
                    sweepAngle = maxOf(sweep - 1.2f, 0.4f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(diameter, diameter),
                    style = Stroke(width = stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(centerLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(centerValue, style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Minimal bar chart for a month's daily spending. */
@Composable
fun DayBars(
    values: List<Long>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val max = values.maxOrNull() ?: 0L
    Canvas(modifier = modifier.fillMaxWidth().height(90.dp)) {
        if (values.isEmpty() || max == 0L) return@Canvas
        val gap = 2.dp.toPx()
        val width = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { index, value ->
            val ratio = value.toFloat() / max
            val barHeight = maxOf(size.height * ratio, if (value > 0) 2.dp.toPx() else 0f)
            drawRoundRect(
                color = color.copy(alpha = if (value == 0L) 0.12f else 0.85f),
                topLeft = Offset(index * (width + gap), size.height - barHeight),
                size = Size(width, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(width / 2f, width / 2f),
            )
        }
    }
}

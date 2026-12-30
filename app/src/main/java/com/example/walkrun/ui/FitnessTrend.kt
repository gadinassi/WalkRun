package com.example.walkrun.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.FitnessAge
import com.example.walkrun.data.YearReview
import com.example.walkrun.util.t
import java.time.temporal.ChronoUnit

/** With more points than this, only the first, the youngest and the last get a number. */
private const val LABEL_ALL = 6

/** The fitness age of each month. A younger age is higher, so an improvement goes up. Oldest month on the left. */
@Composable
fun FitnessTrendCard(months: List<FitnessAge.Month>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("📈 גיל הכושר לאורך זמן", "📈 Fitness age over time"), fontWeight = FontWeight.Bold)
            if (months.size < 2) {
                Text(
                    t("הגרף יופיע אחרי שיהיו אימונים בשני חודשים לפחות.", "The chart appears once there are workouts in at least two months."),
                    style = MaterialTheme.typography.bodySmall
                )
                return@Column
            }
            val first = months.first()
            val last = months.last()
            val diff = first.result.age - last.result.age
            fun name(m: FitnessAge.Month) = YearReview.MONTHS[m.month.monthValue - 1]
            Text(
                when {
                    diff > 0 -> t("${last.result.age} ב${name(last)}, לעומת ${first.result.age} ב${name(first)}. נהיית צעיר יותר 🔥",
                        "${last.result.age} in ${name(last)}, from ${first.result.age} in ${name(first)}. You are getting younger 🔥")
                    diff < 0 -> t("${last.result.age} ב${name(last)}, לעומת ${first.result.age} ב${name(first)}. אימון מהיר אחד יכול לשנות את זה 💪",
                        "${last.result.age} in ${name(last)}, from ${first.result.age} in ${name(first)}. One fast workout can change that 💪")
                    else -> t("${last.result.age} ב${name(last)}, כמו ב${name(first)}.", "${last.result.age} in ${name(last)}, the same as in ${name(first)}.")
                },
                style = MaterialTheme.typography.bodyMedium
            )
            TrendLine(months)
            Text(
                t("↑ למעלה = צעיר יותר. לפי האימון הטוב של כל חודש, ולכן חודש של אימונים קלים בלבד נראה מבוגר יותר.",
                    "↑ Higher = younger. From the best workout of each month, so a month of easy workouts only looks older."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TrendLine(months: List<FitnessAge.Month>) {
    val line = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val valueStyle = MaterialTheme.typography.labelLarge.copy(color = ink, fontWeight = FontWeight.Bold)
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val ages = months.map { it.result.age }
    val from = months.first().month
    val span = ChronoUnit.MONTHS.between(from, months.last().month).toInt().coerceAtLeast(1)
    // Which points get a number: all of a few, else the first, the youngest and the last.
    val labeled = if (months.size <= LABEL_ALL) months.indices.toSet() else setOf(0, ages.indices.minBy { ages[it] }, ages.lastIndex)
    val spoken = months.joinToString(", ") { "${it.month.monthValue}/${it.month.year}: ${it.result.age}" }

    Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = spoken }) {
        val side = 18.dp.toPx()
        val top = 26.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val young = ages.min()
        // At least 4 years high, so a change of one year does not look like a jump.
        val range = (ages.max() - young).coerceAtLeast(4).toFloat()
        fun x(i: Int) = side + (size.width - 2 * side) * ChronoUnit.MONTHS.between(from, months[i].month) / span
        fun y(i: Int) = top + (ages[i] - young) / range * (bottom - top - 8.dp.toPx())

        drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), strokeWidth = 1.dp.toPx())
        val path = Path()
        months.indices.forEach { i -> if (i == 0) path.moveTo(x(i), y(i)) else path.lineTo(x(i), y(i)) }
        drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        months.indices.forEach { i ->
            drawCircle(surface, 6.dp.toPx(), Offset(x(i), y(i)))
            drawCircle(line, 4.dp.toPx(), Offset(x(i), y(i)))
            if (i in labeled) {
                val text = measurer.measure("${ages[i]}", valueStyle)
                drawText(text, topLeft = Offset(x(i) - text.size.width / 2f, y(i) - 8.dp.toPx() - text.size.height))
            }
            // Month numbers; a point for each month, or every second one when there are many.
            if (months.size <= 12 || i % 2 == (months.lastIndex % 2)) {
                val m = measurer.measure("${months[i].month.monthValue}", axisStyle)
                drawText(m, topLeft = Offset(x(i) - m.size.width / 2f, bottom + 5.dp.toPx()))
            }
        }
    }
}

package com.example.walkrun.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.walkrun.data.AiAdvice
import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.AiTuning
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.data.YearReview
import com.example.walkrun.tracking.LiveTargets
import com.example.walkrun.util.Format
import com.example.walkrun.util.Lang
import com.example.walkrun.util.TimeText
import com.example.walkrun.util.t
import java.time.LocalDate

/** Walking and running (or the easy and the fast part) in the charts of the plan, for each theme. */
@Composable
private fun walkColor() = if (LocalDarkTheme.current) Color(0xFF4C93EE) else Color(0xFF1E6FD9)

@Composable
private fun runColor() = if (LocalDarkTheme.current) Color(0xFFE0702E) else Color(0xFFD9580F)

/** The words of the AI: where the user stands, what is good, what to improve, and what to watch. */
@Composable
internal fun AdviceCard(a: AiAdvice) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFEDE7F6), contentColor = Color(0xFF2A1B4D))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (a.summary.isNotEmpty()) Text(a.summary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Points("✓", Color(0xFF1B5E20), t("מה טוב", "What is good"), a.good)
            Points("↑", Color(0xFF9A3D00), t("מה לשפר", "What to improve"), a.improve)
            Points("↻", Color(0xFF0D47A1), t("מה השתנה בתוכנית", "What changed in the plan"), a.changes)
            Points("♥", Color(0xFFA3123A), t("בריאות ומניעת פציעות", "Health and injury prevention"), a.care)
            Text(t("נכתב על ידי Gemini. AI יכול לטעות, וזה לא ייעוץ רפואי.", "Written by Gemini. AI can make mistakes, and this is not medical advice."), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Points(mark: String, color: Color, title: String, items: List<String>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = color, fontWeight = FontWeight.Bold)
        items.forEach {
            Row {
                Text(mark, Modifier.width(22.dp).clearAndSetSemantics {}, color = color, fontWeight = FontWeight.Bold)
                Text(it, Modifier.weight(1f))
            }
        }
    }
}

/**
 * The week at a glance: how long each day is, and whether it is a walk or a run. The first day comes first in the reading direction.
 * [before]: the plan before an update; a line marks how long the day was in it, when that changed.
 */
@Composable
internal fun WeekChart(plan: AiPlan, forecast: Forecast?, today: LocalDate, before: AiPlan? = null, isDone: (AiDay) -> Boolean = { false }) {
    // More does not fit: then today and the 7 days ahead, as after an update.
    val days = plan.days.let { l -> if (l.size <= AiPlan.DAYS) l else l.dropWhile { it.date < today }.take(AiPlan.DAYS + 1).ifEmpty { l.takeLast(AiPlan.DAYS) } }
    /** How long the day was before, when it is not about the same now. */
    fun was(d: AiDay): Int? = before?.on(d.date)?.estimatedMinutes?.takeIf { kotlin.math.abs(it - d.estimatedMinutes) >= 3 }
    val most = days.maxOf { maxOf(it.estimatedMinutes, was(it) ?: 0) }.coerceAtLeast(1)
    val ink = MaterialTheme.colorScheme.onSurface
    val walk = walkColor()
    val run = runColor()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("השבוע במבט אחד", "The week at a glance"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                if (days.any { it.type == WorkoutType.WALK }) Key(walk, WorkoutType.WALK.label)
                if (days.any { it.type == WorkoutType.RUN }) Key(run, WorkoutType.RUN.label)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                days.forEach { d ->
                    val name = YearReview.DAYS.getValue(d.date.dayOfWeek)
                    val spoken = "$name: ${d.summary}" + if (d.rest) "" else t(", כ-${d.estimatedMinutes} דקות", ", about ${d.estimatedMinutes} minutes") +
                        (was(d)?.let { t(", לפני העדכון $it", ", $it before the update") } ?: "")
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
                        val high = if (d.rest) 3 else (100 * d.estimatedMinutes / most).coerceAtLeast(6)
                        val line = was(d)?.let { 100 * it / most }
                        // The number belongs to the bar: below the line of before, when there is room.
                        val under = line != null && line - high >= 22
                        val number: @Composable (Modifier) -> Unit = { Text(if (d.rest) "" else "${d.estimatedMinutes}", it, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) }
                        if (!under) number(Modifier)
                        Box(Modifier.width(32.dp).height(maxOf(high, line ?: 0).dp + 1.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier.width(22.dp).height(high.dp)
                                    .background(
                                        when (d.type) { null -> MaterialTheme.colorScheme.outlineVariant; WorkoutType.WALK -> walk; WorkoutType.RUN -> run },
                                        if (d.rest) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
                                    )
                            )
                            if (under) number(Modifier.align(Alignment.BottomCenter).padding(bottom = high.dp))
                            // How long the day was before the update.
                            if (line != null) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = line.dp).width(32.dp).height(2.dp).background(ink))
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        // The full names of the days are too long in English.
                        Text(if (Lang.isHebrew) name else name.take(3), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = if (d.date == today) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
                        Text("${d.date.dayOfMonth}/${d.date.monthValue}", style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1)
                        Text(if (isDone(d)) "✓" else if (d.rest) " " else forecast?.get(d.date)?.icon ?: " ", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(t("דקות בכל יום, בערך.", "Minutes on each day, about.") + if (days.any { was(it) != null }) t(" הקו: לפני העדכון.", " The line: before the update.") else "", style = MaterialTheme.typography.bodySmall, color = muted)
        }
    }
}

@Composable
private fun Key(color: Color, name: String) {
    Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(name, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

/** What an update does to the plan: each day that is not as it was, before and after. */
@Composable
internal fun ChangesCard(changes: List<AiPlan.Change>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (changes.isEmpty()) t("↻ אין שינוי", "↻ No change") else t("↻ מה משתנה", "↻ What changes"), fontWeight = FontWeight.Bold)
            if (changes.isEmpty()) Text(t("הימים הבאים נשארים כמו שהיו.", "The next days stay as they were."))
            changes.forEach { c ->
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(dayName(c.after.date), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val m = c.minutes
                        Text(
                            when {
                                c.before == null -> t("יום חדש", "New day")
                                c.after.rest -> t("במקום אימון", "Instead of a workout")
                                m <= -3 -> t("▼ קצר ב-${-m} דק'", "▼ ${-m} min shorter")
                                m >= 3 -> t("▲ ארוך ב-$m דק'", "▲ $m min longer")
                                else -> t("אותו אורך", "Same length")
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    c.before?.let { b ->
                        Text(b.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
                        // The same workout with other values for the voice.
                        if (b.summary == c.after.summary && b.guide.isNotEmpty()) Text(b.guide, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
                    }
                    Text(c.after.summary, fontWeight = FontWeight.Bold)
                    if (c.after.guide.isNotEmpty() && c.before?.guide != c.after.guide) Text(c.after.guide, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** The rounds of a workout along its time: warm-up, fast and easy parts, cool-down. The fast parts are higher. */
@Composable
internal fun RoundsStrip(r: AiDay.Rounds) {
    val fast = runColor()
    val easy = walkColor()
    val spoken = t("חימום ${r.warmupMin} דקות, ${r.repeats} סבבים, שחרור ${r.cooldownMin} דקות", "Warm-up ${r.warmupMin} minutes, ${r.repeats} rounds, cool-down ${r.cooldownMin} minutes")
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = spoken }) {
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val gap = 1.dp.toPx()
            val scale = size.width / r.totalSec
            var at = 0
            fun part(sec: Int, color: Color, high: Float) {
                if (sec <= 0) return
                val w = (sec * scale - gap).coerceAtLeast(1f)
                val x = at * scale
                val h = size.height * high
                drawRoundRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x - w else x, size.height - h), Size(w, h), CornerRadius(minOf(2.dp.toPx(), w / 2)))
                at += sec
            }
            part(r.warmupMin * 60, easy, 0.4f)
            repeat(r.repeats) { i ->
                part(r.workSec, fast, 1f)
                if (i < r.repeats - 1) part(r.restSec, easy, 0.4f)
            }
            part(r.cooldownMin * 60, easy, 0.4f)
        }
        Text(
            t("חימום ${r.warmupMin} דק' · ${r.repeats} סבבים · שחרור ${r.cooldownMin} דק' · סה\"כ ${r.totalSec / 60} דק'", "Warm-up ${r.warmupMin} min · ${r.repeats} rounds · cool-down ${r.cooldownMin} min · ${r.totalSec / 60} min in all"),
            Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** What the plan changes in the training settings of the app: each value before and after. */
@Composable
internal fun TuningCard(changes: List<AiTuning.Change>, on: Boolean, onSwitch: (Boolean) -> Unit) {
    if (changes.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("⚙️ עדכון הגדרות האימון", "⚙️ Update the training settings"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Switch(checked = on, onCheckedChange = onSwitch)
            }
            if (on) {
                changes.forEach { c ->
                    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                        Text(c.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.before, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(t("  ←  ", "  →  "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(c.after, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(
                    t("כך גם אימון חופשי ישתמש בערכים האלה. אינטרוולים והתראת קצב נשארים מופעלים או כבויים כמו שבחרת בהגדרות.",
                        "Then a free workout uses these values too. Intervals and the pace alert stay on or off, as you chose in the settings."),
                    style = MaterialTheme.typography.bodySmall
                )
            } else Text(t("ההגדרות יישארו כמו שהן. הערכים יחולו רק באימונים של התוכנית.", "The settings stay as they are. The values apply only in the workouts of the plan."), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The voice follows the values of the plan during its workouts. */
@Composable
internal fun GuideCard(on: Boolean, onSwitch: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(t("🗣 הנחיה בקול לפי התוכנית", "🗣 Voice guidance by the plan"), fontWeight = FontWeight.Bold)
                Text(
                    t("באימונים של התוכנית: הקצב של כל סבב, הודעה כשהקצב או הדופק יוצאים מהטווח, ודיווח בתדירות שבתוכנית.",
                        "In the workouts of the plan: the pace of each round, a message when the pace or the heart rate is out of range, and reports as often as the plan says."),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(checked = on, onCheckedChange = onSwitch)
        }
    }
}

/** During a workout of the plan: the pace and the heart rate now, against what the plan asks for. */
@Composable
internal fun TargetGauges(target: LiveTargets, paceSec: Double?, pulse: Int?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (target.hasPace) {
            val fast = target.fastSec
            val slow = target.slowSec
            val side = paceSec?.let { target.paceSide(it) }
            Gauge(
                name = t("קצב", "Pace"),
                goal = if (fast != null && slow != null) "${TimeText.mmss(fast)}-${TimeText.mmss(slow)}" else t("לא מהר מ-${TimeText.mmss(fast ?: 0)}", "not faster than ${TimeText.mmss(fast ?: 0)}"),
                now = paceSec?.let { Format.pace(it) },
                status = when (side) { null -> null; 0 -> t("לפי התוכנית", "as planned"); 1 -> t("מהר מדי", "too fast"); else -> t("לאט מדי", "too slow") },
                good = side == 0,
                // Slow to fast, so a higher speed is further along.
                low = slow?.let { -it.toFloat() }, high = -(fast ?: 0).toFloat(), value = paceSec?.let { -it.toFloat() }
            )
        }
        if (target.hasPulse && pulse != null) {
            val low = target.pulseMin
            val high = target.pulseMax ?: 0
            val side = target.pulseSide(pulse)
            Gauge(
                name = t("דופק", "Heart rate"), goal = if (low != null) "$low-$high" else t("עד $high", "up to $high"), now = "$pulse",
                status = when (side) { 0 -> t("לפי התוכנית", "as planned"); 1 -> t("גבוה מדי", "too high"); else -> t("נמוך", "low") },
                good = side == 0, low = low?.toFloat(), high = high.toFloat(), value = pulse.toFloat()
            )
        }
    }
}

/** The range of the plan as a band, and a mark where the value is now. [low] null = only a top, and then there is no band. */
@Composable
private fun Gauge(name: String, goal: String, now: String?, status: String?, good: Boolean, low: Float?, high: Float, value: Float?) {
    val band = if (LocalDarkTheme.current) Color(0xFF66BB6A) else StartGreen
    val off = runColor()
    val track = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val ring = MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("🎯 $name $goal", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (now != null && status != null) Text("${if (good) "✓" else "!"} $now · $status", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = if (good) band else off)
        }
        if (low != null) Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(14.dp)) {
            // The band takes the middle third.
            val width = high - low
            fun x(v: Float): Float = (((v - (low - width)) / (3 * width)).coerceIn(0.02f, 0.98f) * size.width).let { if (layoutDirection == LayoutDirection.Rtl) size.width - it else it }
            val h = 6.dp.toPx()
            val y = (size.height - h) / 2
            drawRoundRect(track, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(band, Offset(minOf(x(low), x(high)), y), Size(size.width / 3, h), CornerRadius(h / 2))
            if (value != null) {
                drawCircle(ring, size.height / 2, Offset(x(value), size.height / 2))
                drawCircle(if (good) ink else off, size.height / 2 - 2.dp.toPx(), Offset(x(value), size.height / 2))
            }
        }
    }
}

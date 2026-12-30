package com.example.walkrun.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Bmi
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WeightEntity
import com.example.walkrun.data.WeightLog
import com.example.walkrun.util.t
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.floor

private const val DAY_MS = 86_400_000L
private const val SHORT_LIST = 10

/** The weight log: the weight now with the BMI, a chart, and all the weighings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightScreen(app: WalkRunApp, onBack: () -> Unit, onSettings: () -> Unit) {
    val scope = rememberCoroutineScope()
    val log by app.weights.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val configured by app.settings.profileConfigured.collectAsStateWithLifecycle(initialValue = true)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WeightEntity?>(null) }
    var showAll by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(title = { Text(t("⚖️ משקל ו-BMI", "⚖️ Weight and BMI")) }, navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WeightNow(log, profile, configured, onSettings)
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(t("+ הוספת שקילה", "+ Add a weighing")) }
            ExternalWeightRow(app) {}
            if (log.size >= 2) WeightChartCard(log)
            if (log.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(t("כל השקילות", "All weighings"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
                    val newest = log.asReversed()
                    (if (showAll) newest else newest.take(SHORT_LIST)).forEachIndexed { i, w ->
                        if (i > 0) HorizontalDivider()
                        WeightRow(w, newest.getOrNull(i + 1)) { editing = w }
                    }
                    if (!showAll && newest.size > SHORT_LIST) TextButton(onClick = { showAll = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(t("הצגת כל ${newest.size} השקילות", "Show all ${newest.size} weighings"))
                    }
                }
            }
            AboutBmi()
        }
    }

    if (adding) WeighingDialog(null, log.lastOrNull()?.kg ?: profile.weightKg, onClose = { adding = false }, onDelete = null) { date, kg ->
        adding = false
        scope.launch { app.weights.add(date, kg) }
    }
    editing?.let { w ->
        WeighingDialog(w.date, w.kg, onClose = { editing = null }, onDelete = { editing = null; scope.launch { app.weights.delete(w) } }) { date, kg ->
            editing = null
            scope.launch { app.weights.add(date, kg) }
        }
    }
}

/** Statistics: the weight and the BMI in short. A tap opens the log. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightCard(app: WalkRunApp, onOpen: () -> Unit) {
    val log by app.weights.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val configured by app.settings.profileConfigured.collectAsStateWithLifecycle(initialValue = true)
    WeightSummary(log, profile, configured, onOpen)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeightSummary(log: List<WeightEntity>, profile: UserProfile, configured: Boolean, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("⚖️ משקל ו-BMI", "⚖️ Weight and BMI"), fontWeight = FontWeight.Bold)
                val kg = log.lastOrNull()?.kg ?: profile.weightKg.takeIf { configured }
                if (kg == null) Text(t("הוסף שקילה כדי להתחיל לעקוב.", "Add a weighing to start."), style = MaterialTheme.typography.bodyMedium)
                else Text(
                    listOfNotNull(t("${WeightLog.num(kg)} ק\"ג", "${WeightLog.num(kg)} kg"), if (configured) bmiText(kg, profile) else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodyLarge
                )
                WeightLog.change(log)?.let { Text(changeText(it), style = MaterialTheme.typography.bodySmall) }
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** "BMI 26.9, עודף משקל". Children are not measured by the limits for adults, so they get the number alone. */
private fun bmiText(kg: Double, p: UserProfile): String {
    val bmi = Bmi.of(kg, p.heightCm)
    return "BMI ${WeightLog.num(bmi)}" + if (p.age >= Bmi.MIN_AGE) ", ${Bmi.category(bmi).label}" else ""
}

private fun changeText(c: WeightLog.Change): String {
    val since = "${c.since.dayOfMonth}/${c.since.monthValue}" + if (c.since.year != LocalDate.now().year) "/${c.since.year}" else ""
    return if (c.kg == 0.0) t("בלי שינוי מאז $since", "No change since $since")
    else t("${kotlin.math.abs(c.kg).let { WeightLog.num(it) }} ק\"ג ${if (c.kg > 0) "יותר" else "פחות"} מאז $since",
        "${WeightLog.num(kotlin.math.abs(c.kg))} kg ${if (c.kg > 0) "more" else "less"} since $since")
}

@Composable
internal fun WeightNow(log: List<WeightEntity>, profile: UserProfile, configured: Boolean, onSettings: () -> Unit) {
    val last = log.lastOrNull()
    val kg = last?.kg ?: profile.weightKg.takeIf { configured }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (kg == null) {
                Text(t("עוד אין שקילות.", "No weighings yet."), style = MaterialTheme.typography.titleMedium)
                return@Column
            }
            Text(t("${WeightLog.num(kg)} ק\"ג", "${WeightLog.num(kg)} kg"), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(
                if (last != null) t("נשקל ביום ${dayName(last.date)}", "Weighed on ${dayName(last.date)}") else t("המשקל מההגדרות", "The weight from Settings"),
                style = MaterialTheme.typography.bodySmall
            )
            WeightLog.change(log)?.let { Text(changeText(it), style = MaterialTheme.typography.bodyMedium) }
            if (!configured) {
                Text(t("כדי לחשב BMI צריך גובה ותאריך לידה.", "The BMI needs your height and date of birth."), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onSettings) { Text(t("הזנה בהגדרות", "Enter them in Settings")) }
                return@Column
            }
            val bmi = Bmi.of(kg, profile.heightCm)
            Text(bmiText(kg, profile), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (profile.age < Bmi.MIN_AGE) {
                Text(t("מתחת לגיל 18 ה-BMI נבדק לפי טבלאות של גיל ומין, עם רופא. לכן לא מוצג כאן טווח.",
                    "Under 18, BMI is read from charts for age and sex, with a doctor. That is why no range is shown here."), style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            BmiScale(bmi)
            val r = Bmi.healthyRange(profile.heightCm)
            Text(t("הטווח התקין לגובה ${profile.heightCm} ס\"מ: ${WeightLog.num(r.start)} עד ${WeightLog.num(r.endInclusive)} ק\"ג.",
                "The healthy range for ${profile.heightCm} cm: ${WeightLog.num(r.start)} to ${WeightLog.num(r.endInclusive)} kg."), style = MaterialTheme.typography.bodySmall)
            if (Bmi.category(bmi).let { it == Bmi.Category.UNDER || it == Bmi.Category.OBESE }) Text(
                t("רופא או דיאטנית יכולים לעזור להבין מה מתאים לך.", "A doctor or a dietitian can help you see what suits you."),
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Where the BMI is among the four ranges. The numbers go up from left to right, also in Hebrew. */
@Composable
internal fun BmiScale(bmi: Double) {
    val from = 15.0
    val to = 40.0
    val parts = listOf(
        Triple(from, Bmi.HEALTHY_FROM, Color(0xFF5C93D6)), Triple(Bmi.HEALTHY_FROM, Bmi.OVER_FROM, Color(0xFF3C9A46)),
        Triple(Bmi.OVER_FROM, Bmi.OBESE_FROM, Color(0xFFF0A92B)), Triple(Bmi.OBESE_FROM, to, Color(0xFFDB5A34))
    )
    val ink = MaterialTheme.colorScheme.onPrimaryContainer
    val style = MaterialTheme.typography.labelMedium.copy(color = ink)
    val measurer = rememberTextMeasurer()
    val spoken = "BMI ${WeightLog.num(bmi)}, ${Bmi.category(bmi).label}"
    Canvas(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = spoken }) {
        fun x(v: Double) = ((v.coerceIn(from, to) - from) / (to - from) * size.width).toFloat()
        val top = 14.dp.toPx()
        val h = 12.dp.toPx()
        val gap = 2.dp.toPx()
        parts.forEach { (a, b, c) ->
            drawRoundRect(c, Offset(x(a) + gap / 2, top), Size(x(b) - x(a) - gap, h), CornerRadius(3.dp.toPx()))
        }
        listOf(Bmi.HEALTHY_FROM to "18.5", Bmi.OVER_FROM to "25", Bmi.OBESE_FROM to "30").forEach { (v, s) ->
            val m = measurer.measure(s, style)
            drawText(m, topLeft = Offset(x(v) - m.size.width / 2f, top + h + 4.dp.toPx()))
        }
        // The marker: a triangle above the bar and a line through it.
        val mx = x(bmi).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
        val tri = Path().apply {
            moveTo(mx - 6.dp.toPx(), 2.dp.toPx()); lineTo(mx + 6.dp.toPx(), 2.dp.toPx()); lineTo(mx, 11.dp.toPx()); close()
        }
        drawPath(tri, ink)
        drawLine(ink, Offset(mx, 9.dp.toPx()), Offset(mx, top + h), strokeWidth = 2.dp.toPx())
    }
}

private enum class Range(val days: Long?) {
    QUARTER(91), YEAR(365), ALL(null);

    val label: String get() = when (this) { QUARTER -> t("3 חודשים", "3 months"); YEAR -> t("שנה", "Year"); ALL -> t("הכל", "All") }
}

@Composable
internal fun WeightChartCard(log: List<WeightEntity>) {
    // The shortest range that has something to show.
    val last = log.last().day
    fun of(r: Range) = r.days?.let { d -> log.filter { it.day >= last - d } } ?: log
    var chosen by rememberSaveable { mutableStateOf<Range?>(null) }
    val range = chosen ?: Range.entries.first { of(it).size >= 2 }
    val shown = of(range)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("📉 המשקל לאורך זמן (ק\"ג)", "📉 Weight over time (kg)"), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Range.entries.forEach { r -> FilterChip(r == range, { chosen = r }, { Text(r.label) }, colors = strongChips()) }
            }
            if (shown.size < 2) Text(t("בטווח הזה יש רק שקילה אחת.", "There is only one weighing in this range."), style = MaterialTheme.typography.bodySmall)
            else WeightLine(shown)
        }
    }
}

/** A step of 1, 2, 5 or 10 kg, so there are at most four lines. */
private fun step(span: Double): Double = listOf(1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { span / it <= 3.0 } ?: 50.0

@Composable
private fun WeightLine(log: List<WeightEntity>) {
    val line = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceContainerHighest
    val grid = MaterialTheme.colorScheme.outlineVariant
    val value = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
    val axis = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val first = log.first()
    val last = log.last()
    val spoken = t("מ-${WeightLog.num(first.kg)} ק\"ג ל-${WeightLog.num(last.kg)} ק\"ג", "From ${WeightLog.num(first.kg)} kg to ${WeightLog.num(last.kg)} kg")
    // At least 3 kg high, so a normal change from day to day does not look like a jump.
    val min = log.minOf { it.kg }
    val max = log.maxOf { it.kg }
    val pad = ((3.0 - (max - min)) / 2).coerceAtLeast(0.3)
    val tick = step(max - min + 2 * pad)
    var low = floor((min - pad) / tick) * tick
    var high = ceil((max + pad) / tick) * tick
    // Room for the numbers above and below the line.
    while (high - max < 0.15 * (high - low)) high += tick
    while (min - low < 0.22 * (high - low)) low -= tick

    Canvas(Modifier.fillMaxWidth().height(190.dp).semantics { contentDescription = spoken }) {
        val left = 34.dp.toPx()
        val right = size.width - 18.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val days = (last.day - first.day).coerceAtLeast(1).toFloat()
        fun x(w: WeightEntity) = left + 10.dp.toPx() + (right - left - 10.dp.toPx()) * (w.day - first.day) / days
        fun y(kg: Double) = (bottom - (kg - low) / (high - low) * (bottom - top)).toFloat()

        var v = low
        while (v <= high + 1e-6) {
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), strokeWidth = 1.dp.toPx())
            val m = measurer.measure(v.toInt().toString(), axis)
            drawText(m, topLeft = Offset(left - 6.dp.toPx() - m.size.width, y(v) - m.size.height / 2f))
            v += tick
        }
        val path = Path()
        log.forEachIndexed { i, w -> if (i == 0) path.moveTo(x(w), y(w.kg)) else path.lineTo(x(w), y(w.kg)) }
        drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        // With many weighings, only the ends are marked.
        log.filterIndexed { i, _ -> log.size <= 20 || i == 0 || i == log.lastIndex }.forEach { w ->
            drawCircle(surface, 6.dp.toPx(), Offset(x(w), y(w.kg)))
            drawCircle(line, 4.dp.toPx(), Offset(x(w), y(w.kg)))
        }
        listOf(first, last).forEach { w ->
            val m = measurer.measure(WeightLog.num(w.kg), value)
            // Above the point, or below it when the line comes from above.
            val next = if (w === first) log[1] else log[log.lastIndex - 1]
            val up = next.kg <= w.kg
            val ty = if (up) y(w.kg) - 8.dp.toPx() - m.size.height else y(w.kg) + 8.dp.toPx()
            drawText(m, topLeft = Offset((x(w) - m.size.width / 2f).coerceIn(left, size.width - m.size.width), ty.coerceIn(0f, bottom - m.size.height)))
            val d = measurer.measure("${w.date.dayOfMonth}/${w.date.monthValue}" + if (first.date.year != last.date.year) "/${w.date.year % 100}" else "", axis)
            drawText(d, topLeft = Offset((x(w) - d.size.width / 2f).coerceIn(left, size.width - d.size.width), bottom + 6.dp.toPx()))
        }
    }
}

@Composable
internal fun WeightRow(w: WeightEntity, before: WeightEntity?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("${WeightLog.num(w.kg)} ק\"ג", "${WeightLog.num(w.kg)} kg"), fontWeight = FontWeight.Bold)
            Text(
                dayName(w.date) + (if (w.date.year != LocalDate.now().year) "/${w.date.year}" else "") + (w.source?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Left to right, so the sign stays before the number in Hebrew too.
        before?.let { Text("\u200e" + WeightLog.signed(Math.round((w.kg - it.kg) * 10) / 10.0), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
internal fun AboutBmi() {
    Text(
        t("BMI הוא המשקל בק\"ג חלקי הגובה במטרים בריבוע. הטווחים הם של ארגון הבריאות העולמי, למבוגרים. המדד לא מבדיל בין שריר לשומן, " +
            "ולא מתאים בהיריון. זה מידע כללי ולא אבחנה.",
            "BMI is the weight in kg divided by the height in meters squared. The ranges are of the World Health Organization, for adults. " +
                "It does not tell muscle from fat, and it does not fit pregnancy. This is general information, not a diagnosis."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Add a weighing ([date] null: today, and the date can be changed), or change and delete one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeighingDialog(date: LocalDate?, kg: Double, onClose: () -> Unit, onDelete: (() -> Unit)?, onSave: (LocalDate, Double) -> Unit) {
    var text by rememberSaveable { mutableStateOf(WeightLog.num(kg)) }
    var day by rememberSaveable { mutableStateOf((date ?: LocalDate.now()).toEpochDay()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val value = text.replace(',', '.').toDoubleOrNull()?.takeIf { it in WeightLog.RANGE }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (date == null) t("שקילה חדשה", "New weighing") else dayName(date)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(t("משקל (ק\"ג)", "Weight (kg)"), text, decimal = true, step = 0.1, min = WeightLog.RANGE.start, max = WeightLog.RANGE.endInclusive) { text = it }
                if (value == null) Text(t("ערך בין 30 ל-250 ק\"ג.", "A value between 30 and 250 kg."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (date == null) TextButton(onClick = { picking = true }) {
                    val d = LocalDate.ofEpochDay(day)
                    Text(if (d == LocalDate.now()) t("📅 היום · שינוי תאריך", "📅 Today · change the date") else t("📅 ${dayName(d)} · שינוי תאריך", "📅 ${dayName(d)} · change the date"))
                }
                if (onDelete != null) TextButton(onClick = onDelete) { Text(t("מחיקת השקילה", "Delete this weighing"), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = value != null, onClick = { onSave(LocalDate.ofEpochDay(day), value!!) }) { Text(t("שמירה", "Save")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(t("ביטול", "Cancel")) } }
    )
    if (picking) {
        // The date picker works in UTC milliseconds at midnight.
        val today = LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = day * DAY_MS, yearRange = (today.year - 20)..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.toEpochDay() * DAY_MS
                override fun isSelectableYear(year: Int) = year <= today.year
            }
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { day = it / DAY_MS }; picking = false }) { Text(t("אישור", "OK")) } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(t("ביטול", "Cancel")) } }
        ) { DatePicker(state = state) }
    }
}

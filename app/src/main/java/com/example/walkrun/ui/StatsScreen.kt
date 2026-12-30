package com.example.walkrun.ui

import com.example.walkrun.util.t
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Analysis
import com.example.walkrun.data.ReportSettings
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

private val MONTHS: List<String>
    get() = if (com.example.walkrun.util.Lang.isHebrew) listOf(
        "ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני",
        "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר"
    ) else listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
private val WEEKDAYS: List<String>
    get() = if (com.example.walkrun.util.Lang.isHebrew) listOf("א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "ש׳")
    else listOf("S", "M", "T", "W", "T", "F", "S")

/** Calendar of workout days, streaks, and the monthly trend. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(app: WalkRunApp, onBack: () -> Unit, onYear: () -> Unit = {}, onBadges: () -> Unit = {}, onRecords: () -> Unit = {}, onAiPlan: () -> Unit = {}, onWeight: () -> Unit = {}) {
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val reports by app.settings.reports.collectAsStateWithLifecycle(initialValue = ReportSettings())
    var month by remember { mutableStateOf(YearMonth.now()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("לוח שנה וסטטיסטיקה", "Calendar & stats")) },
                navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val s = Analysis.streaks(workouts, reports.weeklyGoalKm)
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    StreakItem("🔥 ${s.currentDays}", t("ימים ברצף", "Day streak"))
                    StreakItem("${s.longestDays}", t("הרצף הארוך", "Longest streak"))
                    s.goalWeeks?.let { StreakItem("🎯 $it", t("שבועות ביעד", "Weeks on goal")) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onYear, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text(t("🎉 השנה", "🎉 Year"), maxLines = 1) }
                androidx.compose.material3.OutlinedButton(onClick = onBadges, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text(t("🏅 הישגים", "🏅 Badges"), maxLines = 1) }
                androidx.compose.material3.OutlinedButton(onClick = onRecords, modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp)) { Text(t("⭐ שיאים", "⭐ Records"), maxLines = 1) }
            }
            if (reports.weeklyGoalKm > 0) {
                val (from, to) = com.example.walkrun.data.Week.currentRange()
                GoalCard(t("🎯 יעד שבועי", "🎯 Weekly goal"), t("השבוע", "This week"), workouts.filter { it.startTime in from until to }, reports.weeklyGoalKm,
                    com.example.walkrun.data.Week.daysLeft(), t("סוף השבוע", "end of week"))
            }
            if (reports.monthlyGoalKm > 0) {
                val (from, to) = com.example.walkrun.data.Week.monthRange()
                GoalCard(t("📅 יעד חודשי", "📅 Monthly goal"), t("החודש", "This month"), workouts.filter { it.startTime in from until to }, reports.monthlyGoalKm,
                    com.example.walkrun.data.Week.monthDaysLeft(), t("סוף החודש", "end of month"))
            }
            TrainingLoadCard(app, workouts)
            WeightCard(app, onOpen = onWeight)
            AiCoachCard(app, workouts, onPlan = onAiPlan)

            val byDay = Analysis.kmByDay(workouts)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { month = month.minusMonths(1) }) { Text("→") }
                        Text(
                            "${MONTHS[month.monthValue - 1]} ${month.year}",
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { month = month.plusMonths(1) },
                            enabled = month < YearMonth.now()
                        ) { Text("←") }
                    }
                    MonthGrid(month, byDay)
                    val monthKm = byDay.filterKeys { YearMonth.from(it) == month }.values.sum()
                    val monthDays = byDay.keys.count { YearMonth.from(it) == month }
                    Text(
                        String.format(Locale.US, t("%d ימי אימון · %.1f ק\"מ", "%d workout days · %.1f km"), monthDays, monthKm),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            MonthlyCard(Analysis.monthly(workouts), reports.monthlyGoalKm)
        }
    }
}

@Composable
private fun StreakItem(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** Sunday-first month grid. A workout day is filled; the number under it is km. */
@Composable
private fun MonthGrid(month: YearMonth, byDay: Map<LocalDate, Double>) {
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value % 7 // Sunday = 0
    val cells = lead + month.lengthOfMonth()
    val today = LocalDate.now()
    val filled = MaterialTheme.colorScheme.primary
    val onFilled = MaterialTheme.colorScheme.onPrimary
    Row(Modifier.fillMaxWidth()) {
        WEEKDAYS.forEach {
            Text(it, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
    }
    for (row in 0 until (cells + 6) / 7) {
        Row(Modifier.fillMaxWidth()) {
            for (col in 0..6) {
                val n = row * 7 + col - lead + 1
                Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                    if (n in 1..month.lengthOfMonth()) {
                        val date = month.atDay(n)
                        val km = byDay[date]
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                .background(if (km != null) filled else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "$n",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                    color = if (km != null) onFilled else MaterialTheme.colorScheme.onSurface
                                )
                                km?.let {
                                    Text(
                                        String.format(Locale.US, "%.1f", it),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = onFilled
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

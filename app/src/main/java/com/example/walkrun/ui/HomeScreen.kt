package com.example.walkrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.StrokeCap
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.TrainingPlan
import androidx.compose.material3.TextButton
import com.example.walkrun.data.Week
import java.util.Locale
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    app: WalkRunApp,
    onOpenWorkout: (Long) -> Unit,
    onSettings: () -> Unit,
    onRecording: () -> Unit,
    onRecords: () -> Unit,
    onStats: () -> Unit,
    onShoes: () -> Unit,
    onPlan: () -> Unit,
    onRoutes: () -> Unit,
    onWizard: () -> Unit = {},
    onProgram: () -> Unit = {},
    onBadges: () -> Unit = {}
) {
    val reports by app.settings.reports.collectAsStateWithLifecycle(initialValue = ReportSettings())
    val training by app.settings.training.collectAsStateWithLifecycle(initialValue = TrainingSettings())
    val shoes by app.workouts.shoes.collectAsStateWithLifecycle(initialValue = emptyList())
    val shoeTotals by app.workouts.shoeTotals.collectAsStateWithLifecycle(initialValue = emptyMap())
    val currentShoe by app.settings.currentShoe.collectAsStateWithLifecycle(initialValue = 0L)
    val planActive by app.settings.planActive.collectAsStateWithLifecycle(initialValue = false)
    val planDone by app.settings.planDone.collectAsStateWithLifecycle(initialValue = emptySet())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val account by app.settings.account.collectAsStateWithLifecycle(initialValue = null)
    val configured by app.settings.profileConfigured.collectAsStateWithLifecycle(initialValue = true)
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(account?.name?.let { "שלום, $it" } ?: "הליכה וריצה") },
                actions = {
                    IconButton(onClick = onStats) {
                        Icon(Icons.Filled.DateRange, contentDescription = "לוח שנה וסטטיסטיקה")
                    }
                    IconButton(onClick = onRecords) {
                        Icon(Icons.Filled.Star, contentDescription = "שיאים אישיים")
                    }
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "הגדרות")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!configured) {
                item {
                    Card(
                        onClick = onSettings,
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            "הזן גובה, משקל, תאריך לידה ומין בהגדרות. בלי הנתונים האלה החישוב משתמש בערכי ברירת מחדל.",
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
            item {
                if (tracking.status != TrackingStatus.IDLE) {
                    Button(onClick = onRecording, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text("חזרה לאימון הפעיל")
                    }
                } else {
                    // One start button. Walk or run is set later from the pace.
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        RoundIconButton(
                            glyph = Glyph.PLAY,
                            color = StartGreen,
                            size = 128.dp,
                            description = "התחלת אימון"
                        ) { start(WorkoutType.WALK, null, null) }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "הליכה או ריצה נקבעות אוטומטית לפי הקצב",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (training.intervals) {
                            fun t(s: Int) = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
                            Text(
                                if (training.intervalsByTime) {
                                    com.example.walkrun.tracking.IntervalPlanner.plan(
                                        training.totalMin * 60, training.workSec, training.warmupSec, training.cooldownSec
                                    )?.let { p ->
                                        "אינטרוולים ${training.totalMin} דק': ${p.repeats} × ריצה ${t(p.workSec)} / הליכה ${t(p.restSec)}"
                                    } ?: "אינטרוולים: הזמן קצר מדי"
                                } else "אינטרוולים: חימום 5:00, ${training.repeats} × ריצה ${t(training.workSec)} / הליכה ${t(training.restSec)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            // Training plan: the next session with a start button, or a link to the plan.
            item {
                val next = TrainingPlan.next(planDone)
                if (planActive && next != null) {
                    Card(onClick = onPlan, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("📋 תוכנית: שבוע ${next.week}, אימון ${next.day}", fontWeight = FontWeight.Bold)
                                Text(next.description, style = MaterialTheme.typography.bodySmall)
                            }
                            RoundIconButton(
                                glyph = Glyph.PLAY, color = StartGreen, size = 48.dp,
                                description = "התחלת האימון בתוכנית",
                                enabled = tracking.status == TrackingStatus.IDLE
                            ) { start(WorkoutType.RUN, null, next.key) }
                        }
                    }
                } else {
                    TextButton(onClick = onPlan) {
                        Text(if (planActive) "📋 התוכנית הושלמה ›" else "📋 תוכנית אימונים: ${TrainingPlan.NAME} ›")
                    }
                }
            }
            item { StepsCard(app) }
            item { ProgramHomeCard(app, onOpen = onProgram, onRecording = onRecording) }
            item { TextButton(onClick = onWizard) { Text("✨ אשף אימון מותאם אישית ›") } }
            item { TextButton(onClick = onBadges) { Text("🏅 הישגים ›") } }
            item { TextButton(onClick = onRoutes) { Text("🗺️ מסלולים מתוכננים וניווט ›") } }
            if (reports.weeklyGoalKm > 0) {
                item {
                    val (from, to) = remember(workouts) { Week.currentRange() }
                    GoalCard("🎯 יעד שבועי", "השבוע", workouts.filter { it.startTime in from until to }, reports.weeklyGoalKm, Week.daysLeft(), "סוף השבוע")
                }
            }
            if (reports.monthlyGoalKm > 0) {
                item {
                    val (from, to) = remember(workouts) { Week.monthRange() }
                    GoalCard("📅 יעד חודשי", "החודש", workouts.filter { it.startTime in from until to }, reports.monthlyGoalKm, Week.monthDaysLeft(), "סוף החודש")
                }
            }
            // The current shoes, when the user tracks shoes.
            shoes.firstOrNull { it.id == currentShoe && !it.retired }?.let { s ->
                item {
                    val used = com.example.walkrun.data.ShoeWear.used(shoeTotals[s.id] ?: 0.0, s.limitKm)
                    Card(onClick = onShoes, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("👟 ${s.name}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(String.format(Locale.US, "%.0f / %.0f ק\"מ", (shoeTotals[s.id] ?: 0.0) / 1000, s.limitKm))
                            }
                            LinearProgressIndicator(
                                progress = { used.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp),
                                color = wearColor(used),
                                strokeCap = StrokeCap.Round,
                                drawStopIndicator = {}
                            )
                            if (used >= 1.0) Text("הגיע הזמן להחליף נעליים.", color = StopRed, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { Text("היסטוריה", style = MaterialTheme.typography.titleMedium) }
            if (workouts.isEmpty()) {
                item { Text("אין פעילויות שמורות.") }
            }
            items(workouts, key = { it.id }) { w ->
                WorkoutRow(
                    w = w,
                    // A new run of this route, with live comparison to this workout.
                    // Only when no workout is active, and the route is long enough to compare.
                    onRepeat = if (tracking.status == TrackingStatus.IDLE && w.distanceM >= MIN_REPEAT_M) {
                        { start(WorkoutType.from(w.type), w.id, null) }
                    } else null,
                    onClick = { onOpenWorkout(w.id) }
                )
            }
        }
    }
}

/** Progress toward a distance goal. [inPeriod]: the workouts of this week or this month. */
@Composable
private fun GoalCard(
    title: String,
    periodName: String,
    inPeriod: List<WorkoutEntity>,
    goalKm: Double,
    daysLeft: Int,
    endName: String
) {
    val doneKm = inPeriod.sumOf { it.distanceM } / 1000.0
    val progress = (doneKm / goalKm).toFloat().coerceIn(0f, 1f)
    val reached = doneKm >= goalKm
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    String.format(Locale.US, "%.1f / %.1f ק\"מ", doneKm, goalKm),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (reached) StartGreen else MaterialTheme.colorScheme.primary,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {}
            )
            Text(
                if (reached) "כל הכבוד! היעד הושג $periodName."
                else String.format(Locale.US, "נותרו %.1f ק\"מ · ", goalKm - doneKm) +
                    (if (daysLeft == 1) "היום האחרון" else "$daysLeft ימים עד $endName") +
                    // The distance per day that is still needed, from today.
                    String.format(Locale.US, " · %.1f ק\"מ ליום", (goalKm - doneKm) / daysLeft),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Shorter workouts have too few points for a useful route comparison. */
private const val MIN_REPEAT_M = 100.0

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkoutRow(w: WorkoutEntity, onRepeat: (() -> Unit)?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                w.title?.let {
                    Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${WorkoutType.from(w.type).label} · ${Format.date(w.startTime)}",
                        fontWeight = if (w.title == null) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (w.records.isNotEmpty()) Text("🏆 ", style = MaterialTheme.typography.titleMedium)
                    TrendBadge(w.trend)
                }
                val route = if (w.routeId != null) " · מסלול חוזר" else ""
                Text(
                    "${Format.km(w.distanceM)} ק\"מ · ${Format.duration(w.durationMs)} · " +
                        "קצב ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}$route"
                )
            }
            if (onRepeat != null) {
                Spacer(Modifier.width(12.dp))
                RoundIconButton(
                    glyph = Glyph.PLAY,
                    color = StartGreen,
                    size = 48.dp,
                    description = "מסלול חדש בהשוואה לפעילות הזו",
                    onClick = onRepeat
                )
            }
        }
    }
}

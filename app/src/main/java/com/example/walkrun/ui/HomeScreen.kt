package com.example.walkrun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Analysis
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.TrainingPlan
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.MonthlyChallenges
import com.example.walkrun.data.Week
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.data.WorkoutWizard
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** The colors of the "today" card: the light sky and track blue of the app icon. */
@Composable
private fun todayColors(): Pair<Color, Color> =
    if (LocalDarkTheme.current) Color(0xFF1C3550) to Color(0xFFD6E9F6) else Color(0xFFE3F1FA) to Color(0xFF0D2A4A)

/**
 * Home: a greeting, the "today" card with the start button, the next workout, four shortcuts,
 * and the last three workouts. Goals by month, records and shoes live in their own screens.
 */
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
    onBadges: () -> Unit = {},
    onHistory: () -> Unit = {},
    onYear: (Int) -> Unit = {},
    onAiPlan: () -> Unit = {}
) {
    val reports by app.settings.reports.collectAsStateWithLifecycle(initialValue = ReportSettings())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val account by app.settings.account.collectAsStateWithLifecycle(initialValue = null)
    val configured by app.settings.profileConfigured.collectAsStateWithLifecycle(initialValue = true)
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    val steps = rememberStepsToday(app)

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Greeting and settings.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
                Text(
                    account?.name?.substringBefore(' ')?.takeIf { it.isNotBlank() }?.let { androidx.compose.ui.text.AnnotatedString(it) } ?: appName(),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = t("הגדרות", "Settings")) }
        }

        if (!configured) {
            Card(onClick = onSettings, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(t("הזן גובה, משקל, תאריך לידה ומין בהגדרות, לחישוב מדויק.",
                    "Enter your height, weight, date of birth and sex in Settings for accurate results."), modifier = Modifier.padding(12.dp))
            }
        }

        UpdateCard(app)

        TodayCard(
            steps = steps,
            weekKm = Week.currentRange().let { (from, to) -> workouts.filter { it.startTime in from until to }.sumOf { it.distanceM } / 1000 },
            weekGoalKm = reports.weeklyGoalKm,
            active = tracking.status != TrackingStatus.IDLE,
            onStart = { start(WorkoutType.WALK, null, null) },
            onResume = onRecording
        )

        NextWorkoutCard(app, onProgram = onProgram, onPlan = onPlan, onWizard = onWizard, onAiPlan = onAiPlan, start = start,
            idle = tracking.status == TrackingStatus.IDLE)

        Row(Modifier.fillMaxWidth()) {
            Shortcut("✨", t("אשף", "Wizard"), Modifier.weight(1f), onWizard)
            Shortcut("🗺️", t("מסלולים", "Routes"), Modifier.weight(1f), onRoutes)
            Shortcut("📊", t("סטטיסטיקה", "Stats"), Modifier.weight(1f), onStats)
            Shortcut("🏅", t("הישגים", "Badges"), Modifier.weight(1f), onBadges)
        }

        YearReadyCard(workouts, onOpen = onYear)

        if (workouts.isNotEmpty()) {
            val challenge = remember(workouts, java.time.LocalDate.now()) { MonthlyChallenges.current(workouts) }
            ChallengeCard(challenge, onClick = onBadges)
        }

        // The last three workouts.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t("אחרונים", "Recent"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (workouts.size > 3) TextButton(onClick = onHistory) { Text(t("הכל", "All")) }
        }
        if (workouts.isEmpty()) {
            Text(t("עוד אין אימונים. לחיצה על ▶ מתחילה את הראשון.", "No workouts yet. Tap ▶ to start your first."), color = MaterialTheme.colorScheme.outline)
        }
        Column {
            workouts.take(3).forEachIndexed { i, w ->
                if (i > 0) HorizontalDivider()
                CompactWorkoutRow(w) { onOpenWorkout(w.id) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> t("בוקר טוב", "Good morning")
    in 12..16 -> t("צהריים טובים", "Good afternoon")
    in 17..21 -> t("ערב טוב", "Good evening")
    else -> t("לילה טוב", "Good night")
}

/** Steps (or the week's distance when there is no step goal), and the start button. */
@Composable
private fun TodayCard(
    steps: StepsToday, weekKm: Double, weekGoalKm: Double,
    active: Boolean, onStart: () -> Unit, onResume: () -> Unit
) {
    val (bg, fg) = todayColors()
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t("היום", "Today"), style = MaterialTheme.typography.labelLarge)
                if (steps.goal > 0) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(String.format(Locale.US, "%,d", steps.steps), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(String.format(Locale.US, t(" / %,d צעדים", " / %,d steps"), steps.goal), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 4.dp))
                    }
                    Bar((steps.steps / steps.goal.toFloat()), if (steps.steps >= steps.goal) StartGreen else fg)
                } else {
                    Text(String.format(Locale.US, t("%.1f ק\"מ השבוע", "%.1f km this week"), weekKm), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                if (weekGoalKm > 0) {
                    Text(String.format(Locale.US, t("השבוע %.1f מתוך %.0f ק\"מ", "This week %.1f of %.0f km"), weekKm, weekGoalKm), style = MaterialTheme.typography.bodySmall)
                }
                if (steps.goal > 0 && steps.canAsk) {
                    Text(t("רק צעדים מאימונים · חיבור לספירת כל היום", "Workout steps only · connect all-day step count"), style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold, modifier = Modifier.clickable { steps.askAccess() })
                }
            }
            Spacer(Modifier.width(14.dp))
            if (active) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RoundIconButton(glyph = Glyph.PLAY, color = DarkBlue, size = 76.dp, description = t("חזרה לאימון הפעיל", "Back to the active workout"), onClick = onResume)
                    Text(t("אימון פעיל", "Active workout"), style = MaterialTheme.typography.labelSmall)
                }
            } else {
                RoundIconButton(glyph = Glyph.PLAY, color = StartGreen, size = 76.dp, description = t("התחלת אימון", "Start workout"), onClick = onStart)
            }
        }
    }
}

@Composable
private fun Bar(progress: Float, color: Color) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        color = color,
        trackColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().height(6.dp),
        strokeCap = StrokeCap.Round,
        drawStopIndicator = {}
    )
}

/**
 * One card: the workout of the AI plan (today's or the next one), else the next workout of the wizard program, else of the
 * 0-to-5 km plan, else an invitation to the wizard.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NextWorkoutCard(
    app: WalkRunApp, onProgram: () -> Unit, onPlan: () -> Unit, onWizard: () -> Unit, onAiPlan: () -> Unit,
    start: (WorkoutType, Long?, String?) -> Unit, idle: Boolean
) {
    val program by app.settings.wizardProgram.collectAsStateWithLifecycle(initialValue = null)
    val wizDone by app.settings.wizardDone.collectAsStateWithLifecycle(initialValue = emptySet())
    val planActive by app.settings.planActive.collectAsStateWithLifecycle(initialValue = false)
    val planDone by app.settings.planDone.collectAsStateWithLifecycle(initialValue = emptySet())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())

    val p = program
    val programNext = p?.next(wizDone)
    val planNext = if (planActive) TrainingPlan.next(planDone) else null
    val aiPlan by app.settings.aiPlan.collectAsStateWithLifecycle(initialValue = null)
    val today = java.time.LocalDate.now()
    // The first workout from today on that was not done.
    val aiNext = aiPlan?.let { a -> a.days.firstOrNull { !it.rest && it.date >= today && a.done(it, workouts)?.complete != true } }
    val (title, line, onOpen, onGo) = when {
        aiNext != null -> Quad(
            if (aiNext.date == today) t("היום · תוכנית מ-AI", "Today · AI plan")
            else t("${dayName(aiNext.date)} · תוכנית מ-AI", "${dayName(aiNext.date)} · AI plan"),
            aiNext.summary, onAiPlan,
            if (aiNext.date == today) ({ start(aiNext.type ?: WorkoutType.WALK, null, aiNext.key) }) else null
        )
        p != null && programNext != null -> {
            val w = p.session(programNext, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
            Quad(t("האימון הבא · ${w.sessionTitle}, אימון ${programNext.substringAfter('-')}",
                "Next workout · ${w.sessionTitle}, workout ${programNext.substringAfter('-')}"), w.main, onProgram) { start(w.type, null, w.key) }
        }
        planNext != null -> Quad(t("האימון הבא · שבוע ${planNext.week}, אימון ${planNext.day}",
            "Next workout · week ${planNext.week}, workout ${planNext.day}"), planNext.description, onPlan) {
            start(WorkoutType.RUN, null, planNext.key)
        }
        else -> Quad(t("אין תוכנית פעילה", "No active plan"), t("בנה אימון או תוכנית מותאמים אישית", "Build a personalized workout or plan"), onWizard, null)
    }
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("📅", style = MaterialTheme.typography.titleLarge)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                Text(line, fontWeight = FontWeight.Bold)
            }
            if (onGo != null) {
                RoundIconButton(glyph = Glyph.PLAY, color = StartGreen, size = 44.dp, description = t("התחלת האימון הבא", "Start the next workout"), enabled = idle, onClick = onGo)
            } else Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.outline)
        }
    }
}

private data class Quad(val title: String, val line: String, val open: () -> Unit, val go: (() -> Unit)?)

@Composable
private fun Shortcut(icon: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center) {
            Text(icon, style = MaterialTheme.typography.titleLarge)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A thin row: type, distance and time, when and pace, and the trend. */
@Composable
private fun CompactWorkoutRow(w: WorkoutEntity, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (WorkoutType.from(w.type) == WorkoutType.RUN) "🏃" else "🚶", style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text("${Format.km(w.distanceM)} ${t("ק\"מ", "km")} · ${Format.duration(w.durationMs)}", fontWeight = FontWeight.Bold, maxLines = 1)
            Text("${whenText(w.startTime)} · ${t("קצב", "pace")} ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        TrendBadge(w.trend)
    }
}

/** "היום 08:17", "אתמול 08:48", or "28/11 19:23". */
private fun whenText(ms: Long): String {
    val d = Analysis.day(ms)
    val time = Format.date(ms).substringAfter(' ')
    val today = LocalDate.now()
    return when (d) {
        today -> t("היום $time", "Today $time")
        today.minusDays(1) -> t("אתמול $time", "Yesterday $time")
        else -> "${d.dayOfMonth}/${d.monthValue} $time"
    }
}

/** Progress toward a distance goal. [inPeriod]: the workouts of this week or this month. */
@Composable
internal fun GoalCard(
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
                Text(String.format(Locale.US, t("%.1f / %.1f ק\"מ", "%.1f / %.1f km"), doneKm, goalKm), style = MaterialTheme.typography.titleMedium)
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(10.dp),
                color = if (reached) StartGreen else MaterialTheme.colorScheme.primary,
                strokeCap = StrokeCap.Round,
                drawStopIndicator = {}
            )
            Text(
                if (reached) t("כל הכבוד! היעד הושג $periodName.", "Well done! Goal reached $periodName.")
                else String.format(Locale.US, t("נותרו %.1f ק\"מ · ", "%.1f km to go · "), goalKm - doneKm) +
                    (if (daysLeft == 1) t("היום האחרון", "last day") else t("$daysLeft ימים עד $endName", "$daysLeft days until $endName")) +
                    String.format(Locale.US, t(" · %.1f ק\"מ ליום", " · %.1f km a day"), (goalKm - doneKm) / daysLeft),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Shorter workouts have too few points for a useful route comparison. */
internal const val MIN_REPEAT_M = 100.0

/** A full history row (History screen): title, date, distance, time, pace, and "repeat this route". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutRow(w: WorkoutEntity, onRepeat: (() -> Unit)?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                w.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${WorkoutType.from(w.type).label} · ${Format.date(w.startTime)}",
                        fontWeight = if (w.title == null) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.weight(1f)
                    )
                    if (w.records.isNotEmpty()) Text("🏆 ", style = MaterialTheme.typography.titleMedium)
                    TrendBadge(w.trend)
                }
                val route = if (w.routeId != null) t(" · מסלול חוזר", " · repeat route") else ""
                Text("${Format.km(w.distanceM)} ${t("ק\"מ", "km")} · ${Format.duration(w.durationMs)} · " +
                    "${t("קצב", "pace")} ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}$route")
            }
            if (onRepeat != null) {
                Spacer(Modifier.width(12.dp))
                RoundIconButton(glyph = Glyph.PLAY, color = StartGreen, size = 48.dp,
                    description = t("מסלול חדש בהשוואה לפעילות הזו", "New run compared with this workout"), onClick = onRepeat)
            }
        }
    }
}

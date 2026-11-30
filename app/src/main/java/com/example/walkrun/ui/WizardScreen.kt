package com.example.walkrun.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WizardGoal
import com.example.walkrun.data.WizardWorkout
import com.example.walkrun.data.WorkoutWizard
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.TimeText
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Workout wizard: 1) how much time, 2) the goal, 3) a workout fitted to the history, age and weight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WizardScreen(app: WalkRunApp, onBack: () -> Unit, onRecording: () -> Unit, onProgram: () -> Unit = {}) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    var minutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var goal by rememberSaveable { mutableStateOf<WizardGoal?>(null) }
    val step = when {
        minutes == null -> 1
        goal == null -> 2
        else -> 3
    }
    val back = {
        when (step) {
            3 -> goal = null
            2 -> minutes = null
            else -> onBack()
        }
    }
    BackHandler(enabled = step > 1) { back() }

    val maxHr = HrZones.maxHr(profile.age)
    val level = WorkoutWizard.level(workouts, maxHr)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("✨ אשף אימון · שלב $step מתוך 3") },
                navigationIcon = { TextButton(onClick = back) { Text("חזרה") } }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (step) {
                1 -> {
                    Text("כמה זמן יש לך?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("כולל 5 דקות חימום ושחרור בסוף.", style = MaterialTheme.typography.bodyMedium)
                    WorkoutWizard.MINUTES.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { m ->
                                OutlinedButton(
                                    onClick = { minutes = m },
                                    modifier = Modifier.weight(1f).height(72.dp)
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("$m", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text("דקות", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    LevelLine(level)
                }
                2 -> {
                    Text("מה המטרה?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("$minutes דקות", style = MaterialTheme.typography.bodyMedium)
                    val rec = WorkoutWizard.recommended(level)
                    val order = listOfNotNull(rec) + WizardGoal.entries.filter { it != rec }
                    order.forEach { g ->
                        Card(
                            onClick = { goal = g },
                            modifier = Modifier.fillMaxWidth(),
                            border = if (g == rec) BorderStroke(2.dp, StartGreen) else null
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(g.icon, style = MaterialTheme.typography.headlineSmall)
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(g.label, fontWeight = FontWeight.Bold)
                                    Text(g.about, style = MaterialTheme.typography.bodySmall)
                                }
                                if (g == rec) Text("מומלץ", color = StartGreen, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                else -> {
                    val w = WorkoutWizard.build(minutes!!, goal!!, level, profile)
                    WizardWorkoutCard(w)
                    Button(
                        enabled = tracking.status == TrackingStatus.IDLE,
                        onClick = { start(w.type, null, w.key) },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = StartGreen),
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) { Text("▶ התחלת האימון", style = MaterialTheme.typography.titleMedium) }
                    OutlinedButton(onClick = { goal = null }, modifier = Modifier.fillMaxWidth()) { Text("מטרה אחרת") }
                    ProgramCreateCard(goal!!, minutes!!) { weeks, perWeek ->
                        scope.launch {
                            app.settings.setWizardProgram(
                                com.example.walkrun.data.WizardProgram(goal!!, minutes!!, weeks, perWeek, java.time.LocalDate.now().toEpochDay())
                            )
                            onProgram()
                        }
                    }
                    Text(
                        "ההודעות הקוליות אומרות מתי להאיץ ומתי להאט. אם ממשיכים לרוץ אחרי סוף הריצה, ההליכה מתחילה כשמאטים.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelLine(level: WorkoutWizard.Level) {
    Text(
        "לפי 6 השבועות האחרונים: קצב הליכה ${TimeText.mmss(level.walkPace)}" +
            (if (level.runner) ", קצב ריצה ${TimeText.mmss(level.runPace)}" else ", בלי ריצות עדיין") +
            ". האימון יותאם גם לגיל ולמשקל שבפרטים האישיים.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.outline
    )
}

@Composable
internal fun WizardWorkoutCard(w: WizardWorkout) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F1FA), contentColor = Color(0xFF0D2A4A))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${w.goal.icon} ${w.goal.label}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Big("${(w.totalSec + 30) / 60}", "דקות")
                Big("≈${Format.km(w.distanceM).dropLast(1)}", "ק\"מ")
                Big("≈${w.kcal.roundToInt()}", "קלוריות")
            }
            HorizontalDivider(color = Color(0x220D2A4A))
            Step("1", "חימום", "${TimeText.mmss(w.warmupSec)} הליכה קלה · קצב ${TimeText.mmss(w.easyPace)}")
            Step(
                "2", w.main,
                "${w.workName}: קצב ${TimeText.mmss(w.workPace)}, דופק בין ${w.workHr.first} ל-${w.workHr.last}" +
                    if (w.repeats > 1) " · ${w.restName}: קצב ${TimeText.mmss(w.restPace)}" else ""
            )
            Step("3", "שחרור", "${TimeText.mmss(w.cooldownSec)} הליכה קלה")
            if (w.notes.isNotEmpty()) {
                HorizontalDivider(color = Color(0x220D2A4A))
                w.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun Big(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Step(n: String, title: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(n, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(end = 10.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

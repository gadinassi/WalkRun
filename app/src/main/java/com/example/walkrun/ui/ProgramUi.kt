package com.example.walkrun.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WizardGoal
import com.example.walkrun.data.WizardProgram
import com.example.walkrun.data.WorkoutWizard
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import kotlinx.coroutines.launch

/** In the wizard: turn the chosen goal and time into a program of several weeks. */
@Composable
fun ProgramCreateCard(goal: WizardGoal, minutes: Int, onCreate: (weeks: Int, perWeek: Int) -> Unit) {
    var weeks by rememberSaveable { mutableStateOf(8) }
    var perWeek by rememberSaveable { mutableStateOf(3) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("📅 תוכנית של כמה שבועות", fontWeight = FontWeight.Bold)
            Text(
                "\"${goal.label}\", $minutes דקות. העומס עולה בהדרגה, כל שבוע רביעי קל יותר, " +
                    "ובכל שבוע אימון קל אחד" + (if (goal.name in RACE_NAMES) " ואימון ארוך אחד." else "."),
                style = MaterialTheme.typography.bodySmall
            )
            Text("כמה שבועות", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WizardProgram.WEEKS.forEach { w -> FilterChip(selected = weeks == w, onClick = { weeks = w }, label = { Text("$w") }) }
            }
            Text("אימונים בשבוע", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WizardProgram.PER_WEEK.forEach { d -> FilterChip(selected = perWeek == d, onClick = { perWeek = d }, label = { Text("$d") }) }
            }
            OutlinedButton(onClick = { onCreate(weeks, perWeek) }, modifier = Modifier.fillMaxWidth()) { Text("יצירת התוכנית") }
        }
    }
}

private val RACE_NAMES = setOf("K5", "K10", "HALF", "MARATHON")

/** Home screen: the next workout of the program, with a start button. Null program = nothing shown. */
@Composable
fun ProgramHomeCard(app: WalkRunApp, onOpen: () -> Unit, onRecording: () -> Unit) {
    val program by app.settings.wizardProgram.collectAsStateWithLifecycle(initialValue = null)
    val done by app.settings.wizardDone.collectAsStateWithLifecycle(initialValue = emptySet())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    val p = program ?: return
    val next = p.next(done)
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F1FA), contentColor = Color(0xFF0D2A4A))) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("📅 ${p.title}", fontWeight = FontWeight.Bold)
                if (next == null) Text("🎉 התוכנית הושלמה!")
                else {
                    val w = p.session(next, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
                    Text("${w.sessionTitle}, אימון ${next.substringAfter('-')}: ${w.main}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (next != null) {
                RoundIconButton(
                    glyph = Glyph.PLAY, color = StartGreen, size = 48.dp, description = "התחלת האימון הבא בתוכנית",
                    enabled = tracking.status == TrackingStatus.IDLE
                ) {
                    val w = p.session(next, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
                    start(w.type, null, w.key)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProgramScreen(app: WalkRunApp, onBack: () -> Unit, onRecording: () -> Unit) {
    val program by app.settings.wizardProgram.collectAsStateWithLifecycle(initialValue = null)
    val done by app.settings.wizardDone.collectAsStateWithLifecycle(initialValue = emptySet())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<String?>(null) }
    var confirmStop by remember { mutableStateOf(false) }
    val idle = tracking.status == TrackingStatus.IDLE

    Scaffold(topBar = {
        TopAppBar(title = { Text("התוכנית שלי") }, navigationIcon = { TextButton(onClick = onBack) { Text("חזרה") } })
    }) { padding ->
        val p = program
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (p == null) {
                Text("אין תוכנית פעילה. אפשר ליצור אחת באשף האימון.")
                return@Column
            }
            val level = WorkoutWizard.level(workouts, HrZones.maxHr(profile.age))
            Text("${p.goal.icon} ${p.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("${p.perWeek} אימונים בשבוע, ${p.minutes} דקות. כל אימון נבנה מחדש לפי הקצב העדכני שלך.",
                style = MaterialTheme.typography.bodySmall)
            val count = p.ids.count { it in done }
            LinearProgressIndicator(
                progress = { count / p.ids.size.toFloat() },
                modifier = Modifier.fillMaxWidth().height(10.dp), strokeCap = StrokeCap.Round, drawStopIndicator = {}
            )
            Text("הושלמו $count מתוך ${p.ids.size} אימונים", style = MaterialTheme.typography.bodySmall)
            val next = p.next(done)
            if (next != null) {
                val w = p.session(next, level, profile)
                Text("האימון הבא · ${w.sessionTitle}, אימון ${next.substringAfter('-')}", fontWeight = FontWeight.Bold)
                WizardWorkoutCard(w)
                Button(
                    enabled = idle, onClick = { start(w.type, null, w.key) },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = StartGreen),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) { Text("▶ התחלת האימון") }
            } else Text("🎉 סיימת את כל התוכנית!", fontWeight = FontWeight.Bold)

            (1..p.weeks).forEach { wk ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("שבוע $wk" + if (wk % 4 == 0 && wk < p.weeks) " (קל)" else "", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    (1..p.perWeek).forEach { d ->
                        val id = "$wk-$d"
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(if (id in done) StartGreen else MaterialTheme.colorScheme.surfaceVariant)
                                .then(if (id == next) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                                .clickable { chosen = id },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(if (id in done) "✓" else "$d", fontWeight = FontWeight.Bold,
                                color = if (id in done) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { confirmStop = true }, modifier = Modifier.fillMaxWidth()) { Text("הפסקת התוכנית") }
        }
        chosen?.let { id ->
            val p2 = program ?: return@let
            val w = p2.session(id, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
            AlertDialog(
                onDismissRequest = { chosen = null },
                title = { Text("${w.sessionTitle}, אימון ${id.substringAfter('-')}") },
                text = { Text("${w.main}\n${(w.totalSec + 30) / 60} דקות עם חימום ושחרור.") },
                confirmButton = { TextButton(enabled = idle, onClick = { chosen = null; start(w.type, null, w.key) }) { Text("התחלת האימון") } },
                dismissButton = { TextButton(onClick = { chosen = null }) { Text("סגירה") } }
            )
        }
        if (confirmStop) {
            AlertDialog(
                onDismissRequest = { confirmStop = false },
                title = { Text("להפסיק את התוכנית?") },
                text = { Text("סימוני ההתקדמות יימחקו. האימונים עצמם נשארים בהיסטוריה.") },
                confirmButton = { TextButton(onClick = { confirmStop = false; scope.launch { app.settings.setWizardProgram(null); onBack() } }) { Text("הפסקה") } },
                dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("ביטול") } }
            )
        }
    }
}

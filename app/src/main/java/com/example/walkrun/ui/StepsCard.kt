package com.example.walkrun.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Analysis
import com.example.walkrun.report.HealthSync
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * Home screen: steps today against the daily goal. All-day steps come from Health Connect
 * (the phone counts them all day); without access, only the steps of today's workouts.
 */
@Composable
fun StepsCard(app: WalkRunApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goal by app.settings.dailyStepsGoal.collectAsStateWithLifecycle(initialValue = 0)
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    var allDay by remember { mutableStateOf<Long?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    if (goal <= 0) return

    val ask = rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(HealthSync.STEPS_READ)) refresh++
        else Toast.makeText(context, "לא ניתנה הרשאה לקרוא צעדים.", Toast.LENGTH_LONG).show()
    }
    // Read now, and again every minute while the screen is shown.
    LaunchedEffect(refresh, workouts.size) {
        while (true) {
            allDay = runCatching { HealthSync.stepsToday(context) }.getOrNull()
            delay(60_000)
        }
    }
    val today = LocalDate.now()
    val inWorkouts = workouts.filter { Analysis.day(it.startTime) == today }.sumOf { it.steps.toLong() }
    val steps = maxOf(allDay ?: 0L, inWorkouts)
    val done = steps >= goal

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("👣 צעדים היום", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    String.format(Locale.US, "%,d / %,d", steps, goal),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                )
            }
            LinearProgressIndicator(
                progress = { (steps / goal.toFloat()).coerceIn(0f, 1f) },
                color = if (done) StartGreen else MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().height(10.dp), strokeCap = StrokeCap.Round, drawStopIndicator = {}
            )
            Text(
                when {
                    done -> "🎉 עברת את היעד היומי!"
                    else -> String.format(Locale.US, "נותרו %,d צעדים", goal - steps)
                },
                style = MaterialTheme.typography.bodySmall
            )
            if (allDay == null && HealthSync.available(context)) {
                TextButton(onClick = { scope.launch { ask.launch(HealthSync.STEPS_READ) } }) {
                    Text("כרגע רק צעדים מאימונים. לספירה של כל היום – חיבור ל-Health Connect")
                }
            }
        }
    }
}

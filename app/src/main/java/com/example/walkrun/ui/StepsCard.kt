package com.example.walkrun.ui

import com.example.walkrun.util.t
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.Analysis
import com.example.walkrun.report.HealthSync
import kotlinx.coroutines.delay
import java.time.LocalDate

/**
 * Steps today against the daily goal. All-day steps come from Health Connect (the phone counts them
 * all day); without access, only the steps of today's workouts ([allDay] false, [askAccess] asks for it).
 */
data class StepsToday(val steps: Long, val goal: Int, val allDay: Boolean, val canAsk: Boolean, val askAccess: () -> Unit)

@Composable
fun rememberStepsToday(app: WalkRunApp): StepsToday {
    val context = LocalContext.current
    val goal by app.settings.dailyStepsGoal.collectAsStateWithLifecycle(initialValue = 0)
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    var allDay by remember { mutableStateOf<Long?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    val ask = rememberLauncherForActivityResult(
        androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(HealthSync.STEPS_READ)) refresh++
        else Toast.makeText(context, t("לא ניתנה הרשאה לקרוא צעדים.", "Permission to read steps was not granted."), Toast.LENGTH_LONG).show()
    }
    // Read now, and again every minute while the screen is shown.
    LaunchedEffect(refresh, workouts.size, goal) {
        if (goal <= 0) return@LaunchedEffect
        while (true) {
            allDay = runCatching { HealthSync.stepsToday(context) }.getOrNull()
            delay(60_000)
        }
    }
    val today = LocalDate.now()
    val inWorkouts = workouts.filter { Analysis.day(it.startTime) == today }.sumOf { it.steps.toLong() }
    return StepsToday(
        steps = maxOf(allDay ?: 0L, inWorkouts),
        goal = goal,
        allDay = allDay != null,
        canAsk = allDay == null && HealthSync.available(context),
        askAccess = { ask.launch(HealthSync.STEPS_READ) }
    )
}

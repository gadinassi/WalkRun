package com.example.walkrun.ui

import com.example.walkrun.util.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore

/** All saved workouts, newest first; ▶ repeats a route with live comparison. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(app: WalkRunApp, onBack: () -> Unit, onOpenWorkout: (Long) -> Unit, onRecording: () -> Unit) {
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    Scaffold(topBar = {
        TopAppBar(title = { Text(t("היסטוריה (${workouts.size})", "History (${workouts.size})")) }, navigationIcon = { TextButton(onClick = onBack) { Text(t("חזרה", "Back")) } })
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (workouts.isEmpty()) item { Text(t("אין פעילויות שמורות.", "No saved activities.")) }
            items(workouts, key = { it.id }) { w ->
                WorkoutRow(
                    w = w,
                    onRepeat = if (tracking.status == TrackingStatus.IDLE && w.distanceM >= MIN_REPEAT_M) {
                        { start(WorkoutType.from(w.type), w.id, null) }
                    } else null,
                    onClick = { onOpenWorkout(w.id) }
                )
            }
        }
    }
}

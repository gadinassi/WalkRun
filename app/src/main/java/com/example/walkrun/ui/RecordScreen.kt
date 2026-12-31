package com.example.walkrun.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.tracking.TrackingService
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import kotlin.math.roundToInt

@Composable
fun RecordScreen(keepScreenOn: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val s by TrackingStore.state.collectAsStateWithLifecycle()
    var confirmStop by remember { mutableStateOf(false) }

    // Screen stays on during the workout, so the numbers can be seen without unlocking.
    val view = LocalView.current
    val active = s.status == TrackingStatus.RECORDING || s.status == TrackingStatus.PAUSED
    DisposableEffect(keepScreenOn, active) {
        view.keepScreenOn = keepScreenOn && active
        onDispose { view.keepScreenOn = false }
    }

    val statusText = when (s.status) {
        TrackingStatus.RECORDING -> t("מקליט", "Recording")
        TrackingStatus.PAUSED -> if (s.autoPaused) t("עצירה אוטומטית", "Auto-paused") else t("מושהה", "Paused")
        TrackingStatus.SAVING -> t("שומר", "Saving")
        TrackingStatus.IDLE -> t("ממתין", "Waiting")
    }

    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(t("חזרה", "Back")) }
            Text(
                "${s.type.label} · $statusText",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
        }

        OsmMap(
            segments = s.segments,
            reference = s.reference,
            followLast = true,
            modifier = Modifier.fillMaxWidth().weight(1f)
        )

        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            s.intervalLabel?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (s.intervalWork) StopRed else StartGreen
                )
            }
            Text(
                Format.duration(s.elapsedMs),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold
            )
            if (s.autoPaused) {
                Text(
                    t("עצירה אוטומטית. האימון ימשיך לבד כשתזוז.", "Auto-paused. The workout resumes when you move."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            StatGrid(
                listOf(
                    t("מרחק (ק\"מ)", "Distance (km)") to Format.km(s.distanceM),
                    t("קצב נוכחי", "Current pace") to Format.pace(Format.paceFromSpeed(s.currentSpeedMps)),
                    t("קצב ממוצע", "Avg pace") to Format.pace(Format.avgPace(s.elapsedMs, s.distanceM)),
                    (if (s.stepsEstimated) t("צעדים (הערכה)", "Steps (est.)") else t("צעדים", "Steps")) to s.steps.toString(),
                    t("קלוריות", "Calories") to s.calories.roundToInt().toString(),
                    t("טיפוס (מ')", "Climb (m)") to s.elevationGainM.roundToInt().toString()
                ) + listOfNotNull(s.cadence?.let { t("צעדים לדקה", "Steps/min") to it.toString() })
            )
            s.targets?.let { TargetGauges(it, s.recentPaceSec, s.heartRate) }
            s.heartRate?.let { hr ->
                Text(
                    "❤ $hr" + (if (s.hrZone > 0) t(" · אזור ${s.hrZone} ${com.example.walkrun.tracking.HrZones.NAMES[s.hrZone - 1]}", " · Zone ${s.hrZone} ${com.example.walkrun.tracking.HrZones.NAMES[s.hrZone - 1]}") else ""),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (s.hrZone > 0) ZONE_COLORS[s.hrZone - 1] else MaterialTheme.colorScheme.onSurface
                )
            }
            s.navText?.let {
                Text("🧭 $it", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            s.ghostDiffMs?.let { GhostLine(it) }

            if (active) MusicControls()

            when (s.status) {
                TrackingStatus.RECORDING, TrackingStatus.PAUSED -> {
                    val paused = s.status == TrackingStatus.PAUSED
                    // ‖ pause (▶ green when paused, to resume) and ■ red to finish.
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RoundIconButton(
                            glyph = if (paused) Glyph.PLAY else Glyph.PAUSE,
                            color = if (paused) StartGreen else DarkBlue,
                            size = 88.dp,
                            description = if (paused) t("המשך", "Resume") else t("השהיה", "Pause")
                        ) {
                            TrackingService.send(
                                context,
                                if (paused) TrackingService.ACTION_RESUME else TrackingService.ACTION_PAUSE
                            )
                        }
                        RoundIconButton(
                            glyph = Glyph.STOP,
                            color = StopRed,
                            size = 88.dp,
                            description = t("סיום", "Finish")
                        ) { confirmStop = true }
                    }
                }
                TrackingStatus.SAVING -> Text(t("שומר את הפעילות...", "Saving the activity..."))
                TrackingStatus.IDLE -> Text(t("אין אימון פעיל.", "No active workout."))
            }
        }
    }
        s.routeProgress?.let { RouteProgressFrame(it, behind = (s.ghostDiffMs ?: 0) > 0) }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(t("לסיים את האימון?", "Finish the workout?")) },
            text = { Text(t("האימון יישמר ותוצג השוואה לפעילות הקודמת.", "The workout will be saved and compared with your previous activity.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    TrackingService.send(context, TrackingService.ACTION_STOP)
                }) { Text(t("סיום ושמירה", "Finish and save")) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }
}

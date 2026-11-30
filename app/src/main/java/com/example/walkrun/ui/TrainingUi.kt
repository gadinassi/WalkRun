package com.example.walkrun.ui

import com.example.walkrun.util.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.RecordKind
import com.example.walkrun.data.Training
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.Format
import kotlin.math.roundToInt

@Composable
private fun userMaxHr(app: WalkRunApp): Int {
    val p by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    return HrZones.maxHr(p.age)
}

/** "עומס האימון: 64 · בינוני" under the summary numbers. */
@Composable
fun WorkoutLoadLine(app: WalkRunApp, w: WorkoutEntity) {
    val l = Training.load(w, userMaxHr(app))
    Text(
        t("עומס האימון: ${l.value.roundToInt()} · ${Training.loadLabel(l.value)}", "Training load: ${l.value.roundToInt()} · ${Training.loadLabel(l.value)}") +
            if (l.fromHr) t(" (לפי דופק)", " (from heart rate)") else t(" (הערכה לפי מהירות)", " (estimated from speed)"),
        style = MaterialTheme.typography.bodyMedium
    )
}

private fun adviceColor(ratio: Double?): Color = when {
    ratio == null -> Color(0xFF546E7A)
    ratio > 1.5 -> Color(0xFFC62828)
    ratio > 1.3 -> Color(0xFFEF6C00)
    ratio < 0.8 -> Color(0xFF1565C0)
    else -> Color(0xFF2E7D32)
}

/** Load of the last 7 days against the usual week, and what to do next. */
@Composable
fun TrainingLoadCard(app: WalkRunApp, workouts: List<WorkoutEntity>) {
    val st = Training.status(workouts, userMaxHr(app))
    val color = adviceColor(st.ratio)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("💪 עומס אימונים והתאוששות", "💪 Training load & recovery"), fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                LoadNumber(st.week.roundToInt().toString(), t("7 ימים אחרונים", "Last 7 days"))
                LoadNumber(st.usualWeek.roundToInt().toString(), t("שבוע רגיל", "Usual week"))
                st.ratio?.let { LoadNumber("${(it * 100).roundToInt()}%", t("מהרגיל", "of usual")) }
            }
            st.ratio?.let {
                LinearProgressIndicator(
                    progress = { (it / 2.0).toFloat().coerceIn(0f, 1f) },
                    color = color,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(st.advice, color = color, fontWeight = FontWeight.Bold)
            Text(
                t(
                    "עומס = דקות × עוצמה (1–5 לפי אזור הדופק, או הערכה לפי מהירות כשאין דופק). " +
                        "\"שבוע רגיל\" = ממוצע 4 השבועות האחרונים.",
                    "Load = minutes × intensity (1–5 by heart rate zone, or estimated from speed without heart rate). " +
                        "\"Usual week\" = average of the last 4 weeks."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
private fun LoadNumber(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** Predicted 5 and 10 km times from the workouts of one type of the last 4 months. */
@Composable
fun PredictionCard(workouts: List<WorkoutEntity>) {
    val targets = listOf(RecordKind.KM5, RecordKind.KM10, RecordKind.HALF)
    val preds = targets.mapNotNull { k -> Training.predict(workouts, k.distanceM!!)?.let { k to it } }
    if (preds.isEmpty()) return
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD), contentColor = Color(0xFF0D2A4A))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("⏱ זמן צפוי היום", "⏱ Predicted time today"), fontWeight = FontWeight.Bold)
            preds.forEachIndexed { i, (k, ms) ->
                if (i > 0) HorizontalDivider(color = Color(0x220D2A4A))
                Row(Modifier.fillMaxWidth()) {
                    Text(k.label, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(t("${Format.duration(ms)} (קצב ${Format.pace(ms / 1000.0 / (k.distanceM!! / 1000.0))})", "${Format.duration(ms)} (pace ${Format.pace(ms / 1000.0 / (k.distanceM!! / 1000.0))})"))
                }
            }
            Text(
                t("לפי הזמנים הטובים שלך ב-4 החודשים האחרונים (נוסחת ריגל). ככל שהאימונים ארוכים יותר, החיזוי מדויק יותר.", "Based on your best times in the last 4 months (Riegel formula). The longer your workouts, the more accurate the prediction."),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

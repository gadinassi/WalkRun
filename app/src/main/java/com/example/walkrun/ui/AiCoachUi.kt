package com.example.walkrun.ui

import com.example.walkrun.util.t
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.Split
import com.example.walkrun.data.SplitUnit
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.report.AiCoach
import com.example.walkrun.report.PlanWeather
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Statistics → "Recommendations from AI": a preview of what will be sent, then the share sheet. */
@Composable
fun AiCoachCard(app: WalkRunApp, workouts: List<WorkoutEntity>, onPlan: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFEDE7F6), contentColor = Color(0xFF2A1B4D))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t("🤖 המלצות אימון מ-AI", "🤖 AI training tips"), fontWeight = FontWeight.Bold)
            Text(
                t(
                    "שולחים את הנתונים שלך לאפליקציית AI (ChatGPT, Gemini, Claude...) ומקבלים הערכה ותוכנית לשבוע הבא. " +
                        "לפני השליחה רואים בדיוק מה נשלח. את התשובה מדביקים כאן, ומקבלים תזכורת בכל יום אימון.",
                    "Send your data to an AI app (ChatGPT, Gemini, Claude...) and get an assessment and a plan for next week. " +
                        "You see exactly what is sent before sending. Paste the answer here to get a reminder on each workout day."
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(t("הכנת הנתונים ל-AI", "Prepare data for AI")) }
            OutlinedButton(onClick = onPlan, modifier = Modifier.fillMaxWidth()) { Text(t("התוכנית שלי מה-AI", "My AI plan")) }
        }
    }
    if (open) AiPromptDialog(app, workouts) { open = false }
}

/** The request for an assessment and a plan, with what was done of the last plan. */
@Composable
fun AiPromptDialog(app: WalkRunApp, workouts: List<WorkoutEntity>, onClose: () -> Unit) {
    val goals by app.settings.reports.collectAsStateWithLifecycle(initialValue = ReportSettings())
    val training by app.settings.training.collectAsStateWithLifecycle(initialValue = TrainingSettings())
    val lastPlan by app.settings.aiPlan.collectAsStateWithLifecycle(initialValue = null)
    val weights by app.weights.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    // Read once and then kept here, so the note does not jump while it is typed. Saved on each change, for the next request.
    val scope = rememberCoroutineScope()
    var wishes by remember { mutableStateOf<AiWishes?>(null) }
    LaunchedEffect(Unit) { if (wishes == null) wishes = app.settings.aiWishes.first() }
    var forecast by remember { mutableStateOf<Forecast?>(null) }
    var forecastState by remember { mutableStateOf(ForecastState.LOADING) }
    LaunchedEffect(Unit) {
        forecast = PlanWeather.forecast(app)
        forecastState = if (forecast != null) ForecastState.READY else ForecastState.NONE
    }
    AiCoachDialog(
        app, onClose = onClose, forecast = forecastState,
        text = { profile, options ->
            AiCoach.prompt(workouts, profile, goals, training, options, lastPlan = lastPlan, wishes = (wishes ?: AiWishes()).suiting(profile), weights = weights, forecast = forecast)
        }
    ) {
        wishes?.let { w -> AiWishesEditor(w, AiWishes.offered(profile)) { wishes = it; scope.launch { app.settings.setAiWishes(it) } } }
    }
}

/** Workout summary → feedback on this workout from an AI app. */
@Composable
fun AiWorkoutButton(app: WalkRunApp, w: WorkoutEntity) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text(t("🤖 פידבק על האימון מ-AI", "🤖 AI feedback on this workout"))
    }
    if (open) {
        val all by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
        val splits by produceState(emptyList<Split>(), w.id) { value = app.workouts.splits(w.id, SplitUnit.KM) }
        val wishes by app.settings.aiWishes.collectAsStateWithLifecycle(initialValue = AiWishes())
        AiCoachDialog(app, text = { profile, options -> AiCoach.workoutPrompt(w, splits, all, profile, options, wishes = wishes.suiting(profile)) }, onClose = { open = false })
    }
}

private enum class ForecastState { LOADING, READY, NONE }

/**
 * What will be sent, with a choice of what to leave out, and then the share sheet. [top]: choices that change the text.
 * [forecast]: null when the text is not about a plan, so the weather has no place in it.
 */
@Composable
private fun AiCoachDialog(
    app: WalkRunApp, text: (UserProfile, AiCoach.Options) -> String, onClose: () -> Unit,
    forecast: ForecastState? = null, top: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    var personal by rememberSaveable { mutableStateOf(true) }
    var heart by rememberSaveable { mutableStateOf(true) }
    var weather by rememberSaveable { mutableStateOf(true) }
    val message = text(profile, AiCoach.Options(personal, heart, weather))

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(t("מה יישלח ל-AI", "What will be sent to the AI")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (top != null) {
                    top()
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(t("מה עוד לצרף", "What else to include"), fontWeight = FontWeight.Bold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = personal, onCheckedChange = { personal = it })
                    Text(t("גיל, מין, גובה, משקל ו-BMI", "Age, sex, height, weight and BMI"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = heart, onCheckedChange = { heart = it })
                    Text(t("דופק", "Heart rate"))
                }
                if (forecast != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = weather && forecast == ForecastState.READY, enabled = forecast == ForecastState.READY, onCheckedChange = { weather = it })
                    Column {
                        Text(t("תחזית מזג האוויר לשבוע", "Weather forecast for the week"))
                        val status = when (forecast) {
                            ForecastState.LOADING -> t("טוען…", "Loading…")
                            ForecastState.NONE -> t("אין תחזית כרגע. צריך אינטרנט ומיקום.", "No forecast now. It needs internet and a location.")
                            ForecastState.READY -> null
                        }
                        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline) }
                    }
                }
                Text(
                    t("בלי שם, מייל או מיקום. השליחה נעשית ממך, באפליקציה שתבחר.", "No name, email or location. You do the sending, in the app you choose."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                ) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.verticalScroll(rememberScrollState()).padding(8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { AiCoach.share(context, message); onClose() }) { Text(t("שליחה לאפליקציית AI", "Send to an AI app")) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { copy(context, message) }) { Text(t("העתקה", "Copy")) }
                TextButton(onClick = onClose) { Text(t("ביטול", "Cancel")) }
            }
        }
    )
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AI Walking", text))
    Toast.makeText(context, t("הועתק. אפשר להדביק בכל אפליקציית AI.", "Copied. You can paste it into any AI app."), Toast.LENGTH_SHORT).show()
}

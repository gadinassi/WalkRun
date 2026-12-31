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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.walkrun.data.GeminiKey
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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
                    "הערכה של המצב שלך ותוכנית לשבוע הבא: ישירות מ-Gemini בתוך האפליקציה, או דרך כל אפליקציית AI (ChatGPT, Gemini, Claude...). " +
                        "לפני השליחה רואים בדיוק מה נשלח. באימונים של התוכנית הקול מנחה לפי הקצב, הסבבים והדופק שבה.",
                    "An assessment and a plan for next week: straight from Gemini inside the app, or through any AI app (ChatGPT, Gemini, Claude...). " +
                        "You see exactly what is sent before sending. In the workouts of the plan, the voice guides you by its pace, rounds and heart rate."
                ),
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = onPlan, modifier = Modifier.fillMaxWidth()) { Text(t("המלצה והתוכנית שלי", "Advice and my plan")) }
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(t("שליחה לאפליקציית AI אחרת", "Send to another AI app")) }
        }
    }
    if (open) AiPromptDialog(app, workouts) { open = false }
}

/**
 * The request for an assessment and a plan, with what was done of the last plan.
 * [gemini]: the key, when the request goes to Gemini from the app itself ([onAsk]). Null = through the share sheet.
 * [update]: go on with the plan of now after what was done, instead of a new plan.
 */
@Composable
fun AiPromptDialog(
    app: WalkRunApp, workouts: List<WorkoutEntity>, gemini: GeminiKey.Saved? = null, update: Boolean = false,
    onAsk: (String, UserProfile) -> Unit = { _, _ -> }, onClose: () -> Unit
) {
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
    val last = if (update) latest(workouts) else null
    val splits by produceState(emptyList<Split>(), last?.id) { value = last?.let { app.workouts.splits(it.id, SplitUnit.KM) }.orEmpty() }
    AiCoachDialog(
        app, onClose = onClose, forecast = forecastState, gemini = gemini, onAsk = onAsk, hasNote = wishes?.note?.isNotBlank() == true,
        text = { profile, options ->
            AiCoach.prompt(workouts, profile, goals, training, options, lastPlan = lastPlan, wishes = (wishes ?: AiWishes()).suiting(profile), weights = weights, forecast = forecast,
                update = lastPlan?.takeIf { update }?.let { AiCoach.Update(it, last, splits) })
        }
    ) {
        wishes?.let { w -> AiWishesEditor(w, AiWishes.offered(profile)) { wishes = it; scope.launch { app.settings.setAiWishes(it) } } }
    }
}

/** The last workout, when it is from today or yesterday: an update of the plan is about it. */
internal fun latest(workouts: List<WorkoutEntity>): WorkoutEntity? = workouts.maxByOrNull { it.startTime }
    ?.takeIf { Instant.ofEpochMilli(it.startTime).atZone(ZoneId.systemDefault()).toLocalDate() >= LocalDate.now().minusDays(1) }

/**
 * Workout summary, right after the workout: send it to the AI and get the weekly plan updated by how it went, by what is left
 * of the week and by the forecast. [onAsk]: true = Gemini inside the app, false = another AI app. Only for the last workout.
 */
@Composable
fun PlanAfterWorkoutCard(app: WalkRunApp, w: WorkoutEntity, onAsk: (gemini: Boolean) -> Unit) {
    val all by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val plan by app.settings.aiPlan.collectAsStateWithLifecycle(initialValue = null)
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    if (latest(all)?.id != w.id) return
    val today = LocalDate.now()
    val now = plan?.takeIf { it.active(today) }
    val day = Instant.ofEpochMilli(w.startTime).atZone(ZoneId.systemDefault()).toLocalDate()
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF0D47A1), contentColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (now != null) t("✨ עדכון התוכנית לפי האימון", "✨ Update the plan by this workout") else t("✨ תוכנית לשבוע לפי האימון", "✨ A plan for the week by this workout"),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
            )
            now?.on(day)?.takeIf { !it.rest }?.let { d ->
                val done = now.done(d, all)
                Text(t("בתוכנית: ${d.summary}", "Planned: ${d.summary}") + if (done?.complete == true) t(" ✓ בוצע", " ✓ done") else t(" · בוצע חלקית", " · partly done"))
            }
            Text(
                if (now != null) t("ה-AI מקבל את האימון, מה שנשאר לשבוע והתחזית, ומתאים את הימים הבאים. רואים מה השתנה לפני שמאשרים.",
                    "The AI gets the workout, what is left of the week and the forecast, and adjusts the next days. You see what changed before you approve.")
                else t("ה-AI מקבל את האימון, ההיסטוריה והתחזית, ובונה תוכנית ל-7 הימים הבאים.", "The AI gets the workout, your history and the forecast, and builds a plan for the next 7 days."),
                style = MaterialTheme.typography.bodyMedium
            )
            if (profile.age >= GEMINI_MIN_AGE) Button(
                onClick = { onAsk(true) }, modifier = Modifier.fillMaxWidth().height(48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0D47A1))
            ) { Text(if (now != null) t("עדכון עם Gemini", "Update with Gemini") else t("תוכנית מ-Gemini", "Plan from Gemini"), fontWeight = FontWeight.Bold) }
            TextButton(onClick = { onAsk(false) }, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(t("דרך אפליקציית AI אחרת", "Through another AI app")) }
        }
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
    forecast: ForecastState? = null, gemini: GeminiKey.Saved? = null, onAsk: (String, UserProfile) -> Unit = { _, _ -> }, hasNote: Boolean = false,
    top: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val profile by app.settings.profile.collectAsStateWithLifecycle(initialValue = UserProfile())
    // With a free key Google may read what is sent, so what is personal is left out until the user adds it.
    val open = gemini == null || gemini.paid
    var personal by rememberSaveable { mutableStateOf(open) }
    var heart by rememberSaveable { mutableStateOf(open) }
    var note by rememberSaveable { mutableStateOf(open) }
    var weather by rememberSaveable { mutableStateOf(true) }
    // To Gemini: the choices of the last time, so an update after each workout does not ask for them again.
    val scope = rememberCoroutineScope()
    var ready by rememberSaveable { mutableStateOf(gemini == null) }
    LaunchedEffect(Unit) {
        if (!ready) {
            app.settings.geminiSend.first()?.let { personal = "personal" in it; heart = "heart" in it; note = "note" in it }
            ready = true
        }
    }
    if (!ready) return
    val message = text(profile, AiCoach.Options(personal, heart, weather, note, direct = gemini != null))

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (gemini != null) t("מה יישלח ל-Gemini", "What will be sent to Gemini") else t("מה יישלח ל-AI", "What will be sent to the AI")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (top != null) {
                    top()
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text(t("מה עוד לצרף", "What else to include"), fontWeight = FontWeight.Bold)
                }
                if (gemini != null) Text(geminiUse(gemini.paid), style = MaterialTheme.typography.bodySmall)
                Tick(personal, t("גיל, מין, גובה, משקל ו-BMI", "Age, sex, height, weight and BMI")) { personal = it }
                Tick(heart, t("דופק", "Heart rate")) { heart = it }
                if (gemini != null && hasNote) {
                    Tick(note, t("ההערה שכתבת", "The note you wrote")) { note = it }
                    if (!note) Text(t("בלי ההערה, התוכנית לא תתחשב במה שכתבת בה, למשל כאב או מגבלה.", "Without the note, the plan will not consider what you wrote in it, like a pain or a limit."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (forecast != null) Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = weather && forecast == ForecastState.READY, enabled = forecast == ForecastState.READY, onCheckedChange = { weather = it },
                        modifier = Modifier.size(20.dp))
                    Column(Modifier.padding(start = 10.dp)) {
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
                    if (gemini != null) t("בלי שם, מייל או מיקום. זה כל מה שיישלח:", "No name, email or location. This is all that will be sent:")
                    else t("בלי שם, מייל או מיקום. השליחה נעשית ממך, באפליקציה שתבחר.", "No name, email or location. You do the sending, in the app you choose."),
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
            if (gemini != null) TextButton(onClick = {
                val chosen = listOfNotNull("personal".takeIf { personal }, "heart".takeIf { heart }, "note".takeIf { note }).toSet()
                scope.launch {
                    app.settings.setGeminiSend(chosen)
                    onAsk(message, profile)
                    onClose()
                }
            }) { Text(t("שליחה ל-Gemini", "Send to Gemini")) }
            else TextButton(onClick = { AiCoach.share(context, message); onClose() }) { Text(t("שליחה לאפליקציית AI", "Send to an AI app")) }
        },
        dismissButton = {
            Row {
                if (gemini == null) TextButton(onClick = { copy(context, message) }) { Text(t("העתקה", "Copy")) }
                TextButton(onClick = onClose) { Text(t("ביטול", "Cancel")) }
            }
        }
    )
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AI Walking", text))
    Toast.makeText(context, t("הועתק. אפשר להדביק בכל אפליקציית AI.", "Copied. You can paste it into any AI app."), Toast.LENGTH_SHORT).show()
}

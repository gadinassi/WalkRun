package com.example.walkrun.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.walkrun.WalkRunApp
import com.example.walkrun.data.AiDay
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.Outdoor
import com.example.walkrun.data.PlanReminder
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.data.YearReview
import com.example.walkrun.report.PlanReminders
import com.example.walkrun.report.PlanWeather
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import com.example.walkrun.util.Format
import com.example.walkrun.util.TimeText
import com.example.walkrun.util.t
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale

/**
 * The plan from an AI app: ask for it, paste the answer, check and fix it, approve it, and then follow it with a reminder
 * on each workout day. [sharedText]: an answer that was shared to the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiPlanScreen(app: WalkRunApp, sharedText: String?, onSharedTextUsed: () -> Unit, onBack: () -> Unit, onRecording: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val plan by app.settings.aiPlan.collectAsStateWithLifecycle(initialValue = null)
    val wishes by app.settings.aiWishes.collectAsStateWithLifecycle(initialValue = AiWishes())
    val reminder by app.settings.aiPlanReminder.collectAsStateWithLifecycle(initialValue = PlanReminder())
    val workouts by app.workouts.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val start = rememberWorkoutStarter(onRecording)
    // The plan that was read and is not approved yet (AiPlan.encode).
    var draftText by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()

    fun read(text: String) {
        when (val r = AiPlan.parse(text, LocalDate.now())) {
            is AiPlan.Companion.Parsed.Found -> { draftText = r.plan.encode(); problem = null }
            AiPlan.Companion.Parsed.Past -> problem = t("התאריכים בתוכנית הזו כבר עברו. בקש מה-AI תוכנית חדשה.", "The dates of this plan have passed. Ask the AI for a new plan.")
            AiPlan.Companion.Parsed.Nothing -> problem = t(
                "לא נמצאה תוכנית בטקסט. העתק את הבלוק הנפרד בסוף התשובה של ה-AI, עם השורות שמתחילות בתאריך, ונסה שוב.",
                "No plan was found in the text. Copy the separate block at the end of the AI's answer, with the lines that start with a date, and try again."
            )
        }
    }
    LaunchedEffect(sharedText) {
        if (sharedText != null) { read(sharedText); onSharedTextUsed() }
    }

    var forecast by remember { mutableStateOf<Forecast?>(null) }
    LaunchedEffect(Unit) { forecast = PlanWeather.forecast(app) }

    // Can the phone show the reminders? Checked again after a visit to the phone settings.
    var allowed by remember { mutableStateOf(true) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { allowed = PlanReminders.allowed(context) } }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = PlanReminders.allowed(context) }

    fun setReminder(r: PlanReminder) {
        scope.launch { app.settings.setAiPlanReminder(r); PlanReminders.schedule(app) }
        if (r.on && !allowed && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(t("🤖 תוכנית מ-AI", "🤖 AI plan")) }, navigationIcon = {
            TextButton(onClick = { if (draftText != null) draftText = null else onBack() }) { Text(t("חזרה", "Back")) }
        })
    }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val draft = draftText?.let { AiPlan.decode(it) }
            val saved = plan
            if (draft != null) {
                PlanDraft(
                    draft, workouts, reminder, wishes, forecast, onChange = { draftText = it.encode() }, onReminder = ::setReminder,
                    onApprove = {
                        scope.launch { app.settings.setAiPlan(draft); PlanReminders.schedule(app) }
                        if (reminder.on && !allowed && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        draftText = null
                    },
                    onCancel = { draftText = null }
                )
                return@Column
            }
            problem?.let {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(it, Modifier.padding(12.dp))
                }
            }
            if (saved != null) {
                PlanToday(saved, workouts, today, idle = tracking.status == TrackingStatus.IDLE) { d -> start(d.type ?: WorkoutType.WALK, null, d.key) }
                WeatherAdvice(saved, forecast, wishes.days, today, isDone = { saved.done(it, workouts)?.complete == true }) { changed ->
                    scope.launch { app.settings.setAiPlan(changed); PlanReminders.schedule(app) }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        saved.days.forEach { d -> DayRow(d, status(saved, d, workouts, today), weather = weatherOf(d, forecast, today)) }
                        ForecastCredit(saved, forecast)
                    }
                }
                ReminderCard(reminder, allowed, ::setReminder)
            }
            HowTo(hasPlan = saved != null, onAsk = { asking = true }, onPaste = {
                val text = clipboardText(context)
                if (text.isNullOrBlank()) problem = t("אין טקסט מועתק. העתק קודם את התוכנית מהתשובה של ה-AI.", "Nothing was copied. Copy the plan from the AI's answer first.")
                else read(text)
            })
            if (saved != null) TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text(t("מחיקת התוכנית", "Delete the plan")) }
        }
    }

    if (asking) AiPromptDialog(app, workouts) { asking = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(t("למחוק את התוכנית?", "Delete the plan?")) },
        text = { Text(t("גם התזכורות יופסקו. האימונים שלך לא נמחקים.", "The reminders stop too. Your workouts are not deleted.")) },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                scope.launch { app.settings.setAiPlan(null); PlanReminders.schedule(app) }
            }) { Text(t("מחיקה", "Delete")) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("ביטול", "Cancel")) } }
    )
}

private fun clipboardText(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()

/** For example "חמישי 31/12". */
internal fun dayName(d: LocalDate): String = "${YearReview.DAYS[d.dayOfWeek]} ${d.dayOfMonth}/${d.monthValue}"

private fun status(plan: AiPlan, d: AiDay, workouts: List<WorkoutEntity>, today: LocalDate): String {
    val done = plan.done(d, workouts)
    return when {
        done != null && (d.rest || done.complete) -> "✓ ${Format.km(done.meters)}"
        done != null -> Format.km(done.meters)
        d.rest -> ""
        d.date < today -> t("לא בוצע", "Not done")
        d.date == today -> t("היום", "Today")
        else -> ""
    }
}

@Composable
internal fun HowTo(hasPlan: Boolean, onAsk: () -> Unit, onPaste: () -> Unit) {
    // The card is light in the dark theme too, so its buttons do not follow the theme.
    val onLavender = ButtonDefaults.buttonColors(containerColor = Color(0xFF4527A0), contentColor = Color.White)
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFEDE7F6), contentColor = Color(0xFF2A1B4D))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (hasPlan) t("תוכנית חדשה", "A new plan") else t("איך מקבלים תוכנית", "How to get a plan"), fontWeight = FontWeight.Bold)
            Text(t("1. בוחרים מטרות וימים מועדפים, ושולחים את הנתונים לאפליקציית AI, כמו ChatGPT, Gemini או Claude.", "1. Choose your goals and preferred days, and send your data to an AI app, like ChatGPT, Gemini or Claude."))
            Button(onClick = onAsk, modifier = Modifier.fillMaxWidth(), colors = onLavender) { Text(t("הכנת הנתונים ל-AI", "Prepare data for AI")) }
            Text(t("2. התוכנית מופיעה בסוף התשובה בבלוק נפרד. לוחצים שם על \"העתקה\" וחוזרים לכאן. אפשר גם לשתף את כל התשובה אל AI Walking.", "2. The plan is in a separate block at the end of the answer. Tap \"Copy\" there and come back here. You can also share the whole answer to AI Walking."))
            Button(onClick = onPaste, modifier = Modifier.fillMaxWidth(), colors = onLavender) { Text(t("הדבקת התוכנית", "Paste the plan")) }
            Text(t("3. בודקים את הימים ומאשרים. בכל יום אימון תגיע תזכורת.", "3. Check the days and approve. A reminder comes on each workout day."))
        }
    }
}

/** The weather under a workout that is still ahead. A rest day has no need for it. */
private fun weatherOf(d: AiDay, forecast: Forecast?, today: LocalDate): String? = if (d.rest || d.date < today) null else forecast?.get(d.date)?.short

/** MET Norway asks for a credit next to its data. */
@Composable
private fun ForecastCredit(plan: AiPlan, forecast: Forecast?) {
    if (forecast != null && plan.days.any { forecast[it.date] != null }) Text(
        t("טמפרטורה מורגשת. תחזית: MET Norway", "Felt temperature. Forecast: MET Norway"),
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 4.dp)
    )
}

/** Workouts on days when the weather is not fit all day, each with a better day to move it to. */
@Composable
internal fun WeatherAdvice(
    plan: AiPlan, forecast: Forecast?, preferred: Set<java.time.DayOfWeek>, today: LocalDate, isDone: (AiDay) -> Boolean, onChange: (AiPlan) -> Unit
) {
    forecast ?: return
    plan.days.filter { !it.rest && it.date >= today && forecast[it.date]?.level == Outdoor.BAD && !isDone(it) }.forEach { d ->
        val better = plan.betterDay(d, forecast, preferred, today)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE9C7), contentColor = Color(0xFF3D2800))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val reason = forecast[d.date]?.reason
                Text(t("⚠️ ${dayName(d.date)}: $reason", "⚠️ ${dayName(d.date)}: $reason"), fontWeight = FontWeight.Bold)
                Text(
                    if (better != null) t("לא מתאים לאימון בחוץ. ביום ${dayName(better.date)} יש מנוחה, ומזג האוויר טוב יותר.",
                        "Not fit for a workout outside. ${dayName(better.date)} is a rest day with better weather.")
                    else t("לא מתאים לאימון בחוץ, ואין בתוכנית יום מנוחה מתאים יותר. עדיף לדלג, או להתאמן בפנים.",
                        "Not fit for a workout outside, and the plan has no better rest day. Better to skip it, or train indoors.")
                )
                if (better != null) Button(
                    onClick = { onChange(plan.swap(d, better)) }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7A4B00), contentColor = Color.White)
                ) { Text(t("העברה ליום ${dayName(better.date)}", "Move to ${dayName(better.date)}")) }
            }
        }
    }
}

/** What was read from the answer. A tap on a day opens it for a change. */
@Composable
internal fun PlanDraft(
    plan: AiPlan, workouts: List<WorkoutEntity>, reminder: PlanReminder, wishes: AiWishes, forecast: Forecast?, onChange: (AiPlan) -> Unit,
    onReminder: (PlanReminder) -> Unit, onApprove: () -> Unit, onCancel: () -> Unit
) {
    var editing by remember { mutableStateOf<AiDay?>(null) }
    Text(t("זו התוכנית שנמצאה", "This is the plan that was found"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(t("AI יכול לטעות. בדוק שהתוכנית מתאימה לך, ולחץ על יום כדי לתקן אותו.", "AI can make mistakes. Check that the plan suits you, and tap a day to change it."))
    plan.againstUsual(workouts, LocalDate.now())?.takeIf { it > AiPlan.MUCH_MORE }?.let {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Text(
                String.format(Locale.US, t("⚠️ התוכנית ארוכה פי %.1f מהשבוע הרגיל שלך. עלייה חדה מעלה את הסיכון לפציעה. כדאי לקצר.",
                    "⚠️ This plan is %.1f times your usual week. A sharp increase raises the risk of injury. Consider making it shorter."), it),
                Modifier.padding(12.dp)
            )
        }
    }
    WeatherAdvice(plan, forecast, wishes.days, LocalDate.now(), isDone = { false }, onChange)
    wishes.otherDays(plan).takeIf { it.isNotEmpty() }?.let {
        Text(t("📅 יש אימון בימים שלא בחרת: ${AiWishes.names(it)}. אפשר לשנות אותם למנוחה.",
            "📅 There are workouts on days you did not choose: ${AiWishes.names(it)}. You can change them to rest."))
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            plan.days.forEach { d -> DayRow(d, "✎", weather = weatherOf(d, forecast, LocalDate.now()), onClick = { editing = d }) }
            ForecastCredit(plan, forecast)
        }
    }
    ReminderCard(reminder, allowed = true, onReminder)
    Button(onClick = onApprove, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(t("אישור התוכנית", "Approve the plan")) }
    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(t("ביטול", "Cancel")) }
    editing?.let { d ->
        EditDay(d, onClose = { editing = null }) { changed ->
            editing = null
            onChange(AiPlan(plan.days.map { if (it.date == d.date) changed else it }))
        }
    }
}

@Composable
internal fun DayRow(d: AiDay, end: String, weather: String? = null, onClick: (() -> Unit)? = null) {
    val row: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(when (d.type) { null -> "😴"; WorkoutType.RUN -> "🏃"; WorkoutType.WALK -> "🚶" }, style = MaterialTheme.typography.titleMedium)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(dayName(d.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(d.summary, fontWeight = if (d.rest) FontWeight.Normal else FontWeight.Bold)
                if (d.note.isNotEmpty()) Text(d.note, style = MaterialTheme.typography.bodySmall)
                weather?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text(end, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (onClick == null) row()
    else androidx.compose.material3.Surface(onClick = onClick, color = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface) { row() }
}

/** The workout of today, ready to start, or when the next one is. */
@Composable
internal fun PlanToday(plan: AiPlan, workouts: List<WorkoutEntity>, today: LocalDate, idle: Boolean, onStart: (AiDay) -> Unit) {
    val d = plan.on(today)
    val done = d?.let { plan.done(it, workouts) }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (d != null && !d.rest) {
                    Text(if (done?.complete == true) t("היום · ✓ בוצע", "Today · ✓ Done") else t("היום", "Today"), style = MaterialTheme.typography.labelLarge)
                    Text(d.summary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (d.note.isNotEmpty()) Text(d.note, style = MaterialTheme.typography.bodyMedium)
                    if (d.rounds != null) Text(t("עם 5 דקות חימום ו-5 דקות שחרור. ההודעות הקוליות מנחות.", "With a 5-minute warm-up and cool-down. The voice guides you."), style = MaterialTheme.typography.bodySmall)
                } else {
                    val next = plan.days.firstOrNull { it.date > today && !it.rest }
                    Text(
                        when {
                            next == null -> t("התוכנית הסתיימה 🎉", "The plan is finished 🎉")
                            d != null -> t("היום מנוחה 😴", "Today is a rest day 😴")
                            else -> t("אין אימון היום", "No workout today")
                        },
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
                    )
                    if (next != null) Text(t("הבא: ${dayName(next.date)} – ${next.summary}", "Next: ${dayName(next.date)} – ${next.summary}"))
                }
            }
            if (d != null && !d.rest && done?.complete != true) RoundIconButton(
                glyph = Glyph.PLAY, color = StartGreen, size = 64.dp, description = t("התחלת האימון של היום", "Start today's workout"), enabled = idle
            ) { onStart(d) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderCard(r: PlanReminder, allowed: Boolean, onChange: (PlanReminder) -> Unit) {
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("🔔 תזכורת בימי אימון", "🔔 Reminder on workout days"), fontWeight = FontWeight.Bold)
                    Text(t("בסביבות השעה ${clock(r.minuteOfDay)}", "At about ${clock(r.minuteOfDay)}"), style = MaterialTheme.typography.bodySmall)
                }
                if (r.on) TextButton(onClick = { picking = true }) { Text(t("שינוי שעה", "Change time")) }
                Switch(checked = r.on, onCheckedChange = { onChange(r.copy(on = it)) })
            }
            if (r.on && !allowed) {
                Text(t("ההתראות של AI Walking כבויות בטלפון, ולכן התזכורת לא תוצג.", "AI Walking notifications are off on this phone, so the reminder will not be shown."),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }) { Text(t("פתיחת הגדרות ההתראות", "Open notification settings")) }
            }
        }
    }
    if (picking) {
        val state = rememberTimePickerState(r.minuteOfDay / 60, r.minuteOfDay % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(t("שעת התזכורת", "Reminder time")) },
            text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = { picking = false; onChange(r.copy(minuteOfDay = state.hour * 60 + state.minute)) }) { Text(t("שמירה", "Save")) } },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(t("ביטול", "Cancel")) } }
        )
    }
}

internal fun clock(minuteOfDay: Int): String = String.format(Locale.US, "%d:%02d", minuteOfDay / 60, minuteOfDay % 60)

private enum class Goal { KM, MINUTES, ROUNDS }

/** Change one day before the plan is approved. */
@Composable
private fun EditDay(d: AiDay, onClose: () -> Unit, onSave: (AiDay) -> Unit) {
    var type by remember { mutableStateOf(d.type) }
    var goal by remember { mutableStateOf(if (d.rounds != null) Goal.ROUNDS else if (d.km == null && d.minutes != null) Goal.MINUTES else Goal.KM) }
    var km by remember { mutableStateOf(d.km?.let { String.format(Locale.US, "%.1f", it).removeSuffix(".0") } ?: "") }
    var minutes by remember { mutableStateOf(d.minutes?.toString() ?: "") }
    var pace by remember { mutableStateOf(d.paceSec?.let { TimeText.mmss(it) } ?: "") }

    val kmValue = km.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.3..60.0 }
    val minutesValue = minutes.toIntOrNull()?.takeIf { it in 5..400 }
    val paceValue = TimeText.parse(pace)?.takeIf { it in 150..1500 }
    val valid = type == null || ((pace.isBlank() || paceValue != null) && when (goal) {
        Goal.KM -> kmValue != null
        Goal.MINUTES -> minutesValue != null
        Goal.ROUNDS -> true
    })

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(dayName(d.date)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(type == WorkoutType.WALK, { type = WorkoutType.WALK }, { Text(WorkoutType.WALK.label) })
                    FilterChip(type == WorkoutType.RUN, { type = WorkoutType.RUN }, { Text(WorkoutType.RUN.label) })
                    FilterChip(type == null, { type = null }, { Text(t("מנוחה", "Rest")) })
                }
                if (type != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(goal == Goal.KM, { goal = Goal.KM }, { Text(t("ק\"מ", "km")) })
                        FilterChip(goal == Goal.MINUTES, { goal = Goal.MINUTES }, { Text(t("דקות", "minutes")) })
                        if (d.rounds != null) FilterChip(goal == Goal.ROUNDS, { goal = Goal.ROUNDS }, { Text(t("סבבים", "rounds")) })
                    }
                    when (goal) {
                        Goal.KM -> OutlinedTextField(km, { km = it.take(5) }, label = { Text(t("מרחק בק\"מ", "Distance in km")) }, singleLine = true,
                            isError = kmValue == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        Goal.MINUTES -> OutlinedTextField(minutes, { minutes = it.take(3) }, label = { Text(t("זמן בדקות", "Time in minutes")) }, singleLine = true,
                            isError = minutesValue == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Goal.ROUNDS -> Text(d.amount, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(pace, { pace = it.take(5) }, label = { Text(t("קצב לק\"מ, למשל 9:30 (רשות)", "Pace per km, like 9:30 (optional)")) }, singleLine = true,
                        isError = pace.isNotBlank() && paceValue == null)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(
                    if (type == null) AiDay(d.date, null) else d.copy(
                        type = type,
                        km = kmValue.takeIf { goal == Goal.KM }, minutes = minutesValue.takeIf { goal == Goal.MINUTES },
                        rounds = d.rounds.takeIf { goal == Goal.ROUNDS }, paceSec = paceValue
                    )
                )
            }) { Text(t("שמירה", "Save")) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(t("ביטול", "Cancel")) } }
    )
}

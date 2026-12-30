package com.example.walkrun.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.walkrun.WalkRunApp
import com.example.walkrun.auth.GoogleAuth
import com.example.walkrun.auth.SignInCancelledException
import com.example.walkrun.data.Account
import com.example.walkrun.data.AnnounceSettings
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.DisplaySettings
import com.example.walkrun.data.ThemeMode
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.tracking.IntervalPlanner
import com.example.walkrun.data.Sex
import com.example.walkrun.report.Reports
import com.example.walkrun.report.HealthSync
import com.example.walkrun.report.DriveBackup
import com.example.walkrun.report.WalkRunWidget
import com.example.walkrun.report.GoogleAccess
import com.example.walkrun.util.Format
import com.example.walkrun.util.Lang
import com.example.walkrun.util.TimeText
import androidx.compose.material3.AlertDialog
import androidx.health.connect.client.PermissionController
import android.app.Activity
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.walkrun.data.UserProfile
import com.example.walkrun.tracking.TrackingStatus
import com.example.walkrun.tracking.TrackingStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import com.example.walkrun.util.t

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: WalkRunApp, onBack: () -> Unit, onSignedOut: () -> Unit, onShoes: () -> Unit, onWeight: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tracking by TrackingStore.state.collectAsStateWithLifecycle()
    val account by app.settings.account.collectAsStateWithLifecycle(initialValue = null)
    val display by app.settings.display.collectAsStateWithLifecycle(initialValue = DisplaySettings())
    var signingIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }

    var loaded by remember { mutableStateOf(false) }
    var height by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }
    var birth by remember { mutableStateOf(LocalDate.now()) }
    var pickBirth by remember { mutableStateOf(false) }
    var sex by remember { mutableStateOf(Sex.MALE) }
    var annEnabled by remember { mutableStateOf(true) }
    var annByDistance by remember { mutableStateOf(true) }
    var annByTime by remember { mutableStateOf(false) }
    var annDistance by remember { mutableStateOf("") }
    var annTime by remember { mutableStateOf("") }
    var duckMusic by remember { mutableStateOf(true) }
    var kmSummary by remember { mutableStateOf(true) }
    var minSaveKm by remember { mutableStateOf("") }
    var repWeekly by remember { mutableStateOf(true) }
    var repImprove by remember { mutableStateOf(true) }
    var goalKm by remember { mutableStateOf("") }
    var monthGoalKm by remember { mutableStateOf("") }
    var stepsGoal by remember { mutableStateOf("8000") }
    var autoPause by remember { mutableStateOf(true) }
    var paceAlert by remember { mutableStateOf(false) }
    var slowPace by remember { mutableStateOf("") }
    var fastPace by remember { mutableStateOf("") }
    var intervalsOn by remember { mutableStateOf(false) }
    var workTime by remember { mutableStateOf("") }
    var restTime by remember { mutableStateOf("") }
    var repeats by remember { mutableStateOf("") }
    var ivByTime by remember { mutableStateOf(false) }
    var ivTotalMin by remember { mutableStateOf("") }
    var ivWarmup by remember { mutableStateOf("") }
    var ivCooldown by remember { mutableStateOf("") }
    val healthOn by app.settings.healthConnect.collectAsStateWithLifecycle(initialValue = false)
    val driveOn by app.settings.driveBackup.collectAsStateWithLifecycle(initialValue = false)
    val lastBackup by app.settings.lastBackup.collectAsStateWithLifecycle(initialValue = 0L)
    var driveBusy by remember { mutableStateOf<String?>(null) }
    var restoreInfo by remember { mutableStateOf<DriveBackup.Info?>(null) }
    // What to do after the Drive approval window: back up now (true) or only turn the switch on.
    var afterDriveApproval by remember { mutableStateOf<(suspend (String) -> Unit)?>(null) }
    val driveApproval = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val auth = GoogleAccess.fromApprovalResult(context, res.data)
        val next = afterDriveApproval
        afterDriveApproval = null
        if (res.resultCode == Activity.RESULT_OK && auth is GoogleAccess.Auth.Token && next != null) {
            scope.launch { next(auth.value) }
        } else {
            driveBusy = null
            Toast.makeText(context, t("האישור ל-Google Drive בוטל.", "Google Drive approval was cancelled."), Toast.LENGTH_LONG).show()
        }
    }

    /** Gets a Drive token (approval window if needed), then runs [action]. */
    fun withDrive(busyText: String, action: suspend (String) -> Unit) {
        val email = account?.email?.takeIf { it != Account.GUEST.email && it.contains('@') }
        if (email == null) {
            Toast.makeText(context, t("יש להתחבר עם Google קודם.", "Please sign in with Google first."), Toast.LENGTH_LONG).show()
            return
        }
        driveBusy = busyText
        val wrapped: suspend (String) -> Unit = { token ->
            try {
                action(token)
            } catch (e: Exception) {
                Log.w("DriveBackup", "Drive action failed", e)
                Toast.makeText(context, t("הפעולה נכשלה: ${e.message?.take(120)}", "The action failed: ${e.message?.take(120)}"), Toast.LENGTH_LONG).show()
            } finally {
                driveBusy = null
            }
        }
        scope.launch {
            try {
                when (val auth = GoogleAccess.authorize(context, email, DriveBackup.SCOPE)) {
                    is GoogleAccess.Auth.Token -> wrapped(auth.value)
                    is GoogleAccess.Auth.NeedsApproval -> {
                        afterDriveApproval = wrapped
                        driveApproval.launch(IntentSenderRequest.Builder(auth.intent).build())
                    }
                }
            } catch (e: Exception) {
                driveBusy = null
                Log.w("DriveBackup", "Authorize failed", e)
                Toast.makeText(context, t("ההרשאה נכשלה: ${e.message?.take(120)}", "Authorization failed: ${e.message?.take(120)}"), Toast.LENGTH_LONG).show()
            }
        }
    }
    // Health Connect permission screen. After approval, all saved workouts are written once.
    val healthPermission = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        if (granted.containsAll(HealthSync.PERMISSIONS)) {
            scope.launch {
                app.settings.setHealthConnect(true)
                val n = HealthSync.writeAll(app)
                Toast.makeText(context, t("Health Connect מחובר. נכתבו $n אימונים.", "Health Connect connected. $n workouts written."), Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(context, t("לא ניתנה הרשאה ל-Health Connect.", "Health Connect permission was not granted."), Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        val p = app.settings.profile.first()
        val a = app.settings.announce.first()
        height = p.heightCm.toString()
        weight = p.weightKg.toString()
        birth = p.birthDate
        sex = p.sex
        annEnabled = a.enabled
        annByDistance = a.byDistance
        annByTime = a.byTime
        annDistance = a.distanceKm.toString()
        annTime = a.timeMin.toString()
        duckMusic = a.duckMusic
        kmSummary = a.kmSummary
        val r = app.settings.reports.first()
        minSaveKm = r.minSaveKm.toString()
        repWeekly = r.weekly
        repImprove = r.onImprovement
        goalKm = if (r.weeklyGoalKm > 0) r.weeklyGoalKm.toString() else "0"
        monthGoalKm = if (r.monthlyGoalKm > 0) r.monthlyGoalKm.toString() else "0"
        stepsGoal = app.settings.dailyStepsGoal.first().toString()
        val tr = app.settings.training.first()
        autoPause = tr.autoPause
        paceAlert = tr.paceAlert
        slowPace = mmss(tr.slowPaceSec)
        fastPace = mmss(tr.fastPaceSec)
        intervalsOn = tr.intervals
        workTime = mmss(tr.workSec)
        restTime = mmss(tr.restSec)
        repeats = tr.repeats.toString()
        ivByTime = tr.intervalsByTime
        ivTotalMin = tr.totalMin.toString()
        ivWarmup = mmss(tr.warmupSec)
        ivCooldown = mmss(tr.cooldownSec)
        loaded = true
    }

    // The settings are split by topic: a list of topics, and one short page per topic.
    var section by remember { mutableStateOf<SettingsSection?>(null) }
    androidx.activity.compose.BackHandler(enabled = section != null) { section = null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(section?.let { "${it.icon} ${it.title}" } ?: t("הגדרות", "Settings")) },
                navigationIcon = {
                    TextButton(onClick = { if (section != null) section = null else onBack() }) { Text(t("חזרה", "Back")) }
                }
            )
        }
    ) { padding ->
        if (!loaded) return@Scaffold
        val sec = section
        if (sec == null) {
            SettingsMenu(
                Modifier.padding(padding),
                summary = { s ->
                    when (s) {
                        SettingsSection.PROFILE -> t(
                            "גובה $height · משקל $weight · גיל ${Period.between(birth, LocalDate.now()).years}",
                            "Height $height · Weight $weight · Age ${Period.between(birth, LocalDate.now()).years}"
                        )
                        SettingsSection.TRAINING -> listOfNotNull(
                            if (autoPause) t("השהיה אוטומטית", "Auto-pause") else null,
                            if (paceAlert) t("התראת קצב", "Pace alert") else null
                        ).joinToString(" · ").ifEmpty { t("נעליים, השהיה אוטומטית, התראת קצב", "Shoes, auto-pause, pace alert") }
                        SettingsSection.INTERVALS -> if (!intervalsOn) t("כבוי", "Off")
                            else if (ivByTime) t("לפי זמן: $ivTotalMin דק', ריצה $workTime", "By time: $ivTotalMin min, run $workTime")
                            else t("$repeats × ריצה $workTime / הליכה $restTime", "$repeats × run $workTime / walk $restTime")
                        SettingsSection.HEART -> t("רצועת דופק Bluetooth", "Bluetooth heart rate strap")
                        SettingsSection.VOICE -> if (!annEnabled) t("כבוי", "Off") else listOfNotNull(
                            if (annByDistance) t("כל $annDistance ק\"מ", "Every $annDistance km") else null,
                            if (annByTime) t("כל $annTime דק'", "Every $annTime min") else null,
                            if (kmSummary) t("סיכום לכל ק\"מ", "Summary every km") else null
                        ).joinToString(" · ")
                        SettingsSection.GOALS -> t("שבועי $goalKm ק\"מ · חודשי $monthGoalKm ק\"מ", "Weekly $goalKm km · Monthly $monthGoalKm km") +
                            (if (repWeekly || repImprove) t(" · דוחות במייל", " · Email reports") else "")
                        SettingsSection.CONNECT -> listOf(
                            if (healthOn) t("Health Connect מחובר", "Health Connect on") else t("Health Connect כבוי", "Health Connect off"),
                            if (driveOn) t("גיבוי פעיל", "Backup on") else t("גיבוי כבוי", "Backup off")
                        ).joinToString(" · ")
                        SettingsSection.DISPLAY -> display.theme.label + " · " + languageLabel(Lang.choice) +
                            if (display.keepScreenOn) t(" · מסך דלוק באימון", " · Screen on during workout") else ""
                        SettingsSection.ACCOUNT -> account?.takeIf { it != Account.GUEST }?.email ?: t("לא מחובר", "Not signed in")
                        SettingsSection.FEEDBACK -> t("רעיון, תקלה או מחמאה – נשמח לשמוע", "Idea, bug or compliment – we'd love to hear it")
                        SettingsSection.SHARE -> t("המלצה לחברים ב-WhatsApp, במייל או בכל אפליקציה", "Recommend to friends via WhatsApp, email or any app")
                        SettingsSection.ABOUT -> t("גרסה ${com.example.walkrun.BuildConfig.VERSION_NAME}", "Version ${com.example.walkrun.BuildConfig.VERSION_NAME}")
                    }
                },
                // Share opens the share sheet directly; the other topics open their page.
                onOpen = { if (it == SettingsSection.SHARE) ShareApp.share(context) else section = it }
            )
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (sec == SettingsSection.PROFILE) {
            NumberField(t("גובה (ס\"מ)", "Height (cm)"), height, min = 100.0, max = 230.0) { height = it }
            NumberField(t("משקל (ק\"ג)", "Weight (kg)"), weight, decimal = true, step = 0.5, min = 30.0, max = 250.0) { weight = it }
            ExternalWeightRow(app) { weight = it.toString() }
            TextButton(onClick = onWeight) { Text(t("⚖️ מעקב משקל ו-BMI ›", "⚖️ Weight log and BMI ›")) }
            // Read-only field. A tap opens the calendar.
            Box(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = birth.format(BIRTH_FORMAT),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(t("תאריך לידה", "Date of birth")) },
                    supportingText = { Text(t("גיל: ${Period.between(birth, LocalDate.now()).years}", "Age: ${Period.between(birth, LocalDate.now()).years}")) },
                    trailingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Box(Modifier.matchParentSize().clickable { pickBirth = true })
            }
            Text(t("מין", "Sex"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = sex == Sex.MALE, onClick = { sex = Sex.MALE })
                Text(t("זכר", "Male"))
                Spacer(Modifier.width(24.dp))
                RadioButton(selected = sex == Sex.FEMALE, onClick = { sex = Sex.FEMALE })
                Text(t("נקבה", "Female"))
            }
            }

            // Display: applied at once, without the Save button.
            if (sec == SettingsSection.DISPLAY) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThemeMode.entries.forEach { m ->
                    RadioButton(
                        selected = display.theme == m,
                        onClick = { scope.launch { app.settings.saveDisplay(display.copy(theme = m)) } }
                    )
                    Text(m.label)
                    Spacer(Modifier.width(8.dp))
                }
            }
            Text(t("שפה", "Language"), style = MaterialTheme.typography.titleSmall)
            listOf(Lang.AUTO, Lang.HE, Lang.EN).forEach { l ->
                Row(
                    Modifier.fillMaxWidth().clickable { Lang.set(context, l) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = Lang.choice == l, onClick = { Lang.set(context, l) })
                    Text(languageLabel(l, long = true))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = display.keepScreenOn,
                    onCheckedChange = { on -> scope.launch { app.settings.saveDisplay(display.copy(keepScreenOn = on)) } }
                )
                Text(t("מסך דלוק בזמן אימון", "Keep screen on during workouts"))
            }
            Text(t("השינויים כאן נשמרים מיד.", "Changes here are saved immediately."), style = MaterialTheme.typography.bodySmall)
            }

            if (sec == SettingsSection.TRAINING) {
            OutlinedButton(onClick = onShoes, modifier = Modifier.fillMaxWidth()) { Text(t("👟 נעליים ומעקב בלאי ›", "👟 Shoes and wear tracking ›")) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = autoPause, onCheckedChange = { autoPause = it })
                Text(t("השהיה אוטומטית בעצירה (רמזור, מנוחה)", "Auto-pause when you stop (traffic light, rest)"))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = paceAlert, onCheckedChange = { paceAlert = it })
                Text(t("התראת קצב", "Pace alert"))
            }
            if (paceAlert) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { TimeField(t("איטי מ- (דק':שנ')", "Slower than (min:sec)"), slowPace, stepSec = 5, minSec = 120, maxSec = 1800) { slowPace = it } }
                    Box(Modifier.weight(1f)) { TimeField(t("מהיר מ- (דק':שנ')", "Faster than (min:sec)"), fastPace, stepSec = 5, minSec = 120, maxSec = 1800) { fastPace = it } }
                }
                Text(t("קצב לקילומטר. הודעה כשהקצב יוצא מהטווח, לכל היותר פעם בדקה.", "Pace per km. You are alerted when the pace leaves the range, at most once a minute."), style = MaterialTheme.typography.bodySmall)
            }
            }

            if (sec == SettingsSection.INTERVALS) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = intervalsOn, onCheckedChange = { intervalsOn = it })
                Text(t("אינטרוולים (ריצה והליכה לסירוגין)", "Intervals (alternate running and walking)"))
            }
            if (intervalsOn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = !ivByTime, onClick = { ivByTime = false })
                    Text(t("סבבים קבועים", "Fixed rounds"))
                    Spacer(Modifier.width(12.dp))
                    RadioButton(selected = ivByTime, onClick = { ivByTime = true })
                    Text(t("לפי זמן כולל", "By total time"))
                }
                if (!ivByTime) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { TimeField(t("ריצה (דק':שנ')", "Run (min:sec)"), workTime) { workTime = it } }
                        Box(Modifier.weight(1f)) { TimeField(t("הליכה (דק':שנ')", "Walk (min:sec)"), restTime) { restTime = it } }
                        Box(Modifier.weight(0.7f)) { NumberField(t("סבבים", "Rounds"), repeats, min = 1.0, max = 50.0) { repeats = it } }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { NumberField(t("זמן כולל (דק')", "Total time (min)"), ivTotalMin, min = 10.0, max = 180.0) { ivTotalMin = it } }
                        Box(Modifier.weight(1f)) { TimeField(t("ריצה (דק':שנ')", "Run (min:sec)"), workTime, stepSec = 5) { workTime = it } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { TimeField(t("חימום (דק':שנ')", "Warm-up (min:sec)"), ivWarmup, stepSec = 30, minSec = 300, maxSec = 1800) { ivWarmup = it } }
                        Box(Modifier.weight(1f)) { TimeField(t("שחרור (דק':שנ')", "Cool-down (min:sec)"), ivCooldown, stepSec = 30, minSec = 0, maxSec = 1800) { ivCooldown = it } }
                    }
                    val preview = run {
                        val total = ivTotalMin.toIntOrNull()
                        val work = parseMmss(workTime)
                        val wu = parseMmss(ivWarmup)
                        val cd = parseMmss(ivCooldown)
                        if (total == null || work == null || wu == null || cd == null) null
                        else IntervalPlanner.plan(total * 60, work, wu, cd)
                    }
                    Text(
                        preview?.let {
                            t(
                                "${it.repeats} סבבים: ${mmss(it.workSec)} ריצה · ${mmss(it.restSec)} הליכה. " +
                                    "חימום ${mmss(it.warmupSec)}, שחרור ${mmss(it.cooldownSec)}. סה\"כ ${mmss(it.totalSec)}.",
                                "${it.repeats} rounds: ${mmss(it.workSec)} run · ${mmss(it.restSec)} walk. " +
                                    "Warm-up ${mmss(it.warmupSec)}, cool-down ${mmss(it.cooldownSec)}. Total ${mmss(it.totalSec)}."
                            )
                        } ?: t("הזמן קצר מדי לשני סבבים לפחות.", "Too short for at least two rounds."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (preview == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
                Text(t("האינטרוולים פועלים בכל אימון כל עוד האפשרות מסומנת. כל אימון אינטרוולים מתחיל ב-5 דקות חימום.", "Intervals run in every workout while this option is checked. Every interval workout starts with a 5-minute warm-up."), style = MaterialTheme.typography.bodySmall)
            }
            }

            if (sec == SettingsSection.HEART) {
            HeartRateSettings(app)
            Text(
                t("שעון Garmin: הדופק נכנס לאימון אחרי הסיום, דרך Health Connect (בסיכום האימון: \"ייבוא דופק מהשעון\").", "Garmin watch: heart rate is added to the workout after it ends, through Health Connect (in the workout summary: \"Import heart rate from watch\")."),
                style = MaterialTheme.typography.bodySmall
            )
            }

            if (sec == SettingsSection.VOICE) {
            VoiceSettings(app)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("הפעלה", "On"), modifier = Modifier.weight(1f))
                Switch(checked = annEnabled, onCheckedChange = { annEnabled = it })
            }
            // Distance and time are independent. Both can be on together.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = annByDistance, onCheckedChange = { annByDistance = it }, enabled = annEnabled)
                Text(t("לפי מרחק", "By distance"))
            }
            if (annByDistance) {
                NumberField(t("כל כמה ק\"מ", "Every how many km"), annDistance, decimal = true, step = 0.5, min = 0.5, max = 50.0) { annDistance = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = annByTime, onCheckedChange = { annByTime = it }, enabled = annEnabled)
                Text(t("לפי זמן", "By time"))
            }
            if (annByTime) {
                NumberField(t("כל כמה דקות", "Every how many minutes"), annTime, min = 1.0, max = 120.0) { annTime = it }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = kmSummary, onCheckedChange = { kmSummary = it }, enabled = annEnabled)
                Text(t("סיכום אחרי כל ק\"מ (זמן ושינוי מהק\"מ הקודם)", "Summary after every km (time and change from the previous km)"))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = duckMusic, onCheckedChange = { duckMusic = it })
                Text(t("הנמכת מוזיקה בזמן הודעה", "Lower music during announcements"))
            }
            Text(t("שינוי בהודעות משפיע על האימון הבא, לא על אימון פעיל.", "Changes apply from the next workout, not to an active one."), style = MaterialTheme.typography.bodySmall)
            }

            if (sec == SettingsSection.GOALS) {
            NumberField(t("יעד שבועי, ראשון עד שבת (ק\"מ, 0 = ללא יעד)", "Weekly goal, Sunday to Saturday (km, 0 = no goal)"), goalKm, decimal = true, step = 1.0, min = 0.0, max = 500.0) { goalKm = it }
            NumberField(t("יעד חודשי (ק\"מ, 0 = ללא יעד)", "Monthly goal (km, 0 = no goal)"), monthGoalKm, decimal = true, step = 5.0, min = 0.0, max = 2000.0) { monthGoalKm = it }
            NumberField(t("יעד צעדים יומי (0 = ללא יעד)", "Daily steps goal (0 = no goal)"), stepsGoal, step = 500.0, min = 0.0, max = 50000.0) { stepsGoal = it }
            NumberField(t("לא לשמור אימון קצר מ- (ק\"מ)", "Don't save workouts shorter than (km)"), minSaveKm, decimal = true, step = 0.1, min = 0.0, max = 20.0) { minSaveKm = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = repWeekly, onCheckedChange = { repWeekly = it })
                Text(t("דוח שבועי במייל (יום ראשון בבוקר)", "Weekly email report (Sunday morning)"))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = repImprove, onCheckedChange = { repImprove = it })
                Text(t("דוח במייל כשיש שיפור או שיא אישי", "Email report on an improvement or personal record"))
            }
            Text(
                t("הדוח מגיע כהתראה. לחיצה עליה פותחת מייל מוכן עם הגרפים, ושולחים בלחיצה.", "The report arrives as a notification. Tapping it opens a ready email with the charts, sent with one tap."),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
                onClick = { scope.launch { Reports.openWeeklyEmail(context, app) } },
                modifier = Modifier.fillMaxWidth()
            ) { Text(t("שליחת הדוח השבועי עכשיו", "Send the weekly report now")) }
            }

            if (sec == SettingsSection.CONNECT) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("סנכרון ל-Health Connect", "Sync to Health Connect"))
                    Text(
                        t("אימונים, מרחק, צעדים וקלוריות יופיעו גם ב-Google Fit ובאפליקציות בריאות. הדופק משעון Garmin נקרא משם.", "Workouts, distance, steps and calories also appear in Google Fit and health apps. Heart rate from a Garmin watch is read from there."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = healthOn,
                    onCheckedChange = { on ->
                        if (!on) {
                            scope.launch { app.settings.setHealthConnect(false) }
                        } else if (!HealthSync.available(context)) {
                            Toast.makeText(context, t("Health Connect לא זמין במכשיר.", "Health Connect is not available on this device."), Toast.LENGTH_LONG).show()
                        } else {
                            healthPermission.launch(HealthSync.PERMISSIONS + HealthSync.HR_READ + HealthSync.WEIGHT_READ + HealthSync.STEPS_READ)
                        }
                    }
                )
            }
            HorizontalDivider()

            Text(t("גיבוי ל-Google Drive", "Backup to Google Drive"), style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("גיבוי אוטומטי כל לילה", "Automatic nightly backup"))
                    Text(
                        if (lastBackup > 0) t("גיבוי אחרון: ${Format.date(lastBackup)}", "Last backup: ${Format.date(lastBackup)}") else t("עדיין אין גיבוי.", "No backup yet."),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = driveOn,
                    enabled = driveBusy == null,
                    onCheckedChange = { on ->
                        if (!on) scope.launch { app.settings.setDriveBackup(false) }
                        else withDrive(t("מגבה...", "Backing up...")) { token ->
                            DriveBackup.backup(app, token)
                            app.settings.setDriveBackup(true)
                            Toast.makeText(context, t("הגיבוי הופעל ונשמר גיבוי ראשון.", "Backup is on, and a first backup was saved."), Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = driveBusy == null,
                    onClick = {
                        withDrive(t("מגבה...", "Backing up...")) { token ->
                            DriveBackup.backup(app, token)
                            Toast.makeText(context, t("הגיבוי נשמר ב-Google Drive.", "Backup saved to Google Drive."), Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(t("גיבוי עכשיו", "Back up now")) }
                OutlinedButton(
                    enabled = driveBusy == null && tracking.status == TrackingStatus.IDLE,
                    onClick = {
                        withDrive(t("בודק גיבוי...", "Checking backup...")) { token ->
                            val info = DriveBackup.info(token)
                            if (info == null) Toast.makeText(context, t("אין גיבוי ב-Google Drive.", "No backup in Google Drive."), Toast.LENGTH_LONG).show()
                            else restoreInfo = info
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(t("שחזור", "Restore")) }
            }
            driveBusy?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                t("הגיבוי נשמר בתיקייה מוסתרת של האפליקציה ב-Drive. AI Walking לא רואה קבצים אחרים שלך.", "The backup is kept in a hidden app folder in Drive. AI Walking cannot see your other files."),
                style = MaterialTheme.typography.bodySmall
            )
            }

            if (sec.savable) Button(onClick = {
                val h = height.toIntOrNull()
                val w = weight.toDoubleOrNull()
                val a = Period.between(birth, LocalDate.now()).years
                val d = annDistance.toDoubleOrNull()
                val tMin = annTime.toIntOrNull()
                val m = minSaveKm.toDoubleOrNull()
                val g = goalKm.ifBlank { "0" }.toDoubleOrNull()
                val mg = monthGoalKm.ifBlank { "0" }.toDoubleOrNull()
                val slow = parseMmss(slowPace)
                val fast = parseMmss(fastPace)
                val work = parseMmss(workTime)
                val rest = parseMmss(restTime)
                val rep = repeats.toIntOrNull()
                val ivTotal = ivTotalMin.toIntOrNull()
                val wu = parseMmss(ivWarmup)
                val cd = parseMmss(ivCooldown)
                val byTime = intervalsOn && ivByTime
                // A hidden (unchecked) field is not validated. Its last valid value is kept.
                val error = when {
                    h == null || h !in 100..230 -> t("גובה: ערך בין 100 ל-230 ס\"מ.", "Height: a value between 100 and 230 cm.")
                    w == null || w !in 30.0..250.0 -> t("משקל: ערך בין 30 ל-250 ק\"ג.", "Weight: a value between 30 and 250 kg.")
                    a !in 10..100 -> t("תאריך לידה: הגיל צריך להיות בין 10 ל-100.", "Date of birth: age must be between 10 and 100.")
                    annEnabled && !annByDistance && !annByTime && !kmSummary ->
                        t("הודעות קוליות: בחר מרחק, זמן או סיכום לכל ק\"מ.", "Voice announcements: choose distance, time or a summary every km.")
                    annByDistance && (d == null || d !in 0.1..50.0) -> t("מרחק הודעה: ערך בין 0.1 ל-50 ק\"מ.", "Announcement distance: a value between 0.1 and 50 km.")
                    annByTime && (tMin == null || tMin !in 1..120) -> t("זמן הודעה: ערך בין 1 ל-120 דקות.", "Announcement time: a value between 1 and 120 minutes.")
                    m == null || m !in 0.0..20.0 -> t("אימון קצר: ערך בין 0 ל-20 ק\"מ.", "Short workout: a value between 0 and 20 km.")
                    g == null || g !in 0.0..500.0 -> t("יעד שבועי: ערך בין 0 ל-500 ק\"מ.", "Weekly goal: a value between 0 and 500 km.")
                    mg == null || mg !in 0.0..2000.0 -> t("יעד חודשי: ערך בין 0 ל-2000 ק\"מ.", "Monthly goal: a value between 0 and 2000 km.")
                    paceAlert && (slow == null || fast == null || slow !in 120..1800 || fast !in 120..1800) ->
                        t("התראת קצב: כתוב קצב בצורה 8:00, בין 2:00 ל-30:00.", "Pace alert: enter a pace like 8:00, between 2:00 and 30:00.")
                    paceAlert && fast!! >= slow!! -> t("התראת קצב: הקצב המהיר צריך להיות קטן מהאיטי.", "Pace alert: the fast pace must be lower than the slow pace.")
                    byTime && (ivTotal == null || ivTotal !in 10..180) -> t("אינטרוולים: זמן כולל בין 10 ל-180 דקות.", "Intervals: total time between 10 and 180 minutes.")
                    byTime && (work == null || work !in 10..3600) -> t("אינטרוולים: זמן ריצה בצורה 0:45, בין 0:10 ל-60:00.", "Intervals: run time like 0:45, between 0:10 and 60:00.")
                    byTime && (wu == null || cd == null || wu !in 300..1800 || cd !in 0..1800) ->
                        t("אינטרוולים: חימום 5:00 עד 30:00, שחרור עד 30:00.", "Intervals: warm-up 5:00 to 30:00, cool-down up to 30:00.")
                    byTime && IntervalPlanner.plan(ivTotal!! * 60, work!!, wu!!, cd!!) == null ->
                        t("אינטרוולים: הזמן הכולל קצר מדי לשני סבבים לפחות.", "Intervals: total time is too short for at least two rounds.")
                    intervalsOn && !ivByTime && (work == null || rest == null || work !in 10..3600 || rest !in 10..3600) ->
                        t("אינטרוולים: זמנים בצורה 2:00, בין 0:10 ל-60:00.", "Intervals: times like 2:00, between 0:10 and 60:00.")
                    intervalsOn && !ivByTime && (rep == null || rep !in 1..50) -> t("אינטרוולים: מספר סבבים בין 1 ל-50.", "Intervals: number of rounds between 1 and 50.")
                    else -> null
                }
                if (error != null) {
                    Toast.makeText(context, error, Toast.LENGTH_LONG).show()
                    return@Button
                }
                scope.launch {
                    // A weight that was changed here is a weighing of today.
                    val changed = !app.settings.profileConfigured.first() || app.settings.profile.first().weightKg != w
                    app.settings.saveProfile(UserProfile(h!!, w!!, birth, sex))
                    if (changed) app.weights.add(LocalDate.now(), w)
                    val defaults = AnnounceSettings()
                    app.settings.saveAnnounce(
                        AnnounceSettings(
                            enabled = annEnabled,
                            byDistance = annByDistance,
                            byTime = annByTime,
                            distanceKm = d?.takeIf { it in 0.1..50.0 } ?: defaults.distanceKm,
                            timeMin = tMin?.takeIf { it in 1..120 } ?: defaults.timeMin,
                            duckMusic = duckMusic,
                            kmSummary = kmSummary
                        )
                    )
                    val oldTr = app.settings.training.first()
                    app.settings.saveTraining(
                        TrainingSettings(
                            autoPause = autoPause,
                            paceAlert = paceAlert,
                            slowPaceSec = slow?.takeIf { paceAlert } ?: oldTr.slowPaceSec,
                            fastPaceSec = fast?.takeIf { paceAlert } ?: oldTr.fastPaceSec,
                            intervals = intervalsOn,
                            workSec = work?.takeIf { intervalsOn } ?: oldTr.workSec,
                            restSec = rest?.takeIf { intervalsOn && !ivByTime } ?: oldTr.restSec,
                            repeats = rep?.takeIf { intervalsOn && !ivByTime } ?: oldTr.repeats,
                            intervalsByTime = ivByTime,
                            totalMin = ivTotal?.takeIf { byTime } ?: oldTr.totalMin,
                            warmupSec = wu?.takeIf { byTime } ?: oldTr.warmupSec,
                            cooldownSec = cd?.takeIf { byTime } ?: oldTr.cooldownSec
                        )
                    )
                    app.settings.saveReports(ReportSettings(
                        minSaveKm = m!!, weekly = repWeekly, onImprovement = repImprove,
                        weeklyGoalKm = g!!, monthlyGoalKm = mg!!
                    ))
                    app.settings.setDailyStepsGoal((stepsGoal.toIntOrNull() ?: 0).coerceIn(0, 50000))
                    WalkRunWidget.refresh(context)
                    Toast.makeText(context, t("ההגדרות נשמרו.", "Settings saved."), Toast.LENGTH_SHORT).show()
                    section = null
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(t("שמירה", "Save")) }

            if (sec == SettingsSection.ABOUT) AboutSection()
            if (sec == SettingsSection.FEEDBACK) FeedbackSection()

            if (sec == SettingsSection.ACCOUNT) {
            val isGuest = account == null || account == Account.GUEST
            Text(
                if (isGuest) t("לא מחובר. הנתונים נשמרים במכשיר.", "Not signed in. Your data is stored on this device.")
                else t("מחובר כ: ${account?.name} (${account?.email})", "Signed in as: ${account?.name} (${account?.email})")
            )
            // A guest can always connect a Google account later. The saved workouts stay.
            if (isGuest) {
                Button(
                    enabled = !signingIn,
                    onClick = {
                        signingIn = true
                        signInError = null
                        scope.launch {
                            val result = GoogleAuth.signIn(context)
                            val signedIn = result.getOrNull()
                            if (signedIn != null) {
                                app.settings.saveAccount(signedIn)
                                Toast.makeText(context, t("התחברת כ-${signedIn.name}.", "Signed in as ${signedIn.name}."), Toast.LENGTH_SHORT).show()
                            } else {
                                val e = result.exceptionOrNull()
                                signInError = if (e is SignInCancelledException) null
                                else e?.message ?: t("ההתחברות נכשלה.", "Sign-in failed.")
                            }
                            signingIn = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (signingIn) t("מתחבר...", "Signing in...") else t("התחברות עם Google", "Sign in with Google")) }
                signInError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            // Signing out during a workout would leave the recording running without a user.
            val workoutActive = tracking.status != TrackingStatus.IDLE
            if (!isGuest) OutlinedButton(
                onClick = {
                    scope.launch {
                        runCatching { GoogleAuth.signOut(context) }
                        app.settings.saveAccount(null)
                        onSignedOut()
                    }
                },
                enabled = !workoutActive,
                modifier = Modifier.fillMaxWidth()
            ) { Text(t("התנתקות", "Sign out")) }
            if (workoutActive && !isGuest) {
                Text(t("יש לסיים את האימון הפעיל לפני התנתקות.", "Finish the active workout before signing out."), style = MaterialTheme.typography.bodySmall)
            }
            }
        }
    }

    restoreInfo?.let { info ->
        AlertDialog(
            onDismissRequest = { restoreInfo = null },
            title = { Text(t("לשחזר מהגיבוי?", "Restore from backup?")) },
            text = {
                Text(
                    t(
                        "הגיבוי מ-${info.modifiedTime.take(16).replace('T', ' ')} (UTC) יחליף את כל האימונים וההגדרות " +
                            "שבטלפון עכשיו. אימונים שנשמרו אחרי הגיבוי יימחקו. האפליקציה תיפתח מחדש.",
                        "The backup from ${info.modifiedTime.take(16).replace('T', ' ')} (UTC) will replace all workouts and settings " +
                            "on this phone now. Workouts saved after the backup will be deleted. The app will restart."
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreInfo = null
                    withDrive(t("משחזר...", "Restoring...")) { token -> DriveBackup.restore(app, token) }
                }) { Text(t("שחזור", "Restore")) }
            },
            dismissButton = { TextButton(onClick = { restoreInfo = null }) { Text(t("ביטול", "Cancel")) } }
        )
    }

    if (pickBirth) {
        // The date picker works in UTC milliseconds at midnight.
        val today = LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = birth.toEpochDay() * DAY_MS,
            yearRange = (today.year - 100)..today.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.toEpochDay() * DAY_MS
                override fun isSelectableYear(year: Int) = year <= today.year
            }
        )
        DatePickerDialog(
            onDismissRequest = { pickBirth = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { birth = LocalDate.ofEpochDay(it / DAY_MS) }
                    pickBirth = false
                }) { Text(t("אישור", "OK")) }
            },
            dismissButton = { TextButton(onClick = { pickBirth = false }) { Text(t("ביטול", "Cancel")) } }
        ) {
            DatePicker(state = state, title = { Text(t("תאריך לידה", "Date of birth"), Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

private const val DAY_MS = 86_400_000L

private fun mmss(sec: Int) = TimeText.mmss(sec)

private fun parseMmss(text: String): Int? = TimeText.parse(text)

/** Time as m:ss, with ▲▼ arrows of [stepSec] seconds inside [minSec]..[maxSec]. */
@Composable
private fun TimeField(
    label: String,
    value: String,
    stepSec: Int = 10,
    minSec: Int = 10,
    maxSec: Int = 3600,
    onChange: (String) -> Unit
) {
    fun shift(sign: Int) {
        val current = parseMmss(value) ?: minSec
        val snapped = (current + stepSec / 2) / stepSec * stepSec // Snap to the step grid.
        onChange(mmss((snapped + sign * stepSec).coerceIn(minSec, maxSec)))
    }
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == ':' }.take(5)) },
        label = { Text(label) },
        singleLine = true,
        trailingIcon = { StepArrows(onUp = { shift(1) }, onDown = { shift(-1) }) },
        modifier = Modifier.fillMaxWidth()
    )
}
private val BIRTH_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Settings topics. [savable] = the page has fields saved with the Save button (others apply at once). */
enum class SettingsSection(val icon: String, val savable: Boolean) {
    PROFILE("👤", true),
    TRAINING("🏃", true),
    INTERVALS("⏱️", true),
    VOICE("🔊", true),
    HEART("❤️", false),
    GOALS("🎯", true),
    CONNECT("🔗", false),
    DISPLAY("🎨", false),
    ACCOUNT("🔑", false),
    FEEDBACK("💬", false),
    SHARE("📤", false),
    ABOUT("ℹ️", false);

    val title: String
        get() = when (this) {
            PROFILE -> t("פרטים אישיים", "Personal details")
            TRAINING -> t("אימון", "Workout")
            INTERVALS -> t("אינטרוולים", "Intervals")
            VOICE -> t("הודעות קוליות", "Voice announcements")
            HEART -> t("חיישן דופק", "Heart rate sensor")
            GOALS -> t("יעדים ודוחות", "Goals and reports")
            CONNECT -> t("Health Connect וגיבוי", "Health Connect and backup")
            DISPLAY -> t("תצוגה", "Display")
            ACCOUNT -> t("חשבון", "Account")
            FEEDBACK -> t("הצעות לשיפור והערות", "Suggestions and feedback")
            SHARE -> t("שיתוף האפליקציה", "Share the app")
            ABOUT -> t("אודות", "About")
        }
}

/** The name of an app-language choice ([Lang.AUTO], [Lang.HE], [Lang.EN]). Hebrew and English are always shown in their own language. */
private fun languageLabel(choice: String, long: Boolean = false): String = when (choice) {
    Lang.HE -> "עברית"
    Lang.EN -> "English"
    else -> if (long) t("אוטומטי (לפי הטלפון)", "Automatic (phone language)") else t("שפה אוטומטית", "Auto language")
}

/** The first settings page: one row per topic, with a short line of its current values. */
@Composable
private fun SettingsMenu(modifier: Modifier, summary: (SettingsSection) -> String, onOpen: (SettingsSection) -> Unit) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSection.entries.forEach { s ->
            androidx.compose.material3.Card(
                onClick = { onOpen(s) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.icon, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            summary(s), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                    Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

/**
 * Weight from a scale or health app through Health Connect. Shows where the current weight came from,
 * and a button that takes the newest weighing now (asks for the permission the first time).
 */
@Composable
internal fun ExternalWeightRow(app: com.example.walkrun.WalkRunApp, onWeight: (Double) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (!HealthSync.available(context)) return
    val (time, source) = app.settings.externalWeight.collectAsStateWithLifecycle(initialValue = 0L to null).value
    var busy by remember { mutableStateOf(false) }

    suspend fun take() {
        busy = true
        val w = HealthSync.syncWeight(app, force = true)
        busy = false
        if (w != null) {
            onWeight(Math.round(w.kg * 10) / 10.0)
            Toast.makeText(context, t(
                    "המשקל עודכן: ${String.format(java.util.Locale.US, "%.1f", w.kg)} ק\"ג (${w.source}).",
                    "Weight updated: ${String.format(java.util.Locale.US, "%.1f", w.kg)} kg (${w.source})."
                ), Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, t("לא נמצאה שקילה ב-Health Connect בשנה האחרונה.", "No weigh-in found in Health Connect in the past year."), Toast.LENGTH_LONG).show()
        }
    }

    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.containsAll(HealthSync.WEIGHT_READ)) scope.launch { take() }
        else Toast.makeText(context, t("לא ניתנה הרשאה לקרוא משקל.", "Permission to read weight was not granted."), Toast.LENGTH_LONG).show()
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (time > 0) t(
                "משקל מ-${source ?: "אפליקציה חיצונית"}, ${Format.date(time)}. מתעדכן לבד בכל שקילה חדשה.",
                "Weight from ${source ?: "an external app"}, ${Format.date(time)}. Updates automatically with every new weigh-in."
            )
            else t("אפשר לקבל את המשקל ממשקל חכם או מאפליקציית בריאות, דרך Health Connect.", "You can get your weight from a smart scale or health app, through Health Connect."),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        TextButton(enabled = !busy, onClick = {
            scope.launch { if (HealthSync.canReadWeight(context)) take() else ask.launch(HealthSync.WEIGHT_READ) }
        }) { Text(if (busy) t("קורא...", "Reading...") else t("עדכון משקל", "Update weight")) }
    }
}

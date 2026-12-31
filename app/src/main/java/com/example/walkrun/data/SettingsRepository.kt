package com.example.walkrun.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.Period
import com.example.walkrun.report.Weather
import com.example.walkrun.tracking.VoiceChoice
import com.example.walkrun.tracking.VoiceSpeed
import com.example.walkrun.update.AppUpdate
import com.example.walkrun.update.NewVersion
import com.example.walkrun.util.t

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class Sex { MALE, FEMALE }

data class UserProfile(
    val heightCm: Int = 175,
    val weightKg: Double = 75.0,
    val birthDate: LocalDate = LocalDate.now().minusYears(DEFAULT_AGE),
    val sex: Sex = Sex.MALE
) {
    /** Age in full years today. Goes up by itself on the birthday. */
    val age: Int get() = Period.between(birthDate, LocalDate.now()).years

    companion object {
        const val DEFAULT_AGE = 40L
    }
}

/** Announcements by distance and by time are independent. Both can be on. */
data class AnnounceSettings(
    val enabled: Boolean = true,
    val byDistance: Boolean = true,
    val byTime: Boolean = false,
    val distanceKm: Double = 1.0,
    val timeMin: Int = 5,
    /** Turn music from other apps down while speaking. */
    val duckMusic: Boolean = true,
    /** After each km: its time and the change from the km before. */
    val kmSummary: Boolean = true
)

/**
 * [minSaveKm]: a workout shorter than this is not saved.
 * [weekly] / [onImprovement]: when to prepare an email report.
 */
data class ReportSettings(
    val minSaveKm: Double = 0.2,
    val weekly: Boolean = true,
    val onImprovement: Boolean = true,
    /** Weekly distance goal, Sunday to Saturday. 0 = no goal. */
    val weeklyGoalKm: Double = 0.0,
    /** Monthly distance goal, calendar month. 0 = no goal. */
    val monthlyGoalKm: Double = 0.0,
    /** Send the reports automatically with the Gmail API, instead of opening a draft. */
    val autoGmail: Boolean = false
)

/**
 * Settings for the workout itself.
 * Paces are seconds per km. Intervals: [workSec] effort, [restSec] rest, [repeats] rounds.
 */
data class TrainingSettings(
    val autoPause: Boolean = true,
    val paceAlert: Boolean = false,
    val slowPaceSec: Int = 600,
    val fastPaceSec: Int = 300,
    val intervals: Boolean = false,
    val workSec: Int = 120,
    val restSec: Int = 60,
    val repeats: Int = 8,
    /** Intervals by total time: the rounds and the rest are calculated (IntervalPlanner). */
    val intervalsByTime: Boolean = false,
    val totalMin: Int = 40,
    val warmupSec: Int = 300,
    val cooldownSec: Int = 300
)

/** The reminder on each workout day of the plan from the AI. */
data class PlanReminder(val on: Boolean = true, val minuteOfDay: Int = 8 * 60)

enum class ThemeMode {
    SYSTEM, LIGHT, DARK;

    val label: String
        get() = when (this) {
            SYSTEM -> t("לפי המכשיר", "System default")
            LIGHT -> t("בהיר", "Light")
            DARK -> t("כהה", "Dark")
        }
}

/** Display settings. They apply at once, without the Save button. */
data class DisplaySettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Keep the screen on while the workout screen is open. */
    val keepScreenOn: Boolean = true
)

data class Account(val name: String, val email: String) {
    companion object {
        /** Local user without a Google account. */
        val GUEST = Account(name = "אורח", email = "local")
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val HEIGHT = intPreferencesKey("height_cm")
        val WEIGHT = doublePreferencesKey("weight_kg")
        /** Old setting: age in years. Read only, to estimate the birth date after an update. */
        val AGE = intPreferencesKey("age")
        val BIRTH = longPreferencesKey("birth_epoch_day")
        val SEX = stringPreferencesKey("sex")
        val ANN_ENABLED = booleanPreferencesKey("announce_enabled")
        /** Old setting: "DISTANCE" or "TIME". Read only, to keep the user's choice after an update. */
        val ANN_MODE = stringPreferencesKey("announce_mode")
        val ANN_BY_DISTANCE = booleanPreferencesKey("announce_by_distance")
        val ANN_BY_TIME = booleanPreferencesKey("announce_by_time")
        val ANN_DISTANCE = doublePreferencesKey("announce_distance_km")
        val ANN_TIME = intPreferencesKey("announce_time_min")
        val ANN_DUCK = booleanPreferencesKey("announce_duck_music")
        val ANN_KM_SUMMARY = booleanPreferencesKey("announce_km_summary")
        val MIN_SAVE_KM = doublePreferencesKey("min_save_km")
        val REPORT_WEEKLY = booleanPreferencesKey("report_weekly")
        val REPORT_IMPROVE = booleanPreferencesKey("report_on_improvement")
        val WEEKLY_GOAL_KM = doublePreferencesKey("weekly_goal_km")
        val MONTHLY_GOAL_KM = doublePreferencesKey("monthly_goal_km")
        val AUTO_GMAIL = booleanPreferencesKey("report_auto_gmail")
        val THEME = stringPreferencesKey("theme_mode")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val AUTO_PAUSE = booleanPreferencesKey("auto_pause")
        val HEALTH_CONNECT = booleanPreferencesKey("health_connect")
        val DRIVE_BACKUP = booleanPreferencesKey("drive_backup")
        /** Version of the one-time recalculation of saved workouts (climb, max speed, trend text). */
        val STATS_FIX = intPreferencesKey("stats_fix_version")
        val WEIGHT_TIME = longPreferencesKey("weight_external_time")
        val WEIGHT_SOURCE = stringPreferencesKey("weight_external_source")
        val WEIGHTS_READ = longPreferencesKey("weights_read_until")
        val CURRENT_SHOE = longPreferencesKey("current_shoe_id")
        val PLAN_ACTIVE = booleanPreferencesKey("plan_active")
        val HR_ADDRESS = stringPreferencesKey("hr_device_address")
        val HR_NAME = stringPreferencesKey("hr_device_name")
        val PLAN_DONE = stringSetPreferencesKey("plan_done")
        /** The wizard program (WizardProgram.encode) and its sessions done ("2-3"). */
        val WIZ_PROGRAM = stringPreferencesKey("wizard_program")
        val WIZ_DONE = stringSetPreferencesKey("wizard_program_done")
        /** The plan from an AI app (AiPlan.encode), and its daily reminder. */
        val AI_PLAN = stringPreferencesKey("ai_plan")
        /** What the user asks of the plan (AiWishes): goal names, day names, and the note. */
        val AI_GOALS = stringSetPreferencesKey("ai_goals")
        val AI_DAYS = stringSetPreferencesKey("ai_days")
        val AI_NOTE = stringPreferencesKey("ai_note")
        val FORECAST_PLACE = stringPreferencesKey("forecast_place")
        val AI_PLAN_REMIND = booleanPreferencesKey("ai_plan_remind")
        val AI_PLAN_MINUTE = intPreferencesKey("ai_plan_minute_of_day")
        /** The voice follows the pace and the heart rate of the plan. */
        val AI_GUIDE = booleanPreferencesKey("ai_guide")
        /** The assessment that came with the plan (AiAdvice.encode). */
        val AI_ADVICE = stringPreferencesKey("ai_advice")
        /** What the user chose to send to Gemini the last time. Not set = by the kind of the key. */
        val GEMINI_SEND = stringSetPreferencesKey("gemini_send")
        /** Daily step goal. 0 = off. */
        val DAILY_STEPS = intPreferencesKey("daily_steps_goal")
        /** Route planner start points (SavedPlace.encode). */
        val HOME_PLACE = stringPreferencesKey("home_place")
        val WORK_PLACE = stringPreferencesKey("work_place")
        val LAST_BACKUP = longPreferencesKey("last_backup_ms")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val VOICE_SPEED = stringPreferencesKey("voice_speed")
        /** Last search for a newer app version: when, from which installed version, and what was found. */
        val UPDATE_CHECKED = longPreferencesKey("update_checked_ms")
        val UPDATE_FOR = stringPreferencesKey("update_checked_for")
        val UPDATE_ID = stringPreferencesKey("update_id")
        val UPDATE_NAME = stringPreferencesKey("update_name")
        val UPDATE_URL = stringPreferencesKey("update_url")
        val UPDATE_HIDDEN = stringPreferencesKey("update_hidden_id")
        val PACE_ALERT = booleanPreferencesKey("pace_alert")
        val SLOW_PACE = intPreferencesKey("pace_alert_slow_sec")
        val FAST_PACE = intPreferencesKey("pace_alert_fast_sec")
        val INTERVALS = booleanPreferencesKey("intervals")
        val WORK_SEC = intPreferencesKey("interval_work_sec")
        val REST_SEC = intPreferencesKey("interval_rest_sec")
        val REPEATS = intPreferencesKey("interval_repeats")
        val IV_BY_TIME = booleanPreferencesKey("interval_by_time")
        val IV_TOTAL_MIN = intPreferencesKey("interval_total_min")
        val IV_WARMUP = intPreferencesKey("interval_warmup_sec")
        val IV_COOLDOWN = intPreferencesKey("interval_cooldown_sec")
        val NAME = stringPreferencesKey("account_name")
        val EMAIL = stringPreferencesKey("account_email")
    }

    private val d = UserProfile()
    private val ad = AnnounceSettings()

    val profile: Flow<UserProfile> = context.dataStore.data.map { p ->
        UserProfile(
            heightCm = p[Keys.HEIGHT] ?: d.heightCm,
            weightKg = p[Keys.WEIGHT] ?: d.weightKg,
            birthDate = p[Keys.BIRTH]?.let { LocalDate.ofEpochDay(it) }
                ?: p[Keys.AGE]?.let { LocalDate.now().minusYears(it.toLong()) }
                ?: d.birthDate,
            sex = Sex.entries.firstOrNull { it.name == p[Keys.SEX] } ?: d.sex
        )
    }

    /** True after the user saved the personal data at least one time. */
    val profileConfigured: Flow<Boolean> = context.dataStore.data.map { it[Keys.HEIGHT] != null }

    val announce: Flow<AnnounceSettings> = context.dataStore.data.map { p ->
        val oldMode = p[Keys.ANN_MODE]
        AnnounceSettings(
            enabled = p[Keys.ANN_ENABLED] ?: ad.enabled,
            byDistance = p[Keys.ANN_BY_DISTANCE] ?: oldMode?.let { it == "DISTANCE" } ?: ad.byDistance,
            byTime = p[Keys.ANN_BY_TIME] ?: oldMode?.let { it == "TIME" } ?: ad.byTime,
            distanceKm = p[Keys.ANN_DISTANCE] ?: ad.distanceKm,
            timeMin = p[Keys.ANN_TIME] ?: ad.timeMin,
            duckMusic = p[Keys.ANN_DUCK] ?: ad.duckMusic,
            kmSummary = p[Keys.ANN_KM_SUMMARY] ?: ad.kmSummary
        )
    }

    /** The voice of the announcements and its speed. */
    val voice: Flow<VoiceChoice> = context.dataStore.data.map { p ->
        VoiceChoice(p[Keys.VOICE_NAME], VoiceSpeed.entries.firstOrNull { it.name == p[Keys.VOICE_SPEED] } ?: VoiceSpeed.NORMAL)
    }

    suspend fun setVoice(choice: VoiceChoice) {
        context.dataStore.edit {
            if (choice.name == null) it.remove(Keys.VOICE_NAME) else it[Keys.VOICE_NAME] = choice.name
            it[Keys.VOICE_SPEED] = choice.speed.name
        }
    }

    private val rd = ReportSettings()

    val reports: Flow<ReportSettings> = context.dataStore.data.map { p ->
        ReportSettings(
            minSaveKm = p[Keys.MIN_SAVE_KM] ?: rd.minSaveKm,
            weekly = p[Keys.REPORT_WEEKLY] ?: rd.weekly,
            onImprovement = p[Keys.REPORT_IMPROVE] ?: rd.onImprovement,
            weeklyGoalKm = p[Keys.WEEKLY_GOAL_KM] ?: rd.weeklyGoalKm,
            monthlyGoalKm = p[Keys.MONTHLY_GOAL_KM] ?: rd.monthlyGoalKm,
            autoGmail = p[Keys.AUTO_GMAIL] ?: rd.autoGmail
        )
    }

    suspend fun saveReports(settings: ReportSettings) {
        context.dataStore.edit {
            it[Keys.MIN_SAVE_KM] = settings.minSaveKm
            it[Keys.REPORT_WEEKLY] = settings.weekly
            it[Keys.REPORT_IMPROVE] = settings.onImprovement
            it[Keys.WEEKLY_GOAL_KM] = settings.weeklyGoalKm
            it[Keys.MONTHLY_GOAL_KM] = settings.monthlyGoalKm
            it[Keys.AUTO_GMAIL] = settings.autoGmail
        }
    }

    private val td = TrainingSettings()

    val training: Flow<TrainingSettings> = context.dataStore.data.map { p ->
        TrainingSettings(
            autoPause = p[Keys.AUTO_PAUSE] ?: td.autoPause,
            paceAlert = p[Keys.PACE_ALERT] ?: td.paceAlert,
            slowPaceSec = p[Keys.SLOW_PACE] ?: td.slowPaceSec,
            fastPaceSec = p[Keys.FAST_PACE] ?: td.fastPaceSec,
            intervals = p[Keys.INTERVALS] ?: td.intervals,
            workSec = p[Keys.WORK_SEC] ?: td.workSec,
            restSec = p[Keys.REST_SEC] ?: td.restSec,
            repeats = p[Keys.REPEATS] ?: td.repeats,
            intervalsByTime = p[Keys.IV_BY_TIME] ?: td.intervalsByTime,
            totalMin = p[Keys.IV_TOTAL_MIN] ?: td.totalMin,
            warmupSec = p[Keys.IV_WARMUP] ?: td.warmupSec,
            cooldownSec = p[Keys.IV_COOLDOWN] ?: td.cooldownSec
        )
    }

    suspend fun saveTraining(s: TrainingSettings) {
        context.dataStore.edit {
            it[Keys.AUTO_PAUSE] = s.autoPause
            it[Keys.PACE_ALERT] = s.paceAlert
            it[Keys.SLOW_PACE] = s.slowPaceSec
            it[Keys.FAST_PACE] = s.fastPaceSec
            it[Keys.INTERVALS] = s.intervals
            it[Keys.WORK_SEC] = s.workSec
            it[Keys.REST_SEC] = s.restSec
            it[Keys.REPEATS] = s.repeats
            it[Keys.IV_BY_TIME] = s.intervalsByTime
            it[Keys.IV_TOTAL_MIN] = s.totalMin
            it[Keys.IV_WARMUP] = s.warmupSec
            it[Keys.IV_COOLDOWN] = s.cooldownSec
        }
    }

    val display: Flow<DisplaySettings> =context.dataStore.data.map { p ->
        DisplaySettings(
            theme = ThemeMode.entries.firstOrNull { it.name == p[Keys.THEME] } ?: ThemeMode.SYSTEM,
            keepScreenOn = p[Keys.KEEP_SCREEN_ON] ?: true
        )
    }

    suspend fun saveDisplay(settings: DisplaySettings) {
        context.dataStore.edit {
            it[Keys.THEME] = settings.theme.name
            it[Keys.KEEP_SCREEN_ON] = settings.keepScreenOn
        }
    }

    /** Nightly backup to Google Drive, and the time of the last successful backup (0 = never). */
    val driveBackup: Flow<Boolean> = context.dataStore.data.map { it[Keys.DRIVE_BACKUP] ?: false }
    val lastBackup: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_BACKUP] ?: 0L }

    suspend fun setDriveBackup(on: Boolean) {
        context.dataStore.edit { it[Keys.DRIVE_BACKUP] = on }
    }

    val statsFixVersion: Flow<Int> = context.dataStore.data.map { it[Keys.STATS_FIX] ?: 0 }

    /** Time and app of the last weight taken from Health Connect. 0 = never. */
    val externalWeight: Flow<Pair<Long, String?>> =
        context.dataStore.data.map { (it[Keys.WEIGHT_TIME] ?: 0L) to it[Keys.WEIGHT_SOURCE] }

    /** Sets the profile weight from another app, and remembers which measurement it was. */
    suspend fun setExternalWeight(kg: Double, timeMs: Long, source: String) {
        context.dataStore.edit {
            it[Keys.WEIGHT] = kg
            it[Keys.WEIGHT_TIME] = timeMs
            it[Keys.WEIGHT_SOURCE] = source
        }
    }

    /** The weight of the last weighing in the weight log. */
    suspend fun setWeight(kg: Double) {
        context.dataStore.edit { it[Keys.WEIGHT] = kg }
    }

    /** Until when the weighings in Health Connect were already read. 0 = never. */
    val weightsReadUntil: Flow<Long> = context.dataStore.data.map { it[Keys.WEIGHTS_READ] ?: 0L }

    suspend fun setWeightsReadUntil(ms: Long) {
        context.dataStore.edit { it[Keys.WEIGHTS_READ] = ms }
    }

    suspend fun setStatsFixVersion(v: Int) {
        context.dataStore.edit { it[Keys.STATS_FIX] = v }
    }

    suspend fun setLastBackup(ms: Long) {
        context.dataStore.edit { it[Keys.LAST_BACKUP] = ms }
    }

    /** The Bluetooth heart rate strap: address and name. Null = none chosen. */
    val hrDevice: Flow<Pair<String, String>?> = context.dataStore.data.map { p ->
        p[Keys.HR_ADDRESS]?.let { it to (p[Keys.HR_NAME] ?: it) }
    }

    suspend fun setHrDevice(address: String?, name: String?) {
        context.dataStore.edit {
            if (address == null) { it.remove(Keys.HR_ADDRESS); it.remove(Keys.HR_NAME) }
            else { it[Keys.HR_ADDRESS] = address; it[Keys.HR_NAME] = name ?: address }
        }
    }

    /** The training plan: on or off, and the sessions done (PlanSession keys like "2-3"). */
    val planActive: Flow<Boolean> = context.dataStore.data.map { it[Keys.PLAN_ACTIVE] ?: false }
    val planDone: Flow<Set<String>> = context.dataStore.data.map { it[Keys.PLAN_DONE] ?: emptySet() }

    suspend fun setPlanActive(on: Boolean) {
        context.dataStore.edit { it[Keys.PLAN_ACTIVE] = on }
    }

    suspend fun markPlanDone(key: String) {
        context.dataStore.edit { it[Keys.PLAN_DONE] = (it[Keys.PLAN_DONE] ?: emptySet()) + key }
    }

    suspend fun resetPlan() {
        context.dataStore.edit { it.remove(Keys.PLAN_DONE) }
    }

    /** The multi-week program made by the wizard. Null = none. */
    val wizardProgram: Flow<WizardProgram?> = context.dataStore.data.map { WizardProgram.decode(it[Keys.WIZ_PROGRAM]) }
    val wizardDone: Flow<Set<String>> = context.dataStore.data.map { it[Keys.WIZ_DONE] ?: emptySet() }

    /** A new program (or null to stop it); the sessions done are cleared. */
    suspend fun setWizardProgram(p: WizardProgram?) {
        context.dataStore.edit {
            if (p == null) it.remove(Keys.WIZ_PROGRAM) else it[Keys.WIZ_PROGRAM] = p.encode()
            it.remove(Keys.WIZ_DONE)
        }
    }

    suspend fun markWizardDone(id: String) {
        context.dataStore.edit { it[Keys.WIZ_DONE] = (it[Keys.WIZ_DONE] ?: emptySet()) + id }
    }

    /** The plan the user approved from an AI app. Null = none. */
    val aiPlan: Flow<AiPlan?> = context.dataStore.data.map { AiPlan.decode(it[Keys.AI_PLAN]) }

    /** Voice guidance by the pace and the heart rate of the plan, in its workouts. */
    val aiGuide: Flow<Boolean> = context.dataStore.data.map { it[Keys.AI_GUIDE] ?: true }

    suspend fun setAiGuide(on: Boolean) {
        context.dataStore.edit { it[Keys.AI_GUIDE] = on }
    }

    /** The choices of the last request to Gemini, so an update after each workout does not ask again. Null = none yet. */
    val geminiSend: Flow<Set<String>?> = context.dataStore.data.map { it[Keys.GEMINI_SEND] }

    suspend fun setGeminiSend(s: Set<String>?) {
        context.dataStore.edit { if (s == null) it.remove(Keys.GEMINI_SEND) else it[Keys.GEMINI_SEND] = s }
    }

    /** The assessment that came with the plan. Null for a plan that was pasted. */
    val aiAdvice: Flow<AiAdvice?> = context.dataStore.data.map { AiAdvice.decode(it[Keys.AI_ADVICE]) }

    suspend fun setAiAdvice(a: AiAdvice?) {
        context.dataStore.edit { if (a == null) it.remove(Keys.AI_ADVICE) else it[Keys.AI_ADVICE] = a.encode() }
    }

    suspend fun setAiPlan(p: AiPlan?) {
        context.dataStore.edit { if (p == null) it.remove(Keys.AI_PLAN) else it[Keys.AI_PLAN] = p.encode() }
    }

    /** The place of the last forecast, rounded to about 1 km. It is used for the reminder, when the app does not read the location. */
    val forecastPlace: Flow<Weather.Place?> = context.dataStore.data.map { p ->
        p[Keys.FORECAST_PLACE]?.split(',')?.takeIf { it.size == 2 }?.let { Weather.Place(it[0], it[1]) }
    }

    suspend fun setForecastPlace(p: Weather.Place) {
        context.dataStore.edit { it[Keys.FORECAST_PLACE] = "${p.lat},${p.lon}" }
    }

    /** The goals and the preferred days for the AI plan. A name that this version does not know is skipped. */
    val aiWishes: Flow<AiWishes> = context.dataStore.data.map { p ->
        AiWishes(
            goals = p[Keys.AI_GOALS].orEmpty().mapNotNull { n -> AiGoal.entries.firstOrNull { it.name == n } }.toSet(),
            days = p[Keys.AI_DAYS].orEmpty().mapNotNull { n -> AiWishes.WEEK.firstOrNull { it.name == n } }.toSet(),
            note = p[Keys.AI_NOTE].orEmpty()
        )
    }

    suspend fun setAiWishes(w: AiWishes) {
        context.dataStore.edit { p ->
            p[Keys.AI_GOALS] = w.goals.map { it.name }.toSet()
            p[Keys.AI_DAYS] = w.days.map { it.name }.toSet()
            p[Keys.AI_NOTE] = w.note
        }
    }

    val aiPlanReminder: Flow<PlanReminder> = context.dataStore.data.map {
        PlanReminder(it[Keys.AI_PLAN_REMIND] ?: true, (it[Keys.AI_PLAN_MINUTE] ?: PlanReminder().minuteOfDay).coerceIn(0, 24 * 60 - 1))
    }

    suspend fun setAiPlanReminder(r: PlanReminder) {
        context.dataStore.edit { it[Keys.AI_PLAN_REMIND] = r.on; it[Keys.AI_PLAN_MINUTE] = r.minuteOfDay }
    }

    /** Daily step goal, 0 = off. */
    val dailyStepsGoal: Flow<Int> = context.dataStore.data.map { it[Keys.DAILY_STEPS] ?: 8000 }

    suspend fun setDailyStepsGoal(steps: Int) {
        context.dataStore.edit { it[Keys.DAILY_STEPS] = steps }
    }

    /** Home and work, the quick start points of the route planner. */
    val homePlace: Flow<SavedPlace?> = context.dataStore.data.map { SavedPlace.decode(it[Keys.HOME_PLACE]) }
    val workPlace: Flow<SavedPlace?> = context.dataStore.data.map { SavedPlace.decode(it[Keys.WORK_PLACE]) }

    suspend fun setHomePlace(p: SavedPlace?) {
        context.dataStore.edit { if (p == null) it.remove(Keys.HOME_PLACE) else it[Keys.HOME_PLACE] = p.encode() }
    }

    suspend fun setWorkPlace(p: SavedPlace?) {
        context.dataStore.edit { if (p == null) it.remove(Keys.WORK_PLACE) else it[Keys.WORK_PLACE] = p.encode() }
    }

    /** When a newer version was last looked for. 0 = never, or not since the app was updated. */
    val updateChecked: Flow<Long> = context.dataStore.data.map {
        if (it[Keys.UPDATE_FOR] == AppUpdate.INSTALLED) it[Keys.UPDATE_CHECKED] ?: 0L else 0L
    }

    /** The newer version to offer on the home screen. Null = none, or the user chose "not now" for it. */
    val newVersion: Flow<NewVersion?> = context.dataStore.data.map { p ->
        val id = p[Keys.UPDATE_ID]
        val url = p[Keys.UPDATE_URL]
        // Found before the app was updated: not relevant any more.
        if (id == null || url == null || p[Keys.UPDATE_FOR] != AppUpdate.INSTALLED || p[Keys.UPDATE_HIDDEN] == id) null
        else NewVersion(id, p[Keys.UPDATE_NAME], url)
    }

    /** Saves the result of a check. [found] null = the installed version is the newest. */
    suspend fun saveUpdateCheck(found: NewVersion?) {
        context.dataStore.edit {
            it[Keys.UPDATE_CHECKED] = System.currentTimeMillis()
            it[Keys.UPDATE_FOR] = AppUpdate.INSTALLED
            it.remove(Keys.UPDATE_ID); it.remove(Keys.UPDATE_NAME); it.remove(Keys.UPDATE_URL)
            if (found != null) {
                it[Keys.UPDATE_ID] = found.id
                found.name?.let { n -> it[Keys.UPDATE_NAME] = n }
                it[Keys.UPDATE_URL] = found.url
            }
        }
    }

    /** "Not now": this version is not offered again on the home screen. The next one is. */
    suspend fun hideNewVersion(id: String) {
        context.dataStore.edit { it[Keys.UPDATE_HIDDEN] = id }
    }

    /** The shoes for new workouts. 0 = none. */
    val currentShoe: Flow<Long> = context.dataStore.data.map { it[Keys.CURRENT_SHOE] ?: 0L }

    suspend fun setCurrentShoe(id: Long) {
        context.dataStore.edit { it[Keys.CURRENT_SHOE] = id }
    }

    /** Write each saved workout to Health Connect. */
    val healthConnect: Flow<Boolean> = context.dataStore.data.map { it[Keys.HEALTH_CONNECT] ?: false }

    suspend fun setHealthConnect(on: Boolean) {
        context.dataStore.edit { it[Keys.HEALTH_CONNECT] = on }
    }

    suspend fun setAutoGmail(on: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_GMAIL] = on }
    }

    val account: Flow<Account?> = context.dataStore.data.map { p ->
        p[Keys.EMAIL]?.let { Account(p[Keys.NAME] ?: it, it) }
    }

    suspend fun saveProfile(profile: UserProfile) {
        context.dataStore.edit {
            it[Keys.HEIGHT] = profile.heightCm
            it[Keys.WEIGHT] = profile.weightKg
            it[Keys.BIRTH] = profile.birthDate.toEpochDay()
            it.remove(Keys.AGE)
            it[Keys.SEX] = profile.sex.name
        }
    }

    suspend fun saveAnnounce(settings: AnnounceSettings) {
        context.dataStore.edit {
            it[Keys.ANN_ENABLED] = settings.enabled
            it[Keys.ANN_BY_DISTANCE] = settings.byDistance
            it[Keys.ANN_BY_TIME] = settings.byTime
            it.remove(Keys.ANN_MODE)
            it[Keys.ANN_DISTANCE] = settings.distanceKm
            it[Keys.ANN_TIME] = settings.timeMin
            it[Keys.ANN_DUCK] = settings.duckMusic
            it[Keys.ANN_KM_SUMMARY] = settings.kmSummary
        }
    }

    suspend fun saveAccount(account: Account?) {
        context.dataStore.edit {
            if (account == null) {
                it.remove(Keys.NAME)
                it.remove(Keys.EMAIL)
            } else {
                it[Keys.NAME] = account.name
                it[Keys.EMAIL] = account.email
            }
        }
    }
}

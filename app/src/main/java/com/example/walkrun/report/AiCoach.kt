package com.example.walkrun.report

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.walkrun.data.AiPlan
import com.example.walkrun.data.AiWishes
import com.example.walkrun.data.Bmi
import com.example.walkrun.data.Forecast
import com.example.walkrun.data.RecordBook
import com.example.walkrun.data.RecordKind
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.Sex
import com.example.walkrun.data.Split
import com.example.walkrun.data.Training
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.Week
import com.example.walkrun.data.WeightEntity
import com.example.walkrun.data.WeightLog
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.Format
import com.example.walkrun.util.t
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * "Ask an AI coach": one text with the user's relevant data and a request for advice, shared to an AI app
 * (ChatGPT, Gemini, Claude...) through the share sheet, where the user picks the app and sends. With the user's own
 * Gemini key, the app can also send it by itself ([GeminiCoach]). The user chooses what is included, and sees all of it first.
 */
object AiCoach {
    /** [direct]: the answer comes back to the app by itself, so the plan is asked for in fields and not in a block to copy. */
    data class Options(
        val personal: Boolean = true, val heartRate: Boolean = true, val weather: Boolean = true, val note: Boolean = true, val direct: Boolean = false
    )

    /** An update of the plan of now: after [workout], or when null, by what was done until now. */
    data class Update(val plan: AiPlan, val workout: WorkoutEntity? = null, val splits: List<Split> = emptyList())

    private val day = DateTimeFormatter.ofPattern("dd/MM")

    fun prompt(
        history: List<WorkoutEntity>,
        profile: UserProfile,
        goals: ReportSettings,
        training: TrainingSettings,
        options: Options,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        lastPlan: AiPlan? = null,
        wishes: AiWishes = AiWishes(),
        weights: List<WeightEntity> = emptyList(),
        forecast: Forecast? = null,
        update: Update? = null
    ): String = buildString {
        val maxHr = HrZones.maxHr(profile.age)
        // Without the heart rate, also the load is not calculated from it.
        val workouts = if (options.heartRate) history else history.map { it.withoutPulse() }
        val sorted = workouts.sortedByDescending { it.startTime }
        appendLine(t("אתה מאמן הליכה וריצה. הנה הנתונים שלי מאפליקציית AI Walking.",
            "You are a walking and running coach. Here is my data from the AI Walking app."))
        if (update != null) {
            appendLine(if (update.workout != null) t("סיימתי אימון. עדכן את התוכנית השבועית שלי לפי מה שהיה באימון, מה שנשאר לשבוע והתחזית.",
                "I finished a workout. Update my weekly plan by how the workout went, what is left of the week and the forecast.")
                else t("עדכן את התוכנית השבועית שלי לפי מה שביצעתי עד עכשיו, מה שנשאר לשבוע והתחזית.",
                    "Update my weekly plan by what I did until now, what is left of the week and the forecast."))
            appendLine(t("כתוב לי בעברית, בקצרה: איך היה לעומת התוכנית, מה טוב ומה כדאי לשפר, מה שינית בתוכנית ולמה, ודגשים לבריאות ולמניעת פציעות.",
                "Write in English, briefly: how it went against the plan, what is good and what to improve, what you changed in the plan and why, and tips for health and injury prevention."))
        } else if (options.direct) appendLine(t("כתוב לי בעברית, בקצרה: הערכה של המצב שלי, מה טוב ומה כדאי לשפר, תוכנית ל-7 הימים הבאים, ודגשים לבריאות ולמניעת פציעות.",
            "Write in English, briefly: an assessment of where I stand, what is good and what to improve, a plan for the next 7 days, and tips for health and injury prevention."))
        else appendLine(t("תן לי בעברית, בקצרה ובנקודות: 1) הערכה של המצב שלי, 2) מה טוב ומה כדאי לשפר, " +
            "3) תוכנית ל-7 הימים הבאים (ימים, סוג אימון, מרחק או זמן, קצב), 4) דגשים לבריאות ולמניעת פציעות.",
            "Answer in English, briefly and in bullet points: 1) an assessment of where I stand, 2) what is good and what to improve, " +
            "3) a plan for the next 7 days (days, workout type, distance or time, pace), 4) tips for health and injury prevention."))
        appendWishes(if (options.note) wishes else wishes.copy(note = ""), withDays = true)
        appendLine()

        if (options.personal) {
            appendLine(t("## פרטים אישיים", "## Personal details"))
            appendLine(t("גיל ${profile.age}, ${if (profile.sex == Sex.FEMALE) "אישה" else "גבר"}, " +
                "גובה ${profile.heightCm} ס\"מ, משקל ${fmt1(profile.weightKg)} ק\"ג.",
                "Age ${profile.age}, ${if (profile.sex == Sex.FEMALE) "female" else "male"}, " +
                "height ${profile.heightCm} cm, weight ${fmt1(profile.weightKg)} kg."))
            if (profile.age >= Bmi.MIN_AGE) {
                Bmi.of(profile.weightKg, profile.heightCm).let { appendLine("BMI ${fmt1(it)} (${Bmi.category(it).label}).") }
                WeightLog.change(weights, days = 90)?.let {
                    appendLine(t("שינוי במשקל מאז ${it.since.format(day)}: ${WeightLog.signed(it.kg)} ק\"ג.", "Weight change since ${it.since.format(day)}: ${WeightLog.signed(it.kg)} kg."))
                }
            }
            if (options.heartRate) appendLine(t("דופק מרבי משוער: $maxHr.", "Estimated max heart rate: $maxHr bpm."))
            appendLine()
        }

        update?.workout?.let { done ->
            val w = if (options.heartRate) done else done.withoutPulse()
            appendLine(t("## האימון שסיימתי", "## The workout I finished"))
            appendWorkout(w, update.splits, maxHr, options, zone)
            appendLine()
        }

        val settings = goals.weeklyGoalKm > 0 || goals.monthlyGoalKm > 0 || training.intervals
        if (settings) appendLine(t("## יעדים והגדרות", "## Goals and settings"))
        val week = Week.currentRange()
        val weekKm = workouts.filter { it.startTime in week.first until week.second }.sumOf { it.distanceM } / 1000
        val month = Week.monthRange()
        val monthKm = workouts.filter { it.startTime in month.first until month.second }.sumOf { it.distanceM } / 1000
        if (goals.weeklyGoalKm > 0) appendLine(t("יעד שבועי ${fmt1(goals.weeklyGoalKm)} ק\"מ (השבוע עד עכשיו ${fmt1(weekKm)}).",
            "Weekly goal ${fmt1(goals.weeklyGoalKm)} km (${fmt1(weekKm)} so far this week)."))
        if (goals.monthlyGoalKm > 0) appendLine(t("יעד חודשי ${fmt1(goals.monthlyGoalKm)} ק\"מ (החודש עד עכשיו ${fmt1(monthKm)}).",
            "Monthly goal ${fmt1(goals.monthlyGoalKm)} km (${fmt1(monthKm)} so far this month)."))
        if (training.intervals) {
            appendLine(
                if (training.intervalsByTime) t("אינטרוולים לפי זמן: ${training.totalMin} דקות, ריצות של ${training.workSec} שניות.",
                    "Timed intervals: ${training.totalMin} min, runs of ${training.workSec} s.")
                else t("אינטרוולים: ${training.repeats} × ריצה ${training.workSec} שניות / הליכה ${training.restSec} שניות, אחרי 5 דקות חימום.",
                    "Intervals: ${training.repeats} × run ${training.workSec} s / walk ${training.restSec} s, after a 5-minute warm-up.")
            )
        }
        if (settings) appendLine()

        val st = Training.status(workouts, maxHr, now)
        appendLine(t("## עומס אימונים", "## Training load"))
        appendLine(t("עומס 7 ימים אחרונים ${st.week.roundToInt()}, שבוע רגיל ${st.usualWeek.roundToInt()}",
            "Load in the last 7 days ${st.week.roundToInt()}, usual week ${st.usualWeek.roundToInt()}") +
            (st.ratio?.let { t(" (${(it * 100).roundToInt()}% מהרגיל)", " (${(it * 100).roundToInt()}% of usual)") } ?: "") + ".")
        appendLine(if (options.heartRate) t("עומס = דקות × עוצמה 1–5 (לפי דופק, או הערכה לפי מהירות).",
            "Load = minutes × intensity 1–5 (from heart rate, or estimated from speed).")
            else t("עומס = דקות × עוצמה 1–5 (הערכה לפי מהירות).", "Load = minutes × intensity 1–5 (estimated from speed)."))
        appendLine()

        appendLine(t("## שיאים וזמן צפוי", "## Records and predicted times"))
        for (type in WorkoutType.entries) {
            val list = workouts.filter { it.type == type.name }
            if (list.isEmpty()) continue
            val recs = RecordBook.of(list).joinToString(", ") { "${it.kind.label} ${it.kind.display(it.workout)}" }
            appendLine("${type.label}: $recs.")
            val pred = listOf(RecordKind.KM5, RecordKind.KM10).mapNotNull { k ->
                Training.predict(list, k.distanceM!!, now = now)?.let { "${k.label} ${Format.duration(it)}" }
            }
            if (pred.isNotEmpty()) appendLine(t("זמן צפוי (${type.label}): ${pred.joinToString(", ")}.",
                "Predicted time (${type.label}): ${pred.joinToString(", ")}."))
        }
        appendLine()

        appendLine(t("## 8 השבועות האחרונים", "## Last 8 weeks"))
        val weekMs = 7L * 24 * 3600_000
        for (i in 7 downTo 0) {
            val from = week.first - i * weekMs
            val l = workouts.filter { it.startTime in from until from + weekMs }
            val km = l.sumOf { it.distanceM } / 1000
            val start = Instant.ofEpochMilli(from).atZone(zone).toLocalDate().format(day)
            val load = l.sumOf { Training.load(it, maxHr).value }.roundToInt()
            appendLine(t("שבוע מ-$start: ${l.size} אימונים, ${fmt1(km)} ק\"מ, עומס $load",
                "Week of $start: ${l.size} workouts, ${fmt1(km)} km, load $load"))
        }
        appendLine()

        appendLine(t("## 12 האימונים האחרונים", "## Last 12 workouts"))
        for (w in sorted.take(12)) {
            val parts = mutableListOf(
                Instant.ofEpochMilli(w.startTime).atZone(zone).toLocalDate().format(day),
                WorkoutType.from(w.type).label,
                "${Format.km(w.distanceM)} ${t("ק\"מ", "km")}",
                Format.duration(w.durationMs),
                t("קצב ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}", "pace ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}")
            )
            if (options.heartRate) w.avgHr?.let {
                parts += t("דופק ממוצע $it", "avg HR $it bpm") + (w.maxHr?.let { m -> t(" (מרבי $m)", " (max $m)") } ?: "")
            }
            Training.cadence(w)?.let { parts += t("$it צעדים לדקה", "$it steps/min") }
            if (w.elevationGainM >= 5) parts += t("טיפוס ${w.elevationGainM.roundToInt()} מ'", "climb ${w.elevationGainM.roundToInt()} m")
            w.feelsC?.let { parts += t("מורגש ${it.roundToInt()}°", "feels like ${it.roundToInt()}°") }
            parts += t("עומס ${Training.load(w, maxHr).value.roundToInt()}", "load ${Training.load(w, maxHr).value.roundToInt()}")
            appendLine(parts.joinToString(" · "))
        }
        if (sorted.isEmpty()) appendLine(t("אין עדיין אימונים.", "No workouts yet."))
        appendLine()

        val local = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        val today = local.toLocalDate()
        if (update != null) {
            appendLine(AiPlan.progress(update.plan, workouts, today, maxHr, options.note, zone))
            appendLine()
        } else lastPlan?.let { AiPlan.report(it, workouts, today, zone) }?.takeIf { it.isNotEmpty() }?.let {
            appendLine(it)
            appendLine()
        }
        append(AiPlan.request(firstDay(workouts, now, zone), wishes.days, forecast.takeIf { options.weather }, block = !options.direct, update = update != null))
    }

    /** The first date of the plan that is asked for now. */
    fun firstDay(workouts: List<WorkoutEntity>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): LocalDate {
        val local = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        return AiPlan.firstDay(local, workouts.any { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() == local.toLocalDate() })
    }

    private fun WorkoutEntity.withoutPulse() = copy(avgHr = null, maxHr = null)

    /** The goals come right after the request, because everything else is read in their light. Nothing when none were chosen. */
    private fun StringBuilder.appendWishes(w: AiWishes, withDays: Boolean) {
        val lines = w.lines(withDays)
        if (lines.isEmpty()) return
        appendLine()
        appendLine(t("## מה חשוב לי", "## What matters to me"))
        lines.forEach { appendLine(it) }
        appendLine(if (withDays) t("התאם את ההערכה ואת התוכנית לכך.", "Fit the assessment and the plan to this.")
            else t("התאם את הפידבק לכך.", "Fit the feedback to this."))
    }

    /** One workout in one line, without its type. */
    private fun line(x: WorkoutEntity, options: Options, zone: ZoneId): String {
        val pace = Format.pace(Format.avgPace(x.durationMs, x.distanceM))
        val parts = mutableListOf(
            Instant.ofEpochMilli(x.startTime).atZone(zone).toLocalDate().format(day),
            "${Format.km(x.distanceM)} ${t("ק\"מ", "km")}",
            Format.duration(x.durationMs),
            t("קצב $pace", "pace $pace")
        )
        if (options.heartRate) x.avgHr?.let { parts += t("דופק ממוצע $it", "avg HR $it bpm") + (x.maxHr?.let { m -> t(" (מרבי $m)", " (max $m)") } ?: "") }
        Training.cadence(x)?.let { parts += t("$it צעדים לדקה", "$it steps/min") }
        if (x.elevationGainM >= 5) parts += t("טיפוס ${x.elevationGainM.roundToInt()} מ'", "climb ${x.elevationGainM.roundToInt()} m")
        return parts.joinToString(" · ")
    }

    /** One workout with its weather, its load and the pace of each km. */
    private fun StringBuilder.appendWorkout(w: WorkoutEntity, splits: List<Split>, maxHr: Int, options: Options, zone: ZoneId) {
        appendLine("${WorkoutType.from(w.type).label} · ${line(w, options, zone)}")
        w.feelsC?.let { appendLine(t("מזג אוויר: מורגש ${it.roundToInt()}°", "Weather: feels like ${it.roundToInt()}°") + (w.humidity?.let { h -> t(", לחות $h%", ", humidity $h%") } ?: "") + ".") }
        appendLine(t("עומס האימון: ${Training.load(w, maxHr).value.roundToInt()} (דקות × עוצמה 1–5).",
            "Workout load: ${Training.load(w, maxHr).value.roundToInt()} (minutes × intensity 1–5)."))
        if (splits.isNotEmpty()) {
            appendLine()
            appendLine(t("## קצב לכל ק\"מ", "## Pace per km"))
            splits.forEach {
                val partial = if (it.fraction < 0.995) t(" (חלקי, ${fmt1(it.fraction)} ק\"מ)", " (partial, ${fmt1(it.fraction)} km)") else ""
                appendLine("${it.index}: ${Format.pace(it.pace)}$partial")
            }
        }
    }

    /**
     * Feedback on one workout: its details, the pace of each km ([splits]), and the workouts of the same type before it.
     */
    fun workoutPrompt(
        workout: WorkoutEntity,
        splits: List<Split>,
        all: List<WorkoutEntity>,
        profile: UserProfile,
        options: Options,
        zone: ZoneId = ZoneId.systemDefault(),
        wishes: AiWishes = AiWishes()
    ): String = buildString {
        val maxHr = HrZones.maxHr(profile.age)
        val w = if (options.heartRate) workout else workout.withoutPulse()
        appendLine(t("אתה מאמן הליכה וריצה. הנה אימון שעשיתי, מאפליקציית AI Walking.",
            "You are a walking and running coach. Here is a workout I did, from the AI Walking app."))
        appendLine(t("תן לי בעברית, בקצרה ובנקודות: 1) פידבק על האימון, 2) מה היה טוב ומה כדאי לשפר, " +
            "3) השוואה לאימונים הקודמים, 4) המלצה לאימון הבא (סוג, מרחק או זמן, קצב).",
            "Answer in English, briefly and in bullet points: 1) feedback on the workout, 2) what was good and what to improve, " +
            "3) a comparison with my earlier workouts, 4) a tip for the next workout (type, distance or time, pace)."))
        appendWishes(wishes, withDays = false)
        appendLine()
        appendLine(t("## האימון", "## The workout"))
        appendWorkout(w, splits, maxHr, options, zone)
        val before = all.filter { it.id != w.id && it.type == w.type && it.startTime < w.startTime }.sortedByDescending { it.startTime }.take(5)
        appendLine()
        appendLine(t("## האימונים הקודמים מאותו סוג", "## Earlier workouts of the same type"))
        if (before.isEmpty()) appendLine(t("אין. זה הראשון.", "None. This is the first.")) else before.forEach { appendLine(line(it, options, zone)) }
        if (options.personal) {
            appendLine()
            appendLine(t("## פרטים אישיים", "## Personal details"))
            appendLine(t("גיל ${profile.age}, ${if (profile.sex == Sex.FEMALE) "אישה" else "גבר"}, " +
                "גובה ${profile.heightCm} ס\"מ, משקל ${fmt1(profile.weightKg)} ק\"ג.",
                "Age ${profile.age}, ${if (profile.sex == Sex.FEMALE) "female" else "male"}, " +
                "height ${profile.heightCm} cm, weight ${fmt1(profile.weightKg)} kg."))
        }
    }

    private fun fmt1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)

    /** Opens the share sheet with the text; the user picks the AI app (or anything else) and sends. */
    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(chooser(context, send, t("שליחה ל-AI", "Send to AI")))
    }

    /** The share sheet for a text, without this app's own "AI plan" target. */
    fun chooser(context: Context, send: Intent, title: String): Intent =
        Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context.packageName, "com.example.walkrun.AiPlanShare")))
}

package com.example.walkrun.report

import android.content.Context
import android.content.Intent
import com.example.walkrun.data.RecordBook
import com.example.walkrun.data.RecordKind
import com.example.walkrun.data.ReportSettings
import com.example.walkrun.data.Sex
import com.example.walkrun.data.Training
import com.example.walkrun.data.TrainingSettings
import com.example.walkrun.data.UserProfile
import com.example.walkrun.data.Week
import com.example.walkrun.data.WorkoutEntity
import com.example.walkrun.data.WorkoutType
import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.Format
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * "Ask an AI coach": one text with the user's relevant data and a request for advice, shared to an AI app
 * (ChatGPT, Gemini, Claude...) through the share sheet. Nothing is sent by the app itself: the user picks the
 * app and sends. The user chooses whether personal details and heart rate are included.
 */
object AiCoach {
    data class Options(val personal: Boolean = true, val heartRate: Boolean = true)

    private val day = DateTimeFormatter.ofPattern("dd/MM")

    fun prompt(
        workouts: List<WorkoutEntity>,
        profile: UserProfile,
        goals: ReportSettings,
        training: TrainingSettings,
        options: Options,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String = buildString {
        val maxHr = HrZones.maxHr(profile.age)
        val sorted = workouts.sortedByDescending { it.startTime }
        appendLine("אתה מאמן הליכה וריצה. הנה הנתונים שלי מאפליקציית WalkRun.")
        appendLine("תן לי בעברית, בקצרה ובנקודות: 1) הערכה של המצב שלי, 2) מה טוב ומה כדאי לשפר, " +
            "3) תוכנית לשבוע הבא (ימים, סוג אימון, מרחק או זמן, קצב), 4) דגשים לבריאות ולמניעת פציעות.")
        appendLine()

        if (options.personal) {
            appendLine("## פרטים אישיים")
            appendLine("גיל ${profile.age}, ${if (profile.sex == Sex.FEMALE) "אישה" else "גבר"}, " +
                "גובה ${profile.heightCm} ס\"מ, משקל ${fmt1(profile.weightKg)} ק\"ג.")
            if (options.heartRate) appendLine("דופק מרבי משוער: $maxHr.")
            appendLine()
        }

        appendLine("## יעדים והגדרות")
        val week = Week.currentRange()
        val weekKm = workouts.filter { it.startTime in week.first until week.second }.sumOf { it.distanceM } / 1000
        val month = Week.monthRange()
        val monthKm = workouts.filter { it.startTime in month.first until month.second }.sumOf { it.distanceM } / 1000
        if (goals.weeklyGoalKm > 0) appendLine("יעד שבועי ${fmt1(goals.weeklyGoalKm)} ק\"מ (השבוע עד עכשיו ${fmt1(weekKm)}).")
        if (goals.monthlyGoalKm > 0) appendLine("יעד חודשי ${fmt1(goals.monthlyGoalKm)} ק\"מ (החודש עד עכשיו ${fmt1(monthKm)}).")
        if (training.intervals) {
            appendLine(
                if (training.intervalsByTime) "אינטרוולים לפי זמן: ${training.totalMin} דקות, ריצות של ${training.workSec} שניות."
                else "אינטרוולים: ${training.repeats} × ריצה ${training.workSec} שניות / הליכה ${training.restSec} שניות, אחרי 5 דקות חימום."
            )
        }
        appendLine()

        val st = Training.status(workouts, maxHr, now)
        appendLine("## עומס אימונים")
        appendLine("עומס 7 ימים אחרונים ${st.week.roundToInt()}, שבוע רגיל ${st.usualWeek.roundToInt()}" +
            (st.ratio?.let { " (${(it * 100).roundToInt()}% מהרגיל)" } ?: "") + ".")
        appendLine("עומס = דקות × עוצמה 1–5 (לפי דופק, או הערכה לפי מהירות).")
        appendLine()

        appendLine("## שיאים וזמן צפוי")
        for (type in WorkoutType.entries) {
            val list = workouts.filter { it.type == type.name }
            if (list.isEmpty()) continue
            val recs = RecordBook.of(list).joinToString(", ") { "${it.kind.label} ${it.kind.display(it.workout)}" }
            appendLine("${type.label}: $recs.")
            val pred = listOf(RecordKind.KM5, RecordKind.KM10).mapNotNull { k ->
                Training.predict(list, k.distanceM!!, now = now)?.let { "${k.label} ${Format.duration(it)}" }
            }
            if (pred.isNotEmpty()) appendLine("זמן צפוי (${type.label}): ${pred.joinToString(", ")}.")
        }
        appendLine()

        appendLine("## 8 השבועות האחרונים")
        val weekMs = 7L * 24 * 3600_000
        for (i in 7 downTo 0) {
            val from = week.first - i * weekMs
            val l = workouts.filter { it.startTime in from until from + weekMs }
            val km = l.sumOf { it.distanceM } / 1000
            val start = Instant.ofEpochMilli(from).atZone(zone).toLocalDate().format(day)
            appendLine("שבוע מ-$start: ${l.size} אימונים, ${fmt1(km)} ק\"מ, עומס ${l.sumOf { Training.load(it, maxHr).value }.roundToInt()}")
        }
        appendLine()

        appendLine("## 12 האימונים האחרונים")
        for (w in sorted.take(12)) {
            val parts = mutableListOf(
                Instant.ofEpochMilli(w.startTime).atZone(zone).toLocalDate().format(day),
                WorkoutType.from(w.type).label,
                "${Format.km(w.distanceM)} ק\"מ",
                Format.duration(w.durationMs),
                "קצב ${Format.pace(Format.avgPace(w.durationMs, w.distanceM))}"
            )
            if (options.heartRate) w.avgHr?.let { parts += "דופק ממוצע $it" + (w.maxHr?.let { m -> " (מרבי $m)" } ?: "") }
            Training.cadence(w)?.let { parts += "$it צעדים לדקה" }
            if (w.elevationGainM >= 5) parts += "טיפוס ${w.elevationGainM.roundToInt()} מ'"
            w.feelsC?.let { parts += "מורגש ${it.roundToInt()}°" }
            parts += "עומס ${Training.load(w, maxHr).value.roundToInt()}"
            appendLine(parts.joinToString(" · "))
        }
        if (sorted.isEmpty()) appendLine("אין עדיין אימונים.")
    }

    private fun fmt1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)

    /** Opens the share sheet with the text; the user picks the AI app (or anything else) and sends. */
    fun share(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "שליחה ל-AI").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

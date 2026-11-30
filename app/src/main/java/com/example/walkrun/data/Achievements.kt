package com.example.walkrun.data

import com.example.walkrun.util.t
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields

/** A badge: earned when [value] of the workouts reaches [target]. */
data class Badge(
    val id: String,
    val icon: String,
    val title: String,
    val about: String,
    val target: Double,
    val value: (Achievements.Totals) -> Double
)

object Achievements {
    /** Everything the badges are measured on. */
    data class Totals(
        val count: Int,
        val km: Double,
        val runs: Int,
        val longestKm: Double,
        val bestClimbM: Double,
        val longestStreak: Int,
        val earlyBirds: Int,
        val nightOwls: Int,
        val hotWorkouts: Int,
        val weeksWith3: Int,
        val hours: Double
    )

    fun totals(workouts: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): Totals {
        fun hour(w: WorkoutEntity) = Instant.ofEpochMilli(w.startTime).atZone(zone).hour
        // Weeks (ISO) with 3 workouts or more, in a row up to the best run of weeks.
        val weeks = workouts.groupBy {
            val d = Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate()
            d.get(IsoFields.WEEK_BASED_YEAR) * 100 + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        }.filterValues { it.size >= 3 }.keys.sorted()
        var bestRun = 0
        var run = 0
        var prev: Int? = null
        for (k in weeks) {
            run = if (prev != null && (k - prev == 1 || (k % 100 == 1 && prev % 100 >= 52))) run + 1 else 1
            bestRun = maxOf(bestRun, run)
            prev = k
        }
        return Totals(
            count = workouts.size,
            km = workouts.sumOf { it.distanceM } / 1000,
            runs = workouts.count { it.type == WorkoutType.RUN.name },
            longestKm = (workouts.maxOfOrNull { it.distanceM } ?: 0.0) / 1000,
            bestClimbM = workouts.maxOfOrNull { it.elevationGainM } ?: 0.0,
            longestStreak = Analysis.streaks(workouts, 0.0).longestDays,
            earlyBirds = workouts.count { hour(it) < 7 },
            nightOwls = workouts.count { hour(it) >= 21 },
            hotWorkouts = workouts.count { (it.feelsC ?: 0.0) >= 30 },
            weeksWith3 = bestRun,
            hours = workouts.sumOf { it.durationMs } / 3_600_000.0
        )
    }

    /** Built on each read, so titles follow the current app language. */
    val ALL: List<Badge> get() = listOf(
        Badge("first", "👟", t("צעד ראשון", "First step"), t("האימון הראשון", "Your first workout"), 1.0) { it.count.toDouble() },
        Badge("w10", "🔟", t("10 אימונים", "10 workouts"), t("10 אימונים שמורים", "10 saved workouts"), 10.0) { it.count.toDouble() },
        Badge("w50", "💪", t("50 אימונים", "50 workouts"), t("50 אימונים שמורים", "50 saved workouts"), 50.0) { it.count.toDouble() },
        Badge("w100", "💯", t("100 אימונים", "100 workouts"), t("100 אימונים שמורים", "100 saved workouts"), 100.0) { it.count.toDouble() },
        Badge("km50", "🛣️", t("50 ק\"מ", "50 km"), t("50 ק\"מ בסך הכל", "50 km in total"), 50.0) { it.km },
        Badge("km100", "🚀", t("100 ק\"מ", "100 km"), t("100 ק\"מ בסך הכל", "100 km in total"), 100.0) { it.km },
        Badge("km500", "🌍", t("500 ק\"מ", "500 km"), t("500 ק\"מ בסך הכל", "500 km in total"), 500.0) { it.km },
        Badge("km1000", "🏔️", t("1,000 ק\"מ", "1,000 km"), t("1,000 ק\"מ בסך הכל", "1,000 km in total"), 1000.0) { it.km },
        Badge("long5", "5️⃣", t("5 ק\"מ ברצף", "5 km nonstop"), t("אימון אחד של 5 ק\"מ", "A single 5 km workout"), 5.0) { it.longestKm },
        Badge("long10", "🔥", t("10 ק\"מ ברצף", "10 km nonstop"), t("אימון אחד של 10 ק\"מ", "A single 10 km workout"), 10.0) { it.longestKm },
        Badge("half", "🏅", t("חצי מרתון", "Half marathon"), t("אימון אחד של 21.1 ק\"מ", "A single 21.1 km workout"), 21.1) { it.longestKm },
        Badge("run1", "🏃", t("ריצה ראשונה", "First run"), t("אימון ריצה ראשון", "Your first run workout"), 1.0) { it.runs.toDouble() },
        Badge("run25", "⚡", t("25 ריצות", "25 runs"), t("25 אימוני ריצה", "25 run workouts"), 25.0) { it.runs.toDouble() },
        Badge("streak7", "📆", t("שבוע ברצף", "Week streak"), t("7 ימים רצופים עם אימון", "7 days in a row with a workout"), 7.0) { it.longestStreak.toDouble() },
        Badge("streak30", "🗓️", t("חודש ברצף", "Month streak"), t("30 ימים רצופים עם אימון", "30 days in a row with a workout"), 30.0) { it.longestStreak.toDouble() },
        Badge("weeks4", "🔁", t("קביעות", "Consistency"), t("4 שבועות רצופים עם 3 אימונים לפחות", "4 weeks in a row with at least 3 workouts"), 4.0) { it.weeksWith3.toDouble() },
        Badge("climb100", "⛰️", t("מטפס", "Climber"), t("100 מ' טיפוס באימון אחד", "100 m of climb in one workout"), 100.0) { it.bestClimbM },
        Badge("early", "🌅", t("ציפור מוקדמת", "Early bird"), t("5 אימונים שהתחילו לפני 7:00", "5 workouts started before 7:00"), 5.0) { it.earlyBirds.toDouble() },
        Badge("night", "🌙", t("ינשוף לילה", "Night owl"), t("5 אימונים שהתחילו אחרי 21:00", "5 workouts started after 21:00"), 5.0) { it.nightOwls.toDouble() },
        Badge("heat", "☀️", t("לא נבהל מחום", "Heat proof"), t("אימון בחום מורגש של 30° ומעלה", "A workout at a feels-like 30° or more"), 1.0) { it.hotWorkouts.toDouble() },
        Badge("hours50", "⏱️", t("50 שעות", "50 hours"), t("50 שעות אימון בסך הכל", "50 hours of workouts in total"), 50.0) { it.hours }
    )

    fun earned(t: Totals): List<Badge> = ALL.filter { it.value(t) >= it.target }

    /** Badges that [w] earned: earned with it, not without it. */
    fun newIn(w: WorkoutEntity, all: List<WorkoutEntity>): List<Badge> {
        val before = earned(totals(all.filter { it.id != w.id && it.startTime <= w.startTime })).map { it.id }.toSet()
        val after = earned(totals(all.filter { it.startTime <= w.startTime }))
        return after.filter { it.id !in before }
    }

    /** 0..1 toward the badge. */
    fun progress(b: Badge, t: Totals): Float = (b.value(t) / b.target).coerceIn(0.0, 1.0).toFloat()
}

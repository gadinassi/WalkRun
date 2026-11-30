package com.example.walkrun.data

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

    val ALL: List<Badge> = listOf(
        Badge("first", "👟", "צעד ראשון", "האימון הראשון", 1.0) { it.count.toDouble() },
        Badge("w10", "🔟", "10 אימונים", "10 אימונים שמורים", 10.0) { it.count.toDouble() },
        Badge("w50", "💪", "50 אימונים", "50 אימונים שמורים", 50.0) { it.count.toDouble() },
        Badge("w100", "💯", "100 אימונים", "100 אימונים שמורים", 100.0) { it.count.toDouble() },
        Badge("km50", "🛣️", "50 ק\"מ", "50 ק\"מ בסך הכל", 50.0) { it.km },
        Badge("km100", "🚀", "100 ק\"מ", "100 ק\"מ בסך הכל", 100.0) { it.km },
        Badge("km500", "🌍", "500 ק\"מ", "500 ק\"מ בסך הכל", 500.0) { it.km },
        Badge("km1000", "🏔️", "1,000 ק\"מ", "1,000 ק\"מ בסך הכל", 1000.0) { it.km },
        Badge("long5", "5️⃣", "5 ק\"מ ברצף", "אימון אחד של 5 ק\"מ", 5.0) { it.longestKm },
        Badge("long10", "🔥", "10 ק\"מ ברצף", "אימון אחד של 10 ק\"מ", 10.0) { it.longestKm },
        Badge("half", "🏅", "חצי מרתון", "אימון אחד של 21.1 ק\"מ", 21.1) { it.longestKm },
        Badge("run1", "🏃", "ריצה ראשונה", "אימון ריצה ראשון", 1.0) { it.runs.toDouble() },
        Badge("run25", "⚡", "25 ריצות", "25 אימוני ריצה", 25.0) { it.runs.toDouble() },
        Badge("streak7", "📆", "שבוע ברצף", "7 ימים רצופים עם אימון", 7.0) { it.longestStreak.toDouble() },
        Badge("streak30", "🗓️", "חודש ברצף", "30 ימים רצופים עם אימון", 30.0) { it.longestStreak.toDouble() },
        Badge("weeks4", "🔁", "קביעות", "4 שבועות רצופים עם 3 אימונים לפחות", 4.0) { it.weeksWith3.toDouble() },
        Badge("climb100", "⛰️", "מטפס", "100 מ' טיפוס באימון אחד", 100.0) { it.bestClimbM },
        Badge("early", "🌅", "ציפור מוקדמת", "5 אימונים שהתחילו לפני 7:00", 5.0) { it.earlyBirds.toDouble() },
        Badge("night", "🌙", "ינשוף לילה", "5 אימונים שהתחילו אחרי 21:00", 5.0) { it.nightOwls.toDouble() },
        Badge("heat", "☀️", "לא נבהל מחום", "אימון בחום מורגש של 30° ומעלה", 1.0) { it.hotWorkouts.toDouble() },
        Badge("hours50", "⏱️", "50 שעות", "50 שעות אימון בסך הכל", 50.0) { it.hours }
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

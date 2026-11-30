package com.example.walkrun.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** "Your year in WalkRun": totals and highlights of one calendar year. */
data class YearReview(
    val year: Int,
    val count: Int,
    val km: Double,
    val hours: Double,
    val kcal: Double,
    val climbM: Double,
    val steps: Long,
    /** Best month (1..12) by km, and its km. */
    val bestMonth: Int?,
    val bestMonthKm: Double,
    val longest: WorkoutEntity?,
    /** Fastest pace (s/km) of a workout of 3 km or more. */
    val fastestPace: Double?,
    val longestStreak: Int,
    val favoriteDay: DayOfWeek?,
    /** "בוקר" / "צהריים" / "ערב" / "לילה". */
    val favoriteTime: String?,
    val badges: Int,
    /** Times around the earth (40,075 km) and how many Tel Aviv–Jerusalem trips (60 km). */
    val jerusalemTrips: Double
) {
    companion object {
        val MONTHS = listOf("ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר")
        val DAYS = mapOf(
            DayOfWeek.SUNDAY to "ראשון", DayOfWeek.MONDAY to "שני", DayOfWeek.TUESDAY to "שלישי", DayOfWeek.WEDNESDAY to "רביעי",
            DayOfWeek.THURSDAY to "חמישי", DayOfWeek.FRIDAY to "שישי", DayOfWeek.SATURDAY to "שבת"
        )

        fun of(all: List<WorkoutEntity>, year: Int, zone: ZoneId = ZoneId.systemDefault()): YearReview {
            fun at(w: WorkoutEntity) = Instant.ofEpochMilli(w.startTime).atZone(zone)
            val l = all.filter { at(it).year == year }
            val byMonth = l.groupBy { at(it).monthValue }.mapValues { (_, v) -> v.sumOf { it.distanceM } / 1000 }
            val best = byMonth.maxByOrNull { it.value }
            val fast = l.filter { it.distanceM >= 3000 }.minOfOrNull { it.durationMs / 1000.0 / (it.distanceM / 1000) }
            val day = l.groupingBy { at(it).dayOfWeek }.eachCount().maxByOrNull { it.value }?.key
            val time = l.groupingBy {
                when (at(it).hour) { in 5..11 -> "בוקר"; in 12..16 -> "צהריים"; in 17..21 -> "ערב"; else -> "לילה" }
            }.eachCount().maxByOrNull { it.value }?.key
            // Badges earned this year: earned by the end of the year, not by its start.
            val before = Achievements.earned(Achievements.totals(all.filter { at(it).year < year })).size
            val after = Achievements.earned(Achievements.totals(all.filter { at(it).year <= year })).size
            val km = l.sumOf { it.distanceM } / 1000
            return YearReview(
                year, l.size, km, l.sumOf { it.durationMs } / 3_600_000.0, l.sumOf { it.calories },
                l.sumOf { it.elevationGainM }, l.sumOf { it.steps.toLong() }, best?.key, best?.value ?: 0.0,
                l.maxByOrNull { it.distanceM }, fast, Analysis.streaks(l, 0.0).longestDays, day, time,
                after - before, km / 60.0
            )
        }
    }
}

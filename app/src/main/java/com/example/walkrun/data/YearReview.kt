package com.example.walkrun.data

import com.example.walkrun.util.t
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** "Your year": totals and highlights of one calendar year, or of everything since the first workout. */
data class YearReview(
    /** Null = everything since the first workout. */
    val year: Int?,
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
    /** "בוקר" / "צהריים" / "ערב" / "לילה" (a key; shown through [favoriteTimeText]). */
    val favoriteTime: String?,
    val badges: Int,
    /** How many Tel Aviv–Jerusalem trips (60 km). */
    val jerusalemTrips: Double,
    /** Start time of the first workout. Null = none. */
    val firstStart: Long?
) {
    companion object {
        /** Month names in the app language (a getter, so a language switch takes effect). */
        val MONTHS: List<String>
            get() = listOf(
                t("ינואר", "January"), t("פברואר", "February"), t("מרץ", "March"), t("אפריל", "April"),
                t("מאי", "May"), t("יוני", "June"), t("יולי", "July"), t("אוגוסט", "August"),
                t("ספטמבר", "September"), t("אוקטובר", "October"), t("נובמבר", "November"), t("דצמבר", "December")
            )
        /** Day names in the app language. */
        val DAYS: Map<DayOfWeek, String>
            get() = mapOf(
                DayOfWeek.SUNDAY to t("ראשון", "Sunday"), DayOfWeek.MONDAY to t("שני", "Monday"),
                DayOfWeek.TUESDAY to t("שלישי", "Tuesday"), DayOfWeek.WEDNESDAY to t("רביעי", "Wednesday"),
                DayOfWeek.THURSDAY to t("חמישי", "Thursday"), DayOfWeek.FRIDAY to t("שישי", "Friday"),
                DayOfWeek.SATURDAY to t("שבת", "Saturday")
            )

        /** ", mostly in the morning" for a [YearReview.favoriteTime] key (kept in Hebrew as data). */
        fun favoriteTimeText(key: String): String = when (key) {
            "בוקר" -> t(", בעיקר בבוקר", ", mostly in the morning")
            "צהריים" -> t(", בעיקר בצהריים", ", mostly at midday")
            "ערב" -> t(", בעיקר בערב", ", mostly in the evening")
            "לילה" -> t(", בעיקר בלילה", ", mostly at night")
            else -> t(", בעיקר ב$key", ", mostly $key")
        }

        /** The workouts of [year]; null = all of them. */
        fun select(all: List<WorkoutEntity>, year: Int?, zone: ZoneId = ZoneId.systemDefault()): List<WorkoutEntity> =
            if (year == null) all else all.filter { Instant.ofEpochMilli(it.startTime).atZone(zone).year == year }

        fun of(all: List<WorkoutEntity>, year: Int?, zone: ZoneId = ZoneId.systemDefault()): YearReview {
            fun at(w: WorkoutEntity) = Instant.ofEpochMilli(w.startTime).atZone(zone)
            val l = select(all, year, zone)
            // Over several years, the same months are not joined: November 2026 and November 2027 are two months.
            val byMonth = l.groupBy { at(it).year to at(it).monthValue }.mapValues { (_, v) -> v.sumOf { it.distanceM } / 1000 }
            val best = byMonth.maxByOrNull { it.value }
            val fast = l.filter { it.distanceM >= 3000 }.minOfOrNull { it.durationMs / 1000.0 / (it.distanceM / 1000) }
            val day = l.groupingBy { at(it).dayOfWeek }.eachCount().maxByOrNull { it.value }?.key
            // The time of day is counted among the workouts of the favorite day only, so "Saturday, mostly in the
            // morning" never joins a day and a time that did not happen together.
            val time = l.filter { day == null || at(it).dayOfWeek == day }.groupingBy {
                when (at(it).hour) { in 5..11 -> "בוקר"; in 12..16 -> "צהריים"; in 17..21 -> "ערב"; else -> "לילה" }
            }.eachCount().maxByOrNull { it.value }?.key
            // Badges earned this year: earned by the end of the year, not by its start.
            val before = Achievements.earned(Achievements.totals(if (year == null) emptyList() else all.filter { at(it).year < year })).size
            val after = Achievements.earned(Achievements.totals(if (year == null) all else all.filter { at(it).year <= year })).size
            val km = l.sumOf { it.distanceM } / 1000
            return YearReview(
                year, l.size, km, l.sumOf { it.durationMs } / 3_600_000.0, l.sumOf { it.calories },
                l.sumOf { it.elevationGainM }, l.sumOf { it.steps.toLong() }, best?.key?.second, best?.value ?: 0.0,
                l.maxByOrNull { it.distanceM }, fast, Analysis.streaks(l, 0.0).longestDays, day, time,
                after - before, km / 60.0, l.minOfOrNull { it.startTime }
            )
        }
    }
}

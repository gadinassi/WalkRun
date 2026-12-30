package com.example.walkrun.data

import com.example.walkrun.util.t
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/**
 * One challenge for each calendar month, a little above what the user did in the three months before it.
 *
 * Nothing is saved: the challenge of a month is calculated from the workouts before that month, so it does not change
 * during the month, and it comes back with a restored backup. The kind changes every month.
 */
data class MonthlyChallenge(val month: YearMonth, val kind: Kind, val target: Double) {
    enum class Kind { DISTANCE, DAYS, HOURS, LONGEST }

    /** For example "30 ק"מ בחודש". */
    val goal: String
        get() = when (kind) {
            Kind.DISTANCE -> t("${num(target)} ק\"מ בחודש", "${num(target)} km in the month")
            Kind.DAYS -> t("${num(target)} ימים עם אימון", "${num(target)} days with a workout")
            Kind.HOURS -> t("${num(target)} שעות אימון", "${num(target)} hours of workouts")
            Kind.LONGEST -> t("אימון אחד של ${num(target)} ק\"מ", "One workout of ${num(target)} km")
        }

    val name: String
        get() = YearReview.MONTHS[month.monthValue - 1].let { t("אתגר $it", "$it challenge") }

    /** For example "12.4 מתוך 30 ק"מ". */
    fun soFar(value: Double): String = when (kind) {
        Kind.DISTANCE -> t("${num(value)} מתוך ${num(target)} ק\"מ", "${num(value)} of ${num(target)} km")
        Kind.DAYS -> t("${num(value)} מתוך ${num(target)} ימים", "${num(value)} of ${num(target)} days")
        Kind.HOURS -> t("${num(value)} מתוך ${num(target)} שעות", "${num(value)} of ${num(target)} hours")
        Kind.LONGEST -> t("הארוך עד עכשיו: ${num(value)} מתוך ${num(target)} ק\"מ", "Longest so far: ${num(value)} of ${num(target)} km")
    }

    /** What [workouts] reach in this month. Rounded down, so 29.96 is not shown as 30 before it is reached. */
    fun value(workouts: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): Double {
        val l = workouts.filter { MonthlyChallenges.monthOf(it, zone) == month }
        val v = when (kind) {
            Kind.DISTANCE -> l.sumOf { it.distanceM } / 1000
            Kind.DAYS -> l.map { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() }.distinct().size.toDouble()
            Kind.HOURS -> l.sumOf { it.durationMs } / 3_600_000.0
            Kind.LONGEST -> (l.maxOfOrNull { it.distanceM } ?: 0.0) / 1000
        }
        return kotlin.math.floor(v * 10 + 1e-6) / 10
    }

    private fun num(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.1f", v)
}

object MonthlyChallenges {
    /** The first month with a challenge. Months before the feature do not count. */
    val FIRST: YearMonth = YearMonth.of(2027, 1)
    private const val HISTORY_MONTHS = 3L
    /** A little more than usual: 10%. */
    private const val MORE = 1.1

    data class State(val challenge: MonthlyChallenge, val value: Double, val daysLeft: Int, val startsIn: Int) {
        /** Not started yet: only before the very first challenge. */
        val upcoming: Boolean get() = startsIn > 0
        val done: Boolean get() = !upcoming && value >= challenge.target
        val progress: Float get() = (value / challenge.target).coerceIn(0.0, 1.0).toFloat()
    }

    fun monthOf(w: WorkoutEntity, zone: ZoneId = ZoneId.systemDefault()): YearMonth =
        YearMonth.from(Instant.ofEpochMilli(w.startTime).atZone(zone))

    fun of(month: YearMonth, all: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): MonthlyChallenge {
        val kind = MonthlyChallenge.Kind.entries[((month.year * 12 + month.monthValue - 1) % MonthlyChallenge.Kind.entries.size)]
        // The months since the first workout, three at most. A month without workouts lowers the average.
        val first = all.minOfOrNull { it.startTime }?.let { monthOf(all.first { w -> w.startTime == it }, zone) }
        val months = (1..HISTORY_MONTHS).map { month.minusMonths(it) }.filter { first != null && it >= first }
        val byMonth = all.groupBy { monthOf(it, zone) }
        fun average(of: (List<WorkoutEntity>) -> Double) =
            if (months.isEmpty()) 0.0 else months.sumOf { of(byMonth[it].orEmpty()) } / months.size
        val target = when (kind) {
            MonthlyChallenge.Kind.DISTANCE -> {
                val km = average { l -> l.sumOf { it.distanceM } / 1000 } * MORE
                nearest(km, if (km < 100) 5.0 else 10.0).coerceAtLeast(10.0)
            }
            MonthlyChallenge.Kind.DAYS ->
                (average { l -> l.map { Instant.ofEpochMilli(it.startTime).atZone(zone).toLocalDate() }.distinct().size.toDouble() } * MORE)
                    .roundToInt().coerceIn(4, 26).toDouble() // There are rest days in every month.
            MonthlyChallenge.Kind.HOURS ->
                nearest(average { l -> l.sumOf { it.durationMs } / 3_600_000.0 } * MORE, 0.5).coerceAtLeast(2.0)
            MonthlyChallenge.Kind.LONGEST ->
                nearest((months.flatMap { byMonth[it].orEmpty() }.maxOfOrNull { it.distanceM } ?: 0.0) / 1000 * MORE, 0.5).coerceIn(2.0, 42.0)
        }
        return MonthlyChallenge(month, kind, target)
    }

    private fun nearest(v: Double, step: Double) = Math.round(v / step) * step

    /** The challenge to show today. */
    fun current(all: List<WorkoutEntity>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): State {
        val month = maxOf(YearMonth.from(today), FIRST)
        val c = of(month, all, zone)
        val startsIn = java.time.temporal.ChronoUnit.DAYS.between(today, month.atDay(1)).toInt().coerceAtLeast(0)
        return State(c, c.value(all, zone), if (startsIn > 0) month.lengthOfMonth() else month.lengthOfMonth() - today.dayOfMonth + 1, startsIn)
    }

    /** The challenges that were completed, newest first. */
    fun completed(all: List<WorkoutEntity>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<MonthlyChallenge> {
        val now = YearMonth.from(today)
        return all.map { monthOf(it, zone) }.distinct().filter { it in FIRST..now }.sortedDescending()
            .map { of(it, all, zone) }.filter { it.value(all, zone) >= it.target }
    }

    /** The challenge that [w] completed: reached with it, not before it. */
    fun completedBy(w: WorkoutEntity, all: List<WorkoutEntity>, zone: ZoneId = ZoneId.systemDefault()): MonthlyChallenge? {
        val month = monthOf(w, zone)
        if (month < FIRST) return null
        val c = of(month, all, zone)
        val until = all.filter { it.startTime <= w.startTime }
        return c.takeIf { it.value(until, zone) >= it.target && it.value(until.filter { o -> o.id != w.id }, zone) < it.target }
    }
}

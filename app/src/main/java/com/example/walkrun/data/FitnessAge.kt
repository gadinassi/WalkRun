package com.example.walkrun.data

import com.example.walkrun.tracking.HrZones
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * "Your fitness age": the age at which the average person is as fit as the best workout showed. For fun, not a
 * medical test. The method is described on the site (articles/fitness-age.html): keep the two the same.
 *
 * - A run: VO2max from time and distance, by Daniels and Gilbert.
 * - A walk: the Rockport walking test formula. Without a heart rate sensor the heart rate is estimated from the speed.
 * The highest estimate counts: it shows what the body can do.
 */
object FitnessAge {
    enum class Basis { RUN, WALK_WITH_HR, WALK_ESTIMATED_HR }

    data class Result(val age: Int, val vo2max: Double, val basis: Basis)

    private const val MIN_DISTANCE_M = 1000.0
    private const val MIN_WALK_MS = 10 * 60_000L
    private const val MILE_KM = 1.609344
    private const val LB_PER_KG = 2.20462
    private const val HALF_MARATHON_M = 21_097.5
    private const val YOUNGEST = 18
    private const val OLDEST = 90

    /** Average (50th percentile) VO2max by age: American College of Sports Medicine tables, ages 20, 30 ... 70. */
    private val MEN = listOf(43.9, 42.4, 40.4, 36.7, 33.1, 29.4)
    private val WOMEN = listOf(37.4, 35.2, 33.3, 30.2, 27.5, 25.1)

    /** Null = no workout that can be estimated. */
    fun of(workouts: List<WorkoutEntity>, profile: UserProfile, zone: ZoneId = ZoneId.systemDefault()): Result? =
        workouts.mapNotNull { estimate(it, profile, zone) }
            .maxByOrNull { it.first }
            ?.let { (vo2, basis) -> Result(ageOf(vo2, profile.sex), vo2, basis) }

    data class Month(val month: YearMonth, val result: Result)

    /** The fitness age of each of the last [count] months up to [last], from the best workout of the month. Months without one are left out. */
    fun byMonth(
        workouts: List<WorkoutEntity>, profile: UserProfile, last: YearMonth, count: Int = 12, zone: ZoneId = ZoneId.systemDefault()
    ): List<Month> {
        val byMonth = workouts.groupBy { YearMonth.from(Instant.ofEpochMilli(it.startTime).atZone(zone)) }
        return (count - 1 downTo 0).map { last.minusMonths(it.toLong()) }
            .mapNotNull { m -> byMonth[m]?.let { of(it, profile, zone) }?.let { Month(m, it) } }
    }

    private fun estimate(w: WorkoutEntity, p: UserProfile, zone: ZoneId): Pair<Double, Basis>? {
        if (w.distanceM < MIN_DISTANCE_M || w.durationMs <= 0) return null
        if (WorkoutType.from(w.type) == WorkoutType.RUN) {
            // The whole run, and the best times inside it.
            val best = listOfNotNull(
                w.distanceM to w.durationMs,
                w.best5kMs?.let { 5000.0 to it },
                w.best10kMs?.let { 10_000.0 to it },
                w.bestHalfMs?.let { HALF_MARATHON_M to it }
            ).filter { it.second > 0 }.maxOf { (m, ms) -> fromRun(m, ms / 60_000.0) }
            return best to Basis.RUN
        }
        if (w.durationMs < MIN_WALK_MS) return null
        val day = Instant.ofEpochMilli(w.startTime).atZone(zone).toLocalDate()
        val age = ageOn(p.birthDate, day)
        val kmh = w.distanceM / 1000 / (w.durationMs / 3_600_000.0)
        val hr = w.avgHr?.toDouble() ?: walkingHr(kmh, age)
        return fromWalk(kmh, hr, p.weightKg, age, p.sex) to (if (w.avgHr != null) Basis.WALK_WITH_HR else Basis.WALK_ESTIMATED_HR)
    }

    /** Daniels and Gilbert: the oxygen cost of the speed, against the part of VO2max that can be held for that time. */
    fun fromRun(meters: Double, minutes: Double): Double {
        val v = meters / minutes
        val cost = -4.60 + 0.182258 * v + 0.000104 * v * v
        val part = 0.8 + 0.1894393 * exp(-0.012778 * minutes) + 0.2989558 * exp(-0.1932605 * minutes)
        return cost / part
    }

    /** Rockport: from the time of one mile, the heart rate, the weight, the age and the sex. */
    fun fromWalk(kmh: Double, hr: Double, weightKg: Double, age: Int, sex: Sex): Double {
        val mileMinutes = 60 / kmh * MILE_KM
        return 132.853 - 0.0769 * weightKg * LB_PER_KG - 0.3877 * age + (if (sex == Sex.MALE) 6.315 else 0.0) -
            3.2649 * mileMinutes - 0.1565 * hr
    }

    /** 60% of the estimated maximum at 4 km/h, and 8% more for each km/h: a very fast walk is not an athlete's fitness. */
    fun walkingHr(kmh: Double, age: Int): Double =
        HrZones.maxHr(age) * (0.60 + 0.08 * (kmh - 4)).coerceIn(0.50, 1.0)

    /** The age at which the average of the table equals [vo2max]. */
    fun ageOf(vo2max: Double, sex: Sex): Int {
        val table = if (sex == Sex.MALE) MEN else WOMEN
        // The first pair whose lower end is reached. Younger than 20 and older than 70: the line goes on.
        val i = (0 until table.lastIndex).firstOrNull { vo2max >= table[it + 1] } ?: (table.lastIndex - 1)
        val age = 20 + 10 * (i + (table[i] - vo2max) / (table[i] - table[i + 1]))
        return age.roundToInt().coerceIn(YOUNGEST, OLDEST)
    }

    fun ageOn(birth: LocalDate, day: LocalDate): Int = Period.between(birth, day).years
}

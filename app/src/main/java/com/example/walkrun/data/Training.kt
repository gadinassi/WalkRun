package com.example.walkrun.data

import com.example.walkrun.util.t
import kotlin.math.pow

/**
 * Training load, recovery advice and race time prediction.
 *
 * Load of one workout = active minutes × intensity (1..5, like heart rate zones 1..5).
 * Intensity comes from the average heart rate when there is one, otherwise it is estimated from the speed.
 */
object Training {
    private const val DAY_MS = 24L * 3600_000

    /** Intensity 0.5..5.5 from a share of the maximum heart rate: 55% = 1, 65% = 2 ... 95% = 5. */
    fun intensity(hrShare: Double): Double = ((hrShare - 0.5) * 10 + 0.5).coerceIn(0.5, 5.5)

    /** Estimated share of the maximum heart rate from the average speed, when there is no heart rate. */
    fun estimatedHrShare(w: WorkoutEntity): Double {
        val kmh = w.avgSpeedMps * 3.6
        return if (WorkoutType.from(w.type) == WorkoutType.RUN) (0.70 + (kmh - 6) * 0.03).coerceIn(0.65, 0.95)
        else (0.5 + (kmh - 3) * 0.04).coerceIn(0.5, 0.75)
    }

    data class Load(val value: Double, val fromHr: Boolean)

    fun load(w: WorkoutEntity, maxHr: Int): Load {
        val hr = w.avgHr
        val fromHr = hr != null && hr > 0 && maxHr > 0
        val share = if (fromHr) hr!!.toDouble() / maxHr else estimatedHrShare(w)
        return Load(w.durationMs / 60_000.0 * intensity(share), fromHr)
    }

    /** Words for the load of one workout. */
    fun loadLabel(v: Double): String = when {
        v < 50 -> t("קל", "Easy")
        v < 120 -> t("בינוני", "Moderate")
        v < 200 -> t("גבוה", "High")
        else -> t("גבוה מאוד", "Very high")
    }

    data class Status(
        /** Load of the last 7 days. */
        val week: Double,
        /** Average weekly load of the last 28 days. */
        val usualWeek: Double,
        /** week / usualWeek. Null when there is too little history (less than 2 weeks). */
        val ratio: Double?,
        /** Load in the last 24 hours. */
        val lastDay: Double,
        val advice: String
    )

    fun status(workouts: List<WorkoutEntity>, maxHr: Int, now: Long = System.currentTimeMillis()): Status {
        fun sum(fromMs: Long) = workouts.filter { it.startTime in fromMs..now }.sumOf { load(it, maxHr).value }
        val week = sum(now - 7 * DAY_MS)
        val month = sum(now - 28 * DAY_MS)
        val usual = month / 4
        val oldest = workouts.minOfOrNull { it.startTime }
        val ratio = if (oldest != null && now - oldest >= 14 * DAY_MS && usual > 0) week / usual else null
        val lastDay = sum(now - DAY_MS)
        // A hard day: much more than an average workout of the last 4 weeks, and at least 120.
        val n = workouts.count { it.startTime in (now - 28 * DAY_MS)..now }
        val avgWorkout = if (n > 0) month / n else 0.0
        val hardYesterday = lastDay >= 120 && lastDay >= avgWorkout * 1.4
        val advice = when {
            ratio != null && ratio > 1.5 -> t("עומס חריג השבוע לעומת הרגיל. כדאי יום מנוחה או הליכה קלה וקצרה.", "Unusually high load this week. Take a rest day or a short, easy walk.")
            hardYesterday -> t("אימון קשה ב-24 השעות האחרונות. היום כדאי אימון קל או מנוחה.", "Hard workout in the last 24 hours. Go easy or rest today.")
            ratio != null && ratio > 1.3 -> t("העומס עולה מהר. כדאי שהאימון הבא יהיה קל.", "Load is rising fast. Make your next workout an easy one.")
            ratio != null && ratio < 0.8 -> t("עומס נמוך מהרגיל. אפשר להגביר בהדרגה.", "Load is lower than usual. You can build up gradually.")
            ratio != null -> t("עומס מאוזן. אפשר להמשיך כרגיל.", "Balanced load. Keep going as usual.")
            week == 0.0 -> t("אין אימונים בשבוע האחרון.", "No workouts in the last week.")
            else -> t("צריך שבועיים של אימונים כדי להשוות לעומס הרגיל.", "Two weeks of workouts are needed to compare with your usual load.")
        }
        return Status(week, usual, ratio, lastDay, advice)
    }

    // ---------------- Race time prediction (Riegel: T2 = T1 × (D2 / D1)^1.06) ----------------

    fun riegel(timeMs: Long, fromM: Double, toM: Double): Long = (timeMs * (toM / fromM).pow(1.06)).toLong()

    /**
     * Predicted time (ms) for [targetM] from the workouts of the last [days] days (all of one type):
     * the fastest prediction from best efforts and whole workouts of at least a fifth of the target
     * and at least 1 km. Null when there is nothing to predict from.
     */
    fun predict(workouts: List<WorkoutEntity>, targetM: Double, days: Int = 120, now: Long = System.currentTimeMillis()): Long? {
        val recent = workouts.filter { it.startTime >= now - days * DAY_MS }
        val sources = buildList {
            for (w in recent) {
                for (k in RecordKind.entries) {
                    val d = k.distanceM ?: continue
                    w.bestMs(k)?.let { add(d to it) }
                }
                if (w.distanceM >= 1000 && w.durationMs > 0) add(w.distanceM to w.durationMs)
            }
        }.filter { (d, _) -> d >= 1000 && d >= targetM / 5 }
        return sources.minOfOrNull { (d, t) -> riegel(t, d, targetM) }
    }

    /** Average cadence (steps per minute) of a workout. Null when the steps are only an estimate. */
    fun cadence(w: WorkoutEntity): Int? {
        if (w.stepsEstimated || w.steps <= 0 || w.durationMs < 60_000) return null
        return (w.steps / (w.durationMs / 60_000.0)).toInt()
    }
}

package com.example.walkrun.tracking

import com.example.walkrun.util.Format
import com.example.walkrun.util.t

/**
 * One message in the middle of a workout that has a goal: a distance, a time, rounds, or the end of a route.
 * It tells how much is left.
 */
class Halfway {
    private var done = false

    /** True once, when [at] passes the half of [total]. Both in the same unit. [least]: a shorter goal has no message. */
    fun passed(at: Double, total: Double, least: Double = 0.0): Boolean {
        if (done || total <= 0 || total < least || at * 2 < total) return false
        done = true
        // A new way to the destination can be much shorter, and then the middle is already far behind.
        return at < total * LATE
    }

    companion object {
        private const val LATE = 0.75
        const val LEAST_M = 500.0
        const val LEAST_MS = 4 * 60_000.0
        private const val STEP_MS = 10_000L

        fun distance(leftM: Double): String =
            t("עברת את מחצית הדרך. נשארו עוד ${Format.distanceSpeech(leftM)}.", "You are halfway. ${Format.distanceSpeech(leftM)} to go.")

        fun time(leftMs: Long): String =
            t("עברה מחצית הזמן. נשארו עוד ${duration(leftMs)}.", "Half of the time is done. ${duration(leftMs)} to go.")

        /** [roundsLeft]: rounds that did not start yet. */
        fun rounds(leftMs: Long, roundsLeft: Int): String {
            val rounds = when {
                roundsLeft <= 0 -> ""
                roundsLeft == 1 -> t(", כולל סבב אחד", ", including 1 round")
                else -> t(", כולל $roundsLeft סבבים", ", including $roundsLeft rounds")
            }
            return t("עברת את מחצית האימון. נשארו עוד ${duration(leftMs)}$rounds.", "You are halfway through the workout. ${duration(leftMs)} to go$rounds.")
        }

        /** [leftM] null = the report that comes right after it tells what is left. */
        fun route(leftM: Double?): String =
            t("עברת את מחצית המסלול.", "You are halfway along the route.") +
                (leftM?.let { t(" נשארו עוד ${Format.distanceSpeech(it)}.", " ${Format.distanceSpeech(it)} to go.") } ?: "")

        /** Without odd seconds, for example "20 דקות" and not "19 דקות ו-59 שניות". */
        private fun duration(ms: Long) = Format.durationSpeech((ms + STEP_MS / 2) / STEP_MS * STEP_MS)
    }
}

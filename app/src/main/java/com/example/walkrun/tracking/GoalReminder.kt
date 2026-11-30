package com.example.walkrun.tracking

import com.example.walkrun.util.Format
import com.example.walkrun.util.t

/** Spoken goal reminders: every 5 km of the week's total, every 10 km of the month's total. */
object GoalReminder {
    const val WEEK_STEP_M = 5_000.0
    const val MONTH_STEP_M = 10_000.0

    /** Whole kilometers when it is a round number ("10"), else one decimal ("12.5"). */
    fun km(m: Double): String {
        val k = m / 1000.0
        return if (Math.abs(k - Math.round(k)) < 0.05) Math.round(k).toString() else Format.kmSpeech(m)
    }

    /** The next multiple of [step] above [doneM]. */
    fun next(doneM: Double, step: Double): Double = (Math.floor(doneM / step) + 1) * step

    /** For example "היעד השבועי: השבוע הלכת 10 קילומטר מתוך 20. נותרו 10 קילומטר." */
    fun text(goalName: String, period: String, doneM: Double, goalM: Double): String {
        val left = goalM - doneM
        return t(
            "היעד $goalName: $period עשית ${km(doneM)} קילומטר מתוך ${km(goalM)}. ",
            "${goalName.replaceFirstChar { it.uppercase() }} goal: $period you've done ${km(doneM)} of ${km(goalM)} kilometers. "
        ) +
            if (left > 0) t("נותרו ${Format.distanceSpeech(left)}.", "${Format.distanceSpeech(left)} to go.")
            else t("עברת את היעד ב-${Format.distanceSpeech(-left)}.", "You passed the goal by ${Format.distanceSpeech(-left)}.")
    }
}

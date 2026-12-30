package com.example.walkrun.data

import com.example.walkrun.util.t
import java.time.DayOfWeek

/** What the user trains for. Sent to the AI app, so the plan fits it. */
enum class AiGoal {
    HEALTH, WEIGHT, FITNESS, LONG_WALKS, SPEED, START_RUN, K5, K10, HALF;

    val label: String
        get() = when (this) {
            HEALTH -> t("בריאות והרגשה טובה", "Health and feeling good")
            WEIGHT -> t("ירידה במשקל", "Weight loss")
            FITNESS -> t("שיפור הכושר", "Better fitness")
            LONG_WALKS -> t("הליכות ארוכות", "Long walks")
            SPEED -> t("שיפור המהירות", "More speed")
            START_RUN -> t("להתחיל לרוץ", "Start running")
            K5 -> t("ריצת 5 ק\"מ", "Run a 5K")
            K10 -> t("ריצת 10 ק\"מ", "Run a 10K")
            HALF -> t("חצי מרתון", "Half marathon")
        }
}

/** What the user asked of the plan: the goals, the days that suit training, and a free [note]. Kept for the next request. */
data class AiWishes(val goals: Set<AiGoal> = emptySet(), val days: Set<DayOfWeek> = emptySet(), val note: String = "") {
    /** The note as it is sent: one line, not too long. */
    private val cleanNote: String get() = note.replace(Regex("\\s+"), " ").trim().take(MAX_NOTE)

    /** Without a goal that does not suit the user: weight loss is not offered under 18, or below the healthy weight. */
    fun suiting(p: UserProfile): AiWishes = copy(goals = goals intersect offered(p))

    /** For the request. Empty when nothing was chosen. [withDays]: false when the request is not about a plan. */
    fun lines(withDays: Boolean): List<String> = listOfNotNull(
        goals.takeIf { it.isNotEmpty() }?.sorted()?.joinToString(", ") { it.label }?.let { t("המטרות שלי: $it.", "My goals: $it.") },
        cleanNote.takeIf { it.isNotEmpty() }?.let { t("חשוב לי: $it", "Also important to me: $it") },
        days.takeIf { withDays && it.isNotEmpty() }?.let { t("ימים מועדפים לאימון: ${names(it)}.", "Preferred training days: ${names(it)}.") }
    )

    /** The workout days of [plan] that are not among the preferred days. */
    fun otherDays(plan: AiPlan): Set<DayOfWeek> =
        if (days.isEmpty()) emptySet() else plan.days.filter { !it.rest && it.date.dayOfWeek !in days }.map { it.date.dayOfWeek }.toSet()

    companion object {
        const val MAX_NOTE = 200

        fun offered(p: UserProfile): Set<AiGoal> =
            if (p.age < Bmi.MIN_AGE || Bmi.of(p.weightKg, p.heightCm) < Bmi.HEALTHY_FROM) AiGoal.entries.toSet() - AiGoal.WEIGHT else AiGoal.entries.toSet()

        /** Sunday first, as in the calendar of the app. */
        val WEEK: List<DayOfWeek> = listOf(DayOfWeek.SUNDAY) + DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }

        fun names(days: Set<DayOfWeek>): String = WEEK.filter { it in days }.joinToString(", ") { YearReview.DAYS.getValue(it) }
    }
}

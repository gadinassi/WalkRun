package com.example.walkrun.data

import com.example.walkrun.tracking.HrZones
import com.example.walkrun.util.t
import java.time.LocalDate

/**
 * The next workout, for the home screen and the widget: of the AI plan (today's, or the next one that was not done), else of
 * the wizard program, else of the 0-to-5 km plan.
 */
data class NextWorkout(
    val from: From,
    /** What to do, for example "ריצה · 5 ק"מ · קצב 6:30". */
    val text: String,
    val type: WorkoutType,
    /** What the workout service gets to start it. */
    val key: String,
    /** Only the AI plan has dates. */
    val date: LocalDate? = null,
    /** Where it is in a plan without dates, for example "שבוע 2, אימון 3". */
    val place: String = ""
) {
    enum class From { AI, PROGRAM, PLAN }

    /** One line for the widget, for example "הבא: מחר · הליכה · 5 ק"מ". */
    fun line(today: LocalDate): String {
        val day = when (date) {
            null -> null
            today -> t("היום", "today")
            today.plusDays(1) -> t("מחר", "tomorrow")
            else -> dayName(date)
        }
        return t("הבא: ", "Next: ") + listOfNotNull(day, text).joinToString(" · ")
    }

    companion object {
        /** Null = there is no active plan, or all of it was done. */
        fun of(
            aiPlan: AiPlan?, program: WizardProgram?, programDone: Set<String>, planActive: Boolean, planDone: Set<String>,
            workouts: List<WorkoutEntity>, profile: UserProfile, today: LocalDate
        ): NextWorkout? {
            aiPlan?.next(workouts, today)?.let { return NextWorkout(From.AI, it.summary, it.type ?: WorkoutType.WALK, it.key, date = it.date) }
            program?.next(programDone)?.let { id ->
                val w = program.session(id, WorkoutWizard.level(workouts, HrZones.maxHr(profile.age)), profile)
                val n = id.substringAfter('-')
                return NextWorkout(From.PROGRAM, w.main, w.type, w.key, place = t("${w.sessionTitle}, אימון $n", "${w.sessionTitle}, workout $n"))
            }
            return TrainingPlan.next(planDone)?.takeIf { planActive }?.let {
                NextWorkout(From.PLAN, it.description, WorkoutType.RUN, it.key, place = t("שבוע ${it.week}, אימון ${it.day}", "week ${it.week}, workout ${it.day}"))
            }
        }

        /** For example "שלישי 5/1". */
        fun dayName(d: LocalDate): String = "${YearReview.DAYS[d.dayOfWeek]} ${d.dayOfMonth}/${d.monthValue}"
    }
}
